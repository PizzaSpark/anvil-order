package dev.anvilorder.auto;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.reflect.TypeToken;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Chests the player marked as book storage (look at one and press the mark key). Once a world has marks,
 * automation only opens marked chests. Saved per world (or server) and dimension in config/anvil-order-chests.json.
 */
public final class MarkedChests {
	private static final Logger LOGGER = LoggerFactory.getLogger("anvil-order");
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("anvil-order-chests.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** "world|dimension" → "x,y,z" of each marked chest. */
	private static Map<String, Set<String>> data;

	private MarkedChests() {}

	/** Which saved list belongs to the world we're in. */
	private static String key(Minecraft mc) {
		String world;
		if (mc.getSingleplayerServer() != null) {
			world = "singleplayer:" + mc.getSingleplayerServer().getWorldData().getLevelName();
		} else {
			ServerData server = mc.getCurrentServer();
			world = server != null ? "server:" + server.ip : "unknown";
		}
		return world + "|" + mc.level.dimension().identifier();
	}

	private static Map<String, Set<String>> data() {
		if (data == null) {
			data = new TreeMap<>();
			if (Files.exists(FILE)) {
				try {
					Map<String, Set<String>> loaded = GSON.fromJson(Files.readString(FILE), new TypeToken<TreeMap<String, LinkedHashSet<String>>>() {}.getType());
					if (loaded != null) data.putAll(loaded);
				} catch (IOException | RuntimeException e) {
					LOGGER.warn("Could not read {}", FILE, e);
				}
			}
		}
		return data;
	}

	private static void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(data()));
		} catch (IOException e) {
			LOGGER.warn("Could not save {}", FILE, e);
		}
	}

	/** Both halves of a double chest count as one: the half {@link Reach} opens. */
	public static BlockPos canonical(Minecraft mc, BlockPos pos) {
		BlockState state = mc.level.getBlockState(pos);
		if (state.getBlock() instanceof ChestBlock && state.getValue(ChestBlock.TYPE) == ChestType.LEFT) {
			return ChestBlock.getConnectedBlockPos(pos, state).immutable();
		}
		return pos.immutable();
	}

	private static String id(BlockPos pos) {
		return pos.getX() + "," + pos.getY() + "," + pos.getZ();
	}

	/** Marks or unmarks the chest; returns true if it's marked now. */
	public static boolean toggle(Minecraft mc, BlockPos pos) {
		Set<String> set = data().computeIfAbsent(key(mc), k -> new LinkedHashSet<>());
		String id = id(canonical(mc, pos));
		boolean marked = set.add(id);
		if (!marked) set.remove(id);
		if (set.isEmpty()) data().remove(key(mc));
		save();
		return marked;
	}

	public static boolean isMarked(Minecraft mc, BlockPos pos) {
		Set<String> set = data().get(key(mc));
		return set != null && set.contains(id(canonical(mc, pos)));
	}

	/** Marked chests in this world and dimension (the half that opens, for double chests). */
	public static List<BlockPos> all(Minecraft mc) {
		List<BlockPos> out = new ArrayList<>();
		Set<String> set = data().get(key(mc));
		if (set == null) return out;
		for (String s : set) {
			String[] p = s.split(",");
			try {
				out.add(new BlockPos(Integer.parseInt(p[0]), Integer.parseInt(p[1]), Integer.parseInt(p[2])));
			} catch (RuntimeException ignored) {
				// hand-edited junk: skip
			}
		}
		return out;
	}

	public static boolean any(Minecraft mc) {
		Set<String> set = data().get(key(mc));
		return set != null && !set.isEmpty();
	}

	/** Forget every mark in this world and dimension. */
	public static void clear(Minecraft mc) {
		if (data().remove(key(mc)) != null) save();
	}
}
