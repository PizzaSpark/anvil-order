package dev.anvilorder.auto;

import dev.anvilorder.config.AnvilOrderConfig;
import dev.anvilorder.plan.Plan;
import dev.anvilorder.plan.PlanState;
import dev.anvilorder.plan.Stacks;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.AnvilScreen;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/**
 * Does the work for you, one click at a time: looks through chests in reach for books, fetches the
 * ones the plan needs, opens the anvil and does every step. Off unless turned on in the settings.
 * Everything goes through normal container clicks and block use, like a player would.
 */
public final class Automation {
	public enum Stage { IDLE, SCAN, FETCH, OPEN_ANVIL, ANVIL }

	/** Keys for chest books in the planner's book lists, so they never clash with inventory slots. */
	public static final int CHEST_KEY_BASE = 1000;
	private static final int OPEN_TIMEOUT = 40, SETTLE = 3, WALK_TIMEOUT = 1200, IDLE_TIMEOUT = 40;
	/** Ticks the walker has been idle without getting within reach. */
	private static int idle;
	/** How far automation walks for marked chests and the anvil, when it can walk. */
	public static final int WALK_RANGE = 32;

	/** Walks to blocks out of reach. Public so the game test can swap in its own. */
	public static Walker walker = new BaritoneWalker();

	private static Stage stage = Stage.IDLE;
	private static Component status;
	private static int cooldown;

	// Opening a block's container
	private static BlockPos current;
	private static int prevContainerId, waited, settled;
	private static boolean seenOpen, walking;
	private static int walked;
	private static BlockPos anvilPos;
	private static long anvilCheckedAt = Long.MIN_VALUE;
	private static BlockPos anvilCached;

	// Scan
	private static final Deque<BlockPos> queue = new ArrayDeque<>();
	private static final Map<Integer, ChestBook> found = new LinkedHashMap<>();
	private static Runnable afterScan;

	// Fetch
	private static final Map<BlockPos, List<ChestBook>> toFetch = new LinkedHashMap<>();
	private static Plan plan;

	// Anvil
	private static boolean taking;
	private static int takenStep, readyTicks;

	private Automation() {}

	public static boolean enabled() {
		return AnvilOrderConfig.get().automation;
	}

	public static boolean running() {
		return stage != Stage.IDLE;
	}

	public static Stage stage() {
		return stage;
	}

	/** The last thing automation did or why it stopped; null when there's nothing to say. */
	public static Component status() {
		return status;
	}

	// ---- starting and stopping ----------------------------------------------------------------

	/** Looks inside every chest, barrel and shulker box in reach and remembers their enchanted books. */
	public static void scan(Runnable after) {
		Minecraft mc = Minecraft.getInstance();
		if (!enabled() || running() || mc.player == null) return;
		if (!claimOrSay()) return;
		mc.gui.setScreen(null);
		queue.clear();
		queue.addAll(storageTargets(mc));
		found.clear();
		afterScan = after;
		current = null;
		cooldown = 0;
		stage = Stage.SCAN;
		status = Component.translatable("anvilorder.auto.scanning");
		if (queue.isEmpty()) finishScan(mc);
	}

	/** Whether automation may walk (Baritone installed and allowed in the settings). */
	public static boolean canWalk() {
		return AnvilOrderConfig.get().useBaritone && walker.available();
	}

