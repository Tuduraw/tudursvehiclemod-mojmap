package com.example.tudursvehiclemod.asset;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.resources.Identifier;

/** A vehicle's roll settings - "roll_rate", "max_roll" and "roll_response" - each replacing its vehicle type's own value when set:
 *
 * <ul>
 * <li>roll_rate (degrees a tick): how fast the left/right keys roll it - an aircraft (and a VTOL flying as one; also the bank an autopilot's turn builds up at), a helicopter in manual mode. Default 6.</li>
 * <li>max_roll (degrees): the most it rolls - for an aircraft and a helicopter in manual mode, a bank limit (unset: none, full rolls; the autopilot's turns bank 75 at most, and no further than this); for a helicopter otherwise, a ship and a submarine on the surface, how far it leans with the left/right keys (default 20, 8, 8).</li>
 * <li>roll_response (0 to 1): how quickly the roll catches up with the keys each tick - 1 at once, lower more slowly. For an aircraft, its roll rate's (default 0.2, as its yaw and pitch); for a helicopter in manual mode, its roll rate's (0.15); for a helicopter otherwise, a ship and a submarine, the lean's (0.2, 0.0513, 0.0513).</li>
 * </ul>
 * A ground vehicle's roll follows the ground and takes none of them.
 *
 * Read by VehicleDefinitionReloadListener from the same file as the definition - as StatusEffectChances and the others are - rather than kept in the VehicleDefinition record, so adding them changes no constructor (addon mods build VehicleDefinitions themselves). */
public final class RollSettings {

	private RollSettings() {
	}

	/** One vehicle's values; NaN: unset (its type's own). */
	public record Values(float rate, float max, float response) {
		public static final Values NONE = new Values(Float.NaN, Float.NaN, Float.NaN);

		/** roll_rate, or typeDefault. */
		public float rateOr(float typeDefault) {
			return Float.isNaN(this.rate) ? typeDefault : this.rate;
		}

		/** max_roll, or typeDefault (NaN, or anything not above 0, for no limit where there is none by default). */
		public float maxOr(float typeDefault) {
			return Float.isNaN(this.max) ? typeDefault : this.max;
		}

		/** roll_response, or typeDefault. */
		public float responseOr(float typeDefault) {
			return Float.isNaN(this.response) ? typeDefault : this.response;
		}
	}

	private static volatile Map<Identifier, Values> values = Map.of();

	/** The vehicle's values (all unset when it sets none). */
	public static Values of(Identifier vehicleId) {
		Values value = vehicleId == null ? null : values.get(vehicleId);
		return value != null ? value : Values.NONE;
	}

	/** The values from a reload. */
	public static void setAll(Map<Identifier, Values> all) {
		values = Map.copyOf(all);
	}

	/** A vehicle file's values into all (replacing whatever an earlier file with the same id had). Each is read on its own: a missing or malformed one stays unset; roll_rate is kept to 0..90, max_roll to 0..180, roll_response to 0.001..1. */
	static void read(Identifier vehicleId, JsonElement json, Map<Identifier, Values> all) {
		all.remove(vehicleId);
		if (!(json instanceof JsonObject object)) {
			return;
		}
		float rate = number(object, "roll_rate", 0f, 90f);
		float max = number(object, "max_roll", 0f, 180f);
		float response = number(object, "roll_response", 0.001f, 1f);
		if (!Float.isNaN(rate) || !Float.isNaN(max) || !Float.isNaN(response)) {
			all.put(vehicleId, new Values(rate, max, response));
		}
	}

	private static float number(JsonObject object, String key, float min, float max) {
		JsonElement value = object.get(key);
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			return Float.NaN;
		}
		float number = value.getAsFloat();
		return Float.isFinite(number) ? Math.max(min, Math.min(max, number)) : Float.NaN;
	}

	static Map<Identifier, Values> newMap() {
		return new HashMap<>();
	}
}
