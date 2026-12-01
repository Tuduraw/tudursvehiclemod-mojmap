package tvmtest;

import com.example.tudursvehiclemod.VehicleModServerConfig;
import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import com.example.tudursvehiclemod.entity.status.StatusEffectDifficulty;
import com.example.tudursvehiclemod.entity.status.StatusEffectSettings;
import com.example.tudursvehiclemod.entity.status.StatusEffectType;
import com.example.tudursvehiclemod.entity.status.StatusEffectValues;
import com.example.tudursvehiclemod.entity.status.VehicleStatusEffects;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/** /tvmtest status "<vehicle>": the status effects (entity.status), server side, on fresh vehicles at (3000, 2900), each case logged as "STATUS <case> ...":
 * <ul>
 * <li>rolls-&lt;difficulty&gt;: 2000 hits (a tenth of max health each - the full chance) per difficulty, counting what each causes, against the expected rates.</li>
 * <li>fire / flooding / leak: health and fuel lost over 10 s at each severity, against the per-second values.</li>
 * <li>autorepair: a severity 1 effect gone after its auto-repair time, a severity 3 one (never) still there.</li>
 * <li>damagex: a hit's damage with a severity 1 / 3 effect, against damageTakenMultiplier.</li>
 * <li>speed: the top speed with an engine failure / flooding, against the multipliers.</li>
 * <li>save: the saved form read back.</li>
 * <li>world: a world's own difficulty set, applied and reset.</li>
 * <li>repair-*: manual repairs by a fake player riding the vehicle with iron ingots (repairs()): all together at once (Normal), severity 3 left while moving, too few items (longest-lasting first), timed repairs (Hard) - each at its own time, a severity 3 one dropped when the vehicle moves, one added during a repair, a cancel, one getting worse during a repair - and Realistic.</li>
 * </ul>
 * Leaves the server config's difficulty as it found it. */
final class StatusTest {

	private StatusTest() {
	}

	private static AbstractVehicleEntity fresh(TvmTest t, ServerWorld world, Identifier id) {
		AbstractVehicleEntity v = t.spawn(world, id, new Vec3d(3000.5, TvmTest.GROUND_Y, 2900.5));
		TvmTest.fillFuel(v);
		return v;
	}

