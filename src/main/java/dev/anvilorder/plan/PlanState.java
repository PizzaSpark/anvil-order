package dev.anvilorder.plan;

import dev.anvilorder.auto.ChestBook;
import dev.anvilorder.solver.Solver;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

/** What the planner screen was showing, and the plan being followed at the anvil. Lives for the session. */
public final class PlanState {
	private PlanState() {}

	// Planner screen
	public static boolean inventoryMode;
	public static int groupIndex = 1;
	/** Enchantment id → chosen level, for the hand-picked planner. */
	public static final Map<String, Integer> manual = new LinkedHashMap<>();
	public static Solver.Objective objective = Solver.Objective.LEVELS;
	/** Inventory slot of the item to enchant; −1 merges books; null picks automatically. */
	public static Integer invTarget;
	/** Picked book slots; null means "choose for me". */
	public static Set<Integer> invPicked;
	/** Books seen in nearby chests by the last scan, keyed from {@code Automation.CHEST_KEY_BASE}. */
	public static final Map<Integer, ChestBook> chestBooks = new LinkedHashMap<>();

	// Following at the anvil
	public static Plan following;
	public static int step;
	/** The current step's inputs were in the anvil on the last tick. */
	public static boolean ready;

	public static void follow(Plan plan) {
		following = plan;
		step = 0;
		ready = false;
	}

	public static void stopFollowing() {
		following = null;
	}

	public static Plan.Step currentStep() {
		if (following == null || !following.possible() || step >= following.steps.size()) return null;
		return following.steps.get(step);
	}

	public static boolean finished() {
		return following != null && following.possible() && step >= following.steps.size();
	}

	public static Set<Integer> pickedOrNew() {
		if (invPicked == null) invPicked = new LinkedHashSet<>();
		return invPicked;
	}
}
