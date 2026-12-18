package dev.anvilorder.auto;

import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ObjectShare;

/**
 * One automation at a time across all of PizzaSpark's mods: whoever acts on its own (clicks, walking, Baritone)
 * holds "pizzaspark:automation" in Fabric Loader's ObjectShare, set to its mod id. No dependency needed.
 */
public final class AutomationLock {
	public static final String KEY = "pizzaspark:automation";
	private static final String ME = "anvil-order";

	private AutomationLock() {}

	private static ObjectShare share() {
		return FabricLoader.getInstance().getObjectShare();
	}

	/** The name of another mod that's automating right now, or null if nobody else is. */
	public static String otherHolder() {
		Object holder = share().get(KEY);
		if (holder == null || ME.equals(holder)) return null;
		String id = String.valueOf(holder);
		return FabricLoader.getInstance().getModContainer(id).map(m -> m.getMetadata().getName()).orElse(id);
	}

	/** Takes the lock; false if another mod holds it. */
	public static boolean claim() {
		Object prev = share().putIfAbsent(KEY, ME);
		return prev == null || ME.equals(prev);
	}

	/** Lets go of the lock, only if we hold it. */
	public static void release() {
		if (ME.equals(share().get(KEY))) share().remove(KEY);
	}
}
