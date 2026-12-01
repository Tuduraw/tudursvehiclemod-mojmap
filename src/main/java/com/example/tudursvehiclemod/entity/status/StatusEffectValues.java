package com.example.tudursvehiclemod.entity.status;

import java.util.LinkedHashMap;
import java.util.Map;

/** Every number the status effects work by (VehicleStatusEffects). Each array has one value per severity: [severity 1, severity 2, severity 3]. The defaults here are the Normal difficulty (StatusEffectDifficulty); in the config they are the Custom difficulty's values (VehicleModServerConfig.statusEffects.custom), read as written there. Written to JSON by Gson, as part of the server config or a world's own settings file (StatusEffectSettings). */
public final class StatusEffectValues {

	/** Chance (0-1) of each status effect at each severity from one hit: "fire", "flooding", "engine_failure", "fuel_leak" (StatusEffectType ids), each [severity 1, 2, 3]. One hit rolls each kind the vehicle can have, the most severe first: severity 3 at its chance, else severity 2 at its own, else severity 1. A hit smaller than fullChanceDamageFraction of the vehicle's max health rolls at a proportionally smaller chance. */
	public Map<String, double[]> chances = defaultChances();

	/** A hit doing at least this fraction of the vehicle's max health rolls at the full chance; a smaller one at chance x (damage / (this x max health)) - so a machine gun's many small hits don't set a vehicle on fire every second. */
	public double fullChanceDamageFraction = 0.1;

	/** Seconds until a status effect goes away on its own, per severity. -1: never - it needs a manual repair. */
	public int[] autoRepairSeconds = {10, 20, -1};

	/** Seconds a manual repair takes, per severity of the effect being repaired (0: at once). One press of the repair key repairs every status effect the vehicle has together, each finishing after its own time (VehicleStatusEffects.requestManualRepair()). Normal: all at once; the Hard and Realistic difficulties take time. */
	public int[] manualRepairSeconds = {0, 0, 0};

	/** Damage the vehicle takes from hits is multiplied by this, per the most severe status effect it has (none: 1). */
	public double[] damageTakenMultiplier = {1.0, 1.1, 1.25};

	/** Fire: health lost per second, as a fraction of max health. */
	public double[] fireDamagePerSecond = {0.003, 0.008, 0.015};

	/** Flooding: top speed multiplier. */
	public double[] floodingSpeedMultiplier = {0.85, 0.6, 0.35};

	/** Flooding: health lost per second, as a fraction of max health. */
	public double[] floodingDamagePerSecond = {0.0, 0.002, 0.006};

	/** Engine failure: the highest throttle left, as a fraction of full (0: the engine has stopped, as with an empty tank). A helicopter's or VTOL's lift too, where 0.5 holds a hover. A vehicle flying itself (an autopilot) has its top speed lowered by it instead (at least 0.05). */
	public double[] engineMaxThrottle = {0.7, 0.5, 0.0};

	/** Fuel leak: fuel lost per second, as a fraction of the vehicle's max fuel. */
	public double[] fuelLeakPerSecond = {0.004, 0.012, 0.03};

	/** The item a manual repair uses up (an item id). Not used up in creative mode. An empty id: no item needed. */
	public String repairItem = "minecraft:iron_ingot";
	/** How many repairItem a manual repair of one status effect uses up, per its severity (0: none). Repairing several together uses up the sum. */
	public int[] repairItemCounts = {1, 2, 3};

	static Map<String, double[]> defaultChances() {
		Map<String, double[]> chances = new LinkedHashMap<>();
		chances.put(StatusEffectType.FIRE.id, new double[]{0.05, 0.02, 0.008});
		chances.put(StatusEffectType.FLOODING.id, new double[]{0.06, 0.025, 0.01});
		chances.put(StatusEffectType.ENGINE_FAILURE.id, new double[]{0.04, 0.015, 0.006});
		chances.put(StatusEffectType.FUEL_LEAK.id, new double[]{0.05, 0.02, 0.008});
		return chances;
	}

	/** The chance of type at severity (1-3), 0 when the table doesn't give one. */
	public double chance(StatusEffectType type, int severity) {
		double[] row = this.chances == null ? null : this.chances.get(type.id);
		return at(row, severity, 0.0);
	}

	/** row[severity - 1], or fallback when the array is missing or too short (a hand-edited file). */
	static double at(double[] row, int severity, double fallback) {
		return row != null && severity >= 1 && severity <= row.length ? row[severity - 1] : fallback;
	}

	static int at(int[] row, int severity, int fallback) {
		return row != null && severity >= 1 && severity <= row.length ? row[severity - 1] : fallback;
	}

	/** A deep copy (presets are built from the defaults without touching them). */
	public StatusEffectValues copy() {
		StatusEffectValues copy = new StatusEffectValues();
		copy.chances = new LinkedHashMap<>();
		if (this.chances != null) {
			this.chances.forEach((id, row) -> copy.chances.put(id, row == null ? null : row.clone()));
		}
		copy.fullChanceDamageFraction = this.fullChanceDamageFraction;
		copy.autoRepairSeconds = this.autoRepairSeconds == null ? null : this.autoRepairSeconds.clone();
		copy.manualRepairSeconds = this.manualRepairSeconds == null ? null : this.manualRepairSeconds.clone();
		copy.damageTakenMultiplier = this.damageTakenMultiplier == null ? null : this.damageTakenMultiplier.clone();
		copy.fireDamagePerSecond = this.fireDamagePerSecond == null ? null : this.fireDamagePerSecond.clone();
		copy.floodingSpeedMultiplier = this.floodingSpeedMultiplier == null ? null : this.floodingSpeedMultiplier.clone();
		copy.floodingDamagePerSecond = this.floodingDamagePerSecond == null ? null : this.floodingDamagePerSecond.clone();
		copy.engineMaxThrottle = this.engineMaxThrottle == null ? null : this.engineMaxThrottle.clone();
		copy.fuelLeakPerSecond = this.fuelLeakPerSecond == null ? null : this.fuelLeakPerSecond.clone();
		copy.repairItem = this.repairItem;
		copy.repairItemCounts = this.repairItemCounts == null ? null : this.repairItemCounts.clone();
		return copy;
	}
}
