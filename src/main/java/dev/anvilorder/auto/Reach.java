package dev.anvilorder.auto;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.AnvilBlock;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.ShulkerBoxBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Finds anvils and storage within arm's reach, and opens them the way a right-click would. */
public final class Reach {
	private Reach() {}

	/** Chests (one per double chest), barrels and shulker boxes in reach, nearest first. */
	public static List<BlockPos> containers(Minecraft mc) {
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos pos : around(mc)) {
			BlockState state = mc.level.getBlockState(pos);
			boolean storage = switch (state.getBlock()) {
				// both halves of a double chest open the same inventory: keep one
				case ChestBlock c -> state.getValue(ChestBlock.TYPE) != ChestType.LEFT;
				case BarrelBlock b -> true;
				case ShulkerBoxBlock s -> true;
				default -> false;
			};
			if (storage) out.add(pos.immutable());
		}
		out.sort(Comparator.comparingDouble(p -> p.distToCenterSqr(mc.player.getEyePosition())));
		return out;
	}

	/** The nearest anvil in reach, or null. */
	public static BlockPos anvil(Minecraft mc) {
		BlockPos best = null;
		double bestDist = Double.MAX_VALUE;
		for (BlockPos pos : around(mc)) {
			if (!(mc.level.getBlockState(pos).getBlock() instanceof AnvilBlock)) continue;
			double d = pos.distToCenterSqr(mc.player.getEyePosition());
			if (d < bestDist) {
				bestDist = d;
				best = pos.immutable();
			}
		}
		return best;
	}

	private static List<BlockPos> around(Minecraft mc) {
		LocalPlayer player = mc.player;
		int r = (int) Math.ceil(player.blockInteractionRange()) + 1;
		BlockPos eye = BlockPos.containing(player.getEyePosition());
		List<BlockPos> out = new ArrayList<>();
		for (BlockPos pos : BlockPos.betweenClosed(eye.offset(-r, -r, -r), eye.offset(r, r, r))) {
			if (player.isWithinBlockInteractionRange(pos, 0)) out.add(pos.immutable());
		}
		return out;
	}

	/** Turns to face the block and right-clicks it. Returns false if sneaking (that would place a block instead). */
	public static boolean open(Minecraft mc, BlockPos pos) {
		LocalPlayer player = mc.player;
		if (player.isSecondaryUseActive()) return false;
		Vec3 center = Vec3.atCenterOf(pos);
		player.lookAt(EntityAnchorArgument.Anchor.EYES, center);
		Direction face = Direction.getApproximateNearest(player.getEyePosition().subtract(center));
		mc.gameMode.useItemOn(player, InteractionHand.MAIN_HAND, new BlockHitResult(center, face, pos, false));
		return true;
	}
}
