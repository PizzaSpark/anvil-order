package dev.anvilorder.auto;

import net.minecraft.core.BlockPos;
import net.minecraft.world.item.ItemStack;

/** An enchanted book seen in a container within reach: where it is and what it looked like. */
public record ChestBook(BlockPos pos, int slot, ItemStack stack) {}
