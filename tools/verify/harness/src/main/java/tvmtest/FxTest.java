package tvmtest;

import com.example.tudursvehiclemod.asset.WeaponEffects;
import com.example.tudursvehiclemod.asset.WeaponStatsLoader;
import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import com.example.tudursvehiclemod.entity.projectile.VehicleProjectileEntity;
import com.example.tudursvehiclemod.entity.status.StatusEffectType;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Vec3d;

/** /tvmtest fx "&lt;vehicle&gt;" "&lt;plain vehicle&gt;": tracer rounds, illumination rounds and the status effect chance multipliers (asset.WeaponEffects, asset.StatusEffectChances), on the server. The first vehicle's weapon 0 is a tracer gun, weapon 1 an illumination round, and it sets status_effect_chance; the second sets none. At (3400, 3100):
 * <ul>
 * <li>FX effects: the weapon files' parsed values.</li>
 * <li>FX tracers: 9 rounds from weapon 0 - which are tracers (expected every TracerRatio-th from the first) and their glow.</li>
 * <li>FX flare: one round from weapon 1, 40 blocks up, followed until it's gone - a weapon until IlluminationTime, then a flare settling into IlluminationFallSpeed, landing, burning down IlluminationDuration ticks and removed.</li>
 * <li>FX chance: 1000 full-chance hits each, counting the status effects caused - the plain vehicle at weapon multipliers 0/1/5, the first vehicle (its own multiplier) at 1/5; then 300 real hits through the damage path from a round with StatusEffectChance 0 and 5.</li>
 * </ul> */
final class FxTest {

	private static final double X = 3400.5;
	private static final double Z = 3100.5;

	private FxTest() {
	}