	/**
	 * Where to look for books: the chests marked in this world (those in reach, or within walking range
	 * when walking is possible), or, when nothing is marked, every chest, barrel and shulker box in reach.
	 */
	public static List<BlockPos> storageTargets(Minecraft mc) {
		if (!MarkedChests.any(mc)) return Reach.containers(mc);
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos pos : MarkedChests.all(mc)) {
			if (!Reach.isStorage(mc.level.getBlockState(pos))) continue; // broken or not loaded
			boolean near = Reach.inReach(mc, pos)
				|| (canWalk() && pos.distToCenterSqr(mc.player.position()) <= (double) WALK_RANGE * WALK_RANGE);
			if (near) out.add(pos);
		}
		out.sort(java.util.Comparator.comparingDouble(p -> p.distToCenterSqr(mc.player.position())));
		return out;
	}

	/** The anvil automation would use: in reach, or the nearest within walking range. Checked once a second. */
	public static BlockPos findAnvil(Minecraft mc) {
		long now = mc.level.getGameTime();
		if (now < anvilCheckedAt || now >= anvilCheckedAt + 20) {
			anvilCheckedAt = now;
			anvilCached = Reach.anvil(mc);
			if (anvilCached == null && canWalk()) anvilCached = Reach.anvilWithin(mc, WALK_RANGE);
		}
		return anvilCached;
	}

	/**
	 * What stops this plan from running right now, or null if it can.
	 * @param fromChests how many books still have to come out of chests
	 * @param atAnvil    the anvil is already open
	 */
	public static Component problem(Plan plan, int fromStep, int fromChests, boolean atAnvil) {
		Minecraft mc = Minecraft.getInstance();
		LocalPlayer player = mc.player;
		if (plan == null || !plan.possible()) return Component.translatable("anvilorder.too_expensive");
		int levels = 0;
		for (int i = fromStep; i < plan.steps.size(); i++) levels += plan.steps.get(i).levels();
		if (!player.hasInfiniteMaterials() && player.experienceLevel < levels) {
			return Component.translatable("anvilorder.auto.need_levels", levels, player.experienceLevel);
		}
		if (fromChests > freeSlots(player)) return Component.translatable("anvilorder.auto.need_space", fromChests);
		if (!atAnvil && findAnvil(mc) == null) return Component.translatable("anvilorder.auto.no_anvil");
		String busy = AutomationLock.otherHolder();
		if (busy != null) return Component.translatable("anvilorder.auto.busy", busy);
		return null;
	}

	/** Fetches {@code books} from their chests, opens the nearest anvil and does the whole plan. */
	public static void start(Plan plan, List<ChestBook> books) {
		Minecraft mc = Minecraft.getInstance();
		if (!enabled() || running()) return;
		Component problem = problem(plan, 0, books.size(), false);
		if (problem != null) {
			say(problem);
			return;
		}
		if (!claimOrSay()) return;
		mc.gui.setScreen(null);
		anvilCheckedAt = Long.MIN_VALUE;
		anvilPos = findAnvil(mc);
		Automation.plan = plan;
		toFetch.clear();
		for (ChestBook b : books) toFetch.computeIfAbsent(b.pos(), p -> new ArrayList<>()).add(b);
		current = null;
		cooldown = 0;
		stage = toFetch.isEmpty() ? Stage.OPEN_ANVIL : Stage.FETCH;
		status = Component.translatable(toFetch.isEmpty() ? "anvilorder.auto.opening_anvil" : "anvilorder.auto.fetching");
	}

	/** Does the rest of the plan being followed, at the anvil that's open now. */
	public static void runAtAnvil() {
		if (!enabled() || running() || PlanState.following == null) return;
		Component problem = problem(PlanState.following, PlanState.step, 0, true);
		if (problem != null) {
			say(problem);
			return;
		}
		if (!claimOrSay()) return;
		beginAnvil();
	}

	/** Takes the shared automation lock, or says which of our other mods is busy. */
	private static boolean claimOrSay() {
		if (AutomationLock.claim()) return true;
		say(Component.translatable("anvilorder.auto.busy", AutomationLock.otherHolder()));
		return false;
	}

	public static void stop(Component why) {
		Minecraft mc = Minecraft.getInstance();
		boolean inStorage = stage == Stage.SCAN || stage == Stage.FETCH;
		stage = Stage.IDLE;
		AutomationLock.release();
		if (walking) {
			walker.stop();
			walking = false;
		}
		current = null;
		if (inStorage && mc.player != null && mc.player.containerMenu != mc.player.inventoryMenu) mc.player.closeContainer();
		say(why);
	}

	private static void say(Component message) {
		status = message;
		LocalPlayer player = Minecraft.getInstance().player;
		if (player != null && message != null) {
			player.sendOverlayMessage(Component.translatable("anvilorder.auto.prefix").append(message));
		}
	}

	// ---- ticking --------------------------------------------------------------------------------

	public static void tick(Minecraft mc) {
		if (stage == Stage.IDLE) {
			AutomationLock.release(); // done, or finished on its own last tick
			return;
		}
		if (mc.player == null || mc.level == null) {
			stage = Stage.IDLE;
			AutomationLock.release();
			return;
		}
		if (cooldown > 0) {
			cooldown--;
			return;
		}
		switch (stage) {
			case SCAN -> tickScan(mc);
			case FETCH -> tickFetch(mc);
			case OPEN_ANVIL -> tickOpenAnvil(mc);
			case ANVIL -> tickAnvil(mc);
			default -> {}
		}
	}

	private static int delay() {
		return AnvilOrderConfig.get().speed.ticks;
	}

	private enum Open { WAITING, READY, FAILED }

	/**
	 * Right-clicks {@code pos} on the first call; on later calls, says whether its container is open and its
	 * contents have arrived (READY), or it never opened (FAILED: blocked, or not a container).
	 */
	private static Open openAndWait(Minecraft mc, BlockPos pos) {
		LocalPlayer player = mc.player;
		if (current == null || !current.equals(pos)) {
			current = pos;
			waited = 0;
			settled = 0;
			seenOpen = false;
			walked = 0;
			idle = 0;
			walking = false;
			if (!Reach.inReach(mc, pos)) {
				if (!canWalk()) return Open.FAILED;
				walking = true;
				status = Component.translatable("anvilorder.auto.walking");
				walker.goTo(pos);
				return Open.WAITING;
			}
			return click(mc, pos);
		}
		if (walking) {
			if (Reach.inReach(mc, pos)) {
				walker.stop();
				walking = false;
				return click(mc, pos);
			}
			idle = walker.busy() ? 0 : idle + 1;
			if (++walked > WALK_TIMEOUT || idle > IDLE_TIMEOUT) {
				// Baritone gave up (no path) or is taking far too long.
				walker.stop();
				walking = false;
				stop(Component.translatable("anvilorder.auto.cant_reach"));
				return Open.WAITING;
			}
			return Open.WAITING;
		}
		AbstractContainerMenu menu = player.containerMenu;
		boolean open = menu != player.inventoryMenu && menu.containerId != prevContainerId;
		if (!open) {
			if (seenOpen) {
				stop(Component.translatable("anvilorder.auto.stopped")); // the player closed it
				return Open.WAITING;
			}
			return ++waited > OPEN_TIMEOUT ? Open.FAILED : Open.WAITING;
		}
		seenOpen = true;
		return settled++ < SETTLE ? Open.WAITING : Open.READY;
	}

	private static Open click(Minecraft mc, BlockPos pos) {
		status = Component.translatable(switch (stage) {
			case SCAN -> "anvilorder.auto.scanning";
			case FETCH -> "anvilorder.auto.fetching";
			default -> "anvilorder.auto.opening_anvil";
		});
		prevContainerId = mc.player.containerMenu.containerId;
		if (!Reach.open(mc, pos)) stop(Component.translatable("anvilorder.auto.sneaking"));
		return Open.WAITING;
	}

	private static void tickScan(Minecraft mc) {
		if (current == null) {
			if (queue.isEmpty()) {
				finishScan(mc);
				return;
			}
			openAndWait(mc, queue.poll());
			return;
		}
		Open state = openAndWait(mc, current);
		if (state == Open.FAILED) { // blocked or not openable: skip it
			current = null;
			return;
		}
		if (state != Open.READY || stage != Stage.SCAN) return;
		AbstractContainerMenu menu = mc.player.containerMenu;
		for (Slot slot : menu.slots) {
			if (slot.container instanceof Inventory) continue;
			ItemStack stack = slot.getItem();
			if (Stacks.isBook(stack)) found.put(CHEST_KEY_BASE + found.size(), new ChestBook(current, slot.index, stack.copy()));
		}
		mc.player.closeContainer();
		current = null;
		cooldown = delay();
	}

	private static void finishScan(Minecraft mc) {
		stage = Stage.IDLE;
		PlanState.chestBooks.clear();
		PlanState.chestBooks.putAll(found);
		PlanState.invPicked = null; // let the planner pick again with the new books
		long chests = found.values().stream().map(ChestBook::pos).distinct().count();
		say(Component.translatable("anvilorder.auto.scanned", found.size(), chests));
		if (afterScan != null) afterScan.run();
	}

	private static void tickFetch(Minecraft mc) {
		if (current == null) {
			if (toFetch.isEmpty()) {
				PlanState.chestBooks.clear(); // they've moved; scan again to see what's left
				PlanState.invPicked = null;
				stage = Stage.OPEN_ANVIL;
				status = Component.translatable("anvilorder.auto.opening_anvil");
				return;
			}
			openAndWait(mc, toFetch.keySet().iterator().next());
			return;
		}
		Open state = openAndWait(mc, current);
		if (state == Open.FAILED) {
			stop(Component.translatable("anvilorder.auto.chest_closed"));
			return;
		}
		if (state != Open.READY || stage != Stage.FETCH) return;
		AbstractContainerMenu menu = mc.player.containerMenu;
		List<ChestBook> books = toFetch.get(current);
		if (!books.isEmpty()) {
			ChestBook book = books.removeFirst();
			int index = findInContainer(menu, book);
			if (index < 0) {
				stop(Component.translatable("anvilorder.auto.book_gone"));
				return;
			}
			click(mc, menu, index, ContainerInput.QUICK_MOVE);
			cooldown = delay();
			return;
		}
		toFetch.remove(current);
		mc.player.closeContainer();
		current = null;
		cooldown = delay();
	}

	private static int findInContainer(AbstractContainerMenu menu, ChestBook book) {
		if (book.slot() < menu.slots.size()) {
			Slot slot = menu.slots.get(book.slot());
			if (!(slot.container instanceof Inventory) && ItemStack.isSameItemSameComponents(slot.getItem(), book.stack())) return slot.index;
		}
		for (Slot slot : menu.slots) {
			if (!(slot.container instanceof Inventory) && ItemStack.isSameItemSameComponents(slot.getItem(), book.stack())) return slot.index;
		}
		return -1;
	}

	private static void tickOpenAnvil(Minecraft mc) {
		if (current == null) {
			BlockPos anvil = anvilPos != null && mc.level.getBlockState(anvilPos).getBlock() instanceof net.minecraft.world.level.block.AnvilBlock
				? anvilPos : Reach.anvil(mc);
			if (anvil == null) {
				stop(Component.translatable("anvilorder.auto.no_anvil"));
				return;
			}
			openAndWait(mc, anvil);
			return;
		}
		Open state = openAndWait(mc, current);
		if (state == Open.FAILED) {
			stop(Component.translatable("anvilorder.auto.no_anvil"));
			return;
		}
		if (state != Open.READY || stage != Stage.OPEN_ANVIL) return;
		if (!(mc.player.containerMenu instanceof AnvilMenu)) {
			stop(Component.translatable("anvilorder.auto.no_anvil"));
			return;
		}
		current = null;
		PlanState.follow(plan);
		beginAnvil();
	}

	private static void beginAnvil() {
		stage = Stage.ANVIL;
		taking = false;
		readyTicks = 0;
		cooldown = delay();
		status = Component.translatable("anvilorder.auto.working");
	}

	private static void tickAnvil(Minecraft mc) {
		if (!(mc.gui.screen() instanceof AnvilScreen screen)) {
			stop(Component.translatable("anvilorder.auto.stopped"));
			return;
		}
		Plan plan = PlanState.following;
		if (plan == null) {
			stop(Component.translatable("anvilorder.auto.stopped"));
			return;
		}
		if (PlanState.finished()) {
			stage = Stage.IDLE;
			say(Component.translatable("anvilorder.auto.done"));
			return;
		}
		AnvilMenu menu = screen.getMenu();
		LocalPlayer player = mc.player;
		Plan.Step step = PlanState.currentStep();
		ItemStack left = menu.getSlot(AnvilMenu.INPUT_SLOT).getItem();
		ItemStack right = menu.getSlot(AnvilMenu.ADDITIONAL_SLOT).getItem();

		if (taking) {
			// Wait for the anvil to use up both inputs, then move on.
			if (left.isEmpty() && right.isEmpty()) {
				if (PlanState.step == takenStep) PlanState.step++;
				PlanState.ready = false;
				taking = false;
				cooldown = delay();
			} else if (++readyTicks > OPEN_TIMEOUT) {
				stop(Component.translatable("anvilorder.auto.not_taken"));
			}
			return;
		}

		// Something on the cursor (from the player, or a click that didn't land): put it away.
		if (!menu.getCarried().isEmpty()) {
			int empty = emptyInventorySlot(menu);
			if (empty < 0) {
				stop(Component.translatable("anvilorder.auto.need_space", 1));
				return;
			}
			click(mc, menu, empty, ContainerInput.PICKUP);
			cooldown = delay();
			return;
		}
		// Wrong stacks in the anvil go back to the inventory.
		if (!left.isEmpty() && !plan.matches(left, step.target())) {
			click(mc, menu, AnvilMenu.INPUT_SLOT, ContainerInput.QUICK_MOVE);
			cooldown = delay();
			return;
		}
		if (!right.isEmpty() && !plan.matches(right, step.sacrifice())) {
			click(mc, menu, AnvilMenu.ADDITIONAL_SLOT, ContainerInput.QUICK_MOVE);
			cooldown = delay();
			return;
		}
		if (left.isEmpty() || right.isEmpty()) {
			boolean doLeft = left.isEmpty();
			Plan.Operand want = doLeft ? step.target() : step.sacrifice();
			int from = findInInventory(menu, plan, want);
			if (from < 0) {
				stop(Component.translatable("anvilorder.auto.missing", want.display().getHoverName()));
				return;
			}
			click(mc, menu, from, ContainerInput.PICKUP);
			click(mc, menu, doLeft ? AnvilMenu.INPUT_SLOT : AnvilMenu.ADDITIONAL_SLOT, ContainerInput.PICKUP);
			readyTicks = 0;
			cooldown = delay();
			return;
		}

		// Both in: let the server's result and price arrive, check them, then take the result.
		ItemStack result = menu.getSlot(AnvilMenu.RESULT_SLOT).getItem();
		if (result.isEmpty() || menu.getCost() <= 0) {
			if (++readyTicks > OPEN_TIMEOUT) stop(Component.translatable("anvilorder.auto.no_result"));
			return;
		}
		if (readyTicks++ < SETTLE) return;
		int cost = menu.getCost();
		if (cost != step.levels()) {
			stop(Component.translatable("anvilorder.auto.cost_differs", cost, step.levels()));
			return;
		}
		if (!player.hasInfiniteMaterials() && player.experienceLevel < cost) {
			stop(Component.translatable("anvilorder.auto.need_levels", cost, player.experienceLevel));
			return;
		}
		if (emptyInventorySlot(menu) < 0) {
			stop(Component.translatable("anvilorder.auto.need_space", 1));
			return;
		}
		takenStep = PlanState.step;
		taking = true;
		readyTicks = 0;
		click(mc, menu, AnvilMenu.RESULT_SLOT, ContainerInput.QUICK_MOVE);
		cooldown = delay();
	}

	private static int findInInventory(AbstractContainerMenu menu, Plan plan, Plan.Operand want) {
		for (Slot slot : menu.slots) {
			if (slot.container instanceof Inventory && plan.matches(slot.getItem(), want)) return slot.index;
		}
		return -1;
	}

	private static int emptyInventorySlot(AbstractContainerMenu menu) {
		for (Slot slot : menu.slots) {
			if (slot.container instanceof Inventory && slot.getItem().isEmpty()) return slot.index;
		}
		return -1;
	}

	private static int freeSlots(LocalPlayer player) {
		int free = 0;
		for (ItemStack stack : player.getInventory().getNonEquipmentItems()) if (stack.isEmpty()) free++;
		return free;
	}

	private static void click(Minecraft mc, AbstractContainerMenu menu, int slot, ContainerInput input) {
		mc.gameMode.handleContainerInput(menu.containerId, slot, 0, input, mc.player);
	}
}
