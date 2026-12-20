package com.example.tudursvehiclemod.entity;

/**
 * Flies an unmanned fixed-wing aircraft (AircraftEntity, and a VtolEntity in aircraft mode) through its own normal flight physics: a
 * stand-in pilot that, once a tick, says where the aircraft should point and how much throttle it should have - in place of what a
 * player's mouse and keys would give. Installed on the server with AircraftEntity#tudursvehiclemod$setGuidance().
 *
 * <p>Unlike AbstractVehicleEntity.ExternalMotionController, which replaces the vehicle's movement outright, nothing of the physics is
 * skipped: the command goes in at the two places a pilot's input does (the throttle and the attitude) and everything else - the stall
 * (its hysteresis, forceNoseDown(), the spin and the crash it leads to), the climb/dive speed, the landing gear's drag, fuel, an engine
 * failure, move() with its collisions and crash damage, landing and sinking - runs exactly as it does for a player. The command is
 * held to the same limits a player is: the aircraft's yaw/pitch/roll rates, its max_roll, the throttle step, the engine failure's
 * throttle cap.
 *
 * <p>The guidance is asked only while it actually flies the aircraft: on the server, with no player at the controls, the aircraft
 * neither crashing, belly-landed, sinking nor on one of this mod's own autopilots (a Drone Center link, its formation flight or landing
 * route, a CAS/Carrier route or glide), and - for a VTOL - in aircraft mode and not in a transition. Whenever it isn't asked, the
 * aircraft does what an unmanned aircraft always does (the throttle spools down, it levels out). It is never asked to make the aircraft
 * do anything a pilot couldn't: there is no way to clear a stall, or to set the speed, velocity, position or attitude directly. While
 * stalled the attitude command is ignored (the nose drops on its own) but the throttle command still applies, as a pilot would add
 * power to recover.
 *
 * <p>Not saved; a reloaded aircraft (a new instance) needs it installed again.
 */
@FunctionalInterface
public interface AircraftGuidance {

	/**
	 * Called once a server tick while this guidance flies the aircraft, before the aircraft's throttle and attitude are updated.
	 * Return null to leave this one tick to the aircraft's unmanned default (throttle spooling down, levelling out).
	 */
	Command tudursvehiclemod$guide(AircraftEntity aircraft, State state);

	/**
	 * What the aircraft should be doing - targets, not values to set: the aircraft turns, pitches, rolls and spools its throttle towards
	 * them at its own rates.
	 *
	 * @param yaw      the heading to point at, degrees, the entity convention (getYRot()); NaN keeps the current heading
	 * @param pitch    the nose angle, degrees, the entity convention (getXRot(): negative is nose up); NaN keeps the current pitch
	 * @param roll     the bank, degrees (getRoll()); NaN banks into the turn towards yaw by itself, as this mod's own autopilots do
	 * @param throttle 0 to 1 (no reverse in the air); NaN keeps the current throttle. An engine failure caps it as it does a pilot's
	 */
	record Command(float yaw, float pitch, float roll, float throttle) {
		/** A heading, a pitch and a throttle, banking into the turn by itself (roll NaN). */
		public static Command of(float yaw, float pitch, float throttle) {
			return new Command(yaw, pitch, Float.NaN, throttle);
		}
	}

	/**
	 * The aircraft's flight state at the start of this tick, read only. Speeds are in blocks a tick. Position and attitude come from the
	 * aircraft itself (position(), getYRot(), getXRot(), getRoll()).
	 *
	 * @param stalling           stalled: the attitude command is ignored until it recovers
	 * @param surfaced           on the ground, on water (a seaplane) or carried on a runway
	 * @param speed              the actual airspeed (the velocity's length)
	 * @param maxSpeed           the top speed right now (with the landing gear's drag)
	 * @param stallSpeed         below this airspeed it stalls
	 * @param stallRecoverySpeed a stall ends once the airspeed is back up to this
	 * @param throttle           the current throttle
	 * @param throttleCap        the highest throttle the engine gives (below 1 with an engine failure; 0 out of fuel or stopped)
	 */
	record State(boolean stalling, boolean surfaced, float speed, float maxSpeed, float stallSpeed, float stallRecoverySpeed,
				 float throttle, float throttleCap) {
	}
}
