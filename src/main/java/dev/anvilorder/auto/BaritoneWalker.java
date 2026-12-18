package dev.anvilorder.auto;

import java.lang.reflect.Constructor;
import net.minecraft.core.BlockPos;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Walks with Baritone if it's installed, through Baritone's public API by reflection so Anvil Order
 * neither needs nor bundles it: BaritoneAPI.getProvider().getPrimaryBaritone().getCustomGoalProcess().
 */
public final class BaritoneWalker implements Walker {
	private static final Logger LOGGER = LoggerFactory.getLogger("anvil-order");
	private Boolean available;

	@Override
	public boolean available() {
		if (available == null) {
			try {
				Class.forName("baritone.api.BaritoneAPI");
				available = true;
			} catch (Throwable e) {
				available = false;
			}
		}
		return available;
	}

	@Override
	public void goTo(BlockPos target) {
		try {
			Object process = Class.forName("baritone.api.IBaritone").getMethod("getCustomGoalProcess").invoke(baritone());
			Class<?> goal = Class.forName("baritone.api.pathing.goals.Goal");
			Class.forName("baritone.api.process.ICustomGoalProcess").getMethod("setGoalAndPath", goal).invoke(process, goal(target));
		} catch (Throwable e) {
			LOGGER.warn("Couldn't walk with Baritone", e);
		}
	}

	/** "Get next to this block" (stand beside a chest or anvil, not on it). */
	private static Object goal(BlockPos target) throws ReflectiveOperationException {
		try {
			Constructor<?> c = Class.forName("baritone.api.pathing.goals.GoalGetToBlock").getConstructor(BlockPos.class);
			return c.newInstance(target);
		} catch (ReflectiveOperationException e) {
			Constructor<?> c = Class.forName("baritone.api.pathing.goals.GoalNear").getConstructor(BlockPos.class, int.class);
			return c.newInstance(target, 2);
		}
	}

	@Override
	public boolean busy() {
		try {
			Object process = Class.forName("baritone.api.IBaritone").getMethod("getCustomGoalProcess").invoke(baritone());
			return (Boolean) Class.forName("baritone.api.process.IBaritoneProcess").getMethod("isActive").invoke(process);
		} catch (Throwable e) {
			return false;
		}
	}

	@Override
	public void stop() {
		try {
			Object pathing = Class.forName("baritone.api.IBaritone").getMethod("getPathingBehavior").invoke(baritone());
			Class.forName("baritone.api.behavior.IPathingBehavior").getMethod("cancelEverything").invoke(pathing);
		} catch (Throwable e) {
			LOGGER.debug("Couldn't stop Baritone", e);
		}
	}

	private static Object baritone() throws ReflectiveOperationException {
		Object provider = Class.forName("baritone.api.BaritoneAPI").getMethod("getProvider").invoke(null);
		return Class.forName("baritone.api.IBaritoneProvider").getMethod("getPrimaryBaritone").invoke(provider);
	}
}
