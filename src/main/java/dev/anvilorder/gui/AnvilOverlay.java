package dev.anvilorder.gui;

import dev.anvilorder.AnvilOrderClient;
import dev.anvilorder.auto.Automation;
import dev.anvilorder.config.AnvilOrderConfig;
import dev.anvilorder.mixin.ContainerScreenAccessor;
import dev.anvilorder.plan.Catalog;
import dev.anvilorder.plan.Ingredient;
import dev.anvilorder.plan.InventoryScan;
import dev.anvilorder.plan.Plan;
import dev.anvilorder.plan.PlanState;
import dev.anvilorder.plan.Planner;
import dev.anvilorder.plan.Stacks;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.ScreenMouseEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * A guide panel beside the anvil: shows the step to do next, outlines the two stacks to use,
 * and moves on by itself once you take the result.
 */
public final class AnvilOverlay {
	private static final int WIDTH = 156, MIN_WIDTH = 118;
	private static final int ANVIL_LEFT = 100, ANVIL_RIGHT = 101;

	private static final Ui.Hits HITS = new Ui.Hits();
	private static int panelX, panelY, panelW, panelH;
	private static CompletableFuture<Plan> pending;
	private static Component note;

	private AnvilOverlay() {}

	public static void register() {
		ScreenEvents.AFTER_INIT.register((client, screen, w, h) -> {
			if (!(screen instanceof AnvilScreen anvil) || !AnvilOrderConfig.get().showOverlay) return;
			note = null;
			ScreenEvents.afterExtract(screen).register((s, g) -> extract(anvil, g));
			ScreenEvents.afterTick(screen).register(s -> tick(anvil));
			ScreenMouseEvents.allowMouseClick(screen).register((s, event) -> {
				if (!Ui.inside(event.x(), event.y(), panelX, panelY, panelW, panelH)) return true;
				if (HITS.click(event.x(), event.y(), event.button())) {
					Ui.clickSound();
				}
				return false; // never let a click on the panel reach the anvil (it would drop the held item)
			});
		});
	}

	// ---- logic ------------------------------------------------------------------------------

	private static void tick(AnvilScreen screen) {
		if (pending != null && pending.isDone()) {
			Plan plan = pending.getNow(null);
			pending = null;
			if (plan != null && plan.possible()) PlanState.follow(plan);
			else note = Component.translatable("anvilorder.too_expensive");
		}
		Plan plan = PlanState.following;
		Plan.Step step = PlanState.currentStep();
		if (step == null) return;
		AnvilMenu menu = screen.getMenu();
		ItemStack left = menu.getSlot(AnvilMenu.INPUT_SLOT).getItem();
		ItemStack right = menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem();
		boolean ready = plan.matches(left, step.target()) && plan.matches(right, step.sacrifice());
		if (AnvilOrderConfig.get().autoAdvance && PlanState.ready && !ready && left.isEmpty() && right.isEmpty()) {
			// Both inputs were used up: did the result land on the cursor or in the inventory?
			if (plan.matches(menu.getCarried(), step.result()) || inInventory(plan, step.result())) PlanState.step++;
		}
		PlanState.ready = ready;
	}

	private static boolean inInventory(Plan plan, Plan.Operand operand) {
		for (ItemStack stack : Minecraft.getInstance().player.getInventory().getNonEquipmentItems()) {
			if (plan.matches(stack, operand)) return true;
		}
		return false;
	}

	/** Plan with the item in the left slot (or books only) and every book you carry. */
	public static void planFromInventory(AnvilScreen screen) {
		Minecraft mc = Minecraft.getInstance();
		Catalog catalog = Catalog.get(mc.level.registryAccess());
		AnvilMenu menu = screen.getMenu();
		ItemStack left = menu.getSlot(AnvilMenu.INPUT_SLOT).getItem();
		ItemStack right = menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem();
		ItemStack target = InventoryScan.enchantable(left, catalog) ? left : null;

		Map<Integer, ItemStack> books = new LinkedHashMap<>(InventoryScan.of(mc.player.getInventory(), catalog).books());
		if (Stacks.isBook(left)) books.put(ANVIL_LEFT, left);
		if (Stacks.isBook(right)) books.put(ANVIL_RIGHT, right);
		List<Planner.BookCandidate> candidates = Planner.analyze(target, books);
		Set<Integer> picked = Planner.autoSelect(candidates);
		List<Ingredient> ingredients = new ArrayList<>();
		for (Planner.BookCandidate c : candidates) if (picked.contains(c.slot())) ingredients.add(c.ingredient());
		if (ingredients.isEmpty() || (target == null && ingredients.size() < 2)) {
			note = Component.translatable(target == null && left.isEmpty() ? "anvilorder.overlay.need_item" : "anvilorder.overlay.no_books");
			return;
		}
		note = null;
		var item = target == null ? null : target.getItem();
		pending = Planner.planAsync(new Planner.Request(target == null ? null : Planner.itemIngredient(target),
			s -> item != null && s.is(item), ingredients, PlanState.objective));
	}

