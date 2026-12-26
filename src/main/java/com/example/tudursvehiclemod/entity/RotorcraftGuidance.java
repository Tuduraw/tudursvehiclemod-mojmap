package com.example.tudursvehiclemod.entity;

/**
 * Flies an unmanned helicopter (HelicopterEntity, and a VtolEntity in helicopter mode) through its own normal physics: a stand-in pilot
 * that, once a tick, says which way to face, how fast to move and whether to climb - in place of what a player's view and keys would
 * give. Installed on the server with AbstractVehicleEntity#tudursvehiclemod$setRotorcraftGuidance(). The fixed-wing counterpart is
 * AircraftGuidance, the car/ship/submarine one SurfaceGuidance.
 *
 * <p>The command goes in only where a player's input does; the rest runs as it does for a player: how fast the lift builds up and dies
 * away, the lean into the direction of travel, acceleration, the loss of lift in a steep bank, staying put while on the ground, fuel
 * (running dry brings it down), an engine failure's lift cap, floating or ditching, collisions and damage. Nothing sets the position,
 * velocity or attitude directly.
 *
 * <p>The guidance is asked only while it actually flies the vehicle: on the server, with no player at the controls, the vehicle not
 * destroyed, crashed, belly-landed or ditched, without an ExternalMotionController, not on one of this mod's own autopilots, and - for a
 * VTOL - in helicopter mode and not in a transition. Whenever it isn't asked, the vehicle does what an unmanned helicopter always does
 * (it levels, stops and settles gently to the ground). A VTOL can hold both this and an AircraftGuidance; the one for its current mode is asked.
 *
 * <p>Not saved; a reloaded vehicle (a new instance) needs it installed again.
 */
@FunctionalInterface
public interface RotorcraftGuidance {

	/** Called once a server tick while this guidance flies the vehicle, before its movement is worked out. Return null to leave this one tick to the vehicle's unmanned default. */
	Command tudursvehiclemod$guide(AbstractVehicleEntity vehicle, State state);

	/**
	 * What the vehicle should be doing - targets, not values to set.
	 *
	 * @param yaw     the heading to face, degrees, the entity convention (getYRot()); NaN keeps the current one. It turns at up to 3 times
	 *                the vehicle's turn_speed a tick
	 * @param forward the speed ahead as a fraction of top speed, -1 to 1; backwards only as far as the vehicle's reverse_throttle allows (by
	 *                default not at all). NaN = 0
	 * @param right   the speed to the right as a fraction of top speed, -1 (left) to 1. NaN = 0
	 * @param climb   the climb as a fraction of the vehicle's fastest climb, -1 (down) to 1; 0 or NaN holds the height
	 */
	record Command(float yaw, float forward, float right, float climb) {
		/** Hover: keep the heading and the height. */
		public static final Command HOVER = new Command(Float.NaN, 0f, 0f, 0f);
	}

	/**
	 * The vehicle's state at the start of this tick, read only. Speeds are in blocks a tick. Position and heading come from the vehicle
	 * itself (position(), getYRot()).
	 *
	 * @param grounded      on the ground (or floating): it turns and moves only once it has lifted off
	 * @param forwardSpeed  the speed ahead (negative going backwards)
	 * @param rightSpeed    the speed to the right (negative to the left)
	 * @param verticalSpeed the climb (negative going down)
	 * @param maxSpeed      the top horizontal speed right now (a VTOL's hover speed)
	 * @param maxClimbSpeed the fastest climb
	 * @param lift          the lift now, as a climb fraction: -1 none, 0 a hover, 1 full
	 * @param throttleCap   the share of full power the engine gives (below 1 with an engine failure - under 0.5 it can't hold a hover; 0 out of fuel or stopped)
	 */
	record State(boolean grounded, float forwardSpeed, float rightSpeed, float verticalSpeed, float maxSpeed, float maxClimbSpeed,
				 float lift, float throttleCap) {
	}
}
