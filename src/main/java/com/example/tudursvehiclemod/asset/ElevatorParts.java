package com.example.tudursvehiclemod.asset;

import com.google.gson.JsonElement;
import com.mojang.serialization.JsonOps;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** A vehicle's elevators - the vehicle JSON's "elevator_parts" (ElevatorPart). Read by VehicleDefinitionReloadListener from the same file as the definition - as DamageZone and BellyLandingOffsets are - rather than kept in the VehicleDefinition record, so adding them changes no constructor (addon mods build VehicleDefinitions themselves). Their OBJ groups are left out of the static body and drawn tilted (VehicleEntityRenderer). */
public final class ElevatorParts {

	private static final Logger LOGGER = LoggerFactory.getLogger("VehicleMod/ElevatorParts");

	private ElevatorParts() {
	}

	private static volatile Map<Identifier, List<ElevatorPart>> parts = Map.of();

	/** The vehicle's elevators (none when it has no "elevator_parts"). */
	public static List<ElevatorPart> of(Identifier vehicleId) {
		List<ElevatorPart> list = vehicleId == null ? null : parts.get(vehicleId);
		return list != null ? list : List.of();
	}

	public static void setAll(Map<Identifier, List<ElevatorPart>> values) {
		parts = Map.copyOf(values);
	}

	/** A vehicle file's "elevator_parts" into values (replacing whatever an earlier file with the same id had). A malformed list is logged and left out. */
	static void read(Identifier vehicleId, JsonElement json, Map<Identifier, List<ElevatorPart>> values) {
		values.remove(vehicleId);
		if (!json.isJsonObject()) {
			return;
		}
		JsonElement list = json.getAsJsonObject().get("elevator_parts");
		if (list == null) {
			return;
		}
		ElevatorPart.CODEC.listOf().parse(JsonOps.INSTANCE, list)
				.resultOrPartial(error -> LOGGER.warn("Invalid elevator_parts in {}: {}", vehicleId, error))
				.filter(read -> !read.isEmpty())
				.ifPresent(read -> values.put(vehicleId, List.copyOf(read)));
	}

	static Map<Identifier, List<ElevatorPart>> newMap() {
		return new HashMap<>();
	}
}
