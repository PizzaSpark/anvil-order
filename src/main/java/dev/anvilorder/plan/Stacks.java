package dev.anvilorder.plan;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.ItemEnchantments;

/** Item stack helpers: reading enchantments and building stand-in stacks for display. */
public final class Stacks {
	private Stacks() {}

	/** Enchantments on an item, or stored in a book, in a stable order. */
	public static Map<Holder<Enchantment>, Integer> enchants(ItemStack stack) {
		Map<Holder<Enchantment>, Integer> out = new LinkedHashMap<>();
		for (var entry : EnchantmentHelper.getEnchantmentsForCrafting(stack).entrySet()) {
			out.put(entry.getKey(), entry.getIntValue());
		}
		return out;
	}

	public static int repairCost(ItemStack stack) {
		return stack.getOrDefault(DataComponents.REPAIR_COST, 0);
	}

	public static boolean isBook(ItemStack stack) {
		return stack.is(Items.ENCHANTED_BOOK);
	}

	/** Same enchantments at the same levels (order ignored). */
	public static boolean sameEnchants(Map<Holder<Enchantment>, Integer> a, Map<Holder<Enchantment>, Integer> b) {
		if (a.size() != b.size()) return false;
		outer:
		for (var ea : a.entrySet()) {
			for (var eb : b.entrySet()) {
				if (ea.getKey().is(eb.getKey()) || sameKey(ea.getKey(), eb.getKey())) {
					if (!Objects.equals(ea.getValue(), eb.getValue())) return false;
					continue outer;
				}
			}
			return false;
		}
		return true;
	}

	private static boolean sameKey(Holder<Enchantment> a, Holder<Enchantment> b) {
		return a.unwrapKey().isPresent() && a.unwrapKey().equals(b.unwrapKey());
	}

	/** A copy of {@code base} carrying exactly these enchantments and prior work penalty. */
	public static ItemStack with(ItemStack base, Map<Holder<Enchantment>, Integer> enchants, int repairCost) {
		ItemStack stack = base.copyWithCount(1);
		ItemEnchantments.Mutable mutable = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
		enchants.forEach(mutable::set);
		EnchantmentHelper.setEnchantments(stack, mutable.toImmutable());
		if (repairCost > 0) stack.set(DataComponents.REPAIR_COST, repairCost);
		else stack.remove(DataComponents.REPAIR_COST);
		return stack;
	}

	public static ItemStack book(Map<Holder<Enchantment>, Integer> enchants, int repairCost) {
		return with(new ItemStack(Items.ENCHANTED_BOOK), enchants, repairCost);
	}
}
