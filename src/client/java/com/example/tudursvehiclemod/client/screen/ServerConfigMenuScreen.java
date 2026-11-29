package com.example.tudursvehiclemod.client.screen;

import com.example.tudursvehiclemod.VehicleModServerConfig;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Edits VehicleModServerConfig from inside the game, the same way ConfigMenuScreen already does for the separate, purely client-side VehicleModConfig - mirrors that class's own layout/pagination/tooltip pattern closely, for a consistent feel between the two.
 *
 * <p>Deliberately only reachable/functional while {@link Minecraft#getSingleplayerServer()} is non-null - true exactly when this client is hosting the world being played (singleplayer, or a LAN game opened to others), since VehicleModServerConfig is loaded and lives entirely inside that integrated server's own process/classloader, which is genuinely the SAME process as this client in that specific case (unlike a dedicated server, a genuinely separate process this client has no direct access to at all, reachable only over the network - which this project has no existing config-sync payload for at all). DebugMenuScreen's own button that opens this screen is disabled with an explanatory tooltip whenever that condition doesn't hold, rather than this screen silently doing nothing (or worse, editing a config instance nobody's own dedicated server will ever actually read) if somehow reached anyway. */
public class ServerConfigMenuScreen extends Screen {

	private static final int BUTTON_WIDTH = 260;
	private static final int BUTTON_HEIGHT = 20;
	private static final int ROW_SPACING = 24;
	/** Matches ConfigMenuScreen's own per-page count, for a consistent feel between the two screens. */
	private static final int ENTRIES_PER_PAGE = 7;

	/** One row's own label, tooltip, and what pressing it does - same pattern as ConfigMenuScreen's own identical record. */
	private record ConfigEntry(Component label, String tooltipKey, Runnable action) {}

	private final int page;

	public ServerConfigMenuScreen() {
		this(0);
	}

	public ServerConfigMenuScreen(int page) {
		super(Component.translatable("gui.tudursvehiclemod.server_config_menu"));
		this.page = page;
	}

	@Override
	protected void init() {
		VehicleModServerConfig config = VehicleModServerConfig.get();
		List<ConfigEntry> entries = tudursvehiclemod$buildEntries(config);
		int pageCount = Math.max(1, (entries.size() + ENTRIES_PER_PAGE - 1) / ENTRIES_PER_PAGE);
		int currentPage = Math.max(0, Math.min(this.page, pageCount - 1));

		int centerX = this.width / 2;
		int y = Math.max(32, this.height / 2 - (ROW_SPACING * (ENTRIES_PER_PAGE / 2 + 1)));

		// ---- Pagination controls - same layout as ConfigMenuScreen's own identical block. ----
		if (pageCount > 1) {
			int navWidth = 60;
			int gap = 4;

			this.addRenderableWidget(Button.builder(
					Component.literal("<"),
					button -> {
						if (this.minecraft != null) {
							this.minecraft.setScreen(new ServerConfigMenuScreen(currentPage > 0 ? currentPage - 1 : pageCount - 1));
						}
					}
			).bounds(centerX - BUTTON_WIDTH / 2, y, navWidth, BUTTON_HEIGHT).build());

			Button indicator = Button.builder(
					Component.translatable("gui.tudursvehiclemod.config.page", currentPage + 1, pageCount),
					button -> {}
			).bounds(centerX - BUTTON_WIDTH / 2 + navWidth + gap, y, BUTTON_WIDTH - navWidth * 2 - gap * 2, BUTTON_HEIGHT).build();
			indicator.active = false;
			this.addRenderableWidget(indicator);

			this.addRenderableWidget(Button.builder(
					Component.literal(">"),
					button -> {
						if (this.minecraft != null) {
							this.minecraft.setScreen(new ServerConfigMenuScreen(currentPage < pageCount - 1 ? currentPage + 1 : 0));
						}
					}
			).bounds(centerX + BUTTON_WIDTH / 2 - navWidth, y, navWidth, BUTTON_HEIGHT).build());

			y += ROW_SPACING;
		}

		int start = currentPage * ENTRIES_PER_PAGE;
		int end = Math.min(entries.size(), start + ENTRIES_PER_PAGE);
		for (int i = start; i < end; i++) {
			y = tudursvehiclemod$addRow(centerX, y, entries.get(i));
		}

		this.addRenderableWidget(Button.builder(
				Component.translatable("gui.tudursvehiclemod.close"),
				button -> this.onClose()
		).bounds(centerX - BUTTON_WIDTH / 2, y + 4, BUTTON_WIDTH, BUTTON_HEIGHT).build());
	}

	@Override
	public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
		super.render(context, mouseX, mouseY, delta);
		// A config change here takes effect the instant the underlying VehicleModServerConfig instance is mutated (every reader calls VehicleModServerConfig#get() fresh, never caching it locally beyond a single tick's own use), so a standing reminder that no restart is needed - unlike VehicleModConfig's own translucencyMode/experimentalTriangleRendering, which explicitly DO need one (see ConfigMenuScreen's own doc).
		context.drawCenteredString(this.font, Component.translatable("gui.tudursvehiclemod.server_config_menu.no_restart_notice"),
				this.width / 2, 18, 0xFFAAAAAA);
	}

	/** Every server-side setting this menu edits, in a fixed order - see ConfigMenuScreen's own tudursvehiclemod$buildEntries() for why this is a flat list rather than laid out per-page directly (identical reasoning applies here). */
	private List<ConfigEntry> tudursvehiclemod$buildEntries(VehicleModServerConfig config) {
		List<ConfigEntry> entries = new ArrayList<>();

		entries.add(new ConfigEntry(
				tudursvehiclemod$toggleLabel("gui.tudursvehiclemod.server_config.parallel_hit_detection", config.parallelHitDetectionAcrossVehicles),
				"gui.tudursvehiclemod.server_config.parallel_hit_detection.tooltip",
				() -> config.parallelHitDetectionAcrossVehicles = !config.parallelHitDetectionAcrossVehicles));

		entries.add(new ConfigEntry(
				Component.translatable("gui.tudursvehiclemod.server_config.parallel_hit_detection_minimum", config.parallelHitDetectionMinimumVehicles),
				"gui.tudursvehiclemod.server_config.parallel_hit_detection_minimum.tooltip",
				// 1 through 20 in steps of 1 - the field's own doc frames this as "how many vehicles before parallel is worth it", so the practically relevant range is small and fine-grained throughout, not coarser at the high end the way some other settings here are.
				() -> config.parallelHitDetectionMinimumVehicles = config.parallelHitDetectionMinimumVehicles >= 20
						? 1
						: config.parallelHitDetectionMinimumVehicles + 1));

		entries.add(new ConfigEntry(
				tudursvehiclemod$toggleLabel("gui.tudursvehiclemod.server_config.destroyed_despawn_enabled", config.destroyedVehicleDespawnEnabled),
				"gui.tudursvehiclemod.server_config.destroyed_despawn_enabled.tooltip",
				() -> config.destroyedVehicleDespawnEnabled = !config.destroyedVehicleDespawnEnabled));

		entries.add(new ConfigEntry(
				Component.translatable("gui.tudursvehiclemod.server_config.destroyed_despawn_seconds", config.destroyedVehicleDespawnSeconds),
				"gui.tudursvehiclemod.server_config.destroyed_despawn_seconds.tooltip",
				// 30 seconds through 1800 (30 minutes) - fine steps (30s) up to 5 minutes (the default), coarser (5 minute) steps beyond it, since the exact value matters far less once it's already "quite a while".
				() -> {
					int next = config.destroyedVehicleDespawnSeconds < 300
							? config.destroyedVehicleDespawnSeconds + 30
							: config.destroyedVehicleDespawnSeconds + 300;
					config.destroyedVehicleDespawnSeconds = next > 1800 ? 30 : next;
				}));

		entries.add(new ConfigEntry(
				tudursvehiclemod$projectileChunkLimitLabel(config),
				"gui.tudursvehiclemod.server_config.projectile_chunk_limit.tooltip",
				// 0 (disabled) then 50 through 1000 in steps of 50 - 0 is called out as its own distinct, meaningful step (not merely "the bottom of a numeric range") since it disables the whole feature outright, per that field's own doc.
				() -> {
					int current = config.projectileForcedChunkLimit;
					if (current <= 0) {
						config.projectileForcedChunkLimit = 50;
					} else if (current >= 1000) {
						config.projectileForcedChunkLimit = 0;
					} else {
						config.projectileForcedChunkLimit = current + 50;
					}
				}));

		// The status effect difficulty (entity.status.StatusEffectDifficulty), cycled. A world with its own ("/tvm statuseffects world") ignores this one - shown in the label.
		entries.add(new ConfigEntry(
				Component.translatable(com.example.tudursvehiclemod.entity.status.StatusEffectSettings.hasWorldSettings()
								? "gui.tudursvehiclemod.server_config.status_effect_difficulty.world_override" : "gui.tudursvehiclemod.server_config.status_effect_difficulty",
						Component.translatable("gui.tudursvehiclemod.status_difficulty." + tudursvehiclemod$statusDifficulty(config).id())),
				"gui.tudursvehiclemod.server_config.status_effect_difficulty.tooltip",
				() -> config.statusEffects.difficulty = tudursvehiclemod$statusDifficulty(config).next().id()));

		entries.add(new ConfigEntry(
				tudursvehiclemod$toggleLabel("gui.tudursvehiclemod.server_config.auto_deploy_landing_gear", config.autoDeployLandingGear),
				"gui.tudursvehiclemod.server_config.auto_deploy_landing_gear.tooltip",
				() -> config.autoDeployLandingGear = !config.autoDeployLandingGear));

		entries.add(new ConfigEntry(
				tudursvehiclemod$toggleLabel("gui.tudursvehiclemod.server_config.aircraft_crash", config.aircraftCrashEnabled),
				"gui.tudursvehiclemod.server_config.aircraft_crash.tooltip",
				() -> config.aircraftCrashEnabled = !config.aircraftCrashEnabled));

		entries.add(new ConfigEntry(
				Component.translatable("gui.tudursvehiclemod.server_config.autopilot_collision_avoidance",
						Component.translatable(config.autopilotCollisionAvoidance ? "options.on" : "options.off")),
				"gui.tudursvehiclemod.server_config.autopilot_collision_avoidance.tooltip",
				() -> config.autopilotCollisionAvoidance = !config.autopilotCollisionAvoidance));

		entries.add(new ConfigEntry(
				Component.translatable("gui.tudursvehiclemod.server_config.far_vehicle_sync",
						Component.translatable(config.farVehicleSyncEnabled ? "options.on" : "options.off")),
				"gui.tudursvehiclemod.server_config.far_vehicle_sync.tooltip",
				() -> config.farVehicleSyncEnabled = !config.farVehicleSyncEnabled));

		entries.add(new ConfigEntry(
				Component.translatable("gui.tudursvehiclemod.server_config.far_vehicle_sync_distance", config.farVehicleSyncMaxDistance),
				"gui.tudursvehiclemod.server_config.far_vehicle_sync_distance.tooltip",
				() -> config.farVehicleSyncMaxDistance = config.farVehicleSyncMaxDistance >= 4096 ? 512
						: config.farVehicleSyncMaxDistance >= 2048 ? 4096
						: config.farVehicleSyncMaxDistance >= 1024 ? 2048
						: config.farVehicleSyncMaxDistance >= 512 ? 1024 : 512));

		entries.add(new ConfigEntry(
				tudursvehiclemod$multiplierLabel("gui.tudursvehiclemod.server_config.vehicle_speed_multiplier", config.vehicleSpeedMultiplier),
				"gui.tudursvehiclemod.server_config.vehicle_speed_multiplier.tooltip",
				() -> config.vehicleSpeedMultiplier = tudursvehiclemod$nextSpeedMultiplier(config.vehicleSpeedMultiplier)));

		// Per entity type (in place of the common one for that type); "Common" until one is chosen. An addon's types: in the file (Readme_cfg.md).
		for (String type : new String[] {"aircraft", "vtol", "helicopter", "car", "ship", "submarine"}) {
			String id = "tudursvehiclemod:" + type;
			Double own = tudursvehiclemod$typeSpeed(config, id);
			Component typeName = Component.translatable("entity.tudursvehiclemod." + type);
			Component label = own == null
					? Component.translatable("gui.tudursvehiclemod.server_config.vehicle_speed_multiplier_type.common", typeName)
					: Component.translatable("gui.tudursvehiclemod.server_config.vehicle_speed_multiplier_type", typeName, tudursvehiclemod$multiplierText(own));
			entries.add(new ConfigEntry(label,
					"gui.tudursvehiclemod.server_config.vehicle_speed_multiplier_type.tooltip",
					() -> tudursvehiclemod$cycleTypeSpeed(config, id)));
		}

		entries.add(new ConfigEntry(
				tudursvehiclemod$multiplierLabel("gui.tudursvehiclemod.server_config.weapon_damage_multiplier", config.weaponDamageMultiplier),
				"gui.tudursvehiclemod.server_config.weapon_damage_multiplier.tooltip",
				() -> config.weaponDamageMultiplier = tudursvehiclemod$nextMultiplier(config.weaponDamageMultiplier)));

		entries.add(new ConfigEntry(
				tudursvehiclemod$multiplierLabel("gui.tudursvehiclemod.server_config.explosion_blast_multiplier", config.explosionBlastMultiplier),
				"gui.tudursvehiclemod.server_config.explosion_blast_multiplier.tooltip",
				() -> config.explosionBlastMultiplier = tudursvehiclemod$nextMultiplier(config.explosionBlastMultiplier)));

		entries.add(new ConfigEntry(
				tudursvehiclemod$multiplierLabel("gui.tudursvehiclemod.server_config.explosion_block_multiplier", config.explosionBlockMultiplier),
				"gui.tudursvehiclemod.server_config.explosion_block_multiplier.tooltip",
				() -> config.explosionBlockMultiplier = tudursvehiclemod$nextMultiplier(config.explosionBlockMultiplier)));

		return entries;
	}

	/** The steps the multiplier buttons cycle through; any other value (set in the file) moves on to the next step above it. */
	private static final double[] MULTIPLIER_STEPS = {0.0, 0.25, 0.5, 0.75, 1.0, 1.25, 1.5, 2.0, 3.0, 5.0, 10.0};

	/** The vehicle speed multiplier's steps: the same without 0 (nothing could move). */
	private static double tudursvehiclemod$nextSpeedMultiplier(double current) {
		double next = tudursvehiclemod$nextMultiplier(current);
		return next > 0.0 ? next : MULTIPLIER_STEPS[1];
	}

	private static double tudursvehiclemod$nextMultiplier(double current) {
		for (double step : MULTIPLIER_STEPS) {
			if (step > current + 1.0E-6) {
				return step;
			}
		}
		return MULTIPLIER_STEPS[0];
	}

	/** The type's own speed multiplier in the config, under its full id or its short one ("aircraft"), or null (uses the common one). */
	private static Double tudursvehiclemod$typeSpeed(VehicleModServerConfig config, String id) {
		if (config.vehicleSpeedMultiplierByType == null) {
			return null;
		}
		for (java.util.Map.Entry<String, Double> entry : config.vehicleSpeedMultiplierByType.entrySet()) {
			if (entry.getValue() != null && com.example.tudursvehiclemod.entity.VehicleSpeedScaling.normalizeKey(entry.getKey()).equals(id)) {
				return entry.getValue();
			}
		}
		return null;
	}

	/** Common -> x0.25 -> ... -> x10 -> Common. */
	private static void tudursvehiclemod$cycleTypeSpeed(VehicleModServerConfig config, String id) {
		Double own = tudursvehiclemod$typeSpeed(config, id);
		if (config.vehicleSpeedMultiplierByType == null) {
			config.vehicleSpeedMultiplierByType = new java.util.LinkedHashMap<>();
		}
		config.vehicleSpeedMultiplierByType.keySet().removeIf(key -> com.example.tudursvehiclemod.entity.VehicleSpeedScaling.normalizeKey(key).equals(id));
		if (own == null) {
			config.vehicleSpeedMultiplierByType.put(id, MULTIPLIER_STEPS[1]);
			return;
		}
		double next = tudursvehiclemod$nextMultiplier(own);
		if (next > own) {
			config.vehicleSpeedMultiplierByType.put(id, next);
		}
		// Past the last step: back to the common one (no entry).
	}

	/** "x1.5", or the label's ".zero" text at 0 (what 0 means differs per setting). */
	private static Component tudursvehiclemod$multiplierLabel(String labelKey, double value) {
		if (!(value > 0.0)) {
			return Component.translatable(labelKey + ".zero");
		}
		return Component.translatable(labelKey, tudursvehiclemod$multiplierText(value));
	}

	private static String tudursvehiclemod$multiplierText(double value) {
		String number = value == Math.rint(value) ? String.format(java.util.Locale.ROOT, "%.1f", value)
				: String.format(java.util.Locale.ROOT, "%s", (float) value);
		return "x" + number;
	}

	/** The server config's status effect difficulty (making the block if a hand-edited file left it out). */
	private static com.example.tudursvehiclemod.entity.status.StatusEffectDifficulty tudursvehiclemod$statusDifficulty(VehicleModServerConfig config) {
		if (config.statusEffects == null) {
			config.statusEffects = new com.example.tudursvehiclemod.entity.status.StatusEffectSettings.Block();
		}
		com.example.tudursvehiclemod.entity.status.StatusEffectDifficulty difficulty = com.example.tudursvehiclemod.entity.status.StatusEffectDifficulty.byId(config.statusEffects.difficulty);
		return difficulty != null ? difficulty : com.example.tudursvehiclemod.entity.status.StatusEffectDifficulty.NORMAL;
	}

	/** Adds one row and returns the next row's own Y - identical pattern to ConfigMenuScreen's own tudursvehiclemod$addRow(), except this saves VehicleModServerConfig instead. */
	private int tudursvehiclemod$addRow(int centerX, int y, ConfigEntry entry) {
		int thisPage = this.page;
		Button button = Button.builder(entry.label(), pressed -> {
			entry.action().run();
			VehicleModServerConfig.get().save();
			if (this.minecraft != null) {
				this.minecraft.setScreen(new ServerConfigMenuScreen(thisPage));
			}
		}).bounds(centerX - BUTTON_WIDTH / 2, y, BUTTON_WIDTH, BUTTON_HEIGHT)
				.tooltip(Tooltip.create(Component.translatable(entry.tooltipKey())))
				.build();
		this.addRenderableWidget(button);
		return y + ROW_SPACING;
	}

	private static Component tudursvehiclemod$toggleLabel(String labelKey, boolean enabled) {
		return Component.translatable(labelKey, Component.translatable(enabled ? "options.on" : "options.off"));
	}

	/** Shows "Disabled" specifically at 0, rather than just the raw number - per that field's own doc, 0 is a distinct, meaningful state (the whole feature turned off), not merely the low end of a numeric range. */
	private static Component tudursvehiclemod$projectileChunkLimitLabel(VehicleModServerConfig config) {
		if (config.projectileForcedChunkLimit <= 0) {
			return Component.translatable("gui.tudursvehiclemod.server_config.projectile_chunk_limit.disabled");
		}
		return Component.translatable("gui.tudursvehiclemod.server_config.projectile_chunk_limit", config.projectileForcedChunkLimit);
	}
}
