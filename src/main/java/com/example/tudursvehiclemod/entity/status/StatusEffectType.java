package com.example.tudursvehiclemod.entity.status;

import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import com.example.tudursvehiclemod.entity.ShipEntity;
import com.example.tudursvehiclemod.entity.StaticEmplacementEntity;

/** The kinds of damage a vehicle can suffer from a hit beyond its health (VehicleStatusEffects): each at severity 1 (light), 2 (serious) or 3 (critical). In this order on the HUD, and for which one a manual repair takes first among equally severe ones. */
public enum StatusEffectType {

	/** Burns the vehicle's health away (fireDamagePerSecond). */
	FIRE("fire"),
	/** Water coming in: slower (floodingSpeedMultiplier), and from severity 2 losing health (floodingDamagePerSecond). Ships and submarines only. */
	FLOODING("flooding"),
	/** Damaged engine: a lower top speed (engineSpeedMultiplier) - at severity 3 by default none at all, the engine has stopped. Not for an emplacement, which has no engine. */
	ENGINE_FAILURE("engine_failure"),
	/** Fuel running out of the tank (fuelLeakPerSecond, of the vehicle's own max fuel). Only for a vehicle that uses fuel. */
	FUEL_LEAK("fuel_leak");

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
		};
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
