package dev.anvilorder.plan;

import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** A solved merge order, with a ready-to-show stack for every input and intermediate result. */
public final class Plan {
	/** What goes into one anvil slot at one step. */
	public record Operand(ItemStack display, Map<Holder<Enchantment>, Integer> enchants, boolean hasItem) {}

	public record Step(int index, Operand target, Operand sacrifice, Operand result, int levels, int xp) {}

	public final String key;
	/** Null when every order hits "Too Expensive!". */
	public final List<Step> steps;
	public final int totalLevels, totalXp, finalPenalty;
	private final Predicate<ItemStack> itemMatcher;

	Plan(String key, List<Step> steps, int totalLevels, int totalXp, int finalPenalty, Predicate<ItemStack> itemMatcher) {
		this.key = key;
		this.steps = steps;
		this.totalLevels = totalLevels;
		this.totalXp = totalXp;
		this.finalPenalty = finalPenalty;
		this.itemMatcher = itemMatcher;
	}

	public boolean possible() {
		return steps != null;
	}

	public int highestStep() {
		return steps == null ? 0 : steps.stream().mapToInt(Step::levels).max().orElse(0);
	}

	public Operand finalResult() {
		return steps.getLast().result();
	}

	/** Does this real stack fit the operand (same kind of item, exactly the planned enchantments)? */
	public boolean matches(ItemStack stack, Operand operand) {
		if (stack.isEmpty()) return false;
		boolean kindOk = operand.hasItem() ? itemMatcher.test(stack) : Stacks.isBook(stack);
		return kindOk && Stacks.sameEnchants(Stacks.enchants(stack), operand.enchants());
	}
}
