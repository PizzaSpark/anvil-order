package dev.anvilorder.auto;

import net.minecraft.core.BlockPos;

/** Something that can walk the player to a block that's out of reach. Baritone when installed; the game test swaps in its own. */
public interface Walker {
	boolean available();

	/** Start walking until {@code target} is within reach. Called once per target. */
	void goTo(BlockPos target);

	void stop();

	/** True while it's still trying to get there; false once it arrived or gave up. */
	default boolean busy() {
		return true;
	}
}