	static void run(TvmTest t, ServerWorld world, String vehicleId) {
		world.setChunkForced(3000 >> 4, 2900 >> 4, true);
		Identifier id = Identifier.of(vehicleId);
		VehicleModServerConfig config = VehicleModServerConfig.get();
		String savedDifficulty = config.statusEffects.difficulty;
		try {
			for (StatusEffectDifficulty difficulty : new StatusEffectDifficulty[]{StatusEffectDifficulty.CASUAL, StatusEffectDifficulty.EASY,
					StatusEffectDifficulty.NORMAL, StatusEffectDifficulty.HARD, StatusEffectDifficulty.REALISTIC}) {
				config.statusEffects.difficulty = difficulty.id();
				rolls(t, world, id, difficulty);
			}
			config.statusEffects.difficulty = StatusEffectDifficulty.NORMAL.id();
			StatusEffectValues values = StatusEffectSettings.values();
			AbstractVehicleEntity v = fresh(t, world, id);
			// Measured under Realistic (the same damage and leak values, but a light one doesn't go away within the 10 s).
			config.statusEffects.difficulty = StatusEffectDifficulty.REALISTIC.id();
			for (StatusEffectType type : new StatusEffectType[]{StatusEffectType.FIRE, StatusEffectType.FLOODING, StatusEffectType.FUEL_LEAK}) {
				if (!type.appliesTo(v)) {
					TvmTest.LOG.info("[tvmtest] STATUS {} not for this vehicle", type.id);
					continue;
				}
				for (int s = 1; s <= 3; s++) {
					v.discard();
					v = fresh(t, world, id);
					v.tudursvehiclemod$getStatusEffects().inflict(type, s, false);
					float health = v.getHealth();
					float fuel = v.getFuel();
					for (int i = 0; i < 200; i++) {
						step(v);
					}
					double expected = switch (type) {
						case FIRE -> values.fireDamagePerSecond[s - 1] * v.getMaxHealth() * 10;
						case FLOODING -> values.floodingDamagePerSecond[s - 1] * v.getMaxHealth() * 10;
						default -> values.fuelLeakPerSecond[s - 1] * v.getMaxFuel() * 10;
					};
					double lost = type == StatusEffectType.FUEL_LEAK ? fuel - v.getFuel() : health - v.getHealth();
					TvmTest.LOG.info("[tvmtest] STATUS {} sev{} lost10s={} expected={}", type.id, s, r(lost), r(expected));
				}
			}
			config.statusEffects.difficulty = StatusEffectDifficulty.NORMAL.id();
			// Auto repair.
			v.discard();
			v = fresh(t, world, id);
			v.tudursvehiclemod$getStatusEffects().inflict(StatusEffectType.ENGINE_FAILURE, 1, false);
			v.tudursvehiclemod$getStatusEffects().inflict(StatusEffectType.FIRE, 3, false);
			int seconds = values.autoRepairSeconds[0];
			for (int i = 0; i < seconds * 20 + 5; i++) {
				step(v);
				v.tudursvehiclemod$setHealth(v.getMaxHealth());
			}
			TvmTest.LOG.info("[tvmtest] STATUS autorepair after {}s: engine={} (expected 0) fire={} (expected 3, never) fireManualFlag={}", seconds,
					v.tudursvehiclemod$getStatusEffects().severityOf(StatusEffectType.ENGINE_FAILURE), v.tudursvehiclemod$getStatusEffects().severityOf(StatusEffectType.FIRE),
					VehicleStatusEffects.needsManualRepairFromBits(v.tudursvehiclemod$getStatusBits(), StatusEffectType.FIRE));
			// Damage multiplier.
			for (int s = 0; s <= 3; s++) {
				v.discard();
				v = fresh(t, world, id);
				// Past an aircraft's spawn grace (no damage for its first 60 ticks).
				for (int i = 0; i < 65; i++) {
					step(v);
				}
				if (s > 0) {
					v.tudursvehiclemod$getStatusEffects().inflict(StatusEffectType.ENGINE_FAILURE, s, false);
				}
				v.tudursvehiclemod$setHealth(v.getMaxHealth());
				config.statusEffects.difficulty = StatusEffectDifficulty.CASUAL.id();
				float before = v.getHealth();
				v.damage(world, world.getDamageSources().generic(), 10f);
				config.statusEffects.difficulty = StatusEffectDifficulty.NORMAL.id();
				double armor = v.getDefinition().armorDamageFactor();
				TvmTest.LOG.info("[tvmtest] STATUS damagex sev{} lost={} expected={}", s, r(before - v.getHealth()),
						r(Math.min(10 * armor, v.getDefinition().armorMaxDamage()) * (s == 0 ? 1.0 : values.damageTakenMultiplier[s - 1])));
			}
			// Engine failure: a pilot holding full throttle (and climb, for a helicopter/VTOL's lift) gets no further than engineMaxThrottle - 0 the engine stopped - with the top speed as it was; nobody aboard (a vehicle flying itself), the top speed is lowered by it instead.
			v.discard();
			v = fresh(t, world, id);
			TvmTest.fillFuel(v);
			step(v);
			float baseSpeed = v.tudursvehiclemod$getEffectiveMaxSpeed();
			RidingFakePlayer pilot = new RidingFakePlayer(world);
			boolean rode = pilot.startRiding(v, true, false);
			pilot.setPlayerInput(new net.minecraft.util.PlayerInput(true, false, false, false, true, false, false));
			for (int s = 0; s <= 3; s++) {
				v.tudursvehiclemod$getStatusEffects().clearAll();
				if (s > 0) {
					v.tudursvehiclemod$getStatusEffects().inflict(StatusEffectType.ENGINE_FAILURE, s, false);
				}
				// 6 s: within a light one's 10 s before it goes away by itself on Normal.
				for (int i = 0; i < 120; i++) {
					v.setSyncedThrottleInput(1f);
					v.tudursvehiclemod$setFuel(v.getMaxFuel());
					step(v);
					// Held where it is, undamaged: only the throttle is measured (an aircraft at full throttle would otherwise take off and come to grief).
					v.setPosition(3000.5, TvmTest.GROUND_Y + (v instanceof com.example.tudursvehiclemod.entity.HelicopterEntity || v instanceof com.example.tudursvehiclemod.entity.VtolEntity ? 20 : 0), 2900.5);
					v.setVelocity(Vec3d.ZERO);
					v.tudursvehiclemod$setHealth(v.getMaxHealth());
				}
				double cap = s == 0 ? 1.0 : values.engineMaxThrottle[s - 1];
				TvmTest.LOG.info("[tvmtest] STATUS throttle engine sev{} rode={} throttle={} cap={} stopped={} speedRatio={} | expected: throttle at most {} ({} for a helicopter's -1..1 lift), speedRatio 1",
						s, rode, r(v.getThrottle()), r(v.tudursvehiclemod$getEngineThrottleCap()), v.tudursvehiclemod$isEngineStopped(),
						r(v.tudursvehiclemod$getEffectiveMaxSpeed() / baseSpeed), r(cap), r(2 * cap - 1));
			}
			pilot.stopRiding();
			v.discard();
			v = fresh(t, world, id);
			TvmTest.fillFuel(v);
			step(v);
			for (int s = 1; s <= 3; s++) {
				v.tudursvehiclemod$getStatusEffects().clearAll();
				v.tudursvehiclemod$getStatusEffects().inflict(StatusEffectType.ENGINE_FAILURE, s, false);
				step(v);
				TvmTest.LOG.info("[tvmtest] STATUS speed engine-unpiloted sev{} ratio={} expected={}", s, r(v.tudursvehiclemod$getEffectiveMaxSpeed() / baseSpeed),
						r(Math.max(0.05, values.engineMaxThrottle[s - 1])));
			}
			if (StatusEffectType.FLOODING.appliesTo(v)) {
				v.tudursvehiclemod$getStatusEffects().clearAll();
				v.tudursvehiclemod$getStatusEffects().inflict(StatusEffectType.FLOODING, 2, false);
				v.tudursvehiclemod$getStatusEffects().inflict(StatusEffectType.ENGINE_FAILURE, 1, false);
				step(v);
				TvmTest.LOG.info("[tvmtest] STATUS speed flooding2+engine1-unpiloted ratio={} expected={}", r(v.tudursvehiclemod$getEffectiveMaxSpeed() / baseSpeed),
						r(values.floodingSpeedMultiplier[1] * values.engineMaxThrottle[0]));
			}
			// Save / load.
			v.tudursvehiclemod$getStatusEffects().clearAll();
			v.tudursvehiclemod$getStatusEffects().inflict(StatusEffectType.FIRE, 2, false);
			String saved = v.tudursvehiclemod$getStatusEffects().save();
			AbstractVehicleEntity copy = fresh(t, world, id);
			copy.tudursvehiclemod$getStatusEffects().load(saved);
			TvmTest.LOG.info("[tvmtest] STATUS save '{}' -> fire={}", saved, copy.tudursvehiclemod$getStatusEffects().severityOf(StatusEffectType.FIRE));
			copy.discard();
			v.discard();
			// A world's own difficulty.
			config.statusEffects.difficulty = StatusEffectDifficulty.NORMAL.id();
			java.nio.file.Path file = StatusEffectSettings.setWorldDifficulty(StatusEffectDifficulty.CASUAL);
			TvmTest.LOG.info("[tvmtest] STATUS world set casual: file={} exists={} difficulty={} hasWorld={}", file, file != null && java.nio.file.Files.exists(file),
					StatusEffectSettings.difficulty().id(), StatusEffectSettings.hasWorldSettings());
			boolean reloaded = StatusEffectSettings.reloadWorld();
			TvmTest.LOG.info("[tvmtest] STATUS world reload: has={} difficulty={}", reloaded, StatusEffectSettings.difficulty().id());
			StatusEffectSettings.resetWorld();
			TvmTest.LOG.info("[tvmtest] STATUS world reset: difficulty={} hasWorld={} fileExists={}", StatusEffectSettings.difficulty().id(),
					StatusEffectSettings.hasWorldSettings(), file != null && java.nio.file.Files.exists(file));
			repairs(t, world, id, config);
		} finally {
			config.statusEffects.difficulty = savedDifficulty;
		}
	}

