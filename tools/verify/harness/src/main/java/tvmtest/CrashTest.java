package tvmtest;

import com.example.tudursvehiclemod.VehicleModServerConfig;
import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import com.example.tudursvehiclemod.entity.AircraftEntity;
import com.example.tudursvehiclemod.entity.status.StatusEffectDifficulty;
import com.example.tudursvehiclemod.entity.status.StatusEffectType;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;

/** Server-side checks of aircraft crashes and belly landings (AircraftEntity), on fresh vehicles at (3100, 2900), each line "CRASH <case> ... | expected: ...".
 *
 * <ul>
 * <li>/tvmtest crash "&lt;aircraft id&gt;": destroyed by a hit far beyond its health (crashes), by a small one (doesn't - until 20% more damage has added up), at a direct-crash chance of 1, on the ground (never), with crashes off; then each crash pattern from high up: how fast it falls, how it turns, where it comes down (CRASH_IMPACTED).</li>
 * <li>/tvmtest belly "&lt;aircraft id&gt;": a player (a fake one, riding as pilot) setting down from a few blocks up with the gear up (belly landing: damage, the status effect, no nose-up), with it down, with autoDeployLandingGear on, with nobody aboard; then the belly landing repaired by hand (the gear comes down).</li>
 * </ul>
 * The server config's crash, gear and difficulty settings are put back afterwards. */
final class CrashTest {

	private static final double X = 3100.5;
	private static final double Z = 2900.5;

	private CrashTest() {
	}

