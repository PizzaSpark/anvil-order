package dev.anvilorder.gui;

import dev.anvilorder.AnvilOrderClient;
import dev.anvilorder.auto.Automation;
import dev.anvilorder.auto.ChestBook;
import dev.anvilorder.config.AnvilOrderConfig;
import dev.anvilorder.plan.Catalog;
import dev.anvilorder.plan.Ingredient;
import dev.anvilorder.plan.InventoryScan;
import dev.anvilorder.plan.Plan;
import dev.anvilorder.plan.PlanState;
import dev.anvilorder.plan.Planner;
import dev.anvilorder.plan.Stacks;
import dev.anvilorder.solver.Solver;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

/** The planner: pick an item and enchantments (or use your inventory) and see the cheapest anvil order. */
public class PlannerScreen extends Screen {
	private static final int CELL = 20;
	private static final int HEADER = 16;
	private static final int COL_A = 0, COL_B = 1, COL_C = 2;

	private final Ui.Hits hits = new Ui.Hits();
	private final int[] scroll = new int[3];
	private final int[] contentHeight = new int[3];
	private final int[][] views = new int[3][4];

	private Catalog catalog;
	private CompletableFuture<Plan> pending;
	private String pendingKey;
	private Plan plan;
	private String wantedKey;
	private Component status;
	private long statusUntil;

	// Per-frame inventory view
	private InventoryScan scan;
	private ItemStack invTargetStack;
	private List<Planner.BookCandidate> candidates = List.of();
	private Set<Integer> picked = Set.of();

	public PlannerScreen() {
		super(Component.translatable("anvilorder.title"));
	}