	/** /tvmtest statusinflict <player> <type> <severity>: gives the vehicle the player is in that status effect, with the players told (as a hit would). */
	static void inflictOn(ServerWorld world, String playerName, String typeId, int severity) {
		net.minecraft.server.network.ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(playerName);
		StatusEffectType type = StatusEffectType.byId(typeId);
		if (player == null || type == null || !(player.getVehicle() instanceof AbstractVehicleEntity vehicle)) {
			TvmTest.LOG.info("[tvmtest] STATUS inflict failed: player={} type={} vehicle={}", player, type, player == null ? null : player.getVehicle());
			return;
		}
		vehicle.tudursvehiclemod$getStatusEffects().inflict(type, severity, true);
		TvmTest.LOG.info("[tvmtest] STATUS inflicted {} {} on {}", type.id, severity, vehicle.getDefinition().model());
	}

	/** 2000 full-chance hits, each on a vehicle without effects: how often each kind at each severity comes out. */
	private static void rolls(TvmTest t, ServerWorld world, Identifier id, StatusEffectDifficulty difficulty) {
		AbstractVehicleEntity v = fresh(t, world, id);
		StatusEffectValues values = StatusEffectSettings.values();
		Map<StatusEffectType, int[]> counts = new EnumMap<>(StatusEffectType.class);
		int hits = 2000;
		for (int i = 0; i < hits; i++) {
			v.tudursvehiclemod$getStatusEffects().clearAll();
			v.tudursvehiclemod$getStatusEffects().onHit(world, v.getMaxHealth() * 0.1f);
			for (StatusEffectType type : StatusEffectType.values()) {
				int s = v.tudursvehiclemod$getStatusEffects().severityOf(type);
				if (s > 0) {
					counts.computeIfAbsent(type, k -> new int[3])[s - 1]++;
				}
			}
		}
		StringBuilder sb = new StringBuilder();
		for (StatusEffectType type : StatusEffectType.values()) {
			int[] c = counts.getOrDefault(type, new int[3]);
			// Expected: severity 3 at its chance; 2 when 3 missed; 1 when both missed.
			double p3 = values.chance(type, 3);
			double p2 = (1 - p3) * values.chance(type, 2);
			double p1 = (1 - p3) * (1 - values.chance(type, 2)) * values.chance(type, 1);
			boolean applies = type.appliesTo(v);
			sb.append(type.id).append("=").append(c[0]).append("/").append(c[1]).append("/").append(c[2])
					.append(" (exp ").append(applies ? Math.round(p1 * hits) + "/" + Math.round(p2 * hits) + "/" + Math.round(p3 * hits) : "n/a").append(") ");
		}
		TvmTest.LOG.info("[tvmtest] STATUS rolls-{} {} autoRepair={}", difficulty.id(), sb, java.util.Arrays.toString(values.autoRepairSeconds));
		v.discard();
	}

