package dev.anvilorder.plan;

import dev.anvilorder.solver.Solver;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** Turns a set of ingredients into a {@link Plan}, and works out which inventory books are worth using. */
public final class Planner {
	/** Most books per plan (plus the item): keeps the exponential search well under a second. */
	public static final int MAX_BOOKS = 12;

	private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "Anvil Order solver");
		t.setDaemon(true);
		return t;
	});

	/**
	 * @param target      the item to enchant, or null to merge every book into one book
	 * @param itemMatcher which real stacks count as the target item (for following the plan)
	 */
	public record Request(Ingredient target, Predicate<ItemStack> itemMatcher, List<Ingredient> books, Solver.Objective objective) {
		public String key() {
			StringBuilder sb = new StringBuilder(objective.name());
			if (target != null) sb.append('|').append(describe(target));
			for (Ingredient b : books) sb.append(';').append(describe(b));
			return sb.toString();
		}

		private static String describe(Ingredient i) {
			StringBuilder sb = new StringBuilder(i.display().getItem().toString()).append('@').append(i.work());
			i.enchants().forEach((h, l) -> sb.append(',').append(h.getRegisteredName()).append(l));
			return sb.toString();
		}
	}

	private Planner() {}

	public static CompletableFuture<Plan> planAsync(Request request) {
		return CompletableFuture.supplyAsync(() -> plan(request), EXECUTOR);
	}

	public static Plan plan(Request request) {
		List<Ingredient> books = request.books();
		Ingredient target = request.target();
		Map<Holder<Enchantment>, Integer> base = target == null ? Map.of() : target.enchants();
		int[] values = new int[books.size()];
		int[] works = new int[books.size()];
		for (int i = 0; i < books.size(); i++) {
			int v = 0;
			for (var e : books.get(i).enchants().entrySet()) {
				int mult = Math.max(1, e.getKey().value().getAnvilCost() / 2);
				v += resultingLevel(base, e.getKey(), e.getValue()) * mult;
			}
			values[i] = v;
			works[i] = books.get(i).work();
		}
		Solver.Solution solution = Solver.solve(values, works, target == null ? -1 : target.work(), request.objective());
		if (solution == null) return new Plan(request.key(), null, 0, 0, 0, request.itemMatcher());

		List<Plan.Step> steps = new ArrayList<>();
		Map<Solver.Node, Plan.Operand> made = new java.util.IdentityHashMap<>();
		for (Solver.Step s : solution.steps()) {
			Plan.Operand t = operand(s.target(), books, target, made);
			Plan.Operand sac = operand(s.sacrifice(), books, target, made);
			Map<Holder<Enchantment>, Integer> merged = merge(t.enchants(), sac.enchants());
			ItemStack display = t.hasItem()
				? Stacks.with(target.display(), merged, s.penaltyAfter())
				: Stacks.book(merged, s.penaltyAfter());
			Plan.Operand result = new Plan.Operand(display, merged, t.hasItem());
			made.put(s.result(), result);
			steps.add(new Plan.Step(s.index(), t, sac, result, s.levels(), s.xp()));
		}
		return new Plan(request.key(), List.copyOf(steps), solution.totalLevels(), solution.totalXp(), solution.finalPenalty(), request.itemMatcher());
	}

	private static Plan.Operand operand(Solver.Node node, List<Ingredient> books, Ingredient target, Map<Solver.Node, Plan.Operand> made) {
		if (!node.isLeaf()) return made.get(node);
		int i = node.leafIndex();
		if (i < books.size()) {
			Ingredient b = books.get(i);
			return new Plan.Operand(b.display(), b.enchants(), false);
		}
		return new Plan.Operand(target.display(), target.enchants(), true);
	}

	/** The anvil's level rule: equal levels go up by one, otherwise the higher wins, capped at max. */
	static int resultingLevel(Map<Holder<Enchantment>, Integer> on, Holder<Enchantment> e, int level) {
		int current = levelOn(on, e);
		int result = current == level ? level + 1 : Math.max(level, current);
		return Math.min(result, e.value().getMaxLevel());
	}

	private static int levelOn(Map<Holder<Enchantment>, Integer> on, Holder<Enchantment> e) {
		for (var entry : on.entrySet()) if (entry.getKey().is(e)) return entry.getValue();
		return 0;
	}

	static Map<Holder<Enchantment>, Integer> merge(Map<Holder<Enchantment>, Integer> target, Map<Holder<Enchantment>, Integer> sacrifice) {
		Map<Holder<Enchantment>, Integer> out = new LinkedHashMap<>(target);
		sacrifice.forEach((e, l) -> {
			int level = resultingLevel(out, e, l);
			out.keySet().removeIf(k -> k.is(e));
			out.put(e, level);
		});
		return out;
	}

	// ---- inventory -------------------------------------------------------------------------

	/** A book found in the inventory, with the reason it can't be used (or null if it can). */
	public record BookCandidate(int slot, ItemStack stack, Map<Holder<Enchantment>, Integer> enchants, int work, Component problem, int gain) {
		public boolean usable() {
			return problem == null;
		}

		public Ingredient ingredient() {
			return new Ingredient(stack, enchants, work);
		}

		public boolean conflictsWith(BookCandidate other) {
			for (Holder<Enchantment> a : enchants.keySet()) {
				for (Holder<Enchantment> b : other.enchants.keySet()) {
					if (a.is(b) || !Enchantment.areCompatible(a, b)) return true;
				}
			}
			return false;
		}
	}

	/** @param target the item stack to enchant, or null to merge books */
	public static List<BookCandidate> analyze(ItemStack target, Map<Integer, ItemStack> books) {
		Map<Holder<Enchantment>, Integer> existing = target == null ? Map.of() : Stacks.enchants(target);
		List<BookCandidate> out = new ArrayList<>();
		books.forEach((slot, stack) -> {
			Map<Holder<Enchantment>, Integer> enchants = Stacks.enchants(stack);
			int work = Solver.workFromRepairCost(Stacks.repairCost(stack));
			Component problem = null;
			int gain = 0;
			for (var e : enchants.entrySet()) {
				Holder<Enchantment> h = e.getKey();
				if (target != null && !h.value().isSupportedItem(target)) {
					problem = Component.translatable("anvilorder.problem.wrong_item", Enchantment.getFullname(h, e.getValue()));
					break;
				}
				for (Holder<Enchantment> other : existing.keySet()) {
					if (!other.is(h) && !Enchantment.areCompatible(h, other)) {
						problem = Component.translatable("anvilorder.problem.conflict", other.value().description());
						break;
					}
				}
				if (problem != null) break;
				gain += Math.max(0, resultingLevel(existing, h, e.getValue()) - levelOn(existing, h));
			}
			if (problem == null && enchants.isEmpty()) problem = Component.translatable("anvilorder.problem.empty");
			if (problem == null && target != null && gain == 0) problem = Component.translatable("anvilorder.problem.no_gain");
			if (problem == null && work >= Solver.MAX_WORK) problem = Component.translatable("anvilorder.problem.worn");
			if (target == null) gain = enchants.values().stream().mapToInt(Integer::intValue).sum();
			out.add(new BookCandidate(slot, stack, enchants, work, problem, gain));
		});
		return out;
	}

	/** Greedy pick: the most useful books first, skipping any that clash with ones already picked. */
	public static Set<Integer> autoSelect(List<BookCandidate> candidates) {
		List<BookCandidate> sorted = new ArrayList<>(candidates.stream().filter(BookCandidate::usable).toList());
		sorted.sort(Comparator.comparingInt(BookCandidate::gain).reversed().thenComparingInt(BookCandidate::work));
		List<BookCandidate> picked = new ArrayList<>();
		for (BookCandidate c : sorted) {
			if (picked.size() >= MAX_BOOKS) break;
			if (picked.stream().noneMatch(c::conflictsWith)) picked.add(c);
		}
		Set<Integer> slots = new LinkedHashSet<>();
		for (BookCandidate c : picked) slots.add(c.slot());
		return slots;
	}

	/** Ingredient for an item stack you own. */
	public static Ingredient itemIngredient(ItemStack stack) {
		return new Ingredient(stack.copyWithCount(1), Stacks.enchants(stack), Solver.workFromRepairCost(Stacks.repairCost(stack)));
	}
}
