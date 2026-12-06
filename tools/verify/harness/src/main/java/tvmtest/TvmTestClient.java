package tvmtest;

import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.util.ScreenshotRecorder;

/**
 * Client half of the harness. Active only with -Dtvmtest.gallery=<count>: once in a world it asks the
 * (integrated) server to build the gallery, then for each vehicle asks to be moved in front of it,
 * waits for the chunk to render and saves screenshots/tvm_<index>_<a|b>.png (b = just after firing),
 * then quits. The server side is TvmTest's /tvmtest gallery and /tvmtest view commands.
 */
public class TvmTestClient implements ClientModInitializer {
	int ticks;
	int index = -1;
	int phase;
	int count = -1;

	@Override
	public void onInitializeClient() {
		if (System.getProperty("tvmtest.statuscheck") != null) {
			ClientTickEvents.END_CLIENT_TICK.register(this::statusCheckTick);
			return;
		}
		if (System.getProperty("tvmtest.fxscene") != null) {
			ClientTickEvents.END_CLIENT_TICK.register(this::fxSceneTick);
			return;
		}
		if (System.getProperty("tvmtest.seatcheck") != null) {
			ClientTickEvents.END_CLIENT_TICK.register(this::seatCheckTick);
			return;
		}
		if (System.getProperty("tvmtest.farveh") != null) {
			ClientTickEvents.END_CLIENT_TICK.register(this::farVehicleTick);
			return;
		}
		if (System.getProperty("tvmtest.speedsync") != null) {
			ClientTickEvents.END_CLIENT_TICK.register(this::speedSyncTick);
			return;
		}
		if (System.getProperty("tvmtest.deck") != null) {
			ClientTickEvents.END_CLIENT_TICK.register(this::deckTick);
			return;
		}
		if (System.getProperty("tvmtest.gallery") == null) {
			return;
		}
		ClientTickEvents.END_CLIENT_TICK.register(this::tick);
	}

	// ------------------------------------------------------------------ tracers, flares, elevators
	// -Dtvmtest.fxscene=<searchLightMode>: hides the HUD, sets searchLightMode (beam / dynamic_light); once a vehicle is near, every 20 ticks logs the tracers and flares it can see and the nearest aircraft's elevator deflection ("FXSCENE"), screenshots at fx-<tick>.png at 60, 100, 140, 230, 300 and 420 ticks after that; quits at 520. /tvmtest fxscene on the server sets the scene.
	int fxTicks = -1;

	void fxSceneTick(MinecraftClient client) {
		if (client.world == null || client.player == null) {
			return;
		}
		if ("ride".equals(System.getProperty("tvmtest.fxscene"))) {
			fxRideTick(client);
			return;
		}
		if ("nav".equals(System.getProperty("tvmtest.fxscene"))) {
			navTick(client);
			return;
		}
		if ("launch".equals(System.getProperty("tvmtest.fxscene"))) {
			launchPilotTick(client);
			return;
		}
		if ("launchwatch".equals(System.getProperty("tvmtest.fxscene"))) {
			launchWatchTick(client);
			return;
		}
		if (fxTicks < 0) {
			boolean near = false;
			for (var e : client.world.getEntities()) {
				if (e instanceof com.example.tudursvehiclemod.entity.AircraftEntity && e.distanceTo(client.player) < 60) {
					near = true;
				}
			}
			if (!near) {
				return;
			}
			fxTicks = 0;
			com.example.tudursvehiclemod.client.VehicleModClient.getConfig().searchLightMode = System.getProperty("tvmtest.fxscene");
			client.options.hudHidden = true;
		}
		fxTicks++;
		if (fxTicks % 20 == 0) {
			int tracers = 0;
			int flares = 0;
			float deflection = 0f;
			for (var e : client.world.getEntities()) {
				if (e instanceof com.example.tudursvehiclemod.entity.projectile.VehicleProjectileEntity round) {
					if (round.tudursvehiclemod$isIlluminating()) {
						flares++;
					} else if (round.tudursvehiclemod$getTracerColor() != 0) {
						tracers++;
					}
				}
				if (e instanceof com.example.tudursvehiclemod.entity.AircraftEntity a) {
					deflection = a.tudursvehiclemod$getElevatorPitchRate(1f);
				}
			}
			TvmTest.LOG.info("[tvmtest] FXSCENE t={} tracers={} flares={} elevatorPitchRate={} light@ground={}", fxTicks, tracers, flares, Math.round(deflection * 100) / 100.0,
					com.example.tudursvehiclemod.client.render.SearchLightIllumination.getLightLevelAt(new net.minecraft.util.math.Vec3d(3600.5, TvmTest.GROUND_Y + 0.5, 3320.5)));
		}
		boolean wingMode = "wing".equals(System.getProperty("tvmtest.fxscene"));
		// "wing" (/tvmtest wingshow): before and after the wings move, then done.
		if (wingMode ? (fxTicks == 50 || fxTicks == 160) : (fxTicks == 60 || fxTicks == 100 || fxTicks == 140 || fxTicks == 230 || fxTicks == 300 || fxTicks == 420 || fxTicks == 430 || fxTicks == 440 || fxTicks == 450)) {
			String name = "fx-" + System.getProperty("tvmtest.fxscene") + "-" + fxTicks + ".png";
			net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(client.runDirectory, name, client.getFramebuffer(), 1, text -> TvmTest.LOG.info("[tvmtest] FXSCENE screenshot {}", name));
		}
		if (fxTicks >= (wingMode ? 180 : 520)) {
			client.scheduleStop();
		}
	}