	// ---- drawing ----------------------------------------------------------------------------

	private static void extract(AnvilScreen screen, GuiGraphicsExtractor g) {
		HITS.clear();
		Font font = Minecraft.getInstance().font;
		ContainerScreenAccessor acc = (ContainerScreenAccessor) screen;
		int left = acc.anvilorder$leftPos(), top = acc.anvilorder$topPos();
		int iw = acc.anvilorder$imageWidth(), ih = acc.anvilorder$imageHeight();

		int rightSpace = screen.width - (left + iw) - 6;
		int leftSpace = left - 6;
		AnvilOrderConfig.Side side = AnvilOrderConfig.get().overlaySide;
		boolean right = switch (side) {
			case RIGHT -> true;
			case LEFT -> false;
			case AUTO -> rightSpace >= WIDTH || rightSpace >= leftSpace;
		};
		if (right) {
			panelW = Math.max(MIN_WIDTH, Math.min(WIDTH, rightSpace));
			panelX = Math.min(left + iw + 4, screen.width - panelW - 2);
		} else {
			panelW = Math.max(MIN_WIDTH, Math.min(WIDTH, leftSpace));
			panelX = Math.max(2, left - panelW - 4);
		}
		panelY = top;
		int maxH = screen.height - panelY - 4;

		Plan plan = PlanState.following;
		if (plan != null && plan.possible()) {
			if (AnvilOrderConfig.get().highlightSlots) highlightSlots(screen, g, plan, left, top);
			drawFollowing(screen, g, font, plan, maxH);
		} else {
			drawIdle(screen, g, font, ih);
		}
	}

