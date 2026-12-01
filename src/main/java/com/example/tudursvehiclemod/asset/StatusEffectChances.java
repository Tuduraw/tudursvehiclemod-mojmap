package com.example.tudursvehiclemod.asset;

import com.google.gson.JsonElement;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;

/** A vehicle's "status_effect_chance": a multiplier on the chances of the status effects hits cause it (entity.status.VehicleStatusEffects.onHit()) - 1 (absent) as configured, below 1 rarer, 0 never, above 1 more often. Multiplied with the hitting weapon's own StatusEffectChance (WeaponEffects).
 *
 * Read by VehicleDefinitionReloadListener from the same file as the definition - as DamageZone and BellyLandingOffsets are - rather than kept in the VehicleDefinition record, so adding it changes no constructor (addon mods build VehicleDefinitions themselves). */
public final class StatusEffectChances {

	private StatusEffectChances() {
	}

	private static volatile Map<Identifier, Float> multipliers = Map.of();

	/** The vehicle's multiplier (1 when it sets none). */
	public static float of(Identifier vehicleId) {
		Float value = vehicleId == null ? null : multipliers.get(vehicleId);
		return value != null ? value : 1f;
	}

	/** The values from a reload. */
	public static void setAll(Map<Identifier, Float> values) {
		multipliers = Map.copyOf(values);
	}

	/** A vehicle file's value into values (replacing whatever an earlier file with the same id had). A missing, malformed or negative value is left out (1). */
	static void read(Identifier vehicleId, JsonElement json, Map<Identifier, Float> values) {
		values.remove(vehicleId);
		if (!json.isJsonObject()) {
			return;
		}
		JsonElement value = json.getAsJsonObject().get("status_effect_chance");
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			return;
		}
		float multiplier = value.getAsFloat();
		if (Float.isFinite(multiplier) && multiplier >= 0f) {
			values.put(vehicleId, multiplier);
		}
	}

	static Map<Identifier, Float> newMap() {
		return new HashMap<>();
	}
}
