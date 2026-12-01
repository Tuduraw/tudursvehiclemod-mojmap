package com.example.tudursvehiclemod.asset;

/** A weapon's tracer rounds, illumination (flare) rounds and how readily its hits cause status effects - weapon file keys:
 *
 * <ul>
 * <li>TracerRatio = n: every n-th round fired is a tracer (1: all of them; 0 or absent: none). TracerColor = A, R, G, B (or 0xAARRGGBB): its glow's colour, the alpha its strength. TracerBrightness = 0-15: how much light it gives off as it flies (as a block light level; 0: it glows but lights nothing).</li>
 * <li>IlluminationTime = ticks: that long after firing the round stops being a weapon (no hit, no explosion) and becomes a flare - it slows to IlluminationFallSpeed (blocks a tick) and drifts down, glowing IlluminationColor and lighting the area around it (IlluminationBrightness, 0-15, out to IlluminationRadius blocks) for IlluminationDuration ticks, then burns out. On the ground it keeps burning where it landed. Absent: an ordinary round.</li>
 * <li>StatusEffectChance = multiplier: on the chances of the status effects its hits (and its explosion) cause - 1 (absent) as configured, below 1 rarer, 0 never, above 1 more often. Multiplied with the struck vehicle's own status_effect_chance.</li>
 * </ul>
 * Kept as its own record at the end of WeaponStats, so these keys add a single component there. */
public record WeaponEffects(
		int tracerRatio,
		int tracerColor,
		int tracerBrightness,
		int illuminationTicks,
		int illuminationDurationTicks,
		float illuminationFallSpeed,
		int illuminationColor,
		int illuminationBrightness,
		float illuminationRadius,
		float statusEffectChance) {

	public static final int DEFAULT_TRACER_COLOR = 0xFFFF9030;
	public static final int DEFAULT_TRACER_BRIGHTNESS = 8;
	public static final int DEFAULT_ILLUMINATION_DURATION_TICKS = 600;
	public static final float DEFAULT_ILLUMINATION_FALL_SPEED = 0.06f;
	public static final int DEFAULT_ILLUMINATION_COLOR = 0xFFFFF0D0;
	public static final int DEFAULT_ILLUMINATION_BRIGHTNESS = 15;
	public static final float DEFAULT_ILLUMINATION_RADIUS = 32f;
	/** The farthest an illumination round lights (blocks) - the lighting checks every queried position against it. */
	public static final float MAX_ILLUMINATION_RADIUS = 64f;

	public static final WeaponEffects NONE = new WeaponEffects(0, DEFAULT_TRACER_COLOR, DEFAULT_TRACER_BRIGHTNESS,
			-1, DEFAULT_ILLUMINATION_DURATION_TICKS, DEFAULT_ILLUMINATION_FALL_SPEED, DEFAULT_ILLUMINATION_COLOR,
			DEFAULT_ILLUMINATION_BRIGHTNESS, DEFAULT_ILLUMINATION_RADIUS, 1f);

	/** Whether shot number shotIndex (0, 1, 2... per weapon) is a tracer: the first of every tracerRatio. */
	public boolean isTracerShot(int shotIndex) {
		return this.tracerRatio > 0 && Math.floorMod(shotIndex, this.tracerRatio) == 0;
	}

	public boolean hasTracers() {
		return this.tracerRatio > 0;
	}

	public boolean hasIllumination() {
		return this.illuminationTicks >= 0;
	}
}