	static void run(TvmTest t, ServerWorld world, String vehicleId, String plainId) {
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 3; dz++) {
				world.setChunkForced(((int) X >> 4) + dx, ((int) Z >> 4) + dz, true);
			}
		}
		try {
			AbstractVehicleEntity probe = t.spawn(world, Identifier.of(vehicleId), new Vec3d(X, TvmTest.GROUND_Y, Z));
			String tracerWeapon = probe.getDefinition().weapons().get(0).weaponName();
			String flareWeapon = probe.getDefinition().weapons().get(1).weaponName();
			probe.discard();
			WeaponEffects tracer = WeaponStatsLoader.get(tracerWeapon).effects();
			WeaponEffects flare = WeaponStatsLoader.get(flareWeapon).effects();
			TvmTest.LOG.info("[tvmtest] FX effects {} {}", tracerWeapon, tracer);
			TvmTest.LOG.info("[tvmtest] FX effects {} {}", flareWeapon, flare);
			tracers(t, world, vehicleId, tracer);
			flare(t, world, vehicleId, flare);
			chances(t, world, vehicleId, plainId);
		} catch (RuntimeException e) {
			TvmTest.LOG.error("[tvmtest] FX failed", e);
		}
		TvmTest.LOG.info("[tvmtest] FX done");
	}

	private static void tracers(TvmTest t, ServerWorld world, String vehicleId, WeaponEffects effects) {
		AbstractVehicleEntity v = t.spawn(world, Identifier.of(vehicleId), new Vec3d(X, TvmTest.GROUND_Y, Z));
		TvmTest.fillFuel(v);
		step(v);
		StringBuilder flags = new StringBuilder();
		Set<VehicleProjectileEntity> seen = new HashSet<>();
		int fired = 0;
		for (int attempt = 0; attempt < 200 && fired < 9; attempt++) {
			step(v);
			if (!v.tryFireWeapon(0, null)) {
				continue;
			}
			for (VehicleProjectileEntity round : rounds(world)) {
				// Only the rounds themselves - the ejected cartridges (SetCartridge) are projectiles too, slow ones.
				if (round.getVelocity().length() > 3.0 && seen.add(round)) {
					fired++;
					flags.append(round.tudursvehiclemod$getTracerColor() != 0 ? "T" : "-");
					if (round.tudursvehiclemod$getTracerColor() != 0 && flags.length() == 1) {
						TvmTest.LOG.info("[tvmtest] FX tracer color={} light={}", Integer.toHexString(round.tudursvehiclemod$getTracerColor()), round.tudursvehiclemod$getTracerLight());
					}
				}
			}
		}
		StringBuilder expected = new StringBuilder();
		for (int i = 0; i < fired; i++) {
			expected.append(effects.isTracerShot(i) ? "T" : "-");
		}
		TvmTest.LOG.info("[tvmtest] FX tracers fired={} {} expected {}", fired, flags, expected);
		rounds(world).forEach(VehicleProjectileEntity::discard);
		v.discard();
	}

	private static void flare(TvmTest t, ServerWorld world, String vehicleId, WeaponEffects effects) {
		AbstractVehicleEntity v = t.spawn(world, Identifier.of(vehicleId), new Vec3d(X, TvmTest.GROUND_Y + 40, Z));
		TvmTest.fillFuel(v);
		step(v);
		rounds(world).forEach(VehicleProjectileEntity::discard);
		boolean fired = false;
		for (int attempt = 0; attempt < 60 && !fired; attempt++) {
			v.setPosition(X, TvmTest.GROUND_Y + 40, Z);
			v.setVelocity(Vec3d.ZERO);
			step(v);
			fired = v.tryFireWeapon(1, null);
		}
		List<VehicleProjectileEntity> list = rounds(world);
		v.discard();
		if (list.isEmpty()) {
			TvmTest.LOG.info("[tvmtest] FX flare nothing fired ({})", fired);
			return;
		}
		VehicleProjectileEntity round = list.get(0);
		int startedAt = -1;
		int landedAt = -1;
		double minVy = 0;
		for (int i = 1; i <= effects.illuminationTicks() + effects.illuminationDurationTicks() + 40 && !round.isRemoved(); i++) {
			// The world's entity ticking counts an entity's age before ticking it; this ticks it directly.
			round.age++;
			round.tick();
			boolean burning = round.tudursvehiclemod$isIlluminating();
			if (burning && startedAt < 0) {
				startedAt = round.age;
			}
			if (burning && landedAt < 0 && round.isOnGround()) {
				landedAt = round.age;
			}
			if (burning) {
				minVy = Math.min(minVy, round.getVelocity().y);
			}
			if (i <= 3 || i == effects.illuminationTicks() - 1 || i == effects.illuminationTicks() + 1 || i % 50 == 0) {
				TvmTest.LOG.info("[tvmtest] FX flare tick {} age={} burning={} left={} strength={} y={} v={}", i, round.age, burning,
						round.tudursvehiclemod$getIlluminationTicksLeft(), r(round.tudursvehiclemod$getIlluminationStrength()), r(round.getY()), round.getVelocity());
			}
		}
		TvmTest.LOG.info("[tvmtest] FX flare result startedAt={} landedAt={} fastestFall={} removed={} age={} | expected: start at {}, a fall settling at -{}, removed {} ticks after it started",
				startedAt, landedAt, r(minVy), round.isRemoved(), round.age, effects.illuminationTicks(), effects.illuminationFallSpeed(), effects.illuminationDurationTicks());
		if (!round.isRemoved()) {
			round.discard();
		}
	}

	private static void chances(TvmTest t, ServerWorld world, String vehicleId, String plainId) {
		for (String id : List.of(plainId, vehicleId)) {
			for (float weapon : new float[]{0f, 1f, 5f}) {
				AbstractVehicleEntity v = t.spawn(world, Identifier.of(id), new Vec3d(X, TvmTest.GROUND_Y, Z));
				int total = 0;
				for (int i = 0; i < 1000; i++) {
					v.tudursvehiclemod$getStatusEffects().clearAll();
					v.tudursvehiclemod$getStatusEffects().onHit(world, v.getMaxHealth() * 0.1f, weapon);
					total += count(v);
				}
				TvmTest.LOG.info("[tvmtest] FX chance {} vehicle={} weapon={} effects={}/1000", id, com.example.tudursvehiclemod.asset.StatusEffectChances.of(Identifier.of(id)), weapon, total);
				v.discard();
			}
		}
		// Through the damage path: the round's own StatusEffectChance.
		for (float weapon : new float[]{0f, 5f}) {
			AbstractVehicleEntity v = t.spawn(world, Identifier.of(plainId), new Vec3d(X, TvmTest.GROUND_Y, Z));
			// Past an aircraft's spawn grace, when it takes no damage at all.
			v.age = 100;
			VehicleProjectileEntity round = new VehicleProjectileEntity(com.example.tudursvehiclemod.registry.ModEntityTypes.VEHICLE_PROJECTILE, world);
			round.setPosition(X, TvmTest.GROUND_Y + 5, Z);
			round.tudursvehiclemod$setWeaponEffects(new WeaponEffects(0, 0, 0, -1, 1, 0f, 0, 0, 1f, weapon), false);
			int total = 0;
			for (int i = 0; i < 300; i++) {
				v.tudursvehiclemod$getStatusEffects().clearAll();
				v.tudursvehiclemod$setHealth(v.getMaxHealth());
				v.damage(world, world.getDamageSources().thrown(round, null), v.getMaxHealth() * 0.1f);
				total += count(v);
			}
			TvmTest.LOG.info("[tvmtest] FX chance-hits {} weapon={} effects={}/300", plainId, weapon, total);
			round.discard();
			v.discard();
		}
	}

	/** /tvmtest wingchild "&lt;vehicle&gt;": parts and weapons moving with a toggle part (asset.PartLinks), on the server - the vehicle's "fx_wing_gun" firing position and the matrices of $aam_l (an ammo part) and $aileron_l (a key toggle part, itself a child) before and after the wing sweeps (tryToggleWingFold) and the key toggle opens (toggleHatch). "WINGCHILD expected" works the gun's position out by hand: its offset turned about the toggle part's pivot by its max_angle. */
	static void wingChild(TvmTest t, ServerWorld world, String vehicleId) {
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				world.setChunkForced((3800 >> 4) + dx, (3500 >> 4) + dz, true);
			}
		}
		AbstractVehicleEntity v = t.spawn(world, Identifier.of(vehicleId), new Vec3d(3800.5, TvmTest.GROUND_Y, 3500.5));
		try {
			TvmTest.fillFuel(v);
			for (int i = 0; i < 5; i++) {
				step(v);
			}
			var def = v.getDefinition();
			int gun = -1;
			for (int i = 0; i < def.weapons().size(); i++) {
				if (def.weapons().get(i).weaponName().equals("fx_wing_gun")) {
					gun = i;
				}
			}
			TvmTest.LOG.info("[tvmtest] WINGCHILD links={}", com.example.tudursvehiclemod.asset.PartLinks.of(Identifier.of(vehicleId)));
			log(v, def, gun, "before");
			boolean swept = v.tryToggleWingFold();
			v.toggleHatch();
			for (int i = 0; i < 60; i++) {
				step(v);
			}
			TvmTest.LOG.info("[tvmtest] WINGCHILD swept={} wing={} aileron={}", swept, v.getTogglePartProgress("$wing_l"), v.getTogglePartProgress("$aileron_l"));
			log(v, def, gun, "after");
			var wing = def.toggleParts().stream().filter(p -> p.part().equals("$wing_l")).findFirst().orElseThrow();
			var offset = def.weapons().get(gun).offsets().get(0);
			org.joml.Vector3f expected = new org.joml.Vector3f((float) offset.x(), (float) offset.y(), (float) offset.z())
					.sub(wing.pivotX(), wing.pivotY(), wing.pivotZ());
			new org.joml.Quaternionf().fromAxisAngleDeg(wing.axisX(), wing.axisY(), wing.axisZ(), wing.maxAngle()).transform(expected);
			expected.add(wing.pivotX(), wing.pivotY(), wing.pivotZ());
			TvmTest.LOG.info("[tvmtest] WINGCHILD expected gun local ({}, {}, {})", r(expected.x), r(expected.y), r(expected.z));
		} catch (RuntimeException e) {
			TvmTest.LOG.error("[tvmtest] WINGCHILD failed", e);
		} finally {
			v.discard();
		}
		TvmTest.LOG.info("[tvmtest] WINGCHILD done");
	}

	private static void log(AbstractVehicleEntity v, com.example.tudursvehiclemod.asset.VehicleDefinition def, int gun, String when) {
		var offset = def.weapons().get(gun).offsets().get(0);
		org.joml.Matrix4f gunMatrix = v.tudursvehiclemod$getLinkedParentMatrix(null, "fx_wing_gun", 1f);
		org.joml.Vector3f local = gunMatrix == null ? new org.joml.Vector3f((float) offset.x(), (float) offset.y(), (float) offset.z())
				: gunMatrix.transformPosition((float) offset.x(), (float) offset.y(), (float) offset.z(), new org.joml.Vector3f());
		// Where a round actually leaves: fire it and look at the new round before it moves.
		Vec3d rel = null;
		java.util.Set<VehicleProjectileEntity> before = new java.util.HashSet<>(v.getEntityWorld().getEntitiesByClass(VehicleProjectileEntity.class, v.getBoundingBox().expand(30), e -> true));
		for (int attempt = 0; attempt < 40 && rel == null; attempt++) {
			step(v);
			if (v.tryFireWeapon(gun, null)) {
				for (VehicleProjectileEntity round : v.getEntityWorld().getEntitiesByClass(VehicleProjectileEntity.class, v.getBoundingBox().expand(30), e -> true)) {
					if (!before.contains(round) && round.getVelocity().length() > 3.0) {
						rel = new Vec3d(round.getX() - v.getX(), round.getY() - v.getY(), round.getZ() - v.getZ());
					}
				}
			}
		}
		if (rel == null) {
			rel = Vec3d.ZERO;
		}
		org.joml.Vector3f aamPoint = transformOrSame(v.tudursvehiclemod$getLinkedParentMatrix("$aam_l", null, 1f), -1.8f, 0.65f, 1.9f);
		org.joml.Vector3f aileronPoint = transformOrSame(v.tudursvehiclemod$getLinkedParentMatrix("$aileron_l", null, 1f), -5.2f, 1.0f, -1.2f);
		TvmTest.LOG.info("[tvmtest] WINGCHILD {} gun local ({}, {}, {}) spawn-rel ({}, {}, {}) | aam tip ({}, {}, {}) | aileron outer trailing corner, before its own movement ({}, {}, {})",
				when, r(local.x), r(local.y), r(local.z), r(rel.x), r(rel.y), r(rel.z), r(aamPoint.x), r(aamPoint.y), r(aamPoint.z), r(aileronPoint.x), r(aileronPoint.y), r(aileronPoint.z));
	}

	private static org.joml.Vector3f transformOrSame(org.joml.Matrix4f matrix, float x, float y, float z) {
		return matrix == null ? new org.joml.Vector3f(x, y, z) : matrix.transformPosition(x, y, z, new org.joml.Vector3f());
	}

	// ------------------------------------------------------------------ the scene for a real client

	private static AbstractVehicleEntity scenePlane;
	private static int sceneTicks = -1;
	private static final double SCENE_X = 3600.5;
	private static final double SCENE_Z = 3300.5;

	/** /tvmtest fxscene &lt;player&gt; "&lt;vehicle&gt;": at midnight, the vehicle held 12 blocks up at (3600, 3300) facing +Z, pitching up and down by 20 degrees every 80 ticks (its elevators following), firing weapon 0 (tracers) every tick and weapon 1 (an illumination round) at ticks 20 and 180; the player 30 blocks to its +X side, looking at it. Runs 600 ticks. With -Dtvmtest.fxscene the client takes the screenshots (TvmTestClient). */
	static void scene(TvmTest t, ServerWorld world, String playerName, String vehicleId) {
		var player = world.getServer().getPlayerManager().getPlayer(playerName);
		if (player == null) {
			return;
		}
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 4; dz++) {
				world.setChunkForced(((int) SCENE_X >> 4) + dx, ((int) SCENE_Z >> 4) + dz, true);
			}
		}
		world.setTimeOfDay(18000);
		if (scenePlane != null) {
			scenePlane.discard();
		}
		scenePlane = t.spawn(world, Identifier.of(vehicleId), new Vec3d(SCENE_X, TvmTest.GROUND_Y + 12, SCENE_Z));
		TvmTest.fillFuel(scenePlane);
		player.teleport(world, SCENE_X + 26, TvmTest.GROUND_Y + 10, SCENE_Z + 10, java.util.Set.of(), 90f, 0f, true);
		sceneTicks = 0;
		TvmTest.LOG.info("[tvmtest] FXSCENE start {}", vehicleId);
	}

	/** /tvmtest fxride &lt;player&gt; "&lt;vehicle&gt;": the player rides the vehicle, 60 blocks up at (3600, 3300) flying +Z at 1.5 blocks a tick - for a client (-Dtvmtest.fxscene=ride) to pitch it and watch its elevators from behind. */
	static void ride(TvmTest t, ServerWorld world, String playerName, String vehicleId) {
		var player = world.getServer().getPlayerManager().getPlayer(playerName);
		if (player == null) {
			return;
		}
		for (int dx = -4; dx <= 4; dx++) {
			for (int dz = -4; dz <= 12; dz++) {
				world.setChunkForced(((int) SCENE_X >> 4) + dx, ((int) SCENE_Z >> 4) + dz, true);
			}
		}
		world.setTimeOfDay(6000);
		AbstractVehicleEntity plane = t.spawn(world, Identifier.of(vehicleId), new Vec3d(SCENE_X, TvmTest.GROUND_Y + 60, SCENE_Z));
		TvmTest.fillFuel(plane);
		plane.setVelocity(new Vec3d(0, 0, 1.5));
		player.teleport(world, SCENE_X, TvmTest.GROUND_Y + 60, SCENE_Z, java.util.Set.of(), 0f, 0f, true);
		player.startRiding(plane, true, true);
		TvmTest.LOG.info("[tvmtest] FXRIDE start {}", vehicleId);
	}

	private static AbstractVehicleEntity watchPlane;
	private static int watchTicks = -1;
	private static double watchSpeed;

	/** /tvmtest launchwatch &lt;player&gt; "&lt;vehicle&gt; speed: no pilot - the server flies the vehicle level along +Z at speed blocks a tick from (3600, 40 up, 3000) and fires its weapon 0 every tick from tick 40 to 160 (tryFireWeapon, as for an unmanned vehicle); the player stands 16 blocks to its side where it passes at tick 68, looking at its path - for a client (-Dtvmtest.fxscene=launchwatch) seeing someone else's rounds. */
	static void launchWatch(TvmTest t, ServerWorld world, String playerName, String vehicleId, double speed) {
		var player = world.getServer().getPlayerManager().getPlayer(playerName);
		if (player == null) {
			return;
		}
		for (int dx = -3; dx <= 3; dx++) {
			for (int dz = -3; dz <= 60; dz++) {
				world.setChunkForced(((int) SCENE_X >> 4) + dx, (3000 >> 4) + dz, true);
			}
		}
		world.setTimeOfDay(6000);
		watchSpeed = speed;
		watchPlane = t.spawn(world, Identifier.of(vehicleId), new Vec3d(SCENE_X, TvmTest.GROUND_Y + 40, 3000.5));
		TvmTest.fillFuel(watchPlane);
		player.teleport(world, SCENE_X + 16, TvmTest.GROUND_Y + 42, 3000.5 + speed * 68 + 4, java.util.Set.of(), 90f, 5f, true);
		watchTicks = 0;
		TvmTest.LOG.info("[tvmtest] LAUNCHWATCH start {} speed={}", vehicleId, speed);
	}

	static void launchWatchTick() {
		if (watchTicks < 0 || watchPlane == null) {
			return;
		}
		watchTicks++;
		watchPlane.setYaw(0f);
		watchPlane.setPitch(0f);
		watchPlane.setPosition(SCENE_X, TvmTest.GROUND_Y + 40, 3000.5 + watchSpeed * watchTicks);
		watchPlane.setVelocity(0, 0, watchSpeed);
		if (watchTicks >= 40 && watchTicks < 160) {
			watchPlane.tryFireWeapon(0, null);
		}
		if (watchTicks >= 260) {
			watchPlane.discard();
			watchPlane = null;
			watchTicks = -1;
			TvmTest.LOG.info("[tvmtest] LAUNCHWATCH done");
		}
	}

	private static boolean wingShow;

	/** /tvmtest wingshow &lt;player&gt; "&lt;vehicle&gt;": at noon, the vehicle on the ground at (3600, 3300), the player 14 blocks straight above it looking down; 100 ticks later its wings fold/sweep (tryToggleWingFold) and its key toggle parts open (toggleHatch) - for a client (-Dtvmtest.fxscene=wing) to photograph before and after. */
	static void wingShow(TvmTest t, ServerWorld world, String playerName, String vehicleId) {
		var player = world.getServer().getPlayerManager().getPlayer(playerName);
		if (player == null) {
			return;
		}
		for (int dx = -2; dx <= 2; dx++) {
			for (int dz = -2; dz <= 2; dz++) {
				world.setChunkForced(((int) SCENE_X >> 4) + dx, ((int) SCENE_Z >> 4) + dz, true);
			}
		}
		world.setTimeOfDay(6000);
		if (scenePlane != null) {
			scenePlane.discard();
		}
		scenePlane = t.spawn(world, Identifier.of(vehicleId), new Vec3d(SCENE_X, TvmTest.GROUND_Y, SCENE_Z));
		player.teleport(world, SCENE_X - 2, TvmTest.GROUND_Y + 14, SCENE_Z + 1, java.util.Set.of(), 0f, 90f, true);
		wingShow = true;
		sceneTicks = 0;
	}

	static void sceneTick() {
		if (wingShow && scenePlane != null) {
			sceneTicks++;
			if (sceneTicks == 100) {
				TvmTest.LOG.info("[tvmtest] WINGSHOW toggled wing={}", scenePlane.tryToggleWingFold());
				scenePlane.toggleHatch();
			}
			if (sceneTicks >= 400) {
				scenePlane.discard();
				scenePlane = null;
				wingShow = false;
				sceneTicks = -1;
			}
			return;
		}
		if (sceneTicks < 0 || scenePlane == null) {
			return;
		}
		sceneTicks++;
		float pitch = (float) (-20.0 * Math.sin(sceneTicks * 2 * Math.PI / 80.0));
		scenePlane.setPosition(SCENE_X, TvmTest.GROUND_Y + 12, SCENE_Z);
		scenePlane.setVelocity(Vec3d.ZERO);
		scenePlane.setPitch(pitch);
		if (sceneTicks % 2 == 0 && sceneTicks < 400) {
			scenePlane.tryFireWeapon(0, null);
		}
		if (sceneTicks == 20 || sceneTicks == 180) {
			TvmTest.LOG.info("[tvmtest] FXSCENE flare fired={}", scenePlane.tryFireWeapon(1, null));
		}
		if (sceneTicks == 380) {
			// A close look at the elevators.
			var player = scenePlane.getEntityWorld().getServer().getPlayerManager().getPlayer("Tester");
			if (player != null) {
				player.teleport((ServerWorld) scenePlane.getEntityWorld(), SCENE_X + 12, TvmTest.GROUND_Y + 15, SCENE_Z - 6, java.util.Set.of(), 90f, 15f, true);
			}
		}
		if (sceneTicks >= 600) {
			scenePlane.discard();
			scenePlane = null;
			sceneTicks = -1;
			TvmTest.LOG.info("[tvmtest] FXSCENE done");
		}
	}

	private static int count(AbstractVehicleEntity v) {
		int n = 0;
		for (StatusEffectType type : StatusEffectType.values()) {
			if (v.tudursvehiclemod$getStatusEffects().severityOf(type) > 0) {
				n++;
			}
		}
		return n;
	}

	private static List<VehicleProjectileEntity> rounds(ServerWorld world) {
		return new ArrayList<>(world.getEntitiesByClass(VehicleProjectileEntity.class, new Box(X - 200, TvmTest.GROUND_Y - 20, Z - 200, X + 200, TvmTest.GROUND_Y + 200, Z + 200), e -> !e.isRemoved()));
	}

	private static void step(AbstractVehicleEntity v) {
		v.age++;
		v.tick();
	}

	private static double r(double d) {
		return Math.round(d * 1000) / 1000.0;
	}
}