	/** -Dtvmtest.fxscene=launch (/tvmtest fxride, riding - run through a delaying proxy for a real ping): the pilot holds the aircraft level (2 degrees nose up) at full throttle and fires weapon 0 every tick from tick 40 to 160, as the fire key would (FireWeaponPayload); third person, the pilot looking -Dtvmtest.launch.lookYaw (default -50: off to the right). Each new round is logged once ("LAUNCH", launchLog()). Screenshots fx-launch-<tag>-<tick>.png (-Dtvmtest.launch.tag) at 80, 81, 82 and 120; quits at 200. */
	void launchPilotTick(MinecraftClient client) {
		if (!(client.player.getVehicle() instanceof com.example.tudursvehiclemod.entity.AircraftEntity a)) {
			return;
		}
		fxTicks = Math.max(0, fxTicks) + 1;
		if (fxTicks == 1) {
			client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_BACK);
			client.options.hudHidden = true;
		}
		// Full throttle, as the forward key held (after the mod's own tick handler has read the keys - the headless client can't hold one): the aircraft flies on its own physics, its pilot's client moving it, level and heading +Z.
		a.setSyncedThrottleInput(1f);
		if (fxTicks == 1) {
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.example.tudursvehiclemod.network.ThrottleInputPayload(1f, 0f));
		}
		a.setYaw(0f);
		a.setPitch(-2f);
		// The pilot looks off to the right and a little down, so the camera behind the player sees the aircraft and its line of fire from behind-left.
		client.player.setYaw(Float.parseFloat(System.getProperty("tvmtest.launch.lookYaw", "-50")));
		client.player.setPitch(12f);
		if (fxTicks >= 40 && fxTicks < 160) {
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.example.tudursvehiclemod.network.FireWeaponPayload(0));
		}
		launchLog(client, a);
		launchShots(client, fxTicks == 80 || fxTicks == 81 || fxTicks == 82 || fxTicks == 120);
		if (fxTicks >= 200) {
			client.scheduleStop();
		}
	}

	/** -Dtvmtest.fxscene=launchwatch (/tvmtest launchwatch, not riding): logs each new round of the nearest aircraft ("LAUNCH") and takes fx-launch-<tag>-<tick>.png as it passes (ticks 62 to 74, every 4); quits at 200. */
	void launchWatchTick(MinecraftClient client) {
		com.example.tudursvehiclemod.entity.AircraftEntity plane = null;
		for (var e : client.world.getEntities()) {
			if (e instanceof com.example.tudursvehiclemod.entity.AircraftEntity a && e.distanceTo(client.player) < 400) {
				plane = a;
			}
		}
		if (plane == null) {
			return;
		}
		if (fxTicks < 0) {
			fxTicks = 0;
			client.options.hudHidden = true;
		}
		fxTicks++;
		launchLog(client, plane);
		launchShots(client, fxTicks >= 62 && fxTicks <= 74 && fxTicks % 4 == 2);
		if (fxTicks >= 200) {
			client.scheduleStop();
		}
	}

	private final java.util.Set<Integer> launchSeen = new java.util.HashSet<>();
	private int launchLogged;

	/** Each new round fired by plane (from fx_plane's nose gun, muzzle (-0.6, 0.9, 4.6) in its frame), once, on the tick it first turns up: how long ago it was fired ("flight", ticks: how far it has come from its synced spawn point), how far ahead of the muzzle - as this client shows the aircraft - it should be (its speed away from the aircraft times that), and is along its flight ("raw": where it is; "drawn": where it's drawn, ProjectileLaunchCompensation included) and sideways, the streak limit, and the ping. Rounds slower than 3 blocks a tick (spent cartridges) are left out; at most 40 logged. */
	void launchLog(MinecraftClient client, com.example.tudursvehiclemod.entity.AircraftEntity plane) {
		for (var e : client.world.getEntities()) {
			if (!(e instanceof com.example.tudursvehiclemod.entity.projectile.VehicleProjectileEntity round) || !launchSeen.add(round.getId())) {
				continue;
			}
			net.minecraft.util.math.Vec3d velocity = round.getVelocity();
			if (velocity.length() < 3.0 || launchLogged >= 40) {
				continue;
			}
			launchLogged++;
			org.joml.Vector3f local = new org.joml.Vector3f(-0.6f, 0.9f, 4.6f).mul(plane.getDefinition().scale());
			plane.tudursvehiclemod$getBodyOrientation(1f).transform(local);
			net.minecraft.util.math.Vec3d muzzle = plane.getEntityPos().add(local.x, local.y, local.z);
			net.minecraft.util.math.Vec3d dir = velocity.normalize();
			net.minecraft.util.math.Vec3d raw = round.getEntityPos().subtract(muzzle);
			net.minecraft.util.math.Vec3d planeStep = plane.getEntityPos().subtract(plane.lastX, plane.lastY, plane.lastZ);
			double flight = -1;
			double expected = -1;
			String drawn = "n/a";
			try {
				net.minecraft.util.math.Vec3d spawn = round.tudursvehiclemod$getLaunchPoint();
				flight = Math.max(0, round.getEntityPos().subtract(spawn).dotProduct(velocity) / velocity.lengthSquared());
				expected = velocity.subtract(planeStep).dotProduct(dir) * flight;
				net.minecraft.util.math.Vec3d offset = com.example.tudursvehiclemod.client.render.ProjectileLaunchCompensation.offset(round, 1f);
				net.minecraft.util.math.Vec3d d = raw.add(offset);
				float tail = com.example.tudursvehiclemod.client.render.ProjectileLaunchCompensation.maxTail(round, 1f, round.getX() + offset.x, round.getY() + offset.y, round.getZ() + offset.z);
				drawn = r(d.dotProduct(dir)) + " side=" + r(d.subtract(dir.multiply(d.dotProduct(dir))).length()) + " offset=" + r(offset.length()) + " maxTail=" + r(tail);
			} catch (Throwable t) {
				// The build before ProjectileLaunchCompensation.
			}
			var entry = client.getNetworkHandler().getPlayerListEntry(client.player.getUuid());
			TvmTest.LOG.info("[tvmtest] LAUNCH t={} round={} flight={} tracer={} planeSpeed={} expectedAhead={} rawAhead={} rawSide={} drawnAhead={} ping={}",
					fxTicks, round.getId(), r(flight), round.tudursvehiclemod$getTracerColor() != 0, r(planeStep.length()), r(expected),
					r(raw.dotProduct(dir)), r(raw.subtract(dir.multiply(raw.dotProduct(dir))).length()), drawn, entry == null ? -1 : entry.getLatency());
		}
	}

	private void launchShots(MinecraftClient client, boolean now) {
		if (now) {
			String name = "fx-launch-" + System.getProperty("tvmtest.launch.tag", "x") + "-" + fxTicks + ".png";
			net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(client.runDirectory, name, client.getFramebuffer(), 1, text -> TvmTest.LOG.info("[tvmtest] LAUNCH screenshot {}", name));
		}
	}

	/** -Dtvmtest.fxscene=nav (/tvmtest navshow, not riding): -Dtvmtest.navmode sets searchLightMode (beam by default). Once the aircraft is near, every 10 ticks logs ("NAVSHOW") its yaw, the left/right input this client sees (tudursvehiclemod$getVisualSidewaysInput(): the server's, synced) and the steering_wheel_parts' angle, and per nav light where it is, the light level entities take there and at the unturned pivot the lights used to be at, and the coloured overlays; screenshots fx-nav-<mode>-<tick>.png at 30, 90, 170, 270 and 400; quits at 430. */
	void navTick(MinecraftClient client) {
		com.example.tudursvehiclemod.entity.AircraftEntity plane = null;
		for (var e : client.world.getEntities()) {
			if (e instanceof com.example.tudursvehiclemod.entity.AircraftEntity a && e.distanceTo(client.player) < 60) {
				plane = a;
			}
		}
		if (plane == null) {
			return;
		}
		String mode = System.getProperty("tvmtest.navmode", "beam");
		if (fxTicks < 0) {
			fxTicks = 0;
			com.example.tudursvehiclemod.client.VehicleModClient.getConfig().searchLightMode = mode;
			client.options.hudHidden = true;
		}
		fxTicks++;
		if (fxTicks % 10 == 0) {
			StringBuilder steer = new StringBuilder();
			for (var part : plane.getDefinition().steeringWheelParts()) {
				org.joml.Quaternionf q = plane.tudursvehiclemod$getSteeringWheelRotation(part, 1f);
				double angle = Math.toDegrees(2 * Math.acos(Math.min(1.0, Math.abs(q.w)))) * Math.signum(q.x + q.y + q.z);
				steer.append(part.part()).append('=').append(Math.round(angle * 10) / 10.0).append(' ');
			}
			StringBuilder lights = new StringBuilder();
			for (var light : plane.getDefinition().navLightParts()) {
				net.minecraft.util.math.Vec3d at = plane.tudursvehiclemod$getModelPointWorld(light.part(), light.pivotX(), light.pivotY(), light.pivotZ(), 1f);
				net.minecraft.util.math.Vec3d old = plane.getEntityPos().add(light.pivotX(), light.pivotY(), light.pivotZ());
				lights.append(light.part()).append(" at=(").append(Math.round((at.x - plane.getX()) * 100) / 100.0).append(", ").append(Math.round((at.z - plane.getZ()) * 100) / 100.0)
						.append(") light=").append(com.example.tudursvehiclemod.client.render.SearchLightIllumination.getEntityLightLevelAt(at))
						.append(" lightAtOld=").append(com.example.tudursvehiclemod.client.render.SearchLightIllumination.getEntityLightLevelAt(old)).append(' ');
			}
			TvmTest.LOG.info("[tvmtest] NAVSHOW t={} yaw={} lit={} input={} steer: {}lights: {}overlays={}", fxTicks, Math.round(plane.getYaw()), plane.tudursvehiclemod$areNavLightsOn(),
					plane.tudursvehiclemod$getVisualSidewaysInput(), steer, lights, com.example.tudursvehiclemod.client.render.SearchLightIllumination.getBlockOverlays(plane).size());
		}
		if (fxTicks == 30 || fxTicks == 90 || fxTicks == 170 || fxTicks == 270 || fxTicks == 400) {
			String name = "fx-nav-" + mode + "-" + fxTicks + ".png";
			net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(client.runDirectory, name, client.getFramebuffer(), 1, text -> TvmTest.LOG.info("[tvmtest] NAVSHOW screenshot {}", name));
		}
		if (fxTicks >= 430) {
			client.scheduleStop();
		}
	}

	/** -Dtvmtest.fxscene=ride: once riding an aircraft (/tvmtest fxride), third person from behind, pitching it 20 degrees either way every 40 ticks; logs the elevators' pitch rate every 5 ticks and takes fx-ride-<tick>.png at the input's extremes; quits at 120. */
	float fxRideBaseYaw;

	void fxRideTick(MinecraftClient client) {
		if (!(client.player.getVehicle() instanceof com.example.tudursvehiclemod.entity.AircraftEntity a)) {
			return;
		}
		fxTicks = Math.max(0, fxTicks) + 1;
		if (fxTicks == 1) {
			// From the front, looking back over the aircraft at its tail.
			client.options.setPerspective(net.minecraft.client.option.Perspective.THIRD_PERSON_FRONT);
			client.options.hudHidden = true;
		}
		float input = (float) (4.0 * Math.sin(fxTicks * 2 * Math.PI / 40.0));
		// The pilot's client moves the aircraft: its pitch swung directly (20 degrees either way every 40 ticks), as a pilot pulling and pushing would.
		// -Dtvmtest.fxride.axis=yaw: its heading swung instead (the rudders).
		if ("yaw".equals(System.getProperty("tvmtest.fxride.axis"))) {
			if (fxTicks == 1) {
				fxRideBaseYaw = a.getYaw();
			}
			a.setYaw(fxRideBaseYaw + (float) (20.0 * Math.sin(fxTicks * 2 * Math.PI / 40.0)));
		} else {
			a.setPitch((float) (-20.0 * Math.sin(fxTicks * 2 * Math.PI / 40.0)));
		}

		if (fxTicks % 5 == 0) {
			TvmTest.LOG.info("[tvmtest] FXRIDE t={} input={} elevatorPitchRate={} pitch={} rudderYawRate={} yaw={}", fxTicks, Math.round(input * 100) / 100.0,
					Math.round(a.tudursvehiclemod$getElevatorPitchRate(1f) * 100) / 100.0, Math.round(a.getPitch()),
					Math.round(a.tudursvehiclemod$getRudderYawRate(1f) * 100) / 100.0, Math.round(a.getYaw()));
		}
		if (fxTicks == 20 || fxTicks == 30 || fxTicks == 40 || fxTicks == 50) {
			String name = "fx-ride-" + System.getProperty("tvmtest.fxride.axis", "pitch") + "-" + fxTicks + ".png";
			net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(client.runDirectory, name, client.getFramebuffer(), 1, text -> TvmTest.LOG.info("[tvmtest] FXRIDE screenshot {}", name));
		}
		if (fxTicks >= 120) {
			client.scheduleStop();
		}
	}

	// ------------------------------------------------------------------ status effects
	// -Dtvmtest.statuscheck=1: while riding a vehicle, every 20 ticks logs its synced status effects ("STATUSCHECK": severities, manual-repair flags, speed multiplier, a repair under way and the HUD variables), presses the repair key (sends the payload) at ride tick 60 and again at 400, takes screenshots at 90 and 300, and quits after 700 ticks.
	int statusTicks;

	void statusCheckTick(MinecraftClient client) {
		if (client.world == null || client.player == null) {
			return;
		}
		if (!(client.player.getVehicle() instanceof com.example.tudursvehiclemod.entity.AbstractVehicleEntity v)) {
			return;
		}
		statusTicks++;
		if (statusTicks == 60 || statusTicks == 400) {
			net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.example.tudursvehiclemod.network.StatusRepairPayload());
			TvmTest.LOG.info("[tvmtest] STATUSCHECK t={} pressed repair", statusTicks);
		}
		if (statusTicks % 20 == 0) {
			var vars = com.example.tudursvehiclemod.client.hud.HudVariables.build(client, client.player, v);
			StringBuilder sb = new StringBuilder();
			for (var type : com.example.tudursvehiclemod.entity.status.StatusEffectType.values()) {
				sb.append(type.id).append('=').append(vars.get("status_" + type.id).intValue()).append(vars.get("status_" + type.id + "_manual") > 0 ? "M" : "").append(' ');
			}
			TvmTest.LOG.info("[tvmtest] STATUSCHECK t={} throttle=" + r(v.getThrottle()) + " engineCap=" + r(v.tudursvehiclemod$getEngineThrottleCap()) + " {}max={} speedMul={} repairing={} progress={} pos={}{}", statusTicks, sb, vars.get("status_max").intValue(),
					r(v.tudursvehiclemod$getStatusSpeedMultiplier()), Integer.toBinaryString(v.tudursvehiclemod$getStatusRepairingBits()), r(v.tudursvehiclemod$getStatusRepairProgress()), v.getBlockPos().toShortString(),
					v instanceof com.example.tudursvehiclemod.entity.AircraftEntity aircraft
							? " crash=" + aircraft.tudursvehiclemod$getCrashPattern() + " destroyed=" + aircraft.tudursvehiclemod$isDestroyed() + " ypr=" + r(aircraft.getYaw()) + "/" + r(aircraft.getPitch()) + "/" + r(aircraft.getRoll()) + " vy=" + r(aircraft.getVelocity().y) + " y=" + r(aircraft.getY()) + " boxY=" + r(aircraft.getBoundingBox().minY) + " bellyOffset=" + r(aircraft.tudursvehiclemod$getAppliedBellyOffset())
							: "");
		}
		if (statusTicks == 90 || statusTicks == 300) {
			net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(client.runDirectory, "status-" + statusTicks + ".png", client.getFramebuffer(), 1, text -> {});
		}
		if (statusTicks >= 700) {
			client.scheduleStop();
		}
	}

	// ------------------------------------------------------------------ seats and camera positions
	// -Dtvmtest.seatcheck="<pitch>,<roll>,<spin>" (the same values as /tvmtest seat on the server): while riding a vehicle, installs the same motion on it here (SeatTest.controller()), and every tick checks, at tick progress 1 and 0.5, the player's position against its seat and its eye (getRotatedEyePos(), what the camera uses) against the seat's camera position (or the seat plus eye height), both placed as the model is drawn (VehicleEntityRenderer: position + render Y offset + body frame offset + body orientation * (offset * scale)). Every 40 ticks logs the largest differences seen ("SEATCHECK"), and the camera's actual position in the vehicle's model coordinates. Quits after 4 vehicles (or 6000 ticks).
	int seatTicks;
	int seatVehicleId = -1;
	int seatVehicles;
	double seatErr1, seatErrHalf, eyeErr1, eyeErrHalf;

	void seatCheckTick(MinecraftClient client) {
		if (client.world == null || client.player == null) {
			return;
		}
		if (++seatTicks > 6000) {
			client.scheduleStop();
			return;
		}
		if (!(client.player.getVehicle() instanceof com.example.tudursvehiclemod.entity.AbstractVehicleEntity v)) {
			return;
		}
		int seat = v.tudursvehiclemod$getAssignedSeatIndex(client.player);
		var def = v.getDefinition();
		if (seat < 0 || seat >= def.seats().size()) {
			return;
		}
		if (v.getId() != seatVehicleId) {
			seatVehicleId = v.getId();
			seatVehicles++;
			String[] p = System.getProperty("tvmtest.seatcheck").split(",");
			v.tudursvehiclemod$setExternalMotionController(SeatTest.controller(v.getEntityPos(), Float.parseFloat(p[0]), Float.parseFloat(p[1]), Float.parseFloat(p[2])));
			seatErr1 = seatErrHalf = eyeErr1 = eyeErrHalf = 0;
			seatTicks = 0;
			return;
		}
		var seatDef = def.seats().get(seat);
		// The first ticks after mounting are left out: the vehicle swings from where it was spawned to the set attitude, and the player from where it stood.
		for (float td : seatTicks <= 10 ? new float[0] : new float[]{1.0f, 0.5f}) {
			net.minecraft.util.math.Vec3d seatModel = new net.minecraft.util.math.Vec3d(seatDef.offsetX(), seatDef.offsetY(), seatDef.offsetZ());
			net.minecraft.util.math.Vec3d expectedSeat = modelToWorld(v, seatModel, 0f, td);
			net.minecraft.util.math.Vec3d actualSeat = client.player.getLerpedPos(td);
			net.minecraft.util.math.Vec3d expectedEye;
			if (!seatDef.cameraPositions().isEmpty()) {
				var cam = seatDef.cameraPositions().get(0);
				expectedEye = modelToWorld(v, new net.minecraft.util.math.Vec3d(cam.x(), cam.y(), cam.z()), 0f, td);
			} else {
				expectedEye = modelToWorld(v, seatModel, client.player.getStandingEyeHeight(), td);
			}
			net.minecraft.util.math.Vec3d actualEye = v.getRotatedEyePos(client.player, td);
			double se = expectedSeat.distanceTo(actualSeat);
			double ee = expectedEye.distanceTo(actualEye);
			if (se > 0.3 && Boolean.getBoolean("tvmtest.seatcheck.verbose")) {
				TvmTest.LOG.info("[tvmtest] SEATSPIKE t={} td={} se={} exp={} act={} playerOld={} playerNow={} vOld={} vNow={} rot={}/{}/{} prev={}/{}/{}", seatTicks, td, r(se), expectedSeat, actualSeat,
						new net.minecraft.util.math.Vec3d(client.player.lastX, client.player.lastY, client.player.lastZ), client.player.getEntityPos(),
						new net.minecraft.util.math.Vec3d(v.lastX, v.lastY, v.lastZ), v.getEntityPos(), r(v.getYaw()), r(v.getPitch()), r(v.getRoll()), r(v.lastYaw), r(v.lastPitch), r(v.getRoll(0f)));
			}
			if (td == 1.0f) {
				seatErr1 = Math.max(seatErr1, se);
				eyeErr1 = Math.max(eyeErr1, ee);
			} else {
				seatErrHalf = Math.max(seatErrHalf, se);
				eyeErrHalf = Math.max(eyeErrHalf, ee);
			}
		}
		if (seatTicks == 100 && Boolean.getBoolean("tvmtest.seatcheck.cycle")) {
			// The seat's next camera position (the C key), and from then on the camera options of that one.
			v.tudursvehiclemod$cycleCameraPosition(seat);
			TvmTest.LOG.info("[tvmtest] SEATCHECK cycled camera: {}", v.tudursvehiclemod$getActiveCameraPosition(client.player));
		}
		if (seatTicks % 40 == 0) {
			// The camera where it was last drawn, in the vehicle's model coordinates (at tick progress 1 - only a rough check).
			var camera = client.gameRenderer.getCamera();
			net.minecraft.util.math.Vec3d camWorld = camera.getCameraPos();
			net.minecraft.util.math.Vec3d camModel = worldToModel(v, camWorld);
			// Where it looks, in the body's frame: yaw (0 = ahead, positive = to the right as vehicle yaw goes) and pitch (positive = down), and whether the player's own body is shown (detached).
			org.joml.Vector3f look = camera.getRotation().transform(new org.joml.Vector3f(0, 0, -1));
			v.tudursvehiclemod$getBodyOrientation(1f).conjugate().transform(look);
			double lookYaw = Math.toDegrees(Math.atan2(-look.x, look.z));
			double lookPitch = Math.toDegrees(-Math.asin(Math.max(-1, Math.min(1, look.y))));
			TvmTest.LOG.info("[tvmtest] SEATVIEW {} seat={} t={} active={} lookYaw={} lookPitch={} detached={} cameraModel={},{},{}", def.model(), seat, seatTicks,
					v.tudursvehiclemod$getActiveCameraPosition(client.player), r(lookYaw), r(lookPitch), camera.isThirdPerson(), r(camModel.x), r(camModel.y), r(camModel.z));
			TvmTest.LOG.info("[tvmtest] SEATCHECK {} seat={} t={} seatErr(1/0.5)={}/{} eyeErr(1/0.5)={}/{} cameraModel={},{},{} thirdPerson={} rot={}/{}/{}",
					def.model(), seat, seatTicks, r(seatErr1), r(seatErrHalf), r(eyeErr1), r(eyeErrHalf), r(camModel.x), r(camModel.y), r(camModel.z),
					!client.options.getPerspective().isFirstPerson(), r(v.getYaw()), r(v.getPitch()), r(v.getRoll()));
		}
		if (seatTicks >= 200 && seatVehicles >= Integer.getInteger("tvmtest.seatcount", 4)) {
			client.scheduleStop();
		}
	}

	static double r(double d) {
		return Math.round(d * 1000) / 1000.0;
	}

	/** A point in the vehicle's model coordinates, plus an upward offset in the body's own frame (eye height), placed in the world as VehicleEntityRenderer draws the model. */
	static net.minecraft.util.math.Vec3d modelToWorld(com.example.tudursvehiclemod.entity.AbstractVehicleEntity v, net.minecraft.util.math.Vec3d model, float bodyUp, float td) {
		float scale = v.getDefinition().scale();
		org.joml.Vector3f p = new org.joml.Vector3f((float) model.x * scale, (float) model.y * scale + bodyUp, (float) model.z * scale);
		v.tudursvehiclemod$getBodyOrientation(td).transform(p);
		net.minecraft.util.math.Vec3d base = v.getLerpedPos(td).add(0, v.getRenderYOffset(td), 0).add(v.tudursvehiclemod$getBodyFrameOffset(td));
		return base.add(p.x, p.y, p.z);
	}

	static net.minecraft.util.math.Vec3d worldToModel(com.example.tudursvehiclemod.entity.AbstractVehicleEntity v, net.minecraft.util.math.Vec3d world) {
		net.minecraft.util.math.Vec3d base = v.getLerpedPos(1f).add(0, v.getRenderYOffset(1f), 0).add(v.tudursvehiclemod$getBodyFrameOffset(1f));
		org.joml.Vector3f p = new org.joml.Vector3f((float) (world.x - base.x), (float) (world.y - base.y), (float) (world.z - base.z));
		v.tudursvehiclemod$getBodyOrientation(1f).conjugate().transform(p);
		p.div(v.getDefinition().scale());
		return new net.minecraft.util.math.Vec3d(p.x, p.y, p.z);
	}

	// ------------------------------------------------------------------ far vehicles
	// -Dtvmtest.farveh=1: turns renderFarVehicles on (fog off, render distance 2 - standing in for an LOD mod), then every 40 ticks logs the far vehicles it has (FarVehicleProxies) and how many vehicle render states were drawn; screenshots at 400 and 600 ticks; quits at 700. /tvmtest farveh <name> on the server places the vehicles.
	int farTicks;

	void farVehicleTick(MinecraftClient client) {
		if (client.world == null || client.player == null) {
			return;
		}
		farTicks++;
		if (farTicks == 1 && Boolean.getBoolean("tvmtest.hitmesh")) {
			// The hit detection debug view, with damage zones (client.debug.HitDetectionMeshDebugRenderer).
			com.example.tudursvehiclemod.client.debug.HitDetectionMeshDebugRenderer.enabled = true;
		}
		if (farTicks == 1) {
			com.example.tudursvehiclemod.client.VehicleModClient.getConfig().renderFarVehicles = true;
			com.example.tudursvehiclemod.client.VehicleModClient.getConfig().farVehicleRenderDistance = 1024;
			if (System.getProperty("tvmtest.farveh.off") != null) {
				com.example.tudursvehiclemod.client.VehicleModClient.getConfig().renderFarVehicles = false;
			}
			client.options.getViewDistance().setValue(2);
			if (net.minecraft.client.render.fog.FogRenderer.toggleFog()) {
				net.minecraft.client.render.fog.FogRenderer.toggleFog();
			}
			client.options.hudHidden = true;
		}
		// Each real vehicle's landing gear in its first ticks in this client's world: one that came from far away must not move its gear (it should already be where the stand-in had it).
		for (var e : client.world.getEntities()) {
			if (!(e instanceof com.example.tudursvehiclemod.entity.AircraftEntity v)) {
				continue;
			}
			int age = farSeen.merge(v.getId(), 1, Integer::sum);
			if (age == 1 || age == 3 || age == 10 || age == 30) {
				for (var part : v.getDefinition().toggleParts()) {
					if ("landing_gear".equals(part.trigger())) {
						TvmTest.LOG.info("[tvmtest] FARVEH real id={} age={} pos={},{},{} {}={}", v.getId(), age, Math.round(v.getX()), Math.round(v.getY()), Math.round(v.getZ()),
								part.part(), Math.round(v.getTogglePartProgress(part.part()) * 100) / 100.0);
						break;
					}
				}
			}
		}
		if (farTicks % 40 == 0) {
			var far = com.example.tudursvehiclemod.client.farvehicle.FarVehicleProxies.visible(client.world);
			StringBuilder sb = new StringBuilder();
			for (var v : far) {
				sb.append(v.getType().getUntranslatedName()).append('@').append(Math.round(v.getX())).append(',').append(Math.round(v.getY())).append(',').append(Math.round(v.getZ()));
				sb.append("[engine=").append(Math.round(v.tudursvehiclemod$getEngineSoundThrottle() * 100) / 100.0).append(']');
				// Its landing gear parts' progress (0 when up) - drawn as the server reported (entity.FarVehiclePose).
				for (var part : v.getDefinition().toggleParts()) {
					if ("landing_gear".equals(part.trigger())) {
						sb.append('[').append(part.part()).append('=').append(Math.round(v.getTogglePartProgress(part.part()) * 100) / 100.0).append(']');
						break;
					}
				}
				sb.append(' ');
			}
			int real = 0;
			for (var e : client.world.getEntities()) {
				if (e instanceof com.example.tudursvehiclemod.entity.AbstractVehicleEntity) real++;
			}
			var farProjectiles = com.example.tudursvehiclemod.client.farvehicle.FarVehicleProxies.visibleProjectiles(client.world);
			for (var p : farProjectiles) {
				sb.append("projectile@").append(Math.round(p.getX())).append(',').append(Math.round(p.getY())).append(',').append(Math.round(p.getZ())).append(' ');
			}
			TvmTest.LOG.info("[tvmtest] FARVEH tick={} proxies={} projectiles={} realVehicles={} player={},{},{} far=[{}]", farTicks, far.size(), farProjectiles.size(), real,
					Math.round(client.player.getX()), Math.round(client.player.getY()), Math.round(client.player.getZ()), sb);
		}
		if (farTicks == 400 || farTicks == 600 || farTicks == 615) {
			client.player.setYaw(-90f);
			client.player.setPitch(-5f);
			net.minecraft.client.util.ScreenshotRecorder.saveScreenshot(client.runDirectory, "farveh-" + farTicks + ".png", client.getFramebuffer(), 1,
					text -> TvmTest.LOG.info("[tvmtest] FARVEH screenshot {}", text.getString()));
		}
		if (farTicks >= 700) {
			client.scheduleStop();
		}
	}

	// ------------------------------------------------------------------ speed sync
	// -Dtvmtest.speedsync=1: logs the vehicle speed multiplier this client uses (entity.VehicleSpeedScaling) every 100 ticks in a world, for 600 ticks, then quits - change it on the server meanwhile (/tvmtest setspeed <x>) to see it follow.
	int speedSyncTicks;
	final java.util.Map<Integer, Integer> farSeen = new java.util.HashMap<>();
	int driveTicks, driveRuns, driveDoneVehicle = -1, driveVehicle = -1;
	net.minecraft.util.math.Vec3d driveStartPos;
	double drivePeak, driveLastX, driveLastZ, driveStartX, driveStartZ;

	void speedSyncTick(MinecraftClient client) {
		if (client.world == null || client.player == null) {
			return;
		}
		speedSyncTicks++;
		if (client.player.isDead()) {
			client.player.requestRespawn();
			return;
		}
		if (speedSyncTicks == 1 && client.player.getVehicle() != null) {
			// Still seated from the last session: not one /tvmtest speeddrive gave us.
			driveDoneVehicle = client.player.getVehicle().getId();
		}
		if (speedSyncTicks % 100 == 0) {
			TvmTest.LOG.info("[tvmtest] SPEEDSYNC tick={} multiplier={} vehicle={} driveTicks={} done={}", speedSyncTicks,
					com.example.tudursvehiclemod.entity.VehicleSpeedScaling.multiplier(client.world), client.player.getVehicle(), driveTicks, driveDoneVehicle);
		}
		// Once seated in a vehicle (/tvmtest speeddrive <name> on the server): full forward for 200 ticks, peak speed as this client moves it.
		if (client.player.getVehicle() instanceof com.example.tudursvehiclemod.entity.AbstractVehicleEntity vehicle && vehicle.getId() != driveDoneVehicle) {
			if (vehicle.getId() != driveVehicle) {
				// Another vehicle than the one driven so far (dismounted from the last session's, put in a fresh one): from the start.
				driveVehicle = vehicle.getId();
				driveTicks = 0;
				drivePeak = 0;
			}
			client.options.forwardKey.setPressed(true);
			// -Dtvmtest.rotate=<degrees>: an aircraft's pilot looks that far up once it rolls at 50 km/h (the aircraft follows where its pilot looks) - rotating for take-off, as a player would, instead of letting it lift off level.
			if (System.getProperty("tvmtest.rotate") != null && vehicle instanceof com.example.tudursvehiclemod.entity.AircraftEntity
					&& vehicle.getVelocity().horizontalLength() * 72.0 > 50.0) {
				client.player.setPitch(-Float.parseFloat(System.getProperty("tvmtest.rotate")));
			}
			// -Dtvmtest.standby: an aircraft into standby mode first (Alt+G's payload), then full throttle.
			if (driveTicks == 20 && System.getProperty("tvmtest.standby") != null && vehicle instanceof com.example.tudursvehiclemod.entity.AircraftEntity) {
				net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.send(new com.example.tudursvehiclemod.network.StandbyTogglePayload());
				driveStartPos = new net.minecraft.util.math.Vec3d(vehicle.getX(), vehicle.getY(), vehicle.getZ());
			}
			if (driveTicks % 50 == 0 && vehicle instanceof com.example.tudursvehiclemod.entity.AircraftEntity aircraft) {
				TvmTest.LOG.info("[tvmtest] STANDBY t={} standby={} throttle={} moved={}", driveTicks, aircraft.tudursvehiclemod$isStandby(),
						Math.round(aircraft.getThrottle() * 100) / 100.0, driveStartPos == null ? -1 : Math.round(new net.minecraft.util.math.Vec3d(aircraft.getX(), aircraft.getY(), aircraft.getZ()).distanceTo(driveStartPos) * 100) / 100.0);
			}
			if (driveTicks > 0) {
				double dx = vehicle.getX() - driveLastX, dz = vehicle.getZ() - driveLastZ;
				double step = Math.sqrt(dx * dx + dz * dz);
				// A jump of more than 3 blocks in a tick is a position correction (boarding, a teleport), not driving.
				if (step < 3.0) {
					drivePeak = Math.max(drivePeak, step);
				}
				if (driveTicks == 150) {
					driveStartX = vehicle.getX();
					driveStartZ = vehicle.getZ();
				}
			}
			driveLastX = vehicle.getX();
			driveLastZ = vehicle.getZ();
			driveTicks++;
			if (driveTicks == 200) {
				client.options.forwardKey.setPressed(false);
				double last50 = Math.sqrt(Math.pow(vehicle.getX() - driveStartX, 2) + Math.pow(vehicle.getZ() - driveStartZ, 2)) / 50.0;
				TvmTest.LOG.info("[tvmtest] SPEEDDRIVE peakKmh={} last50Kmh={} multiplier={} cap={}", Math.round(drivePeak * 72.0 * 10) / 10.0, Math.round(last50 * 72.0 * 10) / 10.0,
						com.example.tudursvehiclemod.entity.VehicleSpeedScaling.multiplier(vehicle), vehicle.tudursvehiclemod$getEffectiveMaxSpeed() * 72.0);
				drivePeak = 0;
				driveTicks = 0;
				driveRuns++;
				driveDoneVehicle = vehicle.getId();
			}
		}
		if (speedSyncTicks >= 6000 || driveRuns >= Integer.getInteger("tvmtest.runs", 2)) {
			client.scheduleStop();
		}
	}

	// ------------------------------------------------------------------ deck walk
	int deckTicks;
	final com.google.gson.JsonObject deckReport = new com.google.gson.JsonObject();
	final com.google.gson.JsonArray deckSamples = new com.google.gson.JsonArray();
	double deckMinDy = Double.POSITIVE_INFINITY, deckMaxDy = Double.NEGATIVE_INFINITY;
	int deckOnTicks, deckOffTicks, deckServerOffTicks;
	double deckMaxClientServerGap;

	/**
	 * Deck-walk test (-Dtvmtest.deck=1): the player is put on a carrier's deck (/tvmtest deckwalk setup), stands, walks
	 * forward, the carrier gets under way (/tvmtest deckwalk sail), the player walks again while it sails, then stands.
	 * Every tick records the player's height above the deck as this client sees it, and as the server does; writes
	 * tvmtest-deckwalk.json and quits.
	 */
	boolean deckJoined;
	double walkStartZ;

	void deckTick(MinecraftClient client) {
		if (client.player == null || client.world == null) {
			if (deckJoined && deckTicks < 560) {
				// Kicked or disconnected before the end.
				deckReport.addProperty("disconnectedAtTick", deckTicks);
				deckTicks = 559;
				writeDeckReport(client);
			}
			return;
		}
		deckJoined = true;
		deckTicks++;
		int t = deckTicks;
		if (t == 100) {
			client.player.networkHandler.sendChatCommand("tvmtest deckwalk setup");
		}
		if (t == 170) {
			client.player.networkHandler.sendChatCommand("tvmtest deckwalk board");
		}
		if (t == 220) {
			press(client, client.options.forwardKey, true);
		} else if (t == 250) {
			press(client, client.options.forwardKey, false);
		} else if (t == 300) {
			client.player.networkHandler.sendChatCommand("tvmtest deckwalk sail");
		} else if (t == 360) {
			press(client, client.options.forwardKey, true);
		} else if (t == 400) {
			press(client, client.options.forwardKey, false);
		} else if (t == 380) {
			ScreenshotRecorder.saveScreenshot(client.runDirectory, "tvm_deck_walk.png", client.getFramebuffer(), 1, text -> { });
		}
		if (t >= 200 && t < 560) {
			// The carrier as this client shows it: the nearest vehicle with a runway (works on a dedicated server too).
			com.example.tudursvehiclemod.entity.AbstractVehicleEntity clientShip = null;
			for (net.minecraft.entity.Entity e : client.world.getEntities()) {
				if (e instanceof com.example.tudursvehiclemod.entity.AbstractVehicleEntity v && !v.getDefinition().runways().isEmpty()
						&& (clientShip == null || v.squaredDistanceTo(client.player) < clientShip.squaredDistanceTo(client.player))) {
					clientShip = v;
				}
			}
			if (clientShip != null) {
				double deckY = clientShip.getY() + clientShip.getDefinition().runways().get(0).heightY();
				double dy = client.player.getY() - deckY;
				deckMinDy = Math.min(deckMinDy, dy);
				deckMaxDy = Math.max(deckMaxDy, dy);
				if (Math.abs(dy) < 0.05 && client.player.isOnGround()) {
					deckOnTicks++;
				} else {
					deckOffTicks++;
				}
				double relZNow = client.player.getZ() - clientShip.getZ();
				if (t == 220 || t == 360) {
					walkStartZ = relZNow;
				} else if (t == 250) {
					deckReport.addProperty("walkParkedBlocks", Math.round((relZNow - walkStartZ) * 100) / 100.0);
				} else if (t == 400) {
					deckReport.addProperty("walkSailingBlocks", Math.round((relZNow - walkStartZ) * 100) / 100.0);
				}
				net.minecraft.server.network.ServerPlayerEntity serverPlayer = client.getServer() == null || TvmTest.deckShip == null ? null
						: client.getServer().getPlayerManager().getPlayer(client.player.getUuid());
				if (serverPlayer != null) {
					double serverDy = serverPlayer.getY() - (TvmTest.deckShip.getY() + TvmTest.deckShip.getDefinition().runways().get(0).heightY());
					if (Math.abs(serverDy) > 0.05) {
						deckServerOffTicks++;
					}
					deckMaxClientServerGap = Math.max(deckMaxClientServerGap, serverPlayer.getEntityPos().distanceTo(client.player.getEntityPos()));
				}
				if (t % 10 == 0) {
					deckSamples.add(t + ": dy=" + Math.round(dy * 1000) / 1000.0 + " onGround=" + client.player.isOnGround()
							+ " shipZ=" + Math.round(clientShip.getZ() * 10) / 10.0 + " relZ=" + Math.round((client.player.getZ() - clientShip.getZ()) * 100) / 100.0);
				}
			}
		}
		if (t == 555) {
			client.player.networkHandler.sendChatCommand("tvmtest deckwalk report");
		}
		if (t == 560) {
			writeDeckReport(client);
		}
	}

	void writeDeckReport(MinecraftClient client) {
		{
			deckReport.addProperty("runwayTiles", Boolean.getBoolean("tvm.runwayTiles"));
			deckReport.addProperty("minDy", deckMinDy);
			deckReport.addProperty("maxDy", deckMaxDy);
			deckReport.addProperty("ticksOnDeck", deckOnTicks);
			deckReport.addProperty("ticksOffDeck", deckOffTicks);
			deckReport.addProperty("serverTicksOffDeck", deckServerOffTicks);
			deckReport.addProperty("maxClientServerGap", deckMaxClientServerGap);
			deckReport.add("samples", deckSamples);
			try {
				java.nio.file.Files.writeString(client.runDirectory.toPath().resolve("tvmtest-deckwalk.json"),
						new com.google.gson.GsonBuilder().setPrettyPrinting().create().toJson(deckReport));
			} catch (java.io.IOException e) {
				TvmTest.LOG.error("[tvmtest] deckwalk report", e);
			}
			TvmTest.LOG.info("[tvmtest] DECKWALK DONE");
			client.scheduleStop();
		}
	}

	void tick(MinecraftClient client) {
		if (client.player == null || client.world == null) {
			return;
		}
		ticks++;
		if (count < 0) {
			if (ticks == 100) {
				client.player.networkHandler.sendChatCommand("tvmtest gallery");
			}
			if (ticks > 100 && TvmTest.galleryCount > 0) {
				count = TvmTest.galleryCount;
				ticks = 0;
			}
			return;
		}
		if (index >= count) {
			rideTick(client);
			return;
		}
		// phase 0: move in front of the vehicle; 1: plain shot; 2: fire weapons; 3: shot while firing
		if (phase == 0 && ticks >= 20) {
			index++;
			if (index >= count) {
				ticks = 0;
				return;
			}
			client.player.networkHandler.sendChatCommand("tvmtest view " + index);
			phase = 1;
			ticks = 0;
		} else if (phase == 1 && ticks == 80) {
			shot(client, "a");
			client.player.networkHandler.sendChatCommand("tvmtest fire " + index);
			phase = 2;
			ticks = 0;
		} else if (phase == 2 && ticks == 6) {
			shot(client, "b");
			phase = 0;
			ticks = 0;
		}
	}

	int rideIndex = -1;
	int rideTicks;

	net.minecraft.client.option.KeyBinding find(MinecraftClient client, String translation) {
		for (net.minecraft.client.option.KeyBinding k : client.options.allKeys) {
			if (k.getId().equals(translation)) {
				return k;
			}
		}
		return null;
	}

	void press(MinecraftClient client, net.minecraft.client.option.KeyBinding k, boolean down) {
		if (k != null) {
			net.minecraft.client.util.InputUtil.Key key = net.minecraft.client.util.InputUtil.fromTranslationKey(k.getBoundKeyTranslationKey());
			net.minecraft.client.option.KeyBinding.setKeyPressed(key, down);
			if (down) {
				net.minecraft.client.option.KeyBinding.onKeyPressed(key);
			}
		}
	}

	/** After the gallery: ride each vehicle as pilot, hold forward for 100 ticks and fire for 20 of them. */
	void rideTick(MinecraftClient client) {
		rideTicks++;
		if (rideIndex < 0 || rideTicks == 140) {
			if (rideIndex >= 0) {
				press(client, client.options.forwardKey, false);
				press(client, find(client, "key.tudursvehiclemod.fire_weapon"), false);
				shot(client, rideIndex, "c");
				client.player.networkHandler.sendChatCommand("tvmtest rideend " + rideIndex);
			}
			rideIndex++;
			rideTicks = 0;
			if (rideIndex >= count) {
				TvmTest.LOG.info("[tvmtest] GALLERY DONE");
				client.scheduleStop();
				rideIndex = Integer.MAX_VALUE / 2;
				return;
			}
			client.player.networkHandler.sendChatCommand("tvmtest view " + rideIndex);
			client.player.networkHandler.sendChatCommand("tvmtest ride " + rideIndex);
			return;
		}
		if (rideTicks >= 20 && rideTicks < 120) {
			press(client, client.options.forwardKey, true);
		}
		net.minecraft.client.option.KeyBinding fire = find(client, "key.tudursvehiclemod.fire_weapon");
		if (rideTicks == 60) {
			press(client, fire, true);
		} else if (rideTicks == 80) {
			press(client, fire, false);
		}
	}

	void shot(MinecraftClient client, String suffix) {
		shot(client, index, suffix);
	}

	void shot(MinecraftClient client, int i, String suffix) {
		String name = String.format("tvm_%02d_%s.png", i, suffix);
		ScreenshotRecorder.saveScreenshot(client.runDirectory, name, client.getFramebuffer(), 1, text -> TvmTest.LOG.info("[tvmtest] screenshot {}", name));
	}
}
