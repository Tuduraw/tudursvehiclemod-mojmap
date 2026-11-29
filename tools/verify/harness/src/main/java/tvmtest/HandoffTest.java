package tvmtest;

import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import com.example.tudursvehiclemod.entity.AircraftEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.joml.Quaternionf;

/** /tvmtest handoff "&lt;aircraft id&gt;": the autopilot taking an aircraft back from something else that flew it (AircraftEntity.tudursvehiclemod$seedDroneAttitudeIfResumed()). At (3200, 2900), 80 blocks up: the drone orbit flies it for 100 ticks; an ExternalMotionController (as an addon's own flight) then holds it 120 degrees further round and banked 60 degrees for 40 ticks; then the orbit takes over again. "HANDOFF tick ..." lines give each of the first 10 ticks' change in yaw and roll - expected within the autopilot's own rates (a few degrees of yaw, ROLL_RATE_DEGREES_PER_TICK = 6 of roll), not a jump back to where the orbit had left them. */
final class HandoffTest {

	private static final double X = 3200.5;
	private static final double Z = 2900.5;

	private HandoffTest() {
	}

	static void run(TvmTest t, ServerWorld world, String vehicleId) {
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				world.setChunkForced(((int) X >> 4) + dx, ((int) Z >> 4) + dz, true);
			}
		}
		AbstractVehicleEntity spawned = t.spawn(world, Identifier.of(vehicleId), new Vec3d(X, TvmTest.GROUND_Y + 80, Z));
		TvmTest.fillFuel(spawned);
		if (!(spawned instanceof AircraftEntity a)) {
			TvmTest.LOG.info("[tvmtest] HANDOFF {} is not an aircraft", vehicleId);
			return;
		}
		try {
			for (int i = 0; i < 65; i++) {
				step(a);
				a.setPosition(X, TvmTest.GROUND_Y + 80, Z);
				a.setVelocity(new Vec3d(0, 0, 1.0));
			}
			a.tudursvehiclemod$setDroneLink(new BlockPos((int) X, TvmTest.GROUND_Y, (int) Z), 0.6f, 80.0, 1.0f);
			for (int i = 0; i < 100; i++) {
				step(a);
			}
			float leftYaw = a.getYaw();
			float leftRoll = a.getRoll();
			TvmTest.LOG.info("[tvmtest] HANDOFF orbit-left yaw={} roll={} droneActive={}", r(leftYaw), r(leftRoll), a.tudursvehiclemod$isDroneActive());
			// Something else flies it: further round, banked hard.
			float heldYaw = MathHelper.wrapDegrees(leftYaw + 120f);
			float heldRoll = 60f;
			Quaternionf held = new Quaternionf().rotationY((float) Math.toRadians(-heldYaw)).rotateZ((float) Math.toRadians(heldRoll));
			double heldYawRad = Math.toRadians(heldYaw);
			Vec3d heldVelocity = new Vec3d(-Math.sin(heldYawRad) * 1.0, 0, Math.cos(heldYawRad) * 1.0);
			a.tudursvehiclemod$setExternalMotionController(vehicle -> {
				vehicle.tudursvehiclemod$applyExternalPose(new Vec3d(vehicle.getX(), vehicle.getY(), vehicle.getZ()).add(heldVelocity), held);
				return true;
			});
			for (int i = 0; i < 40; i++) {
				step(a);
			}
			a.tudursvehiclemod$setExternalMotionController(null);
			TvmTest.LOG.info("[tvmtest] HANDOFF external-held yaw={} roll={} (expected {} / {})", r(a.getYaw()), r(a.getRoll()), r(heldYaw), r(heldRoll));
			float lastYaw = a.getYaw();
			float lastRoll = a.getRoll();
			float maxYawStep = 0f;
			float maxRollStep = 0f;
			for (int i = 1; i <= 10; i++) {
				step(a);
				float yawStep = MathHelper.wrapDegrees(a.getYaw() - lastYaw);
				float rollStep = MathHelper.wrapDegrees(a.getRoll() - lastRoll);
				maxYawStep = Math.max(maxYawStep, Math.abs(yawStep));
				maxRollStep = Math.max(maxRollStep, Math.abs(rollStep));
				TvmTest.LOG.info("[tvmtest] HANDOFF tick {} yaw={} ({}) roll={} ({})", i, r(a.getYaw()), r(yawStep), r(a.getRoll()), r(rollStep));
				lastYaw = a.getYaw();
				lastRoll = a.getRoll();
			}
			TvmTest.LOG.info("[tvmtest] HANDOFF result maxYawStep={} maxRollStep={} | expected: a few degrees of yaw, roll <= 6 (not a jump back to {} / {})",
					r(maxYawStep), r(maxRollStep), r(leftYaw), r(leftRoll));
		} catch (RuntimeException e) {
			TvmTest.LOG.error("[tvmtest] HANDOFF failed", e);
		} finally {
			a.tudursvehiclemod$setExternalMotionController(null);
			a.tudursvehiclemod$setDroneLink(null);
			a.discard();
		}
		TvmTest.LOG.info("[tvmtest] HANDOFF done");
	}

	private static void step(AbstractVehicleEntity v) {
		v.age++;
		v.tick();
	}

	private static double r(double d) {
		return Math.round(d * 100) / 100.0;
	}
}
