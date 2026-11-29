package com.example.tudursvehiclemod.entity.status;

import com.example.tudursvehiclemod.ConfigFiles;
import com.example.tudursvehiclemod.VehicleMod;
import com.example.tudursvehiclemod.VehicleModServerConfig;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.level.storage.LevelResource;

/** Which status effect values are in play (VehicleStatusEffects): a world's own settings when it has them, else the server config's.
 *
 * <ul>
 * <li>Server config: VehicleModServerConfig.statusEffects - "difficulty" and the "custom" values (used when difficulty is "custom").</li>
 * <li>A world's own: the same two in &lt;world&gt;/data/tudursvehiclemod_status_effects.json, made by "/tvm statuseffects world &lt;difficulty&gt;" (with the server config's custom values copied in, to edit there) and removed by "/tvm statuseffects world reset". While it exists it replaces the server config's for that world. Edited by hand, it takes effect with "/tvm statuseffects reload" or on the next start.</li>
 * </ul>
 * The presets are built once; Custom reads its values live, so a change in the config screen applies at once. */
public final class StatusEffectSettings {

	private StatusEffectSettings() {
	}

	/** The config block (the server config's "statusEffects", or a world's own file). */
	public static final class Block {
		/** casual / easy / normal / hard / realistic / custom (StatusEffectDifficulty). Anything else reads as normal. */
		public String difficulty = StatusEffectDifficulty.NORMAL.id();
		/** The values Custom uses, each item set by hand (StatusEffectValues: its defaults are Normal's). */
		public StatusEffectValues custom = new StatusEffectValues();
	}

	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final String WORLD_FILE = "tudursvehiclemod_status_effects.json";
	private static final Map<StatusEffectDifficulty, StatusEffectValues> PRESETS = new EnumMap<>(StatusEffectDifficulty.class);

	static {
		for (StatusEffectDifficulty difficulty : StatusEffectDifficulty.values()) {
			if (difficulty != StatusEffectDifficulty.CUSTOM) {
				PRESETS.put(difficulty, difficulty.values(null));
			}
		}
	}

	/** The running world's own settings, or null (none: the server config's apply). */
	private static volatile Block worldBlock;
	private static volatile Path worldFile;

	/** The block in effect. */
	public static Block activeBlock() {
		Block world = worldBlock;
		if (world != null) {
			return world;
		}
		Block config = VehicleModServerConfig.get().statusEffects;
		return config != null ? config : new Block();
	}

	public static boolean hasWorldSettings() {
		return worldBlock != null;
	}

	/** The difficulty in effect (an unknown name reads as Normal). */
	public static StatusEffectDifficulty difficulty() {
		StatusEffectDifficulty difficulty = StatusEffectDifficulty.byId(activeBlock().difficulty);
		return difficulty != null ? difficulty : StatusEffectDifficulty.NORMAL;
	}

	/** The values in effect. */
	public static StatusEffectValues values() {
		StatusEffectDifficulty difficulty = difficulty();
		if (difficulty == StatusEffectDifficulty.CUSTOM) {
			StatusEffectValues custom = activeBlock().custom;
			return custom != null ? custom : PRESETS.get(StatusEffectDifficulty.NORMAL);
		}
		return PRESETS.get(difficulty);
	}

	/** On server start: reads the world's own settings file, if it has one. */
	public static void onServerStarted(MinecraftServer server) {
		worldFile = server.getWorldPath(LevelResource.ROOT).resolve("data").resolve(WORLD_FILE);
		reloadWorld();
	}

	public static void onServerStopped() {
		worldBlock = null;
		worldFile = null;
	}

	/** Re-reads the world's own file (after editing it by hand). Returns whether it has one. */
	public static boolean reloadWorld() {
		Path path = worldFile;
		Block loaded = path != null ? ConfigFiles.load(path, GSON, Block.class) : null;
		worldBlock = loaded;
		if (loaded != null) {
			VehicleMod.LOGGER.info("[{}] This world has its own status effect settings ({}): difficulty {}", VehicleMod.MOD_ID, path, loaded.difficulty);
		}
		return loaded != null;
	}

	/** Gives the world its own settings at difficulty (keeping its own custom values if it already has a file, else copying the server config's). Returns the file. */
	public static Path setWorldDifficulty(StatusEffectDifficulty difficulty) {
		Path path = worldFile;
		if (path == null) {
			return null;
		}
		Block block = worldBlock;
		if (block == null) {
			block = new Block();
			StatusEffectValues configCustom = VehicleModServerConfig.get().statusEffects != null ? VehicleModServerConfig.get().statusEffects.custom : null;
			block.custom = configCustom != null ? configCustom.copy() : new StatusEffectValues();
		}
		block.difficulty = difficulty.id();
		ConfigFiles.save(path, GSON, block);
		worldBlock = block;
		return path;
	}

	/** Removes the world's own settings: the server config's apply again. Returns whether there were any. */
	public static boolean resetWorld() {
		Path path = worldFile;
		boolean had = worldBlock != null;
		worldBlock = null;
		if (path != null) {
			try {
				had |= Files.deleteIfExists(path);
			} catch (java.io.IOException e) {
				VehicleMod.LOGGER.warn("[{}] Could not delete {}: {}", VehicleMod.MOD_ID, path, e.toString());
			}
		}
		return had;
	}
}
