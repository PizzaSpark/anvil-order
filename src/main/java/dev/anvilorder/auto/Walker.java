package dev.anvilorder.auto;

import net.minecraft.core.BlockPos;

/** Something that can walk the player to a block that's out of reach. Baritone when installed; the game test swaps in its own. */
public interface Walker {
	boolean available();

	/** Start walking until {@code target} is within reach. Called once per target. */
	void goTo(BlockPos target);

	void stop();
}
