package tvmtest;

import com.example.tudursvehiclemod.asset.NavLightPart;
import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/** nav_light_parts and the left/right input as other players see it.
 * <ul>
 * <li>/tvmtest navlight "&lt;vehicle&gt;" (server): at (3500, 3100) on the ground, the lights switch when spawned (off) and after one toggle ("NAVLIGHT switch"), each nav light's position (AbstractVehicleEntity.tudursvehiclemod$getModelPointWorld(), what SearchLightIllumination lights from) at yaw 0/90/180/-45 and pitch 30, against the pivot turned by hand ("NAVLIGHT … err" - 0 expected; "old" - how far off the unturned position the lights used to be at was); then with the wings swept (tryToggleWingFold, a nav light that's a child of the wing moves with it); and the left/right input the server reports for everyone (setSyncedSidewaysInput → tudursvehiclemod$getVisualSidewaysInput()).</li>
 * <li>/tvmtest navshow &lt;player&gt; "&lt;vehicle&gt;": at midnight, the vehicle on the ground at (3600, 3300) with its nav lights on, the player behind its left wing looking at it; left/right input +1 from tick 40, -1 from 120, 0 from 200 (set on the server, as a pilot's would be), replaced by one heading 90 at 220 (a grounded aircraft holds the heading it settled at), wings swept at 300. For a client (-Dtvmtest.fxscene=nav, not riding) to log and photograph (TvmTestClient).</li>
 * </ul> */
final class NavTest {

	private static final double X = 3500.5;
	private static final double Z = 3100.5;

	private NavTest() {
	}

