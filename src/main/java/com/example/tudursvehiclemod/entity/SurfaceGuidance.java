package com.example.tudursvehiclemod.entity;

/**
 * Drives an unmanned car, ship or submarine (CarEntity, ShipEntity, SubmarineEntity) through its own normal physics: a stand-in
 * driver that, once a tick, says which way to head and how fast to go - in place of what a player's keys would give. Installed on
 * the server with AbstractVehicleEntity#tudursvehiclemod$setSurfaceGuidance(). The fixed-wing counterpart is AircraftGuidance.
 *
 * <p>The command is turned into the same throttle and steering inputs a player's W/S and A/D keys give (and a Drone Center ground
 * route gives), and the vehicle's ordinary driven-vehicle physics run on them: the throttle's own pace and its pause when switching
 * between forward and reverse, the pivot-turn limit, the slowdown uphill, crawler tracks' turning, fuel use (running dry stops the
 * engine), an engine failure's throttle cap, damage, fording, running aground and sinking. Nothing sets the position, velocity or
 * heading directly. The inputs are synced, so every client runs the vehicle the same way it does for a ground route.
 *
 * <p>The guidance is asked only while it actually drives the vehicle: on the server, with no player at the controls, the vehicle
 * neither destroyed nor sinking, without an ExternalMotionController, and not on one of this mod's own autopilots
 * (AbstractVehicleEntity#tudursvehiclemod$getBuiltInAutopilot(): a Drone Center link or its ground route, a Midget route). Whenever
 * it isn't asked, the vehicle does what an unmanned vehicle always does (the throttle spools down, the steering centres).
 *
 * <p>Not saved; a reloaded vehicle (a new instance) needs it installed again.
 */
@FunctionalInterface
public interface SurfaceGuidance {

	/**
	 * Called once a server tick while this guidance drives the vehicle, before its throttle and steering are worked out. Return null
	 * to leave this one tick to the vehicle's unmanned default (throttle spooling down, no steering).
	 */
	Command tudursvehiclemod$guide(AbstractVehicleEntity vehicle, State state);

	/**
	 * What the vehicle should be doing - targets, not values to set: it steers and moves its throttle towards them at its own pace.
	 *
	 * @param yaw   the heading to steer for, degrees, the entity convention (getYRot()); NaN steers straight ahead
	 * @param speed the throttle to hold, as a fraction of top speed: 0 to 1 forward, negative in reverse (down to the vehicle's
	 *              reverse_throttle); NaN keeps the current throttle. An engine failure caps it as it does a player's
	 * @param depth a submarine's depth below the surface, blocks. Not used yet (reserved for depth control); pass NaN
	 */
	record Command(float yaw, float speed, float depth) {
		/** A heading and a throttle. */
		public static Command of(float yaw, float speed) {
			return new Command(yaw, speed, Float.NaN);
		}
	}

	/**
	 * The vehicle's state at the start of this tick, read only. Speeds are in blocks a tick. Position and heading come from the
	 * vehicle itself (position(), getYRot()).
	 *
	 * @param speed       the speed along its heading (negative while going backwards)
	 * @param maxSpeed    the top speed at full throttle right now (a submerged submarine's is its dive speed)
	 * @param throttle    the current throttle (negative in reverse)
	 * @param throttleCap the highest throttle the engine gives (below 1 with an engine failure; 0 out of fuel or stopped)
	 * @param onGround    standing on blocks (a car on the ground, a ship aground)
	 */
	record State(float speed, float maxSpeed, float throttle, float throttleCap, boolean onGround) {
	}
}
