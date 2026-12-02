package com.example.tudursvehiclemod.asset;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** Parts and weapons that move along with a toggle part - a "toggle_parts" entry's "child_parts" and "child_weapons", meant above all for a folding or swing wing ("wing_fold") carrying its own ailerons, pylons, weapon parts, ordnance, lights and so on:
 *
 * <ul>
 * <li>child_parts: OBJ group names. Whatever the group is - plain body geometry (an aileron, a pylon), or another part with its own movement (an elevator, a spinning propeller, a weapon part, an ammo part, another toggle part such as a flap) - it moves with the toggle part first (about the toggle part's own pivot, as far as the toggle part has moved), then does its own movement on top. A weapon part among them takes its weapons' firing positions along too.</li>
 * <li>child_weapons: weapon names ("weapons" weapon_name). Their firing positions move with the toggle part - for a weapon with no weapon part of its own, such as a missile on a wing pylon.</li>
 * </ul>
 * A toggle part may itself be another's child (a wing's outer fold on its swing): the movements compose, outermost first. Read by VehicleDefinitionReloadListener from the same file as the definition, beside TogglePart's own fields - as DamageZone and ElevatorParts are - rather than kept in the TogglePart record (already at RecordCodecBuilder's 16 fields) or the VehicleDefinition record (which addon mods build themselves). */
public final class PartLinks {

	private static final Logger LOGGER = LoggerFactory.getLogger("VehicleMod/PartLinks");
	/** The deepest chain of toggle parts followed - beyond it (or round a loop) a part just stops inheriting. */
	public static final int MAX_DEPTH = 8;

	private PartLinks() {
	}

	/** One vehicle's links: each child group's and each child weapon's (lowercased) toggle part. */
	public record Links(Map<String, String> parentOfPart, Map<String, String> parentOfWeapon) {
		public static final Links NONE = new Links(Map.of(), Map.of());

		public boolean isEmpty() {
			return this.parentOfPart.isEmpty() && this.parentOfWeapon.isEmpty();
		}
	}

	private static volatile Map<Identifier, Links> links = Map.of();

	public static Links of(Identifier vehicleId) {
		Links value = vehicleId == null ? null : links.get(vehicleId);
		return value != null ? value : Links.NONE;
	}

	/** The toggle part a group moves with, or null. */
	public static String parentOfPart(Identifier vehicleId, String part) {
		return of(vehicleId).parentOfPart().get(part);
	}

	/** The toggle part a weapon's firing positions move with, or null. */
	public static String parentOfWeapon(Identifier vehicleId, String weaponName) {
		return weaponName == null ? null : of(vehicleId).parentOfWeapon().get(weaponName.toLowerCase(Locale.ROOT));
	}

	public static void setAll(Map<Identifier, Links> values) {
		links = Map.copyOf(values);
	}

	/** A vehicle file's "child_parts"/"child_weapons" (in its "toggle_parts" entries) into values, replacing whatever an earlier file with the same id had. A child named under two toggle parts stays with the first (logged); one naming its own toggle part is left out. */
	static void read(Identifier vehicleId, JsonElement json, Map<Identifier, Links> values) {
		values.remove(vehicleId);
		if (!json.isJsonObject() || !(json.getAsJsonObject().get("toggle_parts") instanceof JsonArray toggles)) {
			return;
		}
		Map<String, String> parentOfPart = new HashMap<>();
		Map<String, String> parentOfWeapon = new HashMap<>();
		for (JsonElement element : toggles) {
			if (!(element instanceof JsonObject toggle) || !toggle.has("part") || !toggle.get("part").isJsonPrimitive()) {
				continue;
			}
			String parent = toggle.get("part").getAsString();
			for (String child : strings(toggle.get("child_parts"))) {
				if (child.equals(parent)) {
					continue;
				}
				String earlier = parentOfPart.putIfAbsent(child, parent);
				if (earlier != null && !earlier.equals(parent)) {
					LOGGER.warn("{}: part {} is a child of both {} and {} - it moves with {}", vehicleId, child, earlier, parent, earlier);
				}
			}
			for (String weapon : strings(toggle.get("child_weapons"))) {
				String earlier = parentOfWeapon.putIfAbsent(weapon.toLowerCase(Locale.ROOT), parent);
				if (earlier != null && !earlier.equals(parent)) {
					LOGGER.warn("{}: weapon {} is a child of both {} and {} - it moves with {}", vehicleId, weapon, earlier, parent, earlier);
				}
			}
		}
		if (!parentOfPart.isEmpty() || !parentOfWeapon.isEmpty()) {
			values.put(vehicleId, new Links(Map.copyOf(parentOfPart), Map.copyOf(parentOfWeapon)));
		}
	}

	private static List<String> strings(JsonElement element) {
		List<String> out = new ArrayList<>();
		if (element instanceof JsonArray array) {
			for (JsonElement item : array) {
				if (item.isJsonPrimitive()) {
					out.add(item.getAsString());
				}
			}
		} else if (element != null && element.isJsonPrimitive()) {
			out.add(element.getAsString());
		}
		return out;
	}

	static Map<Identifier, Links> newMap() {
		return new HashMap<>();
	}
}
