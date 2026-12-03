package tvmtest;

import com.example.tudursvehiclemod.asset.RollSettings;
import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import net.minecraft.block.Block;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Vec3d;

/** /tvmtest roll: the vehicle roll settings (asset.RollSettings - "roll_rate", "max_roll", "roll_response"). Each case seats a pilot (StatusTest.RidingFakePlayer), holds the left/right input at +1 for HOLD ticks, then lets go for RELEASE ticks (an aircraft levels itself 100 ticks after letting go), the vehicle held in place; logs ("ROLL") the roll after 1, 2, 3, 5, 10, 20 and HOLD ticks, the largest roll held, the steadiest per-tick change, and the roll RELEASE ticks after letting go.
 * <ul>
 * <li>aircraft: tvmfx:fx_plane (none set: rate 6, no limit, smoothing 0.2) against tvmfx:fx_roll (its file: roll_rate 3, max_roll 45, roll_response 0.5) - in the air at (4100, 30 up, 0), flying level at 1.5 blocks a tick.</li>
 * <li>helicopter (tudur_sample:sample_helicopter), normal mode: none (lean 20, response 0.2) against max_roll 35, roll_response 0.5; manual mode: none (rate 6, no limit) against roll_rate 2, max_roll 30.</li>
 * <li>ship (tudur_sample:sample_ship) and submarine (tudur_sample:sample_submarine, on the surface) in a pool at (4200, 0): none (lean 8) against max_roll 15, roll_response 0.2.</li>
 * </ul>
 * The sample vehicles' settings are set here (RollSettings.setAll()) and put back afterwards; fx_roll's are read from its file. */
final class RollTest {

	private static final int HOLD = 60;
	private static final int RELEASE = 300;
	private static final int AIR_X = 4100;
	private static final int POOL_X = 4200;

	private RollTest() {
	}