	static void run(TvmTest t, ServerWorld world, String vehicleId) {
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				world.setChunkForced(((int) X >> 4) + dx, ((int) Z >> 4) + dz, true);
			}
		}
		try {
			AbstractVehicleEntity v = t.spawn(world, Identifier.of(vehicleId), new Vec3d(X, TvmTest.GROUND_Y, Z));
			// The lights switch: off when spawned, on after one toggle (as Alt + the search light key).
			boolean spawnedLit = v.tudursvehiclemod$areNavLightsOn();
			v.tudursvehiclemod$toggleNavLights();
			TvmTest.LOG.info("[tvmtest] NAVLIGHT switch spawned={} toggled={}", spawnedLit, v.tudursvehiclemod$areNavLightsOn());
			float scale = v.getDefinition().scale();
			for (float yaw : new float[] {0f, 90f, 180f, -45f}) {
				v.setYaw(yaw);
				v.setPitch(0f);
				report(v, "yaw=" + yaw, yaw, 0f, scale, null);
			}
			v.setYaw(0f);
			v.setPitch(30f);
			report(v, "pitch=30", 0f, 30f, scale, null);
			v.setPitch(0f);
			boolean swept = v.tryToggleWingFold();
			for (int i = 0; i < 80; i++) {
				v.setPosition(X, TvmTest.GROUND_Y, Z);
				v.age++;
				v.tick();
			}
			// Back level (unattended on the ground it tips over while ticking here), heading 90.
			v.setPitch(0f);
			v.setYaw(90f);
			TvmTest.LOG.info("[tvmtest] NAVLIGHT wings swept={} yaw={} pitch={} roll={}", swept, r(v.getYaw()), r(v.getPitch()), r(v.getRoll(1f)));
			report(v, "swept yaw=90", 90f, 0f, scale, "$wing_l");
			for (float input : new float[] {1f, -1f, 0f}) {
				v.setSyncedSidewaysInput(input);
				TvmTest.LOG.info("[tvmtest] NAVLIGHT input set={} visual={}", input, v.tudursvehiclemod$getVisualSidewaysInput());
			}
			v.discard();
		} catch (RuntimeException e) {
			TvmTest.LOG.error("[tvmtest] NAVLIGHT failed", e);
		}
		TvmTest.LOG.info("[tvmtest] NAVLIGHT done");
	}

	/** Each nav light's position against its pivot turned by hand (pitch about X, then yaw about Y - as the body orientation does); with sweptWing, a light that's that toggle part's child turned 45 degrees about the fx test plane's left wing pivot (-1.4, 1, 1) first. */
	private static void report(AbstractVehicleEntity v, String label, float yaw, float pitch, float scale, String sweptWing) {
		for (NavLightPart light : v.getDefinition().navLightParts()) {
			Vec3d got = v.tudursvehiclemod$getModelPointWorld(light.part(), light.pivotX(), light.pivotY(), light.pivotZ(), 1f);
			Vec3d local = new Vec3d(light.pivotX(), light.pivotY(), light.pivotZ());
			if (sweptWing != null && sweptWing.equals(com.example.tudursvehiclemod.asset.PartLinks.parentOfPart(v.getVehicleDefinitionId(), light.part()))) {
				Vec3d pivot = new Vec3d(-1.4, 1.0, 1.0);
				local = local.subtract(pivot).rotateY((float) Math.toRadians(45.0)).add(pivot);
			}
			Vec3d expected;
			if (sweptWing != null) {
				// After ticking, the aircraft's attitude is its own (it settles on the ground) - turned by its body orientation; what's checked here is the wing's sweep.
				org.joml.Vector3f turned = v.tudursvehiclemod$getBodyOrientation(1f).transform(new org.joml.Vector3f((float) local.x, (float) local.y, (float) local.z).mul(scale));
				expected = v.getEntityPos().add(turned.x, turned.y, turned.z);
			} else {
				expected = v.getEntityPos().add(local.multiply(scale).rotateX((float) Math.toRadians(-pitch)).rotateY((float) Math.toRadians(-yaw)));
			}
			Vec3d old = v.getEntityPos().add(light.pivotX(), light.pivotY(), light.pivotZ());
			TvmTest.LOG.info("[tvmtest] NAVLIGHT {} {} at=({}, {}, {}) err={} old={}", label, light.part(),
					r(got.x - v.getX()), r(got.y - v.getY()), r(got.z - v.getZ()), r(got.distanceTo(expected)), r(got.distanceTo(old)));
		}
	}

	// ------------------------------------------------------------------ the scene for a real client

	private static AbstractVehicleEntity plane;
	private static TvmTest tester;
	private static int ticks = -1;
	private static final double SCENE_X = 3600.5;
	private static final double SCENE_Z = 3300.5;

	static void show(TvmTest t, ServerWorld world, String playerName, String vehicleId) {
		var player = world.getServer().getPlayerManager().getPlayer(playerName);
		if (player == null) {
			return;
		}
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				world.setChunkForced(((int) SCENE_X >> 4) + dx, ((int) SCENE_Z >> 4) + dz, true);
			}
		}
		world.setTimeOfDay(18000);
		if (plane != null) {
			plane.discard();
		}
		plane = t.spawn(world, Identifier.of(vehicleId), new Vec3d(SCENE_X, TvmTest.GROUND_Y, SCENE_Z));
		if (!plane.tudursvehiclemod$areNavLightsOn()) {
			plane.tudursvehiclemod$toggleNavLights();
		}
		player.teleport(world, SCENE_X - 9, TvmTest.GROUND_Y + 6, SCENE_Z - 11, java.util.Set.of(), -39f, 24f, true);
		ticks = 0;
		tester = t;
		TvmTest.LOG.info("[tvmtest] NAVSHOW start {} lights={}", vehicleId, plane.tudursvehiclemod$areNavLightsOn());
	}

	static void tick() {
		if (ticks < 0 || plane == null) {
			return;
		}
		ticks++;
		float input = ticks >= 40 && ticks < 120 ? 1f : ticks >= 120 && ticks < 200 ? -1f : 0f;
		plane.setSyncedSidewaysInput(input);
		if (ticks == 220) {
			// A grounded aircraft holds the heading it settled at - so a fresh one, heading 90.
			var world = (ServerWorld) plane.getEntityWorld();
			Identifier id = plane.getVehicleDefinitionId();
			plane.discard();
			plane = tester.spawn(world, id, new Vec3d(SCENE_X, TvmTest.GROUND_Y, SCENE_Z));
			plane.setYaw(90f);
			if (!plane.tudursvehiclemod$areNavLightsOn()) {
				plane.tudursvehiclemod$toggleNavLights();
			}
		}
		if (ticks == 300) {
			TvmTest.LOG.info("[tvmtest] NAVSHOW wings swept={}", plane.tryToggleWingFold());
		}
		if (ticks >= 480) {
			plane.discard();
			plane = null;
			ticks = -1;
			TvmTest.LOG.info("[tvmtest] NAVSHOW done");
		}
	}

	private static double r(double d) {
		return Math.round(d * 1000) / 1000.0;
	}
}