	@Override
	protected void init() {
		catalog = Catalog.get(minecraft.level.registryAccess());
		PlanState.groupIndex = Math.clamp(PlanState.groupIndex, 0, catalog.groups.size() - 1);
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	// ---- state ------------------------------------------------------------------------------

	private void refreshInventory() {
		scan = InventoryScan.of(minecraft.player.getInventory(), catalog);
		Integer t = PlanState.invTarget;
		if (t != null && t >= 0 && !scan.targets().containsKey(t)) t = null;
		if (t == null) {
			int held = minecraft.player.getInventory().getSelectedSlot();
			if (scan.targets().containsKey(held)) t = held;
			else t = scan.targets().isEmpty() ? -1 : scan.targets().keySet().iterator().next();
		}
		PlanState.invTarget = t;
		invTargetStack = t >= 0 ? scan.targets().get(t) : null;
		Map<Integer, ItemStack> books = new LinkedHashMap<>(scan.books());
		if (chestsAllowed()) PlanState.chestBooks.forEach((key, book) -> books.put(key, book.stack()));
		candidates = Planner.analyze(invTargetStack, books);
		if (PlanState.invPicked == null) {
			picked = Planner.autoSelect(candidates);
		} else {
			Set<Integer> usable = new LinkedHashSet<>();
			for (Planner.BookCandidate c : candidates) if (c.usable() && PlanState.invPicked.contains(c.slot())) usable.add(c.slot());
			picked = usable;
		}
	}

	private Planner.Request buildRequest() {
		if (!PlanState.inventoryMode) {
			Catalog.ItemGroup group = catalog.groups.get(PlanState.groupIndex);
			List<Ingredient> books = new ArrayList<>();
			for (Catalog.EnchantInfo info : group.enchants()) {
				Integer level = PlanState.manual.get(info.id());
				if (level == null) continue;
				Map<net.minecraft.core.Holder<Enchantment>, Integer> e = Map.of(info.holder(), level);
				books.add(new Ingredient(Stacks.book(e, 0), e, 0));
			}
			if (books.isEmpty() || (group.isBook() && books.size() < 2)) return null;
			Ingredient target = group.isBook() ? null : new Ingredient(group.icon(), Map.of(), 0);
			return new Planner.Request(target, group::contains, books, PlanState.objective);
		}
		List<Ingredient> books = new ArrayList<>();
		for (Planner.BookCandidate c : candidates) if (picked.contains(c.slot())) books.add(c.ingredient());
		if (books.isEmpty() || (invTargetStack == null && books.size() < 2)) return null;
		Ingredient target = invTargetStack == null ? null : Planner.itemIngredient(invTargetStack);
		var item = invTargetStack == null ? null : invTargetStack.getItem();
		return new Planner.Request(target, s -> item != null && s.is(item), books, PlanState.objective);
	}

	private void updatePlan() {
		Planner.Request request = buildRequest();
		wantedKey = request == null ? null : request.key();
		if (pending != null && pending.isDone()) {
			Plan done = pending.getNow(null);
			if (done != null) plan = done;
			pending = null;
		}
		if (wantedKey == null) return;
		boolean have = plan != null && plan.key.equals(wantedKey);
		boolean coming = pending != null && wantedKey.equals(pendingKey);
		if (!have && !coming) {
			pendingKey = wantedKey;
			pending = Planner.planAsync(request);
		}
	}

	private static boolean chestsAllowed() {
		return Automation.enabled() && AnvilOrderConfig.get().useChests;
	}

	/** Chest books the current pick needs fetched. */
	private List<ChestBook> booksToFetch() {
		List<ChestBook> out = new ArrayList<>();
		for (int key : picked) {
			ChestBook book = PlanState.chestBooks.get(key);
			if (book != null && key >= Automation.CHEST_KEY_BASE) out.add(book);
		}
		return out;
	}

	/** Looks through nearby chests, then comes back here. Public for the game test. */
	public void scanChests() {
		Automation.scan(() -> minecraft.gui.setScreen(new PlannerScreen()));
	}

	/** "Do it for me": fetch, go to the anvil, do every step. Public for the game test; false if it can't start. */
	public boolean startAutomation() {
		if (!PlanState.inventoryMode || !planCurrent() || !plan.possible()) return false;
		List<ChestBook> fetch = booksToFetch();
		if (Automation.problem(plan, 0, fetch.size(), false) != null) return false;
		Automation.start(plan, fetch);
		return Automation.running();
	}

	private boolean planCurrent() {
		return plan != null && wantedKey != null && plan.key.equals(wantedKey);
	}

	private void flash(Component message) {
		status = message;
		statusUntil = System.currentTimeMillis() + 2500;
	}

	// ---- drawing ----------------------------------------------------------------------------

	@Override
	public void extractRenderState(GuiGraphicsExtractor g) {
		hits.clear();
		if (catalog == null) init();
		refreshInventory();
		updatePlan();

		int w = Math.min(width - 16, 580);
		int h = Math.min(height - 16, 330);
		int x0 = (width - w) / 2;
		int y0 = (height - h) / 2;
		g.fill(0, 0, width, height, Ui.SHADE);
		Ui.box(g, x0, y0, w, h, Ui.BG, Ui.BORDER);

		drawHeader(g, x0, y0, w);

		int top = y0 + 28;
		int bottom = y0 + h - 8;
		int aw = 5 * CELL + 10;
		int gap = 6;
		int rest = w - 16 - aw - 2 * gap;
		int bw = rest * 50 / 100;
		int cw = rest - bw;
		int ax = x0 + 8;
		int bx = ax + aw + gap;
		int cx = bx + bw + gap;

		if (PlanState.inventoryMode) {
			drawTargets(g, ax, top, aw, bottom - top);
			drawBooks(g, bx, top, bw, bottom - top);
		} else {
			drawItemGroups(g, ax, top, aw, bottom - top);
			drawEnchantments(g, bx, top, bw, bottom - top);
		}
		drawPlan(g, cx, top, cw, bottom - top);
	}

	private void drawHeader(GuiGraphicsExtractor g, int x0, int y0, int w) {
		g.item(new ItemStack(Items.ANVIL), x0 + 7, y0 + 5);
		g.text(font, title, x0 + 27, y0 + 7, Ui.ACCENT, false);
		Component manual = Component.translatable("anvilorder.tab.manual");
		Component inv = Component.translatable("anvilorder.tab.inventory");
		int tw1 = font.width(manual) + 14;
		int tw2 = font.width(inv) + 14;
		Component gear = Component.translatable("anvilorder.settings.button");
		int gw = font.width(gear) + 14;
		int gx = x0 + w - 8 - gw;
		Ui.button(g, font, hits, gx, y0 + 5, gw, 15, gear, false, true, () -> minecraft.gui.setScreen(new SettingsScreen(this)));
		int tx = gx - 6 - tw1 - tw2 - 2;
		Ui.button(g, font, hits, tx, y0 + 5, tw1, 15, manual, !PlanState.inventoryMode, true, () -> PlanState.inventoryMode = false);
		Ui.button(g, font, hits, tx + tw1 + 2, y0 + 5, tw2, 15, inv, PlanState.inventoryMode, true, () -> PlanState.inventoryMode = true);

		int textX = x0 + 27 + font.width(title) + 8;
		if (status != null && System.currentTimeMillis() < statusUntil) {
			g.text(font, Ui.fit(font, status.getString(), tx - textX - 6), textX, y0 + 7, Ui.ACCENT, false);
		} else {
			Component sub = Component.translatable("anvilorder.subtitle");
			if (textX + font.width(sub) < tx - 6) g.text(font, sub, textX, y0 + 7, Ui.FAINT, false);
		}
		g.fill(x0 + 1, y0 + 23, x0 + w - 1, y0 + 24, Ui.BORDER);
	}

	/** Column frame with a title; sets up the scrolled viewport and returns its top-left y offset by scroll. */
	private int beginColumn(GuiGraphicsExtractor g, int col, int x, int y, int w, int h, Component heading, int footer) {
		Ui.box(g, x, y, w, h, Ui.PANEL, Ui.BORDER);
		g.text(font, heading, x + 6, y + 5, Ui.MUTED, false);
		int vx = x + 1, vy = y + HEADER, vw = w - 2, vh = h - HEADER - 1 - footer;
		views[col] = new int[] {vx, vy, vw, vh};
		int max = Math.max(0, contentHeight[col] - vh);
		scroll[col] = Math.clamp(scroll[col], 0, max);
		g.enableScissor(vx, vy, vx + vw, vy + vh);
		hits.clip(vx, vy, vx + vw, vy + vh);
		return vy - scroll[col];
	}

	private void endColumn(GuiGraphicsExtractor g, int col, int contentH) {
		g.disableScissor();
		hits.unclip();
		contentHeight[col] = contentH;
		int[] v = views[col];
		if (contentH > v[3]) {
			// slim scrollbar
			int barH = Math.max(12, v[3] * v[3] / contentH);
			int barY = v[1] + (v[3] - barH) * scroll[col] / Math.max(1, contentH - v[3]);
			g.fill(v[0] + v[2] - 3, barY, v[0] + v[2] - 1, barY + barH, Ui.BORDER_HI);
		}
	}

	private boolean mouseIn(GuiGraphicsExtractor g, int col) {
		int[] v = views[col];
		return Ui.inside(g.mouseX(), g.mouseY(), v[0], v[1], v[2], v[3]);
	}

	// Column A, manual: every kind of enchantable item
	private void drawItemGroups(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		int cy = beginColumn(g, COL_A, x, y, w, h, Component.translatable("anvilorder.col.item"), 0);
		int perRow = (w - 10) / CELL;
		List<Catalog.ItemGroup> groups = catalog.groups;
		for (int i = 0; i < groups.size(); i++) {
			Catalog.ItemGroup group = groups.get(i);
			int gx = x + 5 + (i % perRow) * CELL;
			int gy = cy + 2 + (i / perRow) * CELL;
			boolean selected = i == PlanState.groupIndex;
			boolean hover = mouseIn(g, COL_A) && Ui.inside(g.mouseX(), g.mouseY(), gx, gy, CELL, CELL);
			if (selected) Ui.box(g, gx, gy, CELL, CELL, Ui.ACCENT_SOFT, Ui.ACCENT);
			else if (hover) Ui.box(g, gx, gy, CELL, CELL, Ui.PANEL_HI, Ui.BORDER_HI);
			g.item(group.icon(), gx + 2, gy + 2);
			int index = i;
			hits.add(gx, gy, CELL, CELL, b -> selectGroup(index));
			if (hover) {
				List<Component> tip = new ArrayList<>();
				if (group.isBook()) {
					tip.add(Component.translatable("anvilorder.group.book"));
					tip.add(Component.translatable("anvilorder.group.book.hint").withColor(Ui.MUTED));
				} else {
					tip.add(group.icon().getHoverName());
					if (group.members().size() > 1) {
						tip.add(Component.translatable("anvilorder.group.more", group.members().size() - 1).withColor(Ui.MUTED));
					}
				}
				g.setComponentTooltipForNextFrame(font, tip, g.mouseX(), g.mouseY());
			}
		}
		int rows = (groups.size() + perRow - 1) / perRow;
		endColumn(g, COL_A, rows * CELL + 4);
	}

	private void selectGroup(int index) {
		PlanState.groupIndex = index;
		Catalog.ItemGroup group = catalog.groups.get(index);
		// Keep only the picks this item can take.
		PlanState.manual.keySet().removeIf(id -> group.enchants().stream().noneMatch(e -> e.id().equals(id)));
		scroll[COL_B] = 0;
	}

	// Column B, manual: enchantments for the chosen item
	private void drawEnchantments(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		Catalog.ItemGroup group = catalog.groups.get(PlanState.groupIndex);
		Component heading = Component.translatable("anvilorder.col.enchantments", PlanState.manual.size());
		int cy = beginColumn(g, COL_B, x, y, w, h, heading, 0);
		int row = 15;
		int ry = cy + 1;
		for (Catalog.EnchantInfo info : group.enchants()) {
			Integer level = PlanState.manual.get(info.id());
			boolean on = level != null;
			Catalog.EnchantInfo conflict = on ? null : firstConflict(info);
			boolean hover = mouseIn(g, COL_B) && Ui.inside(g.mouseX(), g.mouseY(), x + 1, ry, w - 2, row);
			if (on) g.fill(x + 1, ry, x + w - 1, ry + row, 0x22F2A93B);
			if (hover) g.fill(x + 1, ry, x + w - 1, ry + row, Ui.HOVER);

			// checkbox
			int bx = x + 6, by = ry + 3;
			Ui.box(g, bx, by, 9, 9, on ? Ui.ACCENT : Ui.PANEL_HI, on ? Ui.ACCENT : Ui.BORDER_HI);
			if (on) g.fill(bx + 3, by + 3, bx + 6, by + 6, 0xFF1A1206);

			int levelW = info.maxLevel() > 1 ? 38 : 0;
			int color = conflict != null ? Ui.FAINT : info.curse() ? Ui.BAD : on ? Ui.TEXT : Ui.MUTED;
			String name = Ui.fit(font, info.name().getString(), w - 26 - levelW - 6);
			g.text(font, name, x + 20, ry + 4, color, false);

			if (info.maxLevel() > 1) {
				int lx = x + w - levelW - 4;
				int shown = on ? level : info.maxLevel();
				boolean hl = hover && Ui.inside(g.mouseX(), g.mouseY(), lx, ry, 10, row);
				boolean hr = hover && Ui.inside(g.mouseX(), g.mouseY(), lx + levelW - 10, ry, 10, row);
				g.text(font, "‹", lx + 2, ry + 4, hl ? Ui.ACCENT : Ui.FAINT, false);
				g.centeredText(font, Ui.roman(shown), lx + levelW / 2, ry + 4, on ? Ui.ACCENT : Ui.FAINT);
				g.text(font, "›", lx + levelW - 7, ry + 4, hr ? Ui.ACCENT : Ui.FAINT, false);
				hits.add(lx, ry, 12, row, b -> setLevel(info, (on ? level : info.maxLevel() + 1) - 1));
				hits.add(lx + levelW - 12, ry, 12, row, b -> setLevel(info, on ? level + 1 : 1));
			}
			hits.add(x + 1, ry, w - 2, row, b -> {
				if (b == 1 && info.maxLevel() > 1) setLevel(info, (on ? level : info.maxLevel() + 1) - 1);
				else toggle(info);
			});
			if (hover && conflict != null) {
				g.setComponentTooltipForNextFrame(font, List.of(
					Component.translatable("anvilorder.conflict", conflict.name()).withColor(Ui.BAD),
					Component.translatable("anvilorder.conflict.hint").withColor(Ui.MUTED)), g.mouseX(), g.mouseY());
			}
			ry += row;
		}
		endColumn(g, COL_B, group.enchants().size() * row + 2);
	}

	private Catalog.EnchantInfo firstConflict(Catalog.EnchantInfo info) {
		for (String id : PlanState.manual.keySet()) {
			Catalog.EnchantInfo other = catalog.byId.get(id);
			if (other != null && !info.compatibleWith(other)) return other;
		}
		return null;
	}

	private void toggle(Catalog.EnchantInfo info) {
		if (PlanState.manual.remove(info.id()) == null) setLevel(info, info.maxLevel());
	}

	private void setLevel(Catalog.EnchantInfo info, int level) {
		if (level < 1) {
			PlanState.manual.remove(info.id());
			return;
		}
		level = Math.min(level, info.maxLevel());
		if (!PlanState.manual.containsKey(info.id())) {
			PlanState.manual.keySet().removeIf(id -> {
				Catalog.EnchantInfo other = catalog.byId.get(id);
				return other != null && !info.compatibleWith(other);
			});
			if (PlanState.manual.size() >= Planner.MAX_BOOKS) {
				flash(Component.translatable("anvilorder.status.too_many", Planner.MAX_BOOKS));
				return;
			}
		}
		PlanState.manual.put(info.id(), level);
	}

	// Column A, inventory: what to enchant
	private void drawTargets(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		int cy = beginColumn(g, COL_A, x, y, w, h, Component.translatable("anvilorder.col.target"), 0);
		int perRow = (w - 10) / CELL;
		List<Integer> slots = new ArrayList<>();
		slots.add(-1);
		slots.addAll(scan.targets().keySet());
		for (int i = 0; i < slots.size(); i++) {
			int slot = slots.get(i);
			ItemStack stack = slot < 0 ? new ItemStack(Items.ENCHANTED_BOOK) : scan.targets().get(slot);
			int gx = x + 5 + (i % perRow) * CELL;
			int gy = cy + 2 + (i / perRow) * CELL;
			boolean selected = PlanState.invTarget == slot;
			boolean hover = mouseIn(g, COL_A) && Ui.inside(g.mouseX(), g.mouseY(), gx, gy, CELL, CELL);
			if (selected) Ui.box(g, gx, gy, CELL, CELL, Ui.ACCENT_SOFT, Ui.ACCENT);
			else if (hover) Ui.box(g, gx, gy, CELL, CELL, Ui.PANEL_HI, Ui.BORDER_HI);
			g.item(stack, gx + 2, gy + 2);
			if (slot >= 0) g.itemDecorations(font, stack, gx + 2, gy + 2);
			hits.add(gx, gy, CELL, CELL, b -> {
				if (PlanState.invTarget == null || PlanState.invTarget != slot) {
					PlanState.invTarget = slot;
					PlanState.invPicked = null; // re-pick books for the new target
				}
			});
			if (hover) {
				if (slot < 0) {
					g.setComponentTooltipForNextFrame(font, List.of(Component.translatable("anvilorder.group.book"),
						Component.translatable("anvilorder.group.book.hint").withColor(Ui.MUTED)), g.mouseX(), g.mouseY());
				} else {
					g.setTooltipForNextFrame(font, stack, g.mouseX(), g.mouseY());
				}
			}
		}
		int rows = (slots.size() + perRow - 1) / perRow;
		int used = rows * CELL + 4;
		if (scan.targets().isEmpty()) {
			int ty = cy + used + 4;
			for (var line : font.split(Component.translatable("anvilorder.empty.targets"), w - 12)) {
				g.text(font, line, x + 6, ty, Ui.FAINT, false);
				ty += 10;
			}
			used = ty - cy;
		}
		endColumn(g, COL_A, used);
	}

	// Column B, inventory: books you own
	private void drawBooks(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		Component heading = Component.translatable("anvilorder.col.books", picked.size(), candidates.size());
		int cy = beginColumn(g, COL_B, x, y, w, h, heading, 0);
		// "Auto" link in the header
		g.disableScissor();
		hits.unclip();
		Component auto = Component.translatable("anvilorder.auto");
		int awid = font.width(auto);
		boolean autoHover = Ui.inside(g.mouseX(), g.mouseY(), x + w - awid - 6, y + 3, awid + 2, 11);
		g.text(font, auto, x + w - awid - 6, y + 5, PlanState.invPicked == null ? Ui.FAINT : autoHover ? Ui.ACCENT : Ui.MUTED, false);
		hits.add(x + w - awid - 6, y + 3, awid + 2, 11, b -> PlanState.invPicked = null);
		int[] v = views[COL_B];
		g.enableScissor(v[0], v[1], v[0] + v[2], v[1] + v[3]);
		hits.clip(v[0], v[1], v[0] + v[2], v[1] + v[3]);

		int row = 22;
		int ry = cy + 1;
		if (chestsAllowed()) {
			// first row: look in the chests within reach
			Component label = Component.literal(Ui.fit(font, Component.translatable(PlanState.chestBooks.isEmpty()
				? "anvilorder.auto.scan" : "anvilorder.auto.rescan").getString(), w - 18));
			Ui.button(g, font, hits, x + 5, ry + 3, w - 10, 13, label, false, !Automation.running(), this::scanChests);
			ry += 19;
		}
		int listTop = ry;
		List<Planner.BookCandidate> sorted = new ArrayList<>(candidates);
		sorted.sort((a, b) -> Boolean.compare(b.usable(), a.usable()));
		for (Planner.BookCandidate c : sorted) {
			boolean on = picked.contains(c.slot());
			boolean hover = mouseIn(g, COL_B) && Ui.inside(g.mouseX(), g.mouseY(), x + 1, ry, w - 2, row);
			if (on) g.fill(x + 1, ry, x + w - 1, ry + row, 0x22F2A93B);
			if (hover && c.usable()) g.fill(x + 1, ry, x + w - 1, ry + row, Ui.HOVER);
			int bx = x + 6, by = ry + 6;
			Ui.box(g, bx, by, 9, 9, on ? Ui.ACCENT : Ui.PANEL_HI, on ? Ui.ACCENT : c.usable() ? Ui.BORDER_HI : Ui.BORDER);
			if (on) g.fill(bx + 3, by + 3, bx + 6, by + 6, 0xFF1A1206);
			g.item(c.stack(), x + 19, ry + 3);

			int tx = x + 38;
			int tw = w - 44;
			g.text(font, Ui.fit(font, enchantLine(c.enchants()), tw), tx, ry + 2, c.usable() ? Ui.TEXT : Ui.FAINT, false);
			Component sub;
			int subColor;
			if (!c.usable()) {
				sub = c.problem();
				subColor = Ui.BAD;
			} else if (c.slot() >= Automation.CHEST_KEY_BASE) {
				sub = Component.translatable("anvilorder.book.in_chest");
				subColor = Ui.MAGIC;
			} else if (c.work() > 0) {
				sub = Component.translatable("anvilorder.book.worked", c.work());
				subColor = Ui.MUTED;
			} else {
				sub = Component.translatable("anvilorder.book.fresh");
				subColor = Ui.FAINT;
			}
			g.text(font, Ui.fit(font, sub.getString(), tw), tx, ry + 12, subColor, false);
			if (c.usable()) hits.add(x + 1, ry, w - 2, row, b -> toggleBook(c));
			if (hover) g.setTooltipForNextFrame(font, c.stack(), g.mouseX(), g.mouseY());
			ry += row;
		}
		int used = listTop - cy + sorted.size() * row + 2;
		if (sorted.isEmpty()) {
			int ty = listTop + 5;
			for (var line : font.split(Component.translatable("anvilorder.empty.books"), w - 12)) {
				g.text(font, line, x + 6, ty, Ui.FAINT, false);
				ty += 10;
			}
			used = ty - cy;
		}
		endColumn(g, COL_B, used);
	}

	private static String enchantLine(Map<net.minecraft.core.Holder<Enchantment>, Integer> enchants) {
		StringBuilder sb = new StringBuilder();
		enchants.forEach((h, l) -> {
			if (!sb.isEmpty()) sb.append(", ");
			sb.append(Enchantment.getFullname(h, l).getString());
		});
		return sb.toString();
	}

	private void toggleBook(Planner.BookCandidate c) {
		Set<Integer> next = new LinkedHashSet<>(picked);
		if (!next.remove(c.slot())) {
			// Drop picked books that clash with this one.
			for (Planner.BookCandidate other : candidates) {
				if (next.contains(other.slot()) && c.conflictsWith(other)) next.remove(other.slot());
			}
			if (next.size() >= Planner.MAX_BOOKS) {
				flash(Component.translatable("anvilorder.status.too_many", Planner.MAX_BOOKS));
				return;
			}
			next.add(c.slot());
		}
		PlanState.invPicked = next;
	}

	// Column C: the plan
	private void drawPlan(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		int footer = planCurrent() && plan.possible() ? (autoAllowed() ? 52 : 40) : 0;
		int cy = beginColumn(g, COL_C, x, y, w, h, Component.translatable("anvilorder.col.plan"), footer);

		// Objective toggle in the header
		g.disableScissor();
		hits.unclip();
		Component lv = Component.translatable("anvilorder.objective.levels");
		Component xp = Component.translatable("anvilorder.objective.xp");
		int w2 = font.width(xp) + 10, w1 = font.width(lv) + 10;
		int ox = x + w - 4 - w1 - w2 - 1;
		Ui.button(g, font, hits, ox, y + 2, w1, 12, lv, PlanState.objective == Solver.Objective.LEVELS, true,
			() -> PlanState.objective = Solver.Objective.LEVELS);
		Ui.button(g, font, hits, ox + w1 + 1, y + 2, w2, 12, xp, PlanState.objective == Solver.Objective.XP, true,
			() -> PlanState.objective = Solver.Objective.XP);
		int[] v = views[COL_C];
		g.enableScissor(v[0], v[1], v[0] + v[2], v[1] + v[3]);
		hits.clip(v[0], v[1], v[0] + v[2], v[1] + v[3]);

		int used;
		if (wantedKey == null) {
			used = message(g, x, cy, w, Component.translatable(PlanState.inventoryMode ? "anvilorder.hint.inventory" : "anvilorder.hint.manual"), Ui.FAINT);
		} else if (!planCurrent()) {
			used = message(g, x, cy, w, Component.translatable("anvilorder.calculating"), Ui.MUTED);
		} else if (!plan.possible()) {
			int a = message(g, x, cy, w, Component.translatable("anvilorder.too_expensive"), Ui.BAD);
			used = a + message(g, x, cy + a - 4, w, Component.translatable("anvilorder.too_expensive.hint"), Ui.MUTED);
		} else {
			used = drawSteps(g, x, cy, w);
		}
		endColumn(g, COL_C, used);

		if (footer > 0) drawTotals(g, x, y + h - footer - 1, w, footer);
	}

	private int message(GuiGraphicsExtractor g, int x, int y, int w, Component text, int color) {
		int ty = y + 8;
		for (var line : font.split(text, w - 14)) {
			g.text(font, line, x + 7, ty, color, false);
			ty += 10;
		}
		return ty - y + 4;
	}

	private int drawSteps(GuiGraphicsExtractor g, int x, int cy, int w) {
		int row = 24;
		int ry = cy + 2;
		int playerLevel = minecraft.player.experienceLevel;
		boolean creative = minecraft.player.hasInfiniteMaterials();
		for (Plan.Step s : plan.steps) {
			boolean rowHover = mouseIn(g, COL_C) && Ui.inside(g.mouseX(), g.mouseY(), x + 1, ry, w - 2, row);
			if (rowHover) g.fill(x + 1, ry, x + w - 1, ry + row, Ui.HOVER);
			Ui.box(g, x + 5, ry + 5, 14, 14, Ui.ACCENT_SOFT, Ui.ACCENT);
			g.centeredText(font, String.valueOf(s.index()), x + 12, ry + 8, Ui.ACCENT);

			int ix = x + 23;
			icon(g, s.target().display(), ix, ry + 4);
			g.text(font, "+", ix + 18, ry + 8, Ui.FAINT, false);
			icon(g, s.sacrifice().display(), ix + 25, ry + 4);
			g.text(font, "→", ix + 43, ry + 8, Ui.FAINT, false);
			icon(g, s.result().display(), ix + 52, ry + 4);

			String cost = Component.translatable("anvilorder.levels", s.levels()).getString();
			int color = creative || s.levels() <= playerLevel ? Ui.TEXT : Ui.ACCENT;
			g.text(font, cost, x + w - 7 - font.width(cost), ry + 8, color, false);
			if (rowHover && Ui.inside(g.mouseX(), g.mouseY(), x + w - 7 - font.width(cost), ry, font.width(cost) + 4, row)) {
				g.setComponentTooltipForNextFrame(font, List.of(Component.translatable("anvilorder.step.xp", s.xp())), g.mouseX(), g.mouseY());
			}
			ry += row;
		}
		return ry - cy + 2;
	}

	private void icon(GuiGraphicsExtractor g, ItemStack stack, int x, int y) {
		g.item(stack, x, y);
		if (Ui.inside(g.mouseX(), g.mouseY(), x, y, 16, 16) && Ui.inside(g.mouseX(), g.mouseY(), views[COL_C][0], views[COL_C][1], views[COL_C][2], views[COL_C][3])) {
			g.setTooltipForNextFrame(font, stack, g.mouseX(), g.mouseY());
		}
	}

	private static boolean autoAllowed() {
		return Automation.enabled() && PlanState.inventoryMode;
	}

	private void drawTotals(GuiGraphicsExtractor g, int x, int y, int w, int h) {
		g.fill(x + 1, y, x + w - 1, y + 1, Ui.BORDER);
		MutableComponent total = Component.translatable("anvilorder.total", plan.totalLevels);
		g.text(font, total, x + 7, y + 6, Ui.TEXT, false);
		g.text(font, Component.translatable("anvilorder.total.xp", String.format("%,d", plan.totalXp)), x + 7 + font.width(total) + 5, y + 6, Ui.MUTED, false);
		g.text(font, Ui.fit(font, Component.translatable("anvilorder.total.detail", plan.highestStep(), plan.finalPenalty).getString(), w - 14), x + 7, y + 15, Ui.FAINT, false);

		int by = y + 25;
		Component problem = null;
		if (autoAllowed()) {
			int fetch = booksToFetch().size();
			problem = Automation.problem(plan, 0, fetch, false);
			Component check = problem != null ? problem : fetch > 0
				? Component.translatable("anvilorder.auto.ready_fetch", fetch)
				: Component.translatable("anvilorder.auto.ready");
			g.text(font, Ui.fit(font, check.getString(), w - 14), x + 7, y + 26, problem == null ? Ui.GOOD : Ui.BAD, false);
			by = y + 37;
		}
		boolean following = PlanState.following != null && PlanState.following.key.equals(plan.key);
		Component label = Component.translatable(following ? "anvilorder.following" : "anvilorder.follow");
		int bw = font.width(label) + 16;
		if (autoAllowed()) {
			// two buttons side by side, sharing the column's width
			int half = (w - 16) / 2;
			bw = Math.min(bw, half);
			Component auto = Component.translatable("anvilorder.auto.start");
			int aw = Math.min(font.width(auto) + 16, half);
			Ui.button(g, font, hits, x + w - bw - aw - 10, by, aw, 13, Component.literal(Ui.fit(font, auto.getString(), aw - 6)),
				problem == null, problem == null && !Automation.running(), this::startAutomation);
			label = Component.literal(Ui.fit(font, label.getString(), bw - 6));
		}
		Ui.button(g, font, hits, x + w - bw - 6, by, bw, 13, label, following, true, () -> {
			if (following) {
				PlanState.stopFollowing();
			} else {
				PlanState.follow(plan);
				flash(Component.translatable("anvilorder.status.follow"));
			}
		});
	}

	// ---- input ------------------------------------------------------------------------------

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
		for (int col = 0; col < 3; col++) {
			int[] v = views[col];
			if (Ui.inside(mx, my, v[0], v[1], v[2], v[3])) {
				scroll[col] -= (int) Math.round(scrollY * 18);
				return true;
			}
		}
		return super.mouseScrolled(mx, my, scrollX, scrollY);
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (AnvilOrderClient.OPEN.matches(event)) {
			onClose();
			return true;
		}
		return super.keyPressed(event);
	}
}
