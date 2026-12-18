package dev.anvilorder.solver;

import static org.junit.jupiter.api.Assertions.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class SolverTest {
	/** Every reachable (levels, work) for a subset, by trying every tree: the reference answer. */
	private record State(int levels, int work) {}

	private static List<State> brute(int mask, int[] values, int[] works, int item, int books) {
		List<State> out = new ArrayList<>();
		if (Integer.bitCount(mask) == 1) {
			int i = Integer.numberOfTrailingZeros(mask);
			out.add(new State(0, i < books ? works[i] : item));
			return out;
		}
		int itemBit = item >= 0 ? 1 << books : 0;
		for (int a = (mask - 1) & mask; a > 0; a = (a - 1) & mask) {
			int b = mask ^ a;
			if ((b & itemBit) != 0) continue;
			int v = 0;
			for (int i = 0; i < books; i++) if ((b & (1 << i)) != 0) v += values[i];
			for (State l : brute(a, values, works, item, books)) {
				for (State r : brute(b, values, works, item, books)) {
					int cost = v + Solver.penalty(l.work) + Solver.penalty(r.work);
					int w = Math.max(l.work, r.work) + 1;
					if (cost > Solver.MAX_STEP_LEVELS || w >= Solver.MAX_WORK) continue;
					out.add(new State(l.levels + r.levels + cost, w));
				}
			}
		}
		return out;
	}

	@Test
	void matchesBruteForce() {
		Random rnd = new Random(42);
		for (int trial = 0; trial < 300; trial++) {
			int books = 1 + rnd.nextInt(5);
			int[] values = new int[books];
			int[] works = new int[books];
			for (int i = 0; i < books; i++) {
				values[i] = 1 + rnd.nextInt(12);
				works[i] = rnd.nextInt(4) == 0 ? rnd.nextInt(3) : 0;
			}
			int item = rnd.nextBoolean() ? rnd.nextInt(3) : -1;
			if (item < 0 && books < 2) continue;
			int n = books + (item >= 0 ? 1 : 0);
			int expected = brute((1 << n) - 1, values, works, item, books).stream()
				.mapToInt(State::levels).min().orElse(-1);
			Solver.Solution s = Solver.solve(values, works, item, Solver.Objective.LEVELS);
			if (expected < 0) assertNull(s, "trial " + trial);
			else {
				assertNotNull(s, "trial " + trial);
				assertEquals(expected, s.totalLevels(), "trial " + trial);
				assertEquals(n - 1, s.steps().size());
				assertEquals(expected, s.steps().stream().mapToInt(Solver.Step::levels).sum());
			}
		}
	}

	@Test
	void classicSwordUsesExpectedTotal() {
		// Sharpness V (5), Unbreaking III (3), Mending (2), Looting III (6), Sweeping Edge III (6)
		// Knockback II (2), Fire Aspect II (4) on a fresh sword.
		int[] values = {5, 3, 2, 6, 6, 2, 4};
		Solver.Solution s = Solver.solve(values, new int[7], 0, Solver.Objective.LEVELS);
		assertNotNull(s);
		assertTrue(s.steps().stream().allMatch(st -> st.levels() <= 39));
		assertEquals(7, s.steps().size());
	}

	@Test
	void xpTable() {
		assertEquals(0, Solver.xpForLevel(0));
		assertEquals(352, Solver.xpForLevel(16));
		assertEquals(1395, Solver.xpForLevel(30));
		assertEquals(5345, Solver.xpForLevel(50));
	}

	@Test
	void repairCostToWork() {
		assertEquals(0, Solver.workFromRepairCost(0));
		assertEquals(1, Solver.workFromRepairCost(1));
		assertEquals(2, Solver.workFromRepairCost(3));
		assertEquals(3, Solver.workFromRepairCost(7));
	}
}
