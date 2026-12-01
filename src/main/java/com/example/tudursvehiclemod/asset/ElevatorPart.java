package com.example.tudursvehiclemod.asset;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;

/** One elevator (the vehicle JSON's "elevator_parts"): an OBJ group that tilts about its own pivot and axis as the aircraft pitches - by maxAngle once it pitches at fullRate degrees a tick or faster (nose up one way, nose down the other), in proportion below that, back to level as the pitching stops. See ElevatorParts and AircraftEntity.tudursvehiclemod$getElevatorPitchRate(). */
public record ElevatorPart(
		String part,
		double pivotX, double pivotY, double pivotZ,
		double axisX, double axisY, double axisZ,
		float maxAngle,
		float fullRate
) {
	/** The default fullRate (degrees a tick): a firm pull on the stick. */
	public static final float DEFAULT_FULL_RATE = 4.0f;

	public static final Codec<ElevatorPart> CODEC = RecordCodecBuilder.create(instance -> instance.group(
			Codec.STRING.fieldOf("part").forGetter(ElevatorPart::part),
			Codec.DOUBLE.optionalFieldOf("pivot_x", 0.0).forGetter(ElevatorPart::pivotX),
			Codec.DOUBLE.optionalFieldOf("pivot_y", 0.0).forGetter(ElevatorPart::pivotY),
			Codec.DOUBLE.optionalFieldOf("pivot_z", 0.0).forGetter(ElevatorPart::pivotZ),
			Codec.DOUBLE.optionalFieldOf("axis_x", 1.0).forGetter(ElevatorPart::axisX),
			Codec.DOUBLE.optionalFieldOf("axis_y", 0.0).forGetter(ElevatorPart::axisY),
			Codec.DOUBLE.optionalFieldOf("axis_z", 0.0).forGetter(ElevatorPart::axisZ),
			Codec.FLOAT.optionalFieldOf("max_angle", 20.0f).forGetter(ElevatorPart::maxAngle),
			Codec.FLOAT.optionalFieldOf("full_rate", DEFAULT_FULL_RATE).forGetter(ElevatorPart::fullRate)
	).apply(instance, ElevatorPart::new));
}
