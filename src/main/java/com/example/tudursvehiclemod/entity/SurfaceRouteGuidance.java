package com.example.tudursvehiclemod.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A ready-made SurfaceGuidance: holds a heading (or heads for a point) at a throttle. An addon steps through its own waypoints by
 * changing the target (driveTowards(), setHeading(), setSpeedFraction()) - the object keeps no route of its own. One instance per
 * vehicle; server side.
 *
 * <p>A submarine can also be given a depth (setDepth()). It then looks ahead along its heading and comes up over the seabed or an
 * obstacle in its way, going back down once clear, as a Midget does; blocked at the surface too, it stops. It doesn't go deeper than the
 * submarine can take (submerged_damage_height), where that is set.
 *
 * <p>It eases off the throttle for a sharp turn (to sharpTurnSpeedFraction beyond 45 degrees off the heading), as a driver would.
 */
public class SurfaceRouteGuidance implements SurfaceGuidance {

	/** How far off the heading (degrees) counts as a sharp turn. */
	private static final float SHARP_TURN_DEGREES = 45f;

	private Vec3 targetPoint;
	private float heading = Float.NaN;
	private float speedFraction = 0.8f;
	private float sharpTurnSpeedFraction = 0.3f;
	private float depth = Float.NaN;
	private MidgetNavigator navigator;

	/** How far ahead of its bow (blocks), how often (ticks) and in what steps (blocks) a submarine looks for a clear depth. */
	private static final double LOOK_AHEAD = 24.0;
	private static final int LOOK_AHEAD_INTERVAL_TICKS = 10;
	private static final double AVOID_STEP = 2.0;

	/** Heads for point (each tick, from where the vehicle is; only its x and z matter). Null stops heading for a point. */
	public SurfaceRouteGuidance driveTowards(Vec3 point) {
		this.targetPoint = point;
		return this;
	}

	/** Holds this heading (getYRot() convention, degrees); NaN drives straight on. Stops heading for a point. */
	public SurfaceRouteGuidance setHeading(float yaw) {
		this.targetPoint = null;
		this.heading = yaw;
		return this;
	}

	/** The throttle to hold, a fraction of top speed (0.8 by default; negative reverses, which also flips the steering). */
	public SurfaceRouteGuidance setSpeedFraction(float fraction) {
		this.speedFraction = Mth.clamp(fraction, -1f, 1f);
		return this;
	}

	/** The throttle (a fraction of top speed) for a turn sharper than 45 degrees (0.3 by default). */
	public SurfaceRouteGuidance setSharpTurnSpeedFraction(float fraction) {
		this.sharpTurnSpeedFraction = Mth.clamp(fraction, 0f, 1f);
		return this;
	}

	/** A submarine's depth to hold, blocks below the surface; 0 surfaces it, NaN (the default) leaves its depth alone. Cars and ships ignore it. */
	public SurfaceRouteGuidance setDepth(float blocksBelowSurface) {
		if (Float.compare(this.depth, blocksBelowSurface) != 0) {
			// A new depth starts afresh; the same one set again (each tick, say) keeps what has been found on the way.
			this.depth = blocksBelowSurface;
			this.navigator = null;
		}
		return this;
	}

	public Vec3 getTargetPoint() {
		return this.targetPoint;
	}

	/** Horizontal distance from the vehicle to the point set with driveTowards(), or NaN without one - for an addon deciding when a waypoint is reached. */
	public double horizontalDistanceTo(AbstractVehicleEntity vehicle) {
		if (this.targetPoint == null) {
			return Double.NaN;
		}
		double dx = this.targetPoint.x - vehicle.getX();
		double dz = this.targetPoint.z - vehicle.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	@Override
	public Command tudursvehiclemod$guide(AbstractVehicleEntity vehicle, State state) {
		float yaw = this.heading;
		if (this.targetPoint != null) {
			double dx = this.targetPoint.x - vehicle.getX();
			double dz = this.targetPoint.z - vehicle.getZ();
			if (dx * dx + dz * dz > 1.0e-4) {
				// The entity convention: yaw 0 faces +Z, 90 faces -X.
				yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			}
			if (this.speedFraction < 0f) {
				// Backing towards the point: the vehicle's tail faces it.
				yaw = Mth.wrapDegrees(yaw + 180f);
			}
		}
		float speed = this.speedFraction;
		if (!Float.isNaN(yaw) && Math.abs(Mth.wrapDegrees(yaw - vehicle.getYRot())) > SHARP_TURN_DEGREES) {
			speed = Math.copySign(Math.min(Math.abs(speed), this.sharpTurnSpeedFraction), speed);
		}
		if (Float.isNaN(this.depth) || Float.isNaN(state.depth())) {
			return Command.of(yaw, speed);
		}
		if (this.depth <= 0f) {
			return new Command(yaw, speed, 0f);
		}
		float goal = state.safeDepth() > 0f ? Math.min(this.depth, state.safeDepth()) : this.depth;
		if (this.navigator == null) {
			this.navigator = new MidgetNavigator(LOOK_AHEAD, LOOK_AHEAD_INTERVAL_TICKS, AVOID_STEP);
		}
		var def = vehicle.getDefinition();
		double halfWidth = def.width() * def.scale() / 2.0;
		double halfHeight = def.height() * def.scale() / 2.0;
		double halfLength = com.example.tudursvehiclemod.asset.ServerObjModelZExtent.getLengthZ(def.model()).orElse(0f) * def.scale() / 2.0;
		double clear = this.navigator.tick(goal, state.depth(), (range, candidate) -> MidgetHullProbe.blocked(
				(x0, y0, z0, x1, y1, z1) -> hitsTerrain(vehicle, new Vec3(x0, y0, z0), new Vec3(x1, y1, z1)),
				vehicle.getX(), vehicle.getY(), vehicle.getZ(), vehicle.getYRot(), halfWidth, halfHeight,
				range + halfLength, state.depth(), candidate));
		// Just under the surface rather than 0 (which would surface it) while it rises over something.
		return new Command(yaw, this.navigator.mustHold() ? 0f : speed, (float) Math.max(clear, 0.01));
	}

	private static boolean hitsTerrain(AbstractVehicleEntity vehicle, Vec3 from, Vec3 to) {
		return vehicle.level().clip(new net.minecraft.world.level.ClipContext(from, to, net.minecraft.world.level.ClipContext.Block.COLLIDER,
				net.minecraft.world.level.ClipContext.Fluid.NONE, vehicle)).getType() == net.minecraft.world.phys.HitResult.Type.BLOCK;
	}
}
