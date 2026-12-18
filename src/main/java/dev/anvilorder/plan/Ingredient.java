package dev.anvilorder.plan;

import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.Enchantment;

/** One input to the anvil: a book (real or imagined) or the item being enchanted. */
public record Ingredient(ItemStack display, Map<Holder<Enchantment>, Integer> enchants, int work) {}
