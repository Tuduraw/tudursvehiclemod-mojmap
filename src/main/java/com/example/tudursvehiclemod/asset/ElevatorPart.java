package com.example.tudursvehiclemod.asset;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** One elevator (the vehicle JSON's "elevator_parts") or rudder ("rudder_parts"): an OBJ group that tilts about its own pivot and axis as the aircraft pitches (an elevator) or yaws (a rudder) - by maxAngle once it turns at fullRate degrees a tick or faster (nose up / nose right one way, nose down / nose left the other), in proportion below that, back to centre as the turning stops. See ElevatorParts and AircraftEntity.tudursvehiclemod$getElevatorPitchRate() / tudursvehiclemod$getRudderYawRate(). The two differ only in their defaults: an elevator turns about +X, a rudder about +Y. */
public record ElevatorPart(
		String part,
		double pivotX, double pivotY, double pivotZ,
		double axisX, double axisY, double axisZ,
		float maxAngle,
		float fullRate
) {
	/** The default fullRate (degrees a tick): a firm pull on the stick. */
	public static final float DEFAULT_FULL_RATE = 4.0f;

	/** The default fullRate for a rudder (degrees a tick): an aircraft yaws more slowly than it pitches. */
	public static final float DEFAULT_RUDDER_FULL_RATE = 3.0f;

	/** "elevator_parts": about +X by default. */
	public static final Codec<ElevatorPart> CODEC = codec(1.0, 0.0, DEFAULT_FULL_RATE);
	/** "rudder_parts": about +Y by default. */
	public static final Codec<ElevatorPart> RUDDER_CODEC = codec(0.0, 1.0, DEFAULT_RUDDER_FULL_RATE);

	private static Codec<ElevatorPart> codec(double defaultAxisX, double defaultAxisY, float defaultFullRate) {
		return RecordCodecBuilder.create(instance -> instance.group(
				Codec.STRING.fieldOf("part").forGetter(ElevatorPart::part),
				Codec.DOUBLE.optionalFieldOf("pivot_x", 0.0).forGetter(ElevatorPart::pivotX),
				Codec.DOUBLE.optionalFieldOf("pivot_y", 0.0).forGetter(ElevatorPart::pivotY),
				Codec.DOUBLE.optionalFieldOf("pivot_z", 0.0).forGetter(ElevatorPart::pivotZ),
				Codec.DOUBLE.optionalFieldOf("axis_x", defaultAxisX).forGetter(ElevatorPart::axisX),
				Codec.DOUBLE.optionalFieldOf("axis_y", defaultAxisY).forGetter(ElevatorPart::axisY),
				Codec.DOUBLE.optionalFieldOf("axis_z", 0.0).forGetter(ElevatorPart::axisZ),
				Codec.FLOAT.optionalFieldOf("max_angle", 20.0f).forGetter(ElevatorPart::maxAngle),
				Codec.FLOAT.optionalFieldOf("full_rate", defaultFullRate).forGetter(ElevatorPart::fullRate)
		).apply(instance, ElevatorPart::new));
	}
}
