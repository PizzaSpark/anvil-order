package dev.anvilorder.plan;

import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Enchanted books and enchantable items in the player's main inventory, keyed by slot. */
public record InventoryScan(Map<Integer, ItemStack> books, Map<Integer, ItemStack> targets) {
	public static InventoryScan of(Inventory inventory, Catalog catalog) {
		Map<Integer, ItemStack> books = new LinkedHashMap<>();
		Map<Integer, ItemStack> targets = new LinkedHashMap<>();
		var items = inventory.getNonEquipmentItems();
		for (int slot = 0; slot < items.size(); slot++) {
			ItemStack stack = items.get(slot);
			if (stack.isEmpty()) continue;
			if (Stacks.isBook(stack)) books.put(slot, stack);
			else if (enchantable(stack, catalog)) targets.put(slot, stack);
		}
		return new InventoryScan(books, targets);
	}

	public static boolean enchantable(ItemStack stack, Catalog catalog) {
		if (stack.isEmpty() || Stacks.isBook(stack)) return false;
		for (Catalog.EnchantInfo info : catalog.enchants) {
			if (!info.curse() && info.holder().value().isSupportedItem(stack)) return true;
		}
		return false;
	}
}