	static void run(TvmTest t, ServerWorld world) {
		for (int dx = -2; dx <= 9; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				world.setChunkForced((AIR_X >> 4) + dx, dz, true);
			}
		}
		// The pool: water down 10 blocks below the surface, stone walls and floor.
		for (int x = POOL_X - 20; x < POOL_X + 20; x++) {
			for (int z = -20; z < 20; z++) {
				for (int y = TvmTest.WATER_TOP - 11; y <= TvmTest.WATER_TOP - 1; y++) {
					boolean wall = y == TvmTest.WATER_TOP - 11 || x == POOL_X - 20 || x == POOL_X + 19 || z == -20 || z == 19;
					world.setBlockState(new BlockPos(x, y, z), wall ? Blocks.STONE.getDefaultState() : Blocks.WATER.getDefaultState(), Block.NOTIFY_LISTENERS);
				}
			}
		}
		Identifier fxRoll = Identifier.of("tvmfx", "fx_roll");
		Identifier heli = Identifier.of("tudur_sample", "sample_helicopter");
		Identifier ship = Identifier.of("tudur_sample", "sample_ship");
		Identifier sub = Identifier.of("tudur_sample", "sample_submarine");
		RollSettings.Values fxRollFromFile = RollSettings.of(fxRoll);
		TvmTest.LOG.info("[tvmtest] ROLL fx_roll from its file: rate={} max={} response={}", fxRollFromFile.rate(), fxRollFromFile.max(), fxRollFromFile.response());
		try {
			aircraft(t, world, Identifier.of("tvmfx", "fx_plane"), "plane none");
			aircraft(t, world, fxRoll, "plane fx_roll (3, 45, 0.5)");

			set(fxRoll, fxRollFromFile, null, null);
			grounded(t, world, heli, "heli normal none", new Vec3d(AIR_X + 30.5, TvmTest.GROUND_Y + 30, 0.5), false);
			set(fxRoll, fxRollFromFile, heli, new RollSettings.Values(Float.NaN, 35f, 0.5f));
			grounded(t, world, heli, "heli normal max 35 response 0.5", new Vec3d(AIR_X + 30.5, TvmTest.GROUND_Y + 30, 0.5), false);
			set(fxRoll, fxRollFromFile, null, null);
			grounded(t, world, heli, "heli manual none", new Vec3d(AIR_X + 30.5, TvmTest.GROUND_Y + 30, 0.5), true);
			set(fxRoll, fxRollFromFile, heli, new RollSettings.Values(2f, 30f, Float.NaN));
			grounded(t, world, heli, "heli manual rate 2 max 30", new Vec3d(AIR_X + 30.5, TvmTest.GROUND_Y + 30, 0.5), true);

			set(fxRoll, fxRollFromFile, null, null);
			grounded(t, world, ship, "ship none", new Vec3d(POOL_X + 0.5, TvmTest.WATER_TOP, 0.5), false);
			set(fxRoll, fxRollFromFile, ship, new RollSettings.Values(Float.NaN, 15f, 0.2f));
			grounded(t, world, ship, "ship max 15 response 0.2", new Vec3d(POOL_X + 0.5, TvmTest.WATER_TOP, 0.5), false);
			set(fxRoll, fxRollFromFile, null, null);
			grounded(t, world, sub, "submarine none", new Vec3d(POOL_X + 0.5, TvmTest.WATER_TOP, 0.5), false);
			set(fxRoll, fxRollFromFile, sub, new RollSettings.Values(Float.NaN, 15f, 0.2f));
			grounded(t, world, sub, "submarine max 15 response 0.2", new Vec3d(POOL_X + 0.5, TvmTest.WATER_TOP, 0.5), false);
		} catch (RuntimeException e) {
			TvmTest.LOG.error("[tvmtest] ROLL failed", e);
		} finally {
			set(fxRoll, fxRollFromFile, null, null);
		}
		TvmTest.LOG.info("[tvmtest] ROLL done");
	}

	/** fx_roll's own (from its file) plus, if id isn't null, values for id. */
	private static void set(Identifier fxRoll, RollSettings.Values fxRollValues, Identifier id, RollSettings.Values values) {
		java.util.Map<Identifier, RollSettings.Values> all = new java.util.HashMap<>();
		all.put(fxRoll, fxRollValues);
		if (id != null) {
			all.put(id, values);
		}
		RollSettings.setAll(all);
	}

	/** An aircraft in level flight at 1.5 blocks a tick, held in place; through its spawn grace first (65 ticks). */
	private static void aircraft(TvmTest t, ServerWorld world, Identifier id, String label) {
		Vec3d at = new Vec3d(AIR_X + 0.5, TvmTest.GROUND_Y + 30, 0.5);
		AbstractVehicleEntity v = t.spawn(world, id, at);
		TvmTest.fillFuel(v);
		if (v instanceof com.example.tudursvehiclemod.entity.AircraftEntity aircraft) {
			aircraft.tudursvehiclemod$setGearDeployed(false);
		}
		StatusTest.RidingFakePlayer pilot = new StatusTest.RidingFakePlayer(world);
		pilot.refreshPositionAndAngles(at.x, at.y, at.z, 0f, 0f);
		pilot.startRiding(v, true, false);
		hold(v, at, new Vec3d(0, 0, 1.5), 65, 0f);
		measure(v, at, new Vec3d(0, 0, 1.5), label);
		pilot.stopRiding();
		v.discard();
	}

	/** A helicopter (manual mode or not), ship or submarine, held in place. */
	private static void grounded(TvmTest t, ServerWorld world, Identifier id, String label, Vec3d at, boolean manual) {
		AbstractVehicleEntity v = t.spawn(world, id, at);
		TvmTest.fillFuel(v);
		StatusTest.RidingFakePlayer pilot = new StatusTest.RidingFakePlayer(world);
		pilot.refreshPositionAndAngles(at.x, at.y, at.z, 0f, 0f);
		pilot.startRiding(v, true, false);
		hold(v, at, Vec3d.ZERO, 65, 0f);
		if (manual) {
			v.setManualMode(true);
		}
		measure(v, at, Vec3d.ZERO, label);
		pilot.stopRiding();
		v.discard();
	}

	private static void measure(AbstractVehicleEntity v, Vec3d at, Vec3d velocity, String label) {
		StringBuilder samples = new StringBuilder();
		float peak = 0f;
		float steadiest = 0f;
		float last = v.getRoll(1f);
		for (int i = 1; i <= HOLD; i++) {
			hold(v, at, velocity, 1, 1f);
			float roll = v.getRoll(1f);
			float step = Math.abs(net.minecraft.util.math.MathHelper.wrapDegrees(roll - last));
			last = roll;
			peak = Math.max(peak, Math.abs(roll));
			if (i >= 10 && i <= 20) {
				steadiest = Math.max(steadiest, step);
			}
			if (i == 1 || i == 2 || i == 3 || i == 5 || i == 10 || i == 20 || i == HOLD) {
				samples.append(i).append(':').append(r(roll)).append(' ');
			}
		}
		hold(v, at, velocity, RELEASE, 0f);
		TvmTest.LOG.info("[tvmtest] ROLL {} | held: {}| largest {} | per tick (ticks 10-20) {} | {} ticks after letting go {} (pitch {})",
				label, samples, r(peak), r(steadiest), RELEASE, r(v.getRoll(1f)), r(v.getPitch()));
	}

	/** ticks ticks with the left/right input at input, the vehicle kept at at (moving at velocity). */
	private static void hold(AbstractVehicleEntity v, Vec3d at, Vec3d velocity, int ticks, float input) {
		for (int i = 0; i < ticks; i++) {
			v.setSyncedSidewaysInput(input);
			v.age++;
			v.tick();
			v.setPosition(at.x, at.y, at.z);
			v.setVelocity(velocity);
		}
	}

	private static double r(double d) {
		return Math.round(d * 100) / 100.0;
	}
}
