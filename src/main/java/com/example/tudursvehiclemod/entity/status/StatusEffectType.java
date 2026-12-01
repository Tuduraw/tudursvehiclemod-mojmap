package com.example.tudursvehiclemod.entity.status;

import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import com.example.tudursvehiclemod.entity.ShipEntity;
import com.example.tudursvehiclemod.entity.StaticEmplacementEntity;

/** The kinds of damage a vehicle can suffer beyond its health (VehicleStatusEffects): each at severity 1 (light), 2 (serious) or 3 (critical) - or, for one with a fixed severity (fixedSeverity()), always at that one, shown without it. In this order on the HUD, and for which one a manual repair takes first among equally lasting ones. */
public enum StatusEffectType {

	/** Burns the vehicle's health away (fireDamagePerSecond). */
	FIRE("fire"),
	/** Water coming in: slower (floodingSpeedMultiplier), and from severity 2 losing health (floodingDamagePerSecond). Ships and submarines only. */
	FLOODING("flooding"),
	/** Damaged engine: a lower highest throttle (engineMaxThrottle: 70%, 50%, 0% by default) - at 0 the engine has stopped, as with an empty tank. Not for an emplacement, which has no engine. */
	ENGINE_FAILURE("engine_failure"),
	/** Fuel running out of the tank (fuelLeakPerSecond, of the vehicle's own max fuel). Only for a vehicle that uses fuel. */
	FUEL_LEAK("fuel_leak"),
	/** Landed with the landing gear up (AircraftEntity): no control at all until it is repaired by hand, which also lowers the gear. Never from a hit, never repairs itself (on any difficulty), and always critical - repaired only with the aircraft stopped, at a critical repair's time and items. Only for an aircraft with a landing gear part. */
	BELLY_LANDING("belly_landing");

	/** Used in the config (StatusEffectValues' chance tables), commands, HUD variables (status_<id>) and lang keys (status.tudursvehiclemod.<id>). */
	public final String id;

	StatusEffectType(String id) {
		this.id = id;
	}

	/** Whether vehicle can have this at all. */
	public boolean appliesTo(AbstractVehicleEntity vehicle) {
		return switch (this) {
			case FIRE -> true;
			case FLOODING -> vehicle instanceof ShipEntity || vehicle instanceof com.example.tudursvehiclemod.entity.SubmarineEntity;
			case ENGINE_FAILURE -> !(vehicle instanceof StaticEmplacementEntity);
			case FUEL_LEAK -> vehicle.getMaxFuel() > 0f;
			case BELLY_LANDING -> vehicle instanceof com.example.tudursvehiclemod.entity.AircraftEntity && vehicle.tudursvehiclemod$hasLandingGearPart();
		};
	}

	/** Whether a hit can cause it (VehicleStatusEffects.onHit()). */
	public boolean fromHits() {
		return this != BELLY_LANDING;
	}

	/** Whether it repairs itself after a while (autoRepairSeconds) - else only by hand, whatever the difficulty. */
	public boolean repairsItself() {
		return this != BELLY_LANDING;
	}

	/** The one severity it always has (shown without it), or 0: 1-3, by how bad. */
	public int fixedSeverity() {
		return this == BELLY_LANDING ? MAX_SEVERITY : 0;
	}

	/** Whether it makes hits do more damage (damageTakenMultiplier, by the worst one). */
	public boolean raisesDamageTaken() {
		return this != BELLY_LANDING;
	}

	public static StatusEffectType byId(String id) {
		for (StatusEffectType type : values()) {
			if (type.id.equalsIgnoreCase(id)) {
				return type;
			}
		}
		return null;
	}

	/** Lang key of its name (status.tudursvehiclemod.fire, ...). */
	public String langKey() {
		return "status.tudursvehiclemod." + this.id;
	}

	/** The highest severity there is. */
	public static final int MAX_SEVERITY = 3;
}
