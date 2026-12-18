package dev.anvilorder.gui;

import dev.anvilorder.AnvilOrderClient;
import dev.anvilorder.config.AnvilOrderConfig;
import dev.anvilorder.plan.PlanState;
import dev.anvilorder.solver.Solver;
import java.util.List;
import java.util.function.Supplier;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jspecify.annotations.Nullable;

/** Settings, in the same look as the planner. Opened from the planner's gear button or Mod Menu. */
public class SettingsScreen extends Screen {
	private static final int ROW = 26;

	private final @Nullable Screen parent;
	private final Ui.Hits hits = new Ui.Hits();
	private final AnvilOrderConfig config = AnvilOrderConfig.get();
	private int scroll, maxScroll;
	private int listX, listY, listW, listH;

	private record Option(String key, Supplier<Component> value, boolean isToggle, Supplier<Boolean> on, Runnable change) {}

	public SettingsScreen(@Nullable Screen parent) {
		super(Component.translatable("anvilorder.settings.title"));
		this.parent = parent;
	}

	private List<Option> options() {
		List<Option> list = new java.util.ArrayList<>(List.of(
			toggle("overlay", () -> config.showOverlay, () -> config.showOverlay = !config.showOverlay),
			cycle("side", () -> Component.translatable("anvilorder.settings.side." + config.overlaySide.name().toLowerCase()), () -> {
				AnvilOrderConfig.Side[] all = AnvilOrderConfig.Side.values();
				config.overlaySide = all[(config.overlaySide.ordinal() + 1) % all.length];
			}),
			toggle("highlight", () -> config.highlightSlots, () -> config.highlightSlots = !config.highlightSlots),
			toggle("advance", () -> config.autoAdvance, () -> config.autoAdvance = !config.autoAdvance),
			cycle("objective", () -> Component.translatable(config.defaultObjective == Solver.Objective.LEVELS
				? "anvilorder.objective.levels" : "anvilorder.objective.xp"), () -> {
				config.defaultObjective = config.defaultObjective == Solver.Objective.LEVELS ? Solver.Objective.XP : Solver.Objective.LEVELS;
				PlanState.objective = config.defaultObjective;
			}),
			toggle("sounds", () -> config.sounds, () -> config.sounds = !config.sounds),
			toggle("automation", () -> config.automation, () -> config.automation = !config.automation),
			cycle("speed", () -> Component.translatable("anvilorder.settings.speed." + config.speed.name().toLowerCase()), () -> {
				AnvilOrderConfig.Speed[] all = AnvilOrderConfig.Speed.values();
				config.speed = all[(config.speed.ordinal() + 1) % all.length];
			}),
			toggle("chests", () -> config.useChests, () -> config.useChests = !config.useChests)));
		// only offered when Baritone is installed
		if (dev.anvilorder.auto.Automation.walker.available()) {
			list.add(toggle("baritone", () -> config.useBaritone, () -> config.useBaritone = !config.useBaritone));
		}
		return list;
	}

	private static Option toggle(String key, Supplier<Boolean> on, Runnable change) {
		return new Option(key, () -> Component.empty(), true, on, change);
	}

