package dev.anvilorder.solver;

import java.util.ArrayList;
import java.util.List;

/**
 * Finds the cheapest order to combine enchanted books in an anvil (Java Edition).
 *
 * <p>Anvil rules this models:
 * <ul>
 *   <li>step cost = enchantment value of the sacrifice + prior work penalty of both sides</li>
 *   <li>penalty = 2^uses − 1; the result's uses = max(target uses, sacrifice uses) + 1</li>
 *   <li>a step costing 40+ levels is "Too Expensive!" in survival</li>
 * </ul>
 *
 * <p>Every merge plan is a binary tree over the inputs, with the item (if any) always the
 * leftmost target. A step's cost only depends on which inputs are on each side and how often
 * each side has been worked, so an exact dynamic program over (subset of inputs, work count)
 * finds the optimum without enumerating every tree.
 *
 * <p>Pure Java with no Minecraft dependencies, so it can be unit tested on its own.
 */
public final class Solver {
	public static final int MAX_STEP_LEVELS = 39;
	/** 2^6 − 1 = 63 &gt; 39, so nothing with 6 prior uses can ever be worked again. */
	public static final int MAX_WORK = 6;
	/** The search is exponential; more inputs than this would stall. */
	public static final int MAX_INPUTS = 13;

	public enum Objective { LEVELS, XP }

	/** A node of the merge tree. Leaves have {@code target == null}; {@code step} is 1-based for results. */
	public record Node(int mask, int work, Node target, Node sacrifice, int step) {
		public boolean isLeaf() {
			return target == null;
		}

		public int leafIndex() {
			return Integer.numberOfTrailingZeros(mask);
		}
	}

	public record Step(int index, Node target, Node sacrifice, Node result, int levels, int xp, int penaltyAfter) {}

	public record Solution(List<Step> steps, int totalLevels, int totalXp, int finalPenalty) {}

	private Solver() {}

	/** Experience points needed to go from level 0 to {@code level}. */
	public static int xpForLevel(int level) {
		long l = level;
		if (l <= 16) return (int) (l * l + 6 * l);
		if (l <= 31) return (int) ((5 * l * l - 81 * l) / 2 + 360);
		return (int) ((9 * l * l - 325 * l) / 2 + 2220);
	}

	public static int penalty(int work) {
		return (1 << work) - 1;
	}

	/** Number of anvil uses that a stored REPAIR_COST value stands for. */
	public static int workFromRepairCost(int repairCost) {
		return repairCost <= 0 ? 0 : 32 - Integer.numberOfLeadingZeros(repairCost);
	}

	private static final class Cell {
		final long score, tie;
		final int levels, xp, left, wl, wr;

		Cell(long score, long tie, int levels, int xp, int left, int wl, int wr) {
			this.score = score;
			this.tie = tie;
			this.levels = levels;
			this.xp = xp;
			this.left = left;
			this.wl = wl;
			this.wr = wr;
		}
	}

	/**
	 * @param values   anvil value of each book (Σ level × multiplier)
	 * @param works    prior work (anvil uses) of each book
	 * @param itemWork prior work of the item, or −1 to merge everything into one book
	 * @return the cheapest plan, or null when every order hits "Too Expensive!"
	 */
	public static Solution solve(int[] values, int[] works, int itemWork, Objective objective) {
		int books = values.length;
		boolean onItem = itemWork >= 0;
		int n = books + (onItem ? 1 : 0);
		if (books == 0 || n < 2 || n > MAX_INPUTS) return null;

		int item = onItem ? 1 << books : 0;
		int full = (1 << n) - 1;
		int[] value = new int[full + 1];
		for (int m = 1; m <= full; m++) {
			int low = Integer.numberOfTrailingZeros(m);
			value[m] = value[m & (m - 1)] + (low < books ? values[low] : 0);
		}

		Cell[][] table = new Cell[full + 1][];
		for (int i = 0; i < n; i++) {
			int w = i < books ? works[i] : itemWork;
			if (w >= MAX_WORK) return null; // can never be worked again
			table[1 << i] = new Cell[MAX_WORK];
			table[1 << i][w] = new Cell(0, 0, 0, 0, 0, 0, 0);
		}

		for (int m = 1; m <= full; m++) {
			if ((m & (m - 1)) == 0) continue;
			Cell[] cells = new Cell[MAX_WORK];
			table[m] = cells;
			// every ordered split (a = target, b = sacrifice)
			for (int a = (m - 1) & m; a > 0; a = (a - 1) & m) {
				int b = m ^ a;
				if ((b & item) != 0) continue; // the item is never a sacrifice
				Cell[] left = table[a];
				Cell[] right = table[b];
				for (int wl = 0; wl < MAX_WORK; wl++) {
					Cell l = left[wl];
					if (l == null) continue;
					for (int wr = 0; wr < MAX_WORK; wr++) {
						Cell r = right[wr];
						if (r == null) continue;
						int cost = value[b] + penalty(wl) + penalty(wr);
						if (cost > MAX_STEP_LEVELS) continue;
						int w = Math.max(wl, wr) + 1;
						if (w >= MAX_WORK) continue;
						int levels = l.levels + r.levels + cost;
						int xp = l.xp + r.xp + xpForLevel(cost);
						long score = objective == Objective.LEVELS ? levels : xp;
						long tie = objective == Objective.LEVELS ? xp : levels;
						Cell cur = cells[w];
						if (cur == null || score < cur.score || (score == cur.score && tie < cur.tie)) {
							cells[w] = new Cell(score, tie, levels, xp, a, wl, wr);
						}
					}
				}
			}
		}

		// Cheapest result; among equals prefer less prior work (cheaper future anvil use).
		int bestW = -1;
		for (int w = 0; w < MAX_WORK; w++) {
			Cell c = table[full][w];
			if (c == null) continue;
			Cell b = bestW < 0 ? null : table[full][bestW];
			if (b == null || c.score < b.score || (c.score == b.score && c.tie < b.tie)) bestW = w;
		}
		if (bestW < 0) return null;

		List<Step> steps = new ArrayList<>();
		build(table, value, full, bestW, steps);
		Cell best = table[full][bestW];
		return new Solution(List.copyOf(steps), best.levels, best.xp, penalty(bestW));
	}

	private static Node build(Cell[][] table, int[] value, int m, int w, List<Step> steps) {
		if ((m & (m - 1)) == 0) return new Node(m, w, null, null, 0);
		Cell c = table[m][w];
		int b = m ^ c.left;
		Node target = build(table, value, c.left, c.wl, steps);
		Node sacrifice = build(table, value, b, c.wr, steps);
		int levels = value[b] + penalty(c.wl) + penalty(c.wr);
		int index = steps.size() + 1;
		Node result = new Node(m, w, target, sacrifice, index);
		steps.add(new Step(index, target, sacrifice, result, levels, xpForLevel(levels), penalty(w)));
		return result;
	}
}
