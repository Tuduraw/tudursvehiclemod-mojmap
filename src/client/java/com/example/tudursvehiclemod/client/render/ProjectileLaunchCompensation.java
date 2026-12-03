package com.example.tudursvehiclemod.client.render;

import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import com.example.tudursvehiclemod.entity.projectile.VehicleProjectileEntity;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

/** Where a client draws a vehicle's round just after it's fired - from the muzzle where THIS client shows the vehicle, not where the server had the vehicle when it fired.
 *
 * <p>A round is fired on the server and reaches a client one network trip (and a tick or so) later, at the server's muzzle position of that moment. A round carries its vehicle's velocity, so in the meantime both have moved on together - except that the client already shows the vehicle further on: the pilot's own client runs ahead of the server, and its rounds appeared behind the muzzle by the vehicle's speed times that delay (a fast aircraft's tens of blocks), staying there; another player's client shows the vehicle a little behind. The round's spawn point - in the world, and in its vehicle's frame - is synced (VehicleProjectileEntity's LAUNCH_VEHICLE/LAUNCH_OFFSET/LAUNCH_POINT), so on its first frame a client works out where the round should be - its muzzle as this client shows the vehicle, plus how far the round has moved away from it since it was fired - and draws it there instead, the difference fading out over FADE_TICKS so that by the time it hits anything it's drawn where it really is.</p>
 *
 * <p>How long ago it was fired comes from how far it has come from its spawn point, not from when this client got it: under lag, rounds arrive in bursts, a few ticks' worth at once, each already further along than the last.</p>
 *
 * <p>Also the tracer streak's limit (ProjectileGlowRenderer): no longer than the round has actually come from the muzzle, so a fresh round's streak doesn't reach back behind the gun.</p> */
public final class ProjectileLaunchCompensation {

	private ProjectileLaunchCompensation() {
	}

	/** Only a round first drawn within this many ticks of being fired (how far it has come) is moved - a later one (it came into view, or into tracking range, in flight) is drawn where it is. */
	private static final double FIRST_DRAW_MAX_FLIGHT = 6.0;
	/** How long (ticks) the difference takes to fade out - a round fired at 20 blocks/tick is drawn where it really is from 200 blocks out. */
	private static final float FADE_TICKS = 10f;
	/** A larger difference than this (blocks) is taken for a mistake (the vehicle teleported, say) and ignored. */
	private static final double MAX_OFFSET = 128.0;
	/** The tracer streak's limit applies this long (ticks); a round still near its vehicle after that (a bomb falling alongside) gets its full streak. */
	private static final float TAIL_LIMIT_TICKS = 10f;

	/** Moves the round's render state (both projectile renderers' extractRenderState(), after their own) to where it's drawn - see offset(). */
	public static void apply(VehicleProjectileEntity round, net.minecraft.client.renderer.entity.state.EntityRenderState state, float partialTick) {
		Vec3 offset = offset(round, partialTick);
		state.x += offset.x;
		state.y += offset.y;
		state.z += offset.z;
	}

	/** How far to draw the round from where it is now (world axes) - added to its render position (apply()), and to the TV missile camera's. */
	public static Vec3 offset(VehicleProjectileEntity round, float partialTick) {
		float age = age(round, partialTick);
		Vec3 compensation = round.tudursvehiclemod$launchCompensation;
		if (compensation == null) {
			compensation = Vec3.ZERO;
			AbstractVehicleEntity vehicle = vehicle(round);
			Vec3 velocity = round.getDeltaMovement();
			if (vehicle != null && velocity.lengthSqr() > 1.0e-6) {
				// How long ago it was fired (ticks): how far it has come from its spawn point along its flight.
				Vec3 spawn = round.tudursvehiclemod$getLaunchPoint();
				Vec3 at = round.getPosition(partialTick);
				double flight = Math.max(0.0, at.subtract(spawn).dot(velocity) / velocity.lengthSqr());
				if (flight <= FIRST_DRAW_MAX_FLIGHT) {
					// Where the round should be: the muzzle as drawn now, plus how far the round has moved away from its vehicle in that time. The round is at spawn + (its velocity) x flight, so the difference is (muzzle now) - spawn - (the vehicle's velocity, as drawn) x flight.
					Vec3 vehicleStep = new Vec3(vehicle.getX() - vehicle.xo, vehicle.getY() - vehicle.yo, vehicle.getZ() - vehicle.zo);
					Vec3 difference = muzzle(round, vehicle, partialTick).subtract(spawn).subtract(vehicleStep.scale(flight));
					if (difference.lengthSqr() <= MAX_OFFSET * MAX_OFFSET) {
						compensation = difference;
					}
				}
			}
			round.tudursvehiclemod$launchCompensation = compensation;
			round.tudursvehiclemod$launchCompensationAge = age;
		}
		if (compensation == Vec3.ZERO) {
			return Vec3.ZERO;
		}
		float left = 1f - (age - round.tudursvehiclemod$launchCompensationAge) / FADE_TICKS;
		return left <= 0f ? Vec3.ZERO : compensation.scale(Math.min(1f, left));
	}

	/** The longest the tracer streak may be (blocks) for the round drawn at (x, y, z): how far it has come from its muzzle - the muzzle as drawn now, which moves on with the vehicle - along its flight. -1: no limit (no known vehicle, or long enough after firing). */
	public static float maxTail(VehicleProjectileEntity round, float partialTick, double x, double y, double z) {
		if (age(round, partialTick) > TAIL_LIMIT_TICKS) {
			return -1f;
		}
		AbstractVehicleEntity vehicle = vehicle(round);
		if (vehicle == null) {
			return -1f;
		}
		Vec3 velocity = round.getDeltaMovement();
		double speed = velocity.length();
		if (speed < 1.0e-4) {
			return -1f;
		}
		Vec3 muzzle = muzzle(round, vehicle, partialTick);
		double along = ((x - muzzle.x) * velocity.x + (y - muzzle.y) * velocity.y + (z - muzzle.z) * velocity.z) / speed;
		return (float) Math.max(0.0, along);
	}

	/** How long this client has had the round (ticks) at the drawn moment - for the fade and the streak limit's window: its first tick on a client runs in the same tick it arrives, so frames interpolate from where it arrived (0) to its first move (1). */
	private static float age(VehicleProjectileEntity round, float partialTick) {
		return round.tickCount <= 0 ? 0f : round.tickCount - 1 + partialTick;
	}

	private static AbstractVehicleEntity vehicle(VehicleProjectileEntity round) {
		int id = round.tudursvehiclemod$getLaunchVehicleId();
		if (id < 0) {
			return null;
		}
		return round.level().getEntity(id) instanceof AbstractVehicleEntity vehicle && !vehicle.isRemoved() ? vehicle : null;
	}

	/** The round's muzzle where the vehicle is drawn now: its spawn point in the vehicle's frame, turned and placed as the vehicle is. */
	private static Vec3 muzzle(VehicleProjectileEntity round, AbstractVehicleEntity vehicle, float partialTick) {
		Vector3f local = new Vector3f(round.tudursvehiclemod$getLaunchOffset());
		vehicle.tudursvehiclemod$getBodyOrientation(partialTick).transform(local);
		return vehicle.getPosition(partialTick).add(local.x, local.y, local.z);
	}
}