	// ------------------------------------------------------------------ manual repairs

	private static final StatusEffectType FIRE = StatusEffectType.FIRE;
	private static final StatusEffectType ENGINE = StatusEffectType.ENGINE_FAILURE;

	/** The third kind for the repair cases: a fuel leak (anything with fuel), else flooding. */
	private static StatusEffectType third(AbstractVehicleEntity v) {
		return StatusEffectType.FUEL_LEAK.appliesTo(v) ? StatusEffectType.FUEL_LEAK : StatusEffectType.FLOODING;
	}

	private static void repairs(TvmTest t, ServerWorld world, Identifier id, VehicleModServerConfig config) {
		// Normal: everything at once.
		config.statusEffects.difficulty = StatusEffectDifficulty.NORMAL.id();
		Rig r = new Rig(t, world, id, 10);
		StatusEffectType third = third(r.v);
		r.fx().inflict(FIRE, 1, false);
		r.fx().inflict(ENGINE, 2, false);
		r.fx().inflict(third, 3, false);
		r.still(2);
		r.press();
		r.log("repair-normal-still", "all 0, iron 4");
		r.discard();

		r = new Rig(t, world, id, 10);
		r.fx().inflict(FIRE, 1, false);
		r.fx().inflict(ENGINE, 2, false);
		r.fx().inflict(third, 3, false);
		r.move(3);
		r.press();
		r.log("repair-normal-moving", "fire 0 engine 0 " + third.id + " 3, iron 7");
		r.still(3);
		r.press();
		r.log("repair-normal-then-stopped", "all 0, iron 4");
		r.discard();

		// Too few items: the one with the most auto-repair time left first (a light one caused later beats a serious one about to go away).
		r = new Rig(t, world, id, 2);
		r.fx().inflict(ENGINE, 2, false);
		r.still(300);
		r.fx().inflict(FIRE, 1, false);
		r.still(2);
		r.press();
		r.log("repair-priority-time", "fire 0 (10s left, 1 iron) engine 2 (5s left, needs 2 - only 1 left), iron 1");
		r.discard();

		r = new Rig(t, world, id, 3);
		r.fx().inflict(FIRE, 1, false);
		r.fx().inflict(third, 3, false);
		r.still(2);
		r.press();
		r.log("repair-priority-never", "fire 1 " + third.id + " 0 (never repairs itself: first), iron 0");
		r.press();
		r.log("repair-no-item", "fire 1 (nothing left to pay), iron 0");
		r.discard();

		// Hard: timed, each at its own time.
		config.statusEffects.difficulty = StatusEffectDifficulty.HARD.id();
		r = new Rig(t, world, id, 10);
		r.fx().inflict(FIRE, 1, false);
		r.fx().inflict(ENGINE, 2, false);
		r.fx().inflict(third, 3, false);
		r.still(2);
		r.press();
		r.still(1);
		r.log("repair-hard-t1", "all still on, repairing=" + Integer.toBinaryString((1 << FIRE.ordinal()) | (1 << ENGINE.ordinal()) | (1 << third.ordinal())) + ", iron 10");
		r.still(58);
		r.log("repair-hard-t59", "fire 1 engine 2 " + third.id + " 3");
		r.still(2);
		r.log("repair-hard-t61", "fire 0, iron 9");
		r.still(60);
		r.log("repair-hard-t121", "engine 0, iron 7");
		r.still(80);
		r.log("repair-hard-t201", "all 0, iron 4, repairing=0");
		r.discard();

		r = new Rig(t, world, id, 10);
		r.fx().inflict(FIRE, 1, false);
		r.fx().inflict(third, 3, false);
		r.still(2);
		r.press();
		r.still(20);
		r.move(45);
		r.log("repair-hard-moved", "fire 0 " + third.id + " 3 (dropped when it moved), iron 9");
		r.discard();

		r = new Rig(t, world, id, 10);
		r.fx().inflict(FIRE, 1, false);
		r.still(2);
		r.press();
		r.still(20);
		r.fx().inflict(ENGINE, 2, false);
		r.press();
		r.still(41);
		r.log("repair-hard-added-t61", "fire 0 engine 2 (joined at 20, needs 6s), iron 9");
		r.still(80);
		r.log("repair-hard-added-t141", "engine 0, iron 7");
		r.discard();

		r = new Rig(t, world, id, 10);
		r.fx().inflict(FIRE, 1, false);
		r.fx().inflict(ENGINE, 2, false);
		r.still(2);
		r.press();
		r.still(20);
		r.press();
		r.still(80);
		r.log("repair-hard-cancel", "fire 1 engine 2 (cancelled), repairing=0, iron 10");
		r.discard();

		r = new Rig(t, world, id, 10);
		r.fx().inflict(FIRE, 1, false);
		r.still(2);
		r.press();
		r.still(20);
		r.fx().inflict(FIRE, 2, false);
		r.still(41);
		r.log("repair-hard-worse-t61", "fire 2 (got worse: now 6s)");
		r.still(60);
		r.log("repair-hard-worse-t121", "fire 0, iron 8 (a serious one's 2)");
		r.discard();

		// Realistic: nothing goes away by itself, repairs as Hard.
		config.statusEffects.difficulty = StatusEffectDifficulty.REALISTIC.id();
		r = new Rig(t, world, id, 10);
		r.fx().inflict(FIRE, 1, false);
		r.still(400);
		r.log("repair-realistic-20s", "fire 1 (no auto repair)");
		r.press();
		r.still(61);
		r.log("repair-realistic-repaired", "fire 0, iron 9");
		r.discard();
		config.statusEffects.difficulty = StatusEffectDifficulty.NORMAL.id();
	}

