package com.example.tudursvehiclemod.entity;

/**
 * Says where the occupant of one seat is taken to be looking, for the turrets that follow that seat - so an addon can lay the guns of a
 * vehicle's crew while something else (an AircraftGuidance, RotorcraftGuidance or SurfaceGuidance, this mod's own autopilot, or a player in another seat)
 * moves the vehicle. It moves nothing but the aim. Registered per seat on the server with
 * AbstractVehicleEntity#tudursvehiclemod$setSeatAim().
 *
 * <p>Only the direction the turret is asked to follow changes: turret_rotation_speed, aim_range, tilted mounts, pitch zones, the wait for
 * a turret to settle before it fires, ammo, magazines, cooldowns and reloads all work as they do for an occupant's own view. Firing is
 * still the addon's to do (tryFireWeapon(), tudursvehiclemod$tryFireWeaponAt()).
 *
 * <p>Asked once a server tick, after the vehicle has moved and before its turrets turn, and only while the seat has an occupant that
 * isn't a player - a player always aims for themselves. The answer is synced, so clients show the turret following it with nothing
 * registered on their side. Not saved: a reloaded vehicle needs it registered again.
 */
@FunctionalInterface
public interface SeatAimProvider {

	/** Where seatIndex's occupant looks this tick, or null to leave it to the occupant's own view. */
	Aim tudursvehiclemod$aim(AbstractVehicleEntity vehicle, int seatIndex);

	/**
	 * A direction in the vehicle's own frame, degrees - relative to the hull as it is banked and pitched, not to the horizon.
	 * AbstractVehicleEntity#tudursvehiclemod$aimAt() works it out for a point in the world.
	 *
	 * @param yaw   0 = straight ahead, positive = to the right
	 * @param pitch positive = below the vehicle's own level, negative = above
	 */
	record Aim(float yaw, float pitch) {
	}
}
