package com.example.tudursvehiclemod.entity.status;

import java.util.Locale;

/** The status effect difficulty presets (VehicleModServerConfig.statusEffects.difficulty, or a world's own - StatusEffectSettings). Each is a set of StatusEffectValues: all start from the defaults (Normal), and change only what is listed below. Custom uses the values written in the config (or the world's file) as they are. */
public enum StatusEffectDifficulty {

	/** No status effects at all. */
	CASUAL,
	/** Only severity 1 (light) status effects, at Normal's chances. */
	EASY,
	/** The default values (StatusEffectValues). */
	NORMAL,
	/** Status effects more often, the severe ones far more: severity 1 x1.25, severity 2 x2, severity 3 x3 the Normal chances. A manual repair takes time, more for a worse one (HARD_MANUAL_REPAIR_SECONDS). */
	HARD,
	/** Hard's chances and repair times, and nothing ever repairs itself: every status effect needs a manual repair. */
	REALISTIC,
	/** The values written in the config / the world's settings file ("custom"), every item set by hand. */
	CUSTOM;

	/** Hard's and Realistic's manual repair seconds per severity (the others repair at once). */
	public static final int[] HARD_MANUAL_REPAIR_SECONDS = {3, 6, 10};

	public String id() {
		return this.name().toLowerCase(Locale.ROOT);
	}

	/** By its id (case doesn't matter); null for an unknown one. */
	public static StatusEffectDifficulty byId(String id) {
		if (id == null) {
			return null;
		}
		for (StatusEffectDifficulty difficulty : values()) {
			if (difficulty.id().equalsIgnoreCase(id.trim())) {
				return difficulty;
			}
		}
		return null;
	}

	/** The values this difficulty plays by - for CUSTOM, custom itself (null: the defaults). */
	public StatusEffectValues values(StatusEffectValues custom) {
		if (this == CUSTOM) {
			return custom != null ? custom : new StatusEffectValues();
		}
		StatusEffectValues values = new StatusEffectValues();
		switch (this) {
			case CASUAL -> values.chances.values().forEach(row -> java.util.Arrays.fill(row, 0.0));
			case EASY -> values.chances.values().forEach(row -> {
				row[1] = 0.0;
				row[2] = 0.0;
			});
			case HARD, REALISTIC -> values.chances.values().forEach(row -> {
				row[0] *= 1.25;
				row[1] *= 2.0;
				row[2] *= 3.0;
			});
			default -> {
			}
		}
		if (this == HARD || this == REALISTIC) {
			values.manualRepairSeconds = HARD_MANUAL_REPAIR_SECONDS.clone();
		}
		if (this == REALISTIC) {
			values.autoRepairSeconds = new int[]{-1, -1, -1};
		}
		return values;
	}

	/** The next one, for the config screen's cycling button. */
	public StatusEffectDifficulty next() {
		return values()[(this.ordinal() + 1) % values().length];
	}
}