	private static Option cycle(String key, Supplier<Component> value, Runnable change) {
		return new Option(key, value, false, () -> false, change);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		hits.clear();
		List<Option> options = options();
		int w = Math.min(width - 16, 360);
		int h = Math.min(height - 16, 30 + options.size() * ROW + 16 + 30);
		int x0 = (width - w) / 2;
		int y0 = (height - h) / 2;
		g.fill(0, 0, width, height, Ui.SHADE);
		Ui.box(g, x0, y0, w, h, Ui.BG, Ui.BORDER);

		// header
		// Item stacks can't be made before a world has loaded (e.g. opened from Mod Menu on the title screen).
		int tx = x0 + 9;
		if (minecraft.level != null) {
			g.item(new ItemStack(Items.ANVIL), x0 + 7, y0 + 5);
			tx = x0 + 27;
		}
		g.text(font, Component.translatable("anvilorder.title"), tx, y0 + 7, Ui.ACCENT, false);
		g.text(font, title, tx + font.width(Component.translatable("anvilorder.title")) + 8, y0 + 7, Ui.MUTED, false);
		g.fill(x0 + 1, y0 + 23, x0 + w - 1, y0 + 24, Ui.BORDER);

		// options, scrolling when the window is too short for all of them
		listX = x0 + 8;
		listY = y0 + 28;
		listW = w - 16;
		listH = h - 28 - 16 - 30;
		maxScroll = Math.max(0, options.size() * ROW - listH);
		scroll = Math.clamp(scroll, 0, maxScroll);
		g.enableScissor(listX, listY, listX + listW, listY + listH);
		hits.clip(listX, listY, listX + listW, listY + listH);
		int y = listY - scroll;
		for (Option o : options) {
			drawOption(g, o, listX, y, listW);
			y += ROW;
		}
		g.disableScissor();
		hits.unclip();
		if (maxScroll > 0) {
			int barH = Math.max(12, listH * listH / (options.size() * ROW));
			int barY = listY + (listH - barH) * scroll / maxScroll;
			g.fill(x0 + w - 5, barY, x0 + w - 3, barY + barH, Ui.BORDER_HI);
		}
		y = listY + listH;

		// key hint
		Component key = Component.translatable("anvilorder.settings.key", AnvilOrderClient.OPEN.getTranslatedKeyMessage());
		g.text(font, Ui.fit(font, key.getString(), w - 20), x0 + 10, y + 4, Ui.FAINT, false);

		// footer
		int by = y0 + h - 22;
		Component reset = Component.translatable("anvilorder.settings.reset");
		Component done = Component.translatable("gui.done");
		int rw = font.width(reset) + 16;
		int dw = Math.max(60, font.width(done) + 16);
		Ui.button(g, font, hits, x0 + 8, by, rw, 15, reset, false, true, () -> {
			config.reset();
			PlanState.objective = config.defaultObjective;
			config.save();
		});
		Ui.button(g, font, hits, x0 + w - 8 - dw, by, dw, 15, done, true, true, this::onClose);
	}

	private void drawOption(GuiGraphicsExtractor g, Option o, int x, int y, int w) {
		boolean hover = Ui.inside(g.mouseX(), g.mouseY(), x, y, w, ROW - 2);
		Ui.box(g, x, y, w, ROW - 2, hover ? Ui.PANEL_HI : Ui.PANEL, hover ? Ui.BORDER_HI : Ui.BORDER);
		int controlW = o.isToggle() ? 24 : 64;
		int textW = w - controlW - 20;
		g.text(font, Ui.fit(font, Component.translatable("anvilorder.settings." + o.key()).getString(), textW), x + 7, y + 3, Ui.TEXT, false);
		g.text(font, Ui.fit(font, Component.translatable("anvilorder.settings." + o.key() + ".hint").getString(), textW), x + 7, y + 13, Ui.FAINT, false);

		int cx = x + w - controlW - 7;
		int cy = y + 6;
		if (o.isToggle()) {
			boolean on = o.on().get();
			Ui.box(g, cx, cy, 24, 12, on ? Ui.ACCENT : Ui.PANEL_HI, on ? Ui.ACCENT : Ui.BORDER_HI);
			int kx = on ? cx + 13 : cx + 2;
			Ui.box(g, kx, cy + 2, 9, 8, on ? 0xFF1A1206 : Ui.MUTED, on ? 0xFF1A1206 : Ui.MUTED);
		} else {
			Component v = o.value().get();
			Ui.box(g, cx, cy - 1, controlW, 14, Ui.PANEL_HI, hover ? Ui.ACCENT : Ui.BORDER_HI);
			g.text(font, v, cx + (controlW - font.width(v)) / 2, cy + 2, Ui.ACCENT, false);
		}
		// the whole row is the control
		hits.add(x, y, w, ROW - 2, b -> {
			o.change().run();
			config.save();
		});
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		if (hits.click(event.x(), event.y(), event.button())) {
			Ui.clickSound();
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double scrollX, double scrollY) {
		if (maxScroll > 0 && Ui.inside(mx, my, listX, listY, listW, listH)) {
			scroll = Math.clamp(scroll - (int) Math.round(scrollY * ROW), 0, maxScroll);
			return true;
		}
		return super.mouseScrolled(mx, my, scrollX, scrollY);
	}

	@Override
	public void onClose() {
		config.save();
		minecraft.gui.setScreen(parent);
	}
}
