package dev.anvilorder.gui;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.network.chat.Component;

/** The mod's look (a dark panel theme with an anvil-amber accent) and a tiny immediate-mode click system. */
final class Ui {
	static final int SHADE = 0x88000000;
	static final int BG = 0xF2101318;
	static final int PANEL = 0xFF181C23;
	static final int PANEL_HI = 0xFF20252E;
	static final int BORDER = 0xFF323947;
	static final int BORDER_HI = 0xFF4A5363;
	static final int ACCENT = 0xFFF2A93B;
	static final int ACCENT_SOFT = 0x40F2A93B;
	static final int TEXT = 0xFFE9EBEF;
	static final int MUTED = 0xFF98A0AE;
	static final int FAINT = 0xFF5D6573;
	static final int GOOD = 0xFF63D483;
	static final int BAD = 0xFFF06A62;
	static final int MAGIC = 0xFFB58CFF;
	static final int HOVER = 0x14FFFFFF;

	private Ui() {}

	static void clickSound() {
		if (dev.anvilorder.config.AnvilOrderConfig.get().sounds) {
			net.minecraft.client.Minecraft.getInstance().getSoundManager().play(
				net.minecraft.client.resources.sounds.SimpleSoundInstance.forUI(net.minecraft.sounds.SoundEvents.UI_BUTTON_CLICK, 1.0F, 0.6F));
		}
	}

	/** A box with clipped corners, which reads as rounded at GUI scale. */
	static void box(GuiGraphicsExtractor g, int x, int y, int w, int h, int fill, int border) {
		g.fill(x + 1, y, x + w - 1, y + 1, border);
		g.fill(x + 1, y + h - 1, x + w - 1, y + h, border);
		g.fill(x, y + 1, x + 1, y + h - 1, border);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, border);
		g.fill(x + 1, y + 1, x + w - 1, y + h - 1, fill);
	}

	static void outline(GuiGraphicsExtractor g, int x, int y, int w, int h, int color) {
		g.fill(x, y, x + w, y + 1, color);
		g.fill(x, y + h - 1, x + w, y + h, color);
		g.fill(x, y + 1, x + 1, y + h - 1, color);
		g.fill(x + w - 1, y + 1, x + w, y + h - 1, color);
	}

	static boolean inside(double mx, double my, int x, int y, int w, int h) {
		return mx >= x && my >= y && mx < x + w && my < y + h;
	}

	/** A pill button; returns whether it is hovered. */
	static boolean button(GuiGraphicsExtractor g, Font font, Hits hits, int x, int y, int w, int h, Component label,
			boolean selected, boolean enabled, Runnable onClick) {
		boolean hover = enabled && inside(g.mouseX(), g.mouseY(), x, y, w, h);
		int fill = selected ? ACCENT : hover ? PANEL_HI : PANEL;
		int border = selected ? ACCENT : hover ? BORDER_HI : BORDER;
		box(g, x, y, w, h, fill, border);
		int color = selected ? 0xFF1A1206 : enabled ? TEXT : FAINT;
		g.text(font, label, x + (w - font.width(label)) / 2, y + (h - 8) / 2, color, false);
		if (enabled) hits.add(x, y, w, h, b -> onClick.run());
		return hover;
	}

	static String fit(Font font, String text, int width) {
		if (font.width(text) <= width) return text;
		return font.plainSubstrByWidth(text, Math.max(0, width - font.width("…"))) + "…";
	}

	static String roman(int n) {
		String[] r = {"", "I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX", "X"};
		return n >= 0 && n < r.length ? r[n] : String.valueOf(n);
	}

	/** Clickable areas recorded while drawing a frame, checked against the next click. */
	static final class Hits {
		interface Action {
			void click(int button);
		}

		private record Hit(int x, int y, int w, int h, int cx0, int cy0, int cx1, int cy1, Action action) {}

		private final List<Hit> hits = new ArrayList<>();
		private int cx0 = Integer.MIN_VALUE, cy0 = Integer.MIN_VALUE, cx1 = Integer.MAX_VALUE, cy1 = Integer.MAX_VALUE;

		void clear() {
			hits.clear();
			unclip();
		}

		/** Only clicks inside this rectangle count, for rows of a scrolled list. */
		void clip(int x0, int y0, int x1, int y1) {
			cx0 = x0;
			cy0 = y0;
			cx1 = x1;
			cy1 = y1;
		}

		void unclip() {
			cx0 = cy0 = Integer.MIN_VALUE;
			cx1 = cy1 = Integer.MAX_VALUE;
		}

		void add(int x, int y, int w, int h, Action action) {
			hits.add(new Hit(x, y, w, h, cx0, cy0, cx1, cy1, action));
		}

		boolean click(double mx, double my, int button) {
			// Last drawn is on top.
			for (int i = hits.size() - 1; i >= 0; i--) {
				Hit h = hits.get(i);
				if (inside(mx, my, h.x, h.y, h.w, h.h) && mx >= h.cx0 && my >= h.cy0 && mx < h.cx1 && my < h.cy1) {
					h.action.click(button);
					return true;
				}
			}
			return false;
		}
	}
}