	private static void forceChunks(ServerWorld world) {
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				world.setChunkForced(((int) X >> 4) + dx, ((int) Z >> 4) + dz, true);
			}
		}
	}

	/** A fresh aircraft at height above the ground, held there through its spawn grace (65 ticks). */
	private static AircraftEntity fresh(TvmTest t, ServerWorld world, Identifier id, double height, boolean gearUp, StatusTest.RidingFakePlayer pilot) {
		AbstractVehicleEntity spawned = t.spawn(world, id, new Vec3d(X, TvmTest.GROUND_Y + height, Z));
		TvmTest.fillFuel(spawned);
		if (!(spawned instanceof AircraftEntity aircraft)) {
			throw new IllegalArgumentException(id + " is not an aircraft");
		}
		if (gearUp) {
			aircraft.tudursvehiclemod$setGearDeployed(false);
		}
		if (pilot != null) {
			pilot.refreshPositionAndAngles(aircraft.getX(), aircraft.getY(), aircraft.getZ(), 0f, 0f);
			pilot.startRiding(aircraft, true, false);
		}
		for (int i = 0; i < 65; i++) {
			step(aircraft);
			aircraft.setPosition(X, TvmTest.GROUND_Y + height, Z);
			aircraft.setVelocity(Vec3d.ZERO);
		}
		return aircraft;
	}

	/** Health brought down to left first (the sample's armor caps a single hit), then a hit of left + beyond. */
	private static void finish(ServerWorld world, AircraftEntity a, float left, float beyond) {
		a.tudursvehiclemod$setHealth(left);
		a.damage(world, world.getDamageSources().generic(), left + beyond);
	}

	static void run(TvmTest t, ServerWorld world, String vehicleId) {
		forceChunks(world);
		Identifier id = Identifier.of(vehicleId);
		VehicleModServerConfig config = VehicleModServerConfig.get();
		boolean savedEnabled = config.aircraftCrashEnabled;
		double savedChance = config.aircraftDirectCrashChance;
		double savedFraction = config.aircraftCrashDamageFraction;
		try {
			config.aircraftCrashEnabled = true;
			config.aircraftCrashDamageFraction = 0.2;

			config.aircraftDirectCrashChance = 0.0;
			AircraftEntity a = fresh(t, world, id, 60, false, null);
			float max = a.getMaxHealth();
			finish(world, a, max * 0.1f, max * 0.3f);
			log("overkill", a, "destroyed, crashed (pattern 1-4): the hit went 30% of max health beyond");
			a.discard();

			a = fresh(t, world, id, 60, false, null);
			finish(world, a, max * 0.1f, max * 0.05f);
			log("small", a, "destroyed, not crashed");
			boolean took = a.damage(world, world.getDamageSources().generic(), max * 0.1f);
			log("small+10%", a, "took=" + took + " (expected true), not crashed");
			a.damage(world, world.getDamageSources().generic(), max * 0.15f);
			log("small+25%", a, "crashed (25% >= 20%)");
			a.discard();

			config.aircraftDirectCrashChance = 1.0;
			a = fresh(t, world, id, 60, false, null);
			finish(world, a, max * 0.1f, 1f);
			log("chance1", a, "crashed");
			a.discard();

			config.aircraftDirectCrashChance = 1.0;
			a = fresh(t, world, id, 3, false, null);
			touchDown(a);
			a.tudursvehiclemod$setHealth(max);
			finish(world, a, max * 0.1f, max * 0.3f);
			boolean groundTook = a.damage(world, world.getDamageSources().generic(), max * 0.3f);
			log("ground", a, "destroyed, not crashed (on the ground, even at a direct-crash chance of 1), wreck took=" + groundTook + " (expected false)");
			a.discard();

			config.aircraftCrashEnabled = false;
			a = fresh(t, world, id, 60, false, null);
			finish(world, a, max * 0.1f, max * 0.3f);
			boolean offTook = a.damage(world, world.getDamageSources().generic(), max * 0.3f);
			log("disabled", a, "destroyed, not crashed, wreck took=" + offTook + " (expected false)");
			a.discard();
			config.aircraftCrashEnabled = true;

			// Each pattern from 80 blocks up.
			config.aircraftDirectCrashChance = 0.0;
			String[] names = {"", "vertical", "spin", "rolldive", "exploded"};
			for (int pattern = AircraftEntity.CRASH_VERTICAL; pattern <= AircraftEntity.CRASH_EXPLODED; pattern++) {
				a = fresh(t, world, id, 80, false, null);
				a.setVelocity(new Vec3d(0, 0, 1.5));
				a.tudursvehiclemod$forceDestroy(world);
				a.tudursvehiclemod$beginCrash(world, pattern);
				double startY = a.getY();
				double startX = a.getX();
				double startZ = a.getZ();
				double maxFall = 0;
				double turnedYaw = 0;
				double turnedRoll = 0;
				float minPitch = 90f;
				float lastYaw = a.getYaw();
				float lastRoll = a.getRoll();
				int ticks = 0;
				while (ticks < 400 && a.tudursvehiclemod$getCrashPattern() != AircraftEntity.CRASH_IMPACTED) {
					step(a);
					ticks++;
					maxFall = Math.max(maxFall, -a.getVelocity().y);
					turnedYaw += Math.abs(MathHelper.wrapDegrees(a.getYaw() - lastYaw));
					turnedRoll += Math.abs(MathHelper.wrapDegrees(a.getRoll() - lastRoll));
					minPitch = Math.min(minPitch, a.getPitch());
					lastYaw = a.getYaw();
					lastRoll = a.getRoll();
				}
				double horizontal = Math.hypot(a.getX() - startX, a.getZ() - startZ);
				TvmTest.LOG.info("[tvmtest] CRASH pattern-{} impactedAfter={} ticks state={} fell={} maxFallSpeed={} horizontal={} turnedYaw={} turnedRoll={} minPitch={} onGround={}",
						names[pattern], ticks, a.tudursvehiclemod$getCrashPattern(), r(startY - a.getY()), r(maxFall), r(horizontal), r(turnedYaw), r(turnedRoll), r(minPitch), a.isOnGround());
				// Come down: lies there.
				double restX = a.getX();
				for (int i = 0; i < 40; i++) {
					step(a);
				}
				TvmTest.LOG.info("[tvmtest] CRASH pattern-{}-rest moved={} state={}", names[pattern], r(Math.abs(a.getX() - restX)), a.tudursvehiclemod$getCrashPattern());
				a.discard();
			}
		} catch (RuntimeException e) {
			TvmTest.LOG.error("[tvmtest] CRASH failed", e);
		} finally {
			config.aircraftCrashEnabled = savedEnabled;
			config.aircraftDirectCrashChance = savedChance;
			config.aircraftCrashDamageFraction = savedFraction;
		}
		TvmTest.LOG.info("[tvmtest] CRASH done");
	}

	static void belly(TvmTest t, ServerWorld world, String vehicleId) {
		forceChunks(world);
		Identifier id = Identifier.of(vehicleId);
		autoOffset(id);
		VehicleModServerConfig config = VehicleModServerConfig.get();
		boolean savedAuto = config.autoDeployLandingGear;
		String savedDifficulty = config.statusEffects.difficulty;
		try {
			config.autoDeployLandingGear = false;
			config.statusEffects.difficulty = StatusEffectDifficulty.NORMAL.id();

			StatusTest.RidingFakePlayer pilot = new StatusTest.RidingFakePlayer(world);
			AircraftEntity a = fresh(t, world, id, 3, true, pilot);
			TvmTest.LOG.info("[tvmtest] CRASH belly-setup pilot={} gearProgress={} hasGearPart={}", a.getControllingPassenger() == pilot, r(a.getLandingGearProgress()), a.tudursvehiclemod$hasLandingGearPart());
			AircraftEntity gearUp = a;
			float before = a.getHealth();
			touchDown(a);
			logBelly("belly-gear-up", a, before, "belly=3, lost about 10% + 15% x speed, gear still up, groundPitch 0");
			// The repair, by hand: Normal repairs at once; a critical one costs 3 items.
			pilot.getInventory().insertStack(new net.minecraft.item.ItemStack(net.minecraft.item.Items.IRON_INGOT, 3));
			for (int i = 0; i < 30; i++) {
				step(a);
			}
			gearUp.tudursvehiclemod$getStatusEffects().requestManualRepair(pilot);
			step(a);
			TvmTest.LOG.info("[tvmtest] CRASH belly-repaired belly={} gearDeployed={} iron={} | expected: belly=0, gear down, iron 0",
					a.tudursvehiclemod$getStatusEffects().severityOf(StatusEffectType.BELLY_LANDING), a.isGearDeployed(), pilot.getInventory().count(net.minecraft.item.Items.IRON_INGOT));
			pilot.stopRiding();
			a.discard();

			// The belly landing offset (0.8 for this run): lower by it on the belly, the box staying on the ground; gear locked; back up as the repaired gear comes down.
			com.example.tudursvehiclemod.asset.BellyLandingOffsets.setExplicit(java.util.Map.of(id, 0.8f));
			a = fresh(t, world, id, 3, false, null);
			touchDown(a);
			a.tudursvehiclemod$setGearDeployed(false);
			for (int i = 0; i < 60; i++) {
				step(a);
			}
			double restY = a.getY();
			double restBox = a.getBoundingBox().minY;
			TvmTest.LOG.info("[tvmtest] CRASH offset-gear-up y={} boxMinY={} applied={} gearProgress={} | expected: applied 0 (gear up on the ground without a belly landing: as before)",
					r(restY), r(restBox), r(a.tudursvehiclemod$getAppliedBellyOffset()), r(a.getLandingGearProgress()));
			a.tudursvehiclemod$getStatusEffects().inflict(StatusEffectType.BELLY_LANDING, 3, false);
			for (int i = 0; i < 5; i++) {
				step(a);
			}
			a.toggleLandingGear();
			step(a);
			TvmTest.LOG.info("[tvmtest] CRASH offset-belly drop={} boxMinY={} (moved {}) applied={} gearDeployed={} onGround={} | expected: drop 0.8, box unmoved, gear still up (locked)",
					r(restY - a.getY()), r(a.getBoundingBox().minY), r(a.getBoundingBox().minY - restBox), r(a.tudursvehiclemod$getAppliedBellyOffset()), a.isGearDeployed(), a.isOnGround());
			a.tudursvehiclemod$getStatusEffects().inflict(StatusEffectType.BELLY_LANDING, 0, false);
			a.tudursvehiclemod$setGearDeployed(true);
			double midDrop = 0;
			for (int i = 0; i < 200 && a.getLandingGearProgress() > 0f; i++) {
				step(a);
				if (i == 10) {
					midDrop = restY - a.getY();
				}
			}
			for (int i = 0; i < 5; i++) {
				step(a);
			}
			TvmTest.LOG.info("[tvmtest] CRASH offset-repaired dropAt10={} dropAfter={} boxMinY={} (moved {}) applied={} | expected: rising with the gear (between 0 and 0.8 at 10), back to 0 after, box unmoved",
					r(midDrop), r(restY - a.getY()), r(a.getBoundingBox().minY), r(a.getBoundingBox().minY - restBox), r(a.tudursvehiclemod$getAppliedBellyOffset()));
			a.discard();
			com.example.tudursvehiclemod.asset.BellyLandingOffsets.setExplicit(java.util.Map.of());

			pilot = new StatusTest.RidingFakePlayer(world);
			a = fresh(t, world, id, 3, false, pilot);
			before = a.getHealth();
			touchDown(a);
			logBelly("belly-gear-down", a, before, "belly=0, no damage from it");
			pilot.stopRiding();
			a.discard();

			config.autoDeployLandingGear = true;
			pilot = new StatusTest.RidingFakePlayer(world);
			a = fresh(t, world, id, 3, true, pilot);
			before = a.getHealth();
			touchDown(a);
			logBelly("belly-autodeploy", a, before, "belly=0, gear lowered itself");
			pilot.stopRiding();
			a.discard();
			config.autoDeployLandingGear = false;

			a = fresh(t, world, id, 3, true, null);
			before = a.getHealth();
			touchDown(a);
			logBelly("belly-unpiloted", a, before, "belly=0, gear lowered itself (nobody flies it)");
			a.discard();
		} catch (RuntimeException e) {
			TvmTest.LOG.error("[tvmtest] CRASH belly failed", e);
		} finally {
			config.autoDeployLandingGear = savedAuto;
			config.statusEffects.difficulty = savedDifficulty;
		}
		TvmTest.LOG.info("[tvmtest] CRASH belly done");
	}

	/** /tvmtest airmount &lt;player&gt; &lt;vehicle&gt; &lt;height&gt;: puts the player in a fresh aircraft that many blocks up at (3100, 2900) - the first 3 s it is held level and sinks only slowly (its spawn grace). */
	/** The belly landing offset worked out from the landing gear parts, and its generated file: as loaded; with a vehicle-file value (recorded as json); without it again (worked out again); hand-edited (kept); hand-edited for other gear parts (worked out again). */
	private static void autoOffset(Identifier id) {
		java.util.function.Supplier<String> file = () -> {
			java.nio.file.Path root = com.example.tudursvehiclemod.asset.AddonPaths.getAddonsRoot();
			String name = id.getPath() + ".belly-landing-offset.txt";
			for (java.nio.file.Path dir : java.util.List.of(root, root.resolveSibling("tudursvehiclemod-generated-cache"))) {
				if (!java.nio.file.Files.isDirectory(dir)) {
					continue;
				}
				try (var walk = java.nio.file.Files.walk(dir)) {
					java.nio.file.Path found = walk.filter(f -> f.getFileName().toString().equals(name) && f.toString().contains("/" + id.getNamespace() + "/vehicles/")).findFirst().orElse(null);
					if (found != null) {
						return dir.relativize(found) + " :: " + java.nio.file.Files.readString(found).replace("\n", " | ");
					}
				} catch (java.io.IOException e) {
					return "error " + e;
				}
			}
			return "(no file)";
		};
		TvmTest.LOG.info("[tvmtest] CRASH offset-auto loaded={} file={}", com.example.tudursvehiclemod.asset.BellyLandingOffsets.of(id), file.get());
		com.example.tudursvehiclemod.asset.BellyLandingOffsets.setExplicit(java.util.Map.of(id, 0.5f));
		TvmTest.LOG.info("[tvmtest] CRASH offset-auto json0.5={} file={}", com.example.tudursvehiclemod.asset.BellyLandingOffsets.of(id), file.get());
		com.example.tudursvehiclemod.asset.BellyLandingOffsets.setExplicit(java.util.Map.of(id, 0f));
		TvmTest.LOG.info("[tvmtest] CRASH offset-auto json0={} file={}", com.example.tudursvehiclemod.asset.BellyLandingOffsets.of(id), file.get());
		com.example.tudursvehiclemod.asset.BellyLandingOffsets.setExplicit(java.util.Map.of());
		TvmTest.LOG.info("[tvmtest] CRASH offset-auto removed={} file={}", com.example.tudursvehiclemod.asset.BellyLandingOffsets.of(id), file.get());
		try {
			java.nio.file.Path root = com.example.tudursvehiclemod.asset.AddonPaths.getAddonsRoot();
			java.nio.file.Path path = root.resolve(file.get().split(" :: ")[0]);
			if (!java.nio.file.Files.isRegularFile(path)) {
				path = root.resolveSibling("tudursvehiclemod-generated-cache").resolve(file.get().split(" :: ")[0]);
			}
			String original = java.nio.file.Files.readString(path);
			java.nio.file.Files.writeString(path, original.replaceAll("offset [0-9.]+", "offset 0.3"));
			com.example.tudursvehiclemod.asset.BellyLandingOffsets.clearResolved();
			TvmTest.LOG.info("[tvmtest] CRASH offset-auto handEdited={} (expected 0.3)", com.example.tudursvehiclemod.asset.BellyLandingOffsets.of(id));
			java.nio.file.Files.writeString(path, original.replaceAll("offset [0-9.]+", "offset 0.3").replaceAll("gear .*", "gear \\$other"));
			com.example.tudursvehiclemod.asset.BellyLandingOffsets.clearResolved();
			TvmTest.LOG.info("[tvmtest] CRASH offset-auto otherGear={} file={} (expected worked out again)", com.example.tudursvehiclemod.asset.BellyLandingOffsets.of(id), file.get());
		} catch (java.io.IOException | RuntimeException e) {
			TvmTest.LOG.error("[tvmtest] CRASH offset-auto failed", e);
		}
		TvmTest.LOG.info("[tvmtest] CRASH offset-auto | expected: loaded = removed = otherGear = the parts value (source parts), json0.5 0.5 (source json), json0 0 (source json)");
	}

	static void airMount(TvmTest t, ServerWorld world, String playerName, String vehicleId, double height) {
		forceChunks(world);
		net.minecraft.server.network.ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(playerName);
		if (player == null) {
			return;
		}
		if (player.getVehicle() != null) {
			net.minecraft.entity.Entity old = player.getVehicle();
			player.stopRiding();
			old.discard();
		}
		player.teleport(world, X, TvmTest.GROUND_Y + height, Z, java.util.Set.of(), 0f, 0f, true);
		AbstractVehicleEntity v = t.spawn(world, Identifier.of(vehicleId), new Vec3d(X, TvmTest.GROUND_Y + height, Z));
		TvmTest.fillFuel(v);
		player.startRiding(v, true, true);
		TvmTest.LOG.info("[tvmtest] CRASH airmount {} y={} riding={}", vehicleId, r(v.getY()), player.getVehicle() == v);
	}

	/** /tvmtest gear &lt;player&gt; &lt;up|down&gt;: sets the gear of the vehicle the player rides (as the gear key would, but also while belly-landed). */
	static void gearOn(ServerWorld world, String playerName, boolean up) {
		net.minecraft.server.network.ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(playerName);
		if (player != null && player.getVehicle() instanceof AbstractVehicleEntity v) {
			v.tudursvehiclemod$setGearDeployed(!up);
		}
	}

	/** /tvmtest crashon &lt;player&gt; &lt;pattern&gt;: destroys the aircraft the player rides and sends it into that crash (1-4; 0 at random) - for watching one from the pilot's seat. */
	static void crashOn(ServerWorld world, String playerName, int pattern) {
		net.minecraft.server.network.ServerPlayerEntity player = world.getServer().getPlayerManager().getPlayer(playerName);
		if (player == null || !(player.getVehicle() instanceof AircraftEntity aircraft)) {
			TvmTest.LOG.info("[tvmtest] CRASH crashon failed: player={} vehicle={}", player, player == null ? null : player.getVehicle());
			return;
		}
		aircraft.tudursvehiclemod$forceDestroy(world);
		aircraft.tudursvehiclemod$beginCrash(world, pattern);
		TvmTest.LOG.info("[tvmtest] CRASH crashon {} pattern={} y={}", aircraft.getDefinition().model(), aircraft.tudursvehiclemod$getCrashPattern(), r(aircraft.getY()));
	}

	/** Lets it drop onto the ground, and a few ticks more. */
	private static void touchDown(AircraftEntity a) {
		int i = 0;
		while (i < 200 && !a.isOnGround()) {
			// Sent on its way down (an aircraft standing still in the air - only in a test - would hang there stalled).
			a.setVelocity(new Vec3d(0, -0.08, 0.35));
			step(a);
			i++;
		}
		for (int j = 0; j < 10; j++) {
			step(a);
		}
	}

	private static void logBelly(String name, AircraftEntity a, float before, String expected) {
		TvmTest.LOG.info("[tvmtest] CRASH {} belly={} bellyLanded={} lost={} ({} of max) gearDeployed={} gearProgress={} groundPitch={} throttle={} onGround={} | expected: {}",
				name, a.tudursvehiclemod$getStatusEffects().severityOf(StatusEffectType.BELLY_LANDING), a.tudursvehiclemod$isBellyLanded(), r(before - a.getHealth()),
				r((before - a.getHealth()) / a.getMaxHealth()), a.isGearDeployed(), r(a.getLandingGearProgress()), r(a.tudursvehiclemod$groundPitch(a.getDefinition())), r(a.getThrottle()), a.isOnGround(), expected);
	}

	private static void log(String name, AircraftEntity a, String expected) {
		TvmTest.LOG.info("[tvmtest] CRASH {} destroyed={} crashPattern={} health={} | expected: {}", name, a.tudursvehiclemod$isDestroyed(), a.tudursvehiclemod$getCrashPattern(), r(a.getHealth()), expected);
	}

	private static void step(AbstractVehicleEntity v) {
		v.age++;
		v.tick();
	}

	private static double r(double d) {
		return Math.round(d * 1000) / 1000.0;
	}
}
