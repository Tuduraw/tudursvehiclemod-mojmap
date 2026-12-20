package com.example.tudursvehiclemod.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A ready-made AircraftGuidance: holds a heading (or flies towards a point), an altitude and an airspeed. An addon steps through its
 * own waypoints by changing the target (flyTowards(), setHeading(), setAltitude(), setSpeedFraction()) - the object keeps no route of
 * its own. One instance per aircraft; server side.
 *
 * <p>The altitude is held by pitching (a climb no steeper than maxClimb, a dive no steeper than maxDive); the airspeed by the throttle.
 * Near the stall it stops climbing and opens the throttle, but it never takes the stall out of the aircraft's hands: if the aircraft
 * stalls anyway, the aircraft's own stall handling flies it until it recovers.
 */
public class HeadingAltitudeGuidance implements AircraftGuidance {

	/** Degrees of pitch per block of altitude error, before the climb/dive limits. */
	private static final float PITCH_PER_BLOCK = 1.0f;
	/** Throttle added per (fraction of top speed) the airspeed is short of the target. */
	private static final float THROTTLE_PER_SPEED_ERROR = 2.0f;
	/** Below this multiple of the stall-recovery speed it doesn't climb, and opens the throttle fully. */
	private static final float STALL_MARGIN = 1.15f;

	private Vec3 targetPoint;
	private float heading = Float.NaN;
	private double altitude = Double.NaN;
	private float speedFraction = 0.8f;
	private float maxClimb = 20f;
	private float maxDive = 30f;

	/** Heads for point (each tick, from where the aircraft is) and holds point's height. Null stops heading for a point. */
	public HeadingAltitudeGuidance flyTowards(Vec3 point) {
		this.targetPoint = point;
		return this;
	}

	/** Holds this heading (getYRot() convention, degrees); NaN holds the current one. Stops heading for a point. */
	public HeadingAltitudeGuidance setHeading(float yaw) {
		this.targetPoint = null;
		this.heading = yaw;
		return this;
	}

	/** Holds this height (block Y); NaN flies level. A point set with flyTowards() overrides it. */
	public HeadingAltitudeGuidance setAltitude(double y) {
		this.altitude = y;
		return this;
	}

	/** The airspeed to hold, a fraction of the aircraft's top speed (0.8 by default). */
	public HeadingAltitudeGuidance setSpeedFraction(float fraction) {
		this.speedFraction = Mth.clamp(fraction, 0f, 1f);
		return this;
	}

	/** The steepest climb and dive it pitches to, degrees (20 and 30 by default). */
	public HeadingAltitudeGuidance setPitchLimits(float maxClimbDegrees, float maxDiveDegrees) {
		this.maxClimb = Math.max(0f, maxClimbDegrees);
		this.maxDive = Math.max(0f, maxDiveDegrees);
		return this;
	}

	public Vec3 getTargetPoint() {
		return this.targetPoint;
	}

	/** Horizontal distance from the aircraft to the point set with flyTowards(), or NaN without one - for an addon deciding when a waypoint is reached. */
	public double horizontalDistanceTo(AircraftEntity aircraft) {
		if (this.targetPoint == null) {
			return Double.NaN;
		}
		double dx = this.targetPoint.x - aircraft.getX();
		double dz = this.targetPoint.z - aircraft.getZ();
		return Math.sqrt(dx * dx + dz * dz);
	}

	@Override
	public Command tudursvehiclemod$guide(AircraftEntity aircraft, State state) {
		float yaw = this.heading;
		double targetY = this.altitude;
		if (this.targetPoint != null) {
			double dx = this.targetPoint.x - aircraft.getX();
			double dz = this.targetPoint.z - aircraft.getZ();
			if (dx * dx + dz * dz > 1.0e-4) {
				// The entity convention: yaw 0 faces +Z, 90 faces -X.
				yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			}
			targetY = this.targetPoint.y;
		}

		boolean nearStall = state.speed() < state.stallRecoverySpeed() * STALL_MARGIN;
		float climb = Double.isNaN(targetY) ? 0f : (float) (targetY - aircraft.getY()) * PITCH_PER_BLOCK;
		climb = Mth.clamp(climb, -this.maxDive, nearStall ? 0f : this.maxClimb);

		float throttle;
		if (nearStall) {
			throttle = 1f;
		} else {
			float targetSpeed = this.speedFraction * state.maxSpeed();
			float shortfall = state.maxSpeed() > 0f ? (targetSpeed - state.speed()) / state.maxSpeed() : 0f;
			throttle = Mth.clamp(this.speedFraction + shortfall * THROTTLE_PER_SPEED_ERROR, 0f, 1f);
		}
		// Pitch is the entity convention: negative is nose up.
		return Command.of(yaw, -climb, throttle);
	}
}
