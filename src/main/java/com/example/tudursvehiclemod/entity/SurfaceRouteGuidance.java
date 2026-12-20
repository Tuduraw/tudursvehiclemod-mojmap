package com.example.tudursvehiclemod.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A ready-made SurfaceGuidance: holds a heading (or heads for a point) at a throttle. An addon steps through its own waypoints by
 * changing the target (driveTowards(), setHeading(), setSpeedFraction()) - the object keeps no route of its own. One instance per
 * vehicle; server side.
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
		return Command.of(yaw, speed);
	}
}