	private static void highlightSlots(AnvilScreen screen, GuiGraphicsExtractor g, Plan plan, int left, int top) {
		Plan.Step step = PlanState.currentStep();
		if (step == null) return;
		AnvilMenu menu = screen.getMenu();
		for (int i = 0; i < menu.slots.size(); i++) {
			Slot slot = menu.slots.get(i);
			ItemStack stack = slot.getItem();
			if (stack.isEmpty() || i == AnvilMenu.RESULT_SLOT) continue;
			int sx = left + slot.x - 1, sy = top + slot.y - 1;
			if (i == AnvilMenu.INPUT_SLOT || i == AnvilMenu.ADDITIONAL_SLOT) {
				Plan.Operand want = i == AnvilMenu.INPUT_SLOT ? step.target() : step.sacrifice();
				Ui.outline(g, sx, sy, 18, 18, plan.matches(stack, want) ? Ui.GOOD : Ui.BAD);
			} else if (!PlanState.ready) {
				if (plan.matches(stack, step.target())) {
					g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x30F2A93B);
					Ui.outline(g, sx, sy, 18, 18, Ui.ACCENT);
				} else if (plan.matches(stack, step.sacrifice())) {
					g.fill(sx + 1, sy + 1, sx + 17, sy + 17, 0x30B58CFF);
					Ui.outline(g, sx, sy, 18, 18, Ui.MAGIC);
				}
			}
		}
	}

	/** @param reserved width kept free at the right of the title row (step counter, close button) */
	private static int header(GuiGraphicsExtractor g, Font font, int x, int y, int w, int reserved) {
		String title = Component.translatable("anvilorder.title").getString();
		int room = w - 12 - reserved;
		if (font.width(title) <= room) g.text(font, title, x + 6, y + 6, Ui.ACCENT, false);
		g.fill(x + 1, y + 17, x + w - 1, y + 18, Ui.BORDER);
		return y + 22;
	}

	private static void drawIdle(AnvilScreen screen, GuiGraphicsExtractor g, Font font, int ih) {
		List<Component> lines = new ArrayList<>();
		int x = panelX, y = panelY, w = panelW;
		List<net.minecraft.util.FormattedCharSequence> text = new ArrayList<>(font.split(Component.translatable("anvilorder.overlay.idle"), w - 12));
		List<net.minecraft.util.FormattedCharSequence> tip = font.split(Component.translatable("anvilorder.overlay.tip",
			AnvilOrderClient.OPEN.getTranslatedKeyMessage()), w - 12);
		List<net.minecraft.util.FormattedCharSequence> noteLines = note == null ? List.of() : font.split(note, w - 12);
		panelH = 22 + text.size() * 10 + 6 + 16 + 6 + noteLines.size() * 10 + (noteLines.isEmpty() ? 0 : 4) + tip.size() * 10 + 6;
		Ui.box(g, x, y, w, panelH, Ui.BG, Ui.BORDER);
		int cy = header(g, font, x, y, w, 0);
		for (var line : text) {
			g.text(font, line, x + 6, cy, Ui.TEXT, false);
			cy += 10;
		}
		cy += 4;
		Component label = Component.translatable(pending != null ? "anvilorder.calculating" : "anvilorder.overlay.plan");
		Ui.button(g, font, HITS, x + 6, cy, w - 12, 16, label, pending == null, pending == null, () -> planFromInventory(screen));
		cy += 22;
		for (var line : noteLines) {
			g.text(font, line, x + 6, cy, Ui.BAD, false);
			cy += 10;
		}
		if (!noteLines.isEmpty()) cy += 4;
		for (var line : tip) {
			g.text(font, line, x + 6, cy, Ui.FAINT, false);
			cy += 10;
		}
	}

	private static void drawFollowing(AnvilScreen screen, GuiGraphicsExtractor g, Font font, Plan plan, int maxH) {
		int x = panelX, y = panelY, w = panelW;
		int n = plan.steps.size();
		boolean done = PlanState.finished();
		Plan.Step step = PlanState.currentStep();
		int stepRow = 18;
		boolean auto = Automation.enabled();
		int cardH = done ? 44 : auto ? 94 : 78;
		int listTop = 22 + cardH + 8;
		int fitRows = Math.max(1, (maxH - listTop - 18) / stepRow);
		int rows = Math.min(n, fitRows);
		panelH = Math.min(maxH, listTop + rows * stepRow + 16);
		Ui.box(g, x, y, w, panelH, Ui.BG, Ui.BORDER);
		Component counter = done ? Component.translatable("anvilorder.overlay.done_short")
			: Component.translatable("anvilorder.overlay.step", PlanState.step + 1, n);
		int cy = header(g, font, x, y, w, font.width(counter) + 18);

		// close (stop following)
		boolean closeHover = Ui.inside(g.mouseX(), g.mouseY(), x + w - 14, y + 3, 11, 11);
		g.text(font, "×", x + w - 11, y + 5, closeHover ? Ui.BAD : Ui.MUTED, false);
		HITS.add(x + w - 14, y + 3, 11, 11, b -> PlanState.stopFollowing());
		g.text(font, counter, x + w - 18 - font.width(counter), y + 6, Ui.MUTED, false);

		Ui.box(g, x + 4, cy, w - 8, cardH, Ui.PANEL, PlanState.ready ? Ui.GOOD : Ui.BORDER);
		if (done) {
			g.item(plan.finalResult().display(), x + 10, cy + 6);
			tooltipIfHover(g, font, plan.finalResult().display(), x + 10, cy + 6);
			g.text(font, Component.translatable("anvilorder.overlay.done"), x + 30, cy + 10, Ui.GOOD, false);
			Ui.button(g, font, HITS, x + 10, cy + 26, w - 20, 13, Component.translatable("anvilorder.overlay.clear"), false, true,
				PlanState::stopFollowing);
		} else {
			int ix = x + 10;
			g.item(step.target().display(), ix, cy + 5);
			tooltipIfHover(g, font, step.target().display(), ix, cy + 5);
			g.text(font, "+", ix + 18, cy + 9, Ui.FAINT, false);
			g.item(step.sacrifice().display(), ix + 25, cy + 5);
			tooltipIfHover(g, font, step.sacrifice().display(), ix + 25, cy + 5);
			g.text(font, "→", ix + 42, cy + 9, Ui.FAINT, false);
			g.item(step.result().display(), ix + 50, cy + 5);
			tooltipIfHover(g, font, step.result().display(), ix + 50, cy + 5);
			Component cost = Component.translatable("anvilorder.levels", step.levels());
			var player = Minecraft.getInstance().player;
			boolean affordable = player.hasInfiniteMaterials() || player.experienceLevel >= step.levels();
			g.text(font, cost, x + w - 10 - font.width(cost), cy + 9, affordable ? Ui.TEXT : Ui.BAD, false);

			AnvilMenu menu = screen.getMenu();
			slotLine(g, font, plan, x + 10, cy + 26, w - 20, "anvilorder.overlay.left", step.target(), menu.getSlot(0).getItem(), Ui.ACCENT);
			slotLine(g, font, plan, x + 10, cy + 37, w - 20, "anvilorder.overlay.right", step.sacrifice(), menu.getSlot(1).getItem(), Ui.MAGIC);

			boolean working = Automation.running() && Automation.status() != null;
			Component status = working ? Automation.status()
				: PlanState.ready ? Component.translatable("anvilorder.overlay.take")
				: !affordable ? Component.translatable("anvilorder.overlay.need_levels", step.levels())
				: Component.translatable("anvilorder.overlay.place");
			g.text(font, Ui.fit(font, status.getString(), w - 20), x + 10, cy + 50,
				working ? Ui.ACCENT : PlanState.ready ? Ui.GOOD : affordable ? Ui.MUTED : Ui.BAD, false);

			int bw = (w - 24) / 2;
			Ui.button(g, font, HITS, x + 10, cy + 61, bw, 13, Component.translatable("anvilorder.overlay.back"), false, PlanState.step > 0,
				() -> { PlanState.step--; PlanState.ready = false; });
			Ui.button(g, font, HITS, x + 14 + bw, cy + 61, bw, 13, Component.translatable("anvilorder.overlay.skip"), false, true,
				() -> { PlanState.step++; PlanState.ready = false; });
			if (auto) {
				boolean running = Automation.running();
				Component label = Component.translatable(running ? "anvilorder.auto.stop" : "anvilorder.auto.start");
				Ui.button(g, font, HITS, x + 10, cy + 77, w - 20, 13, label, !running, true, () -> {
					if (running) Automation.stop(Component.translatable("anvilorder.auto.stopped"));
					else Automation.runAtAnvil();
				});
			}
		}

		// all steps
		int ly = y + listTop;
		int first = Math.max(0, Math.min(PlanState.step - 1, n - rows));
		for (int i = first; i < first + rows; i++) {
			Plan.Step s = plan.steps.get(i);
			boolean current = i == PlanState.step;
			boolean past = i < PlanState.step;
			if (current) g.fill(x + 4, ly, x + w - 4, ly + stepRow, 0x22F2A93B);
			int numColor = past ? Ui.GOOD : current ? Ui.ACCENT : Ui.FAINT;
			g.text(font, past ? "✔" : String.valueOf(s.index()), x + 7, ly + 5, numColor, false);
			g.item(s.target().display(), x + 18, ly + 1);
			g.item(s.sacrifice().display(), x + 35, ly + 1);
			g.text(font, "→", x + 52, ly + 5, Ui.FAINT, false);
			g.item(s.result().display(), x + 59, ly + 1);
			tooltipIfHover(g, font, s.target().display(), x + 18, ly + 1);
			tooltipIfHover(g, font, s.sacrifice().display(), x + 35, ly + 1);
			tooltipIfHover(g, font, s.result().display(), x + 59, ly + 1);
			if (past) g.fill(x + 16, ly, x + 76, ly + stepRow, 0x88101318);
			String cost = Component.translatable("anvilorder.levels", s.levels()).getString();
			g.text(font, cost, x + w - 8 - font.width(cost), ly + 5, past ? Ui.FAINT : Ui.MUTED, false);
			int index = i;
			HITS.add(x + 4, ly, w - 8, stepRow, b -> { PlanState.step = index; PlanState.ready = false; });
			ly += stepRow;
		}
		Component total = Component.translatable("anvilorder.overlay.total", plan.totalLevels, String.format("%,d", plan.totalXp));
		g.text(font, Ui.fit(font, total.getString(), w - 12), x + 6, y + panelH - 12, Ui.FAINT, false);
	}

	private static void slotLine(GuiGraphicsExtractor g, Font font, Plan plan, int x, int y, int w, String key,
			Plan.Operand want, ItemStack have, int color) {
		boolean ok = plan.matches(have, want);
		g.fill(x, y + 2, x + 4, y + 6, ok ? Ui.GOOD : color);
		Component label = Component.translatable(key);
		g.text(font, label, x + 7, y, Ui.MUTED, false);
		int lx = x + 7 + font.width(label) + 4;
		g.text(font, Ui.fit(font, describe(want), x + w - lx), lx, y, ok ? Ui.GOOD : Ui.TEXT, false);
	}

	private static String describe(Plan.Operand op) {
		if (op.hasItem() && op.enchants().isEmpty()) return op.display().getHoverName().getString();
		StringBuilder sb = new StringBuilder();
		if (op.hasItem()) sb.append(op.display().getHoverName().getString()).append(": ");
		boolean first = true;
		for (var e : op.enchants().entrySet()) {
			if (!first) sb.append(", ");
			sb.append(Enchantment.getFullname(e.getKey(), e.getValue()).getString());
			first = false;
		}
		return sb.toString();
	}

	private static void tooltipIfHover(GuiGraphicsExtractor g, Font font, ItemStack stack, int x, int y) {
		if (Ui.inside(g.mouseX(), g.mouseY(), x, y, 16, 16)) g.setTooltipForNextFrame(font, stack, g.mouseX(), g.mouseY());
	}
}
