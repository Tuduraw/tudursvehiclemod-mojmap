package com.example.tudursvehiclemod.asset;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** A vehicle's elevators and rudders - the vehicle JSON's "elevator_parts" and "rudder_parts" (ElevatorPart). Read by VehicleDefinitionReloadListener from the same file as the definition - as DamageZone and BellyLandingOffsets are - rather than kept in the VehicleDefinition record, so adding them changes no constructor (addon mods build VehicleDefinitions themselves). Their OBJ groups are left out of the static body and drawn tilted (VehicleEntityRenderer). */
public final class ElevatorParts {

	private static final Logger LOGGER = LoggerFactory.getLogger("VehicleMod/ElevatorParts");

	private ElevatorParts() {
	}

	/** A vehicle's elevators and rudders (either list may be empty). */
	public record Surfaces(List<ElevatorPart> elevators, List<ElevatorPart> rudders) {
	}

	private static volatile Map<Identifier, Surfaces> parts = Map.of();

	/** The vehicle's elevators (none when it has no "elevator_parts"). */
	public static List<ElevatorPart> of(Identifier vehicleId) {
		Surfaces surfaces = vehicleId == null ? null : parts.get(vehicleId);
		return surfaces != null ? surfaces.elevators() : List.of();
	}

	/** The vehicle's rudders (none when it has no "rudder_parts"). */
	public static List<ElevatorPart> rudders(Identifier vehicleId) {
		Surfaces surfaces = vehicleId == null ? null : parts.get(vehicleId);
		return surfaces != null ? surfaces.rudders() : List.of();
	}

	public static void setAll(Map<Identifier, Surfaces> values) {
		parts = Map.copyOf(values);
	}

	/** A vehicle file's "elevator_parts" and "rudder_parts" into values (replacing whatever an earlier file with the same id had). A malformed list is logged and left out. */
	static void read(Identifier vehicleId, JsonElement json, Map<Identifier, Surfaces> values) {
		values.remove(vehicleId);
		if (!json.isJsonObject()) {
			return;
		}
		List<ElevatorPart> elevators = readList(vehicleId, json.getAsJsonObject().get("elevator_parts"), "elevator_parts", ElevatorPart.CODEC);
		List<ElevatorPart> rudders = readList(vehicleId, json.getAsJsonObject().get("rudder_parts"), "rudder_parts", ElevatorPart.RUDDER_CODEC);
		if (!elevators.isEmpty() || !rudders.isEmpty()) {
			values.put(vehicleId, new Surfaces(elevators, rudders));
		}
	}

	private static List<ElevatorPart> readList(Identifier vehicleId, JsonElement list, String key, com.mojang.serialization.Codec<ElevatorPart> codec) {
		if (list == null) {
			return List.of();
		}
		return codec.listOf().parse(JsonOps.INSTANCE, list)
				.resultOrPartial(error -> LOGGER.warn("Invalid {} in {}: {}", key, vehicleId, error))
				.map(List::copyOf)
				.orElse(List.of());
	}

	static Map<Identifier, Surfaces> newMap() {
		return new HashMap<>();
	}
}
