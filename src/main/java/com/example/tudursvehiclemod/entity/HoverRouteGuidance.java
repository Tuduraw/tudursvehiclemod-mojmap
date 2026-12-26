package com.example.tudursvehiclemod.entity;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/**
 * A ready-made RotorcraftGuidance: flies to a point and hovers there, or hovers where it is, or lands. An addon steps through its own
 * waypoints by changing the target (flyTo(), setAltitude(), setHeading(), setSpeedFraction(), land()) - the object keeps no route of its
 * own. One instance per vehicle; server side.
 *
 * <p>It faces the point it is flying to (unless given a heading of its own with setHeading()) and slows down in time to stop at it.
 */
public class HoverRouteGuidance implements RotorcraftGuidance {

	/** Within this horizontal distance (blocks) of the point it no longer turns to face it. */
	private static final double FACE_TARGET_DISTANCE = 3.0;
	/** Ticks of full climb the height error is worth: below that the climb eases off, slowly enough for the lift to follow. */
	private static final float CLIMB_LEAD_TICKS = 60f;

	/** How fast it comes down to land (blocks a tick), if the vehicle can. */
	private static final float LANDING_SPEED = 0.15f;

	private Vec3 targetPoint;
	private double altitude = Double.NaN;
	private float heading = Float.NaN;
	private float speedFraction = 0.8f;
	private boolean landing;

	/** Flies to point and hovers there, at its height. Null hovers where it is. Calls off a landing. */
	public HoverRouteGuidance flyTo(Vec3 point) {
		this.targetPoint = point;
		this.altitude = point == null ? Double.NaN : point.y;
		this.landing = false;
		return this;
	}

	/** Holds this height (block Y) instead of the point's; NaN keeps the current one. Calls off a landing. */
	public HoverRouteGuidance setAltitude(double y) {
		this.altitude = y;
		this.landing = false;
		return this;
	}

	/** Keeps facing this way (getYRot() convention, degrees), moving sideways or backwards as needed; NaN (the default) faces the point it flies to. */
	public HoverRouteGuidance setHeading(float yaw) {
		this.heading = yaw;
		return this;
	}

	/** The fastest it flies, a fraction of its top speed (0.8 by default). */
	public HoverRouteGuidance setSpeedFraction(float fraction) {
		this.speedFraction = Mth.clamp(fraction, 0f, 1f);
		return this;
	}

	/** Comes down where the point is (or where it is, without one) and stays down. */
	public HoverRouteGuidance land() {
		this.landing = true;
		return this;
	}

	public Vec3 getTargetPoint() {
		return this.targetPoint;
	}

	/** Horizontal distance from the vehicle to the point set with flyTo(), or NaN without one - for an addon deciding when a waypoint is reached. */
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
		float climb = 0f;
		if (this.landing) {
			climb = state.grounded() ? -1f : -Math.min(1f, LANDING_SPEED / state.maxClimbSpeed());
		} else if (!Double.isNaN(this.altitude)) {
			climb = (float) Mth.clamp((this.altitude - vehicle.getY()) / (state.maxClimbSpeed() * CLIMB_LEAD_TICKS), -1.0, 1.0);
		}
		if (this.targetPoint == null || state.maxSpeed() <= 0f) {
			return new Command(this.heading, 0f, 0f, climb);
		}

		double dx = this.targetPoint.x - vehicle.getX();
		double dz = this.targetPoint.z - vehicle.getZ();
		double distance = Math.sqrt(dx * dx + dz * dz);
		float yaw = this.heading;
		if (Float.isNaN(yaw) && distance > FACE_TARGET_DISTANCE) {
			// The entity convention: yaw 0 faces +Z, 90 faces -X.
			yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
		}
		if (distance < 1.0e-3) {
			return new Command(yaw, 0f, 0f, climb);
		}
		// The speed follows the command by the vehicle's acceleration a tick: a quarter of that as the gain on the distance stops it at the point without running past.
		double gain = Mth.clamp(vehicle.getDefinition().acceleration(), 0.01f, 1.0f) / 4.0;
		double fraction = Math.min(this.speedFraction, distance * gain / state.maxSpeed());
		double yawRad = Math.toRadians(vehicle.getYRot());
		double ux = dx / distance;
		double uz = dz / distance;
		float forward = (float) ((-Math.sin(yawRad) * ux + Math.cos(yawRad) * uz) * fraction);
		float right = (float) ((-Math.cos(yawRad) * ux - Math.sin(yawRad) * uz) * fraction);
		return new Command(yaw, forward, right, climb);
	}
}
