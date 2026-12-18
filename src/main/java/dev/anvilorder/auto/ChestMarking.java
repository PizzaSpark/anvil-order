package dev.anvilorder.auto;

import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** The mark key (look at a chest, press it) and the purple outline around marked chests nearby. */
public final class ChestMarking {
	private static final int OUTLINE = 0xFFB58CFF;
	private static final int OUTLINE_RANGE = 24;

	private ChestMarking() {}

	/** Marks or unmarks whatever storage block the crosshair is on. */
	public static void toggleLookedAt(Minecraft mc) {
		if (mc.player == null || mc.level == null) return;
		HitResult hit = mc.hitResult;
		BlockPos pos = hit instanceof BlockHitResult b && hit.getType() == HitResult.Type.BLOCK ? b.getBlockPos() : null;
		if (pos == null || !Reach.isStorage(mc.level.getBlockState(MarkedChests.canonical(mc, pos)))) {
			mc.player.sendOverlayMessage(Component.translatable("anvilorder.auto.prefix").append(Component.translatable("anvilorder.mark.look")));
			return;
		}
		boolean marked = MarkedChests.toggle(mc, pos);
		int count = MarkedChests.all(mc).size();
		mc.player.sendOverlayMessage(Component.translatable("anvilorder.auto.prefix").append(marked
			? Component.translatable("anvilorder.mark.on", count)
			: Component.translatable("anvilorder.mark.off", count)));
	}

	/** Called every client tick: outline marked chests near the player. */
	public static void outline(Minecraft mc) {
		if (mc.player == null || mc.level == null || !MarkedChests.any(mc)) return;
		try (var ignored = mc.collectPerTickGizmos()) {
			for (BlockPos pos : MarkedChests.all(mc)) {
				if (pos.distToCenterSqr(mc.player.position()) > (double) OUTLINE_RANGE * OUTLINE_RANGE) continue;
				BlockState state = mc.level.getBlockState(pos);
				if (!Reach.isStorage(state)) continue;
				AABB box = new AABB(pos);
				if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) != ChestType.SINGLE) {
					box = box.minmax(new AABB(ChestBlock.getConnectedBlockPos(pos, state)));
				}
				Gizmos.cuboid(box.inflate(0.002), GizmoStyle.stroke(OUTLINE, 2.5f));
			}
		}
	}
}