	/** A fresh vehicle with a fake player riding it, carrying iron ingots. */
	private static final class Rig {
		final AbstractVehicleEntity v;
		final RidingFakePlayer player;

		Rig(TvmTest t, ServerWorld world, Identifier id, int iron) {
			this.v = fresh(t, world, id);
			// Past an aircraft's spawn grace, and settled on the ground.
			for (int i = 0; i < 65; i++) {
				step(this.v);
			}
			this.player = new RidingFakePlayer(world);
			this.player.refreshPositionAndAngles(this.v.getX(), this.v.getY(), this.v.getZ(), 0f, 0f);
			this.player.getInventory().clear();
			if (iron > 0) {
				this.player.getInventory().insertStack(new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_INGOT, iron));
			}
			boolean rode = this.player.startRiding(this.v, true, false);
			TvmTest.LOG.info("[tvmtest] STATUS rig {} rode={} vehicle={}", id, rode, this.player.getVehicle() == this.v);
		}

		VehicleStatusEffects fx() {
			return this.v.tudursvehiclemod$getStatusEffects();
		}

		void press() {
			this.fx().requestManualRepair(this.player);
		}

		void still(int n) {
			for (int i = 0; i < n; i++) {
				this.tick();
			}
		}

		/** n ticks moving 0.3 blocks a tick along +X. */
		void move(int n) {
			for (int i = 0; i < n; i++) {
				this.v.setPosition(this.v.getX() + 0.3, this.v.getY(), this.v.getZ());
				this.tick();
			}
		}

