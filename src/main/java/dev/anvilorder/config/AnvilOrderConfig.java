package dev.anvilorder.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import dev.anvilorder.solver.Solver;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Player settings, saved to config/anvil-order.json. Edited from the settings screen (also reachable from Mod Menu). */
public final class AnvilOrderConfig {
	public enum Side { AUTO, RIGHT, LEFT }

	/** Ticks between automated clicks. */
	public enum Speed {
		SLOW(8), NORMAL(4), FAST(2);

		public final int ticks;

		Speed(int ticks) {
			this.ticks = ticks;
		}
	}

	private static final Logger LOGGER = LoggerFactory.getLogger("anvil-order");
	private static final Path FILE = FabricLoader.getInstance().getConfigDir().resolve("anvil-order.json");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	private static AnvilOrderConfig instance;

	/** Show the guide panel beside anvils. */
	public boolean showOverlay = true;
	/** Which side of the anvil the panel goes on. */
	public Side overlaySide = Side.AUTO;
	/** Outline the stacks to use for the current step. */
	public boolean highlightSlots = true;
	/** Move to the next step by itself once the result is taken. */
	public boolean autoAdvance = true;
	/** What the planner optimizes when the game starts. */
	public Solver.Objective defaultObjective = Solver.Objective.LEVELS;
	/** Click sounds on the mod's buttons. */
	public boolean sounds = true;
	/** Let the mod click for you: fetch books from chests in reach and do the anvil steps. Off by default. */
	public boolean automation = false;
	/** How fast automation clicks. */
	public Speed speed = Speed.NORMAL;
	/** Automation may look in chests, barrels and shulker boxes within reach. */
	public boolean useChests = true;
	/** With Baritone installed: walk to marked chests and an anvil out of reach. */
	public boolean useBaritone = true;

	public static AnvilOrderConfig get() {
		if (instance == null) instance = load();
		return instance;
	}

	private static AnvilOrderConfig load() {
		if (Files.exists(FILE)) {
			try {
				AnvilOrderConfig loaded = GSON.fromJson(Files.readString(FILE), AnvilOrderConfig.class);
				if (loaded != null) return loaded.sanitized();
			} catch (IOException | RuntimeException e) {
				LOGGER.warn("Could not read {}, using defaults", FILE, e);
			}
		}
		return new AnvilOrderConfig();
	}

	/** Fills in anything a hand-edited or older file left out. */
	private AnvilOrderConfig sanitized() {
		if (overlaySide == null) overlaySide = Side.AUTO;
		if (defaultObjective == null) defaultObjective = Solver.Objective.LEVELS;
		if (speed == null) speed = Speed.NORMAL;
		return this;
	}

	public void save() {
		try {
			Files.createDirectories(FILE.getParent());
			Files.writeString(FILE, GSON.toJson(this));
		} catch (IOException e) {
			LOGGER.warn("Could not save {}", FILE, e);
		}
	}

	public void reset() {
		AnvilOrderConfig d = new AnvilOrderConfig();
		showOverlay = d.showOverlay;
		overlaySide = d.overlaySide;
		highlightSlots = d.highlightSlots;
		autoAdvance = d.autoAdvance;
		defaultObjective = d.defaultObjective;
		sounds = d.sounds;
		automation = d.automation;
		speed = d.speed;
		useChests = d.useChests;
		useBaritone = d.useBaritone;
	}
}
