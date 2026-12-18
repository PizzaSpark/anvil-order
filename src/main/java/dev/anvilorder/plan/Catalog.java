package dev.anvilorder.plan;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.Holder;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;

/**
 * Enchantments and enchantable items, read from the game's own registries, so data packs and
 * modded enchantments show up automatically and nothing goes stale between game versions.
 */
public final class Catalog {
	public record EnchantInfo(Holder<Enchantment> holder, String id, Component name, int maxLevel, int anvilCost, boolean curse) {
		/** Books pay half the anvil cost (at least 1). */
		public int bookMultiplier() {
			return Math.max(1, anvilCost / 2);
		}

		public boolean compatibleWith(EnchantInfo other) {
			return this == other || Enchantment.areCompatible(holder, other.holder);
		}
	}

	/** Items that accept exactly the same enchantments, shown as one pick (every sword is a sword). */
	public record ItemGroup(ItemStack icon, List<Item> members, List<EnchantInfo> enchants, boolean isBook) {
		public boolean contains(ItemStack stack) {
			return isBook ? stack.is(Items.ENCHANTED_BOOK) : members.contains(stack.getItem());
		}
	}

	public final List<EnchantInfo> enchants;
	public final Map<String, EnchantInfo> byId;
	public final List<ItemGroup> groups;

	private static RegistryAccess cachedFor;
	private static Catalog cached;

	public static Catalog get(RegistryAccess access) {
		if (cached == null || cachedFor != access) {
			cached = new Catalog(access);
			cachedFor = access;
		}
		return cached;
	}

	private Catalog(RegistryAccess access) {
		List<EnchantInfo> list = new ArrayList<>();
		access.lookupOrThrow(Registries.ENCHANTMENT).listElements().forEach(ref -> {
			Enchantment e = ref.value();
			list.add(new EnchantInfo(ref, ref.key().identifier().toString(), e.description(), e.getMaxLevel(),
				e.getAnvilCost(), ref.is(EnchantmentTags.CURSE)));
		});
		list.sort(Comparator.comparing(i -> i.name().getString()));
		enchants = List.copyOf(list);
		Map<String, EnchantInfo> ids = new LinkedHashMap<>();
		for (EnchantInfo info : enchants) ids.put(info.id(), info);
		byId = Map.copyOf(ids);

		List<ItemGroup> out = new ArrayList<>();
		out.add(new ItemGroup(new ItemStack(Items.ENCHANTED_BOOK), List.of(Items.ENCHANTED_BOOK), enchants, true));
		Map<List<EnchantInfo>, List<Item>> bySet = new LinkedHashMap<>();
		for (Item item : BuiltInRegistries.ITEM) {
			if (item == Items.BOOK || item == Items.ENCHANTED_BOOK) continue;
			List<EnchantInfo> accepted = new ArrayList<>();
			for (EnchantInfo info : enchants) {
				if (info.holder().value().getSupportedItems().contains(item.builtInRegistryHolder())) accepted.add(info);
			}
			// Skip items that only take curses (pumpkins, heads, compasses...): nothing worth planning.
			if (accepted.stream().allMatch(EnchantInfo::curse)) continue;
			bySet.computeIfAbsent(List.copyOf(accepted), k -> new ArrayList<>()).add(item);
		}
		bySet.forEach((accepted, members) -> out.add(new ItemGroup(new ItemStack(representative(members)), List.copyOf(members), accepted, false)));
		groups = List.copyOf(out);
	}

	/** The best-known material reads best as an icon: netherite, then diamond. */
	private static Item representative(List<Item> members) {
		for (String prefix : new String[] {"netherite_", "diamond_"}) {
			for (Item item : members) {
				if (BuiltInRegistries.ITEM.getKey(item).getPath().startsWith(prefix)) return item;
			}
		}
		return members.getFirst();
	}

	public EnchantInfo info(Holder<Enchantment> holder) {
		return holder.unwrapKey().map(k -> byId.get(k.identifier().toString())).orElse(null);
	}
}