		private void tick() {
			step(this.v);
			// Keep the fire from wearing the vehicle down over the long cases.
			this.v.tudursvehiclemod$setHealth(this.v.getMaxHealth());
		}

		void log(String name, String expected) {
			StringBuilder sb = new StringBuilder();
			for (StatusEffectType type : StatusEffectType.values()) {
				int s = this.fx().severityOf(type);
				if (s > 0 || type == FIRE || type == ENGINE) {
					sb.append(type.id).append('=').append(s).append(' ');
				}
			}
			TvmTest.LOG.info("[tvmtest] STATUS {} {}iron={} repairing={} progress={} riding={} | expected: {}", name, sb,
					this.player.getInventory().count(net.minecraft.item.Items.IRON_INGOT), Integer.toBinaryString(this.v.tudursvehiclemod$getStatusRepairingBits()),
					r(this.v.tudursvehiclemod$getStatusRepairProgress()), this.player.getVehicle() == this.v, expected);
		}

		void discard() {
			this.player.stopRiding();
			this.v.discard();
		}
	}

	/** A player that isn't connected (nor in the world), but can ride - Fabric's own FakePlayer refuses to ride anything. Packets to it go nowhere (Fabric's fake network handler). */
	static final class RidingFakePlayer extends net.minecraft.server.network.ServerPlayerEntity {
		RidingFakePlayer(ServerWorld world) {
			super(world.getServer(), world, new com.mojang.authlib.GameProfile(java.util.UUID.randomUUID(), "tvmrepair"), net.minecraft.network.packet.c2s.common.SyncedClientOptions.createDefault());
			this.networkHandler = new net.fabricmc.fabric.impl.event.interaction.FakePlayerNetworkHandler(this);
		}

		@Override
		public void tick() {
		}
	}

	/** One tick, as the world would run it (which counts its age first - tick() alone doesn't). */
	private static void step(AbstractVehicleEntity v) {
		v.age++;
		v.tick();
	}

	private static double r(double d) {
		return Math.round(d * 1000) / 1000.0;
	}
}
