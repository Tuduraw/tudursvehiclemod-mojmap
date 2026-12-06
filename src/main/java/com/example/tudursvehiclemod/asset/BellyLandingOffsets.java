package com.example.tudursvehiclemod.asset;

import com.google.gson.JsonElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** How much lower a belly-landed aircraft sits than on its landing gear (blocks, at the model's own scale - AircraftEntity multiplies it by the definition's scale): the height from where its gear touches the ground up to the bottom of its fuselage. AircraftEntity lowers itself by it on a belly landing, and comes back up with the gear once repaired.
 *
 * <ul>
 * <li>The vehicle file's "belly_landing_offset", when it has one (0 included: no offset). Read by VehicleDefinitionReloadListener from the same file as the definition - as DamageZone is - rather than kept in the VehicleDefinition record, so adding it changes no constructor (addon mods build VehicleDefinitions themselves).</li>
 * <li>Without one, from the model: the lowest point of the main body (every OBJ group no part of the definition animates) minus the lowest point of the landing gear as it stands with the gear down. The landing gear is every toggle part with the landing_gear or landing_gear_reversed trigger, and every group moving with one (asset.PartLinks - a wheel among a gear leg's "child_parts", or a gear leg that is itself the child of another toggle part, a wing, say); each is put in its gear-down pose as the renderer would draw it: the toggle parts it moves with, outermost first (each at rest - a landing_gear part as modelled, a landing_gear_reversed one, modelled up, turned to its far end), then its own. None below the body: 0. No landing gear part: 0.</li>
 * </ul>
 * Whichever it is gets recorded per vehicle in a generated file (GeneratedRecords): &lt;addon&gt;/tudursvehiclemod-generated/&lt;namespace&gt;/vehicles/&lt;path&gt;.belly-landing-offset.txt. Without a value in the vehicle file, a recorded one is used as it is - so it can be adjusted by hand there - while it still matches the vehicle's model and landing gear groups; otherwise (or when it was recorded from the vehicle file's own value, since removed) it is worked out again. The file also keeps the value as worked out ("computed") and by which version of the working-out ("method"): when the working-out has changed since, an offset nobody edited is worked out again, an edited one kept. Nothing is recorded when the model can't be found or read. Delete the file after changing the model's geometry. Worked out once per vehicle per load (VehicleRegistry.setAll()), on the server and on a client alike. */
public final class BellyLandingOffsets {

	private static final Logger LOGGER = LoggerFactory.getLogger("VehicleMod/BellyLandingOffsets");
	private static final String RECORD_SUFFIX = ".belly-landing-offset.txt";
	private static final int FILE_FORMAT_VERSION = 2;
	/** The working-out's version: 1 - gear toggle parts alone (version 1 files); 2 - with the groups moving with them. */
	private static final int METHOD = 2;

	private BellyLandingOffsets() {
	}

	/** The vehicle files' own belly_landing_offset values, by vehicle id. */
	private static volatile Map<Identifier, Float> explicit = Map.of();
	/** Resolved offsets (unscaled), by vehicle id. */
	private static final Map<Identifier, Float> RESOLVED = new ConcurrentHashMap<>();

	/** The vehicle's belly landing offset (unscaled): its file's value, or the recorded/worked-out one. 0 for an unknown vehicle. */
	public static float of(Identifier vehicleId) {
		if (vehicleId == null) {
			return 0f;
		}
		return RESOLVED.computeIfAbsent(vehicleId, BellyLandingOffsets::resolve);
	}

	/** The vehicle files' values, from a reload (before VehicleRegistry.setAll(), which works out the rest). */
	public static void setExplicit(Map<Identifier, Float> values) {
		explicit = Map.copyOf(values);
		RESOLVED.clear();
	}

	/** Forgets the resolved values (VehicleRegistry.setAll()): the definitions changed. */
	public static void clearResolved() {
		RESOLVED.clear();
	}

	/** Resolves (and records) the vehicle's offset now rather than on first use - VehicleRegistry.setAll() calls this for every vehicle. */
	public static void pregenerate(Identifier vehicleId) {
		of(vehicleId);
	}

	/** A vehicle file's value into values (replacing whatever an earlier file with the same id had). A missing, malformed or negative value is left out. */
	static void read(Identifier vehicleId, JsonElement json, Map<Identifier, Float> values) {
		values.remove(vehicleId);
		if (!json.isJsonObject()) {
			return;
		}
		JsonElement value = json.getAsJsonObject().get("belly_landing_offset");
		if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) {
			return;
		}
		float offset = value.getAsFloat();
		if (Float.isFinite(offset) && offset >= 0f) {
			values.put(vehicleId, offset);
		}
	}

	/** A fresh map for a reload to fill. */
	static Map<Identifier, Float> newMap() {
		return new HashMap<>();
	}

/** What a generated file holds: where the value came from ("json", "parts", "none"), the model and landing gear groups it was worked out for, the working-out's version, the value as worked out and the value used (the same, unless edited by hand). A version 1 file has no method or computed value (method 1, computed unknown). */
	private record Recorded(String source, String model, String gear, int method, float computed, float offset) {
	}

	private static float resolve(Identifier vehicleId) {
		VehicleDefinition def = VehicleRegistry.get(vehicleId).orElse(null);
		Float fromFile = explicit.get(vehicleId);
		if (def == null) {
			return fromFile != null ? fromFile : 0f;
		}
		Map<String, List<TogglePart>> gear = gearGroups(def, vehicleId, false);
		String model = def.model().toString();
		String gearNames = String.join(",", new TreeSet<>(gear.keySet()));
		Path recordFile = GeneratedRecords.path(vehicleId, def.model(), RECORD_SUFFIX);
		if (fromFile != null) {
			write(recordFile, new Recorded("json", model, gearNames, METHOD, fromFile, fromFile));
			return fromFile;
		}
		Recorded recorded = readRecord(recordFile);
		boolean sameModel = recorded != null && !"json".equals(recorded.source()) && recorded.model().equals(model);
		if (sameModel && recorded.method() == METHOD && recorded.gear().equals(gearNames)) {
			return recorded.offset();
		}
		Path modelFile = gear.isEmpty() ? null : ServerAssetFiles.find(def.model());
		if (sameModel && recorded.method() != METHOD) {
			// Recorded by an earlier working-out (gear groups named as that one named them): kept if it was edited by hand, worked out again if not. A version 1 file doesn't say what was worked out, so that's worked out the old way to compare - except for 0, which was what the old way gave a gear it missed, so it's never taken for an edit.
			String earlierGear = recorded.method() == 1 ? String.join(",", new TreeSet<>(gearGroups(def, vehicleId, true).keySet())) : gearNames;
			if (recorded.gear().equals(earlierGear)) {
				float earlier = recorded.method() != 1 ? recorded.computed()
						: recorded.offset() == 0f || modelFile == null ? recorded.offset()
						: compute(modelFile, def, vehicleId, true);
				if (recorded.offset() != earlier) {
					return recorded.offset();
				}
			}
		}
		float computed = 0f;
		if (!gear.isEmpty()) {
			if (modelFile == null) {
				LOGGER.warn("Could not find the model {} of {} - no belly landing offset worked out", def.model(), vehicleId);
				return sameModel ? recorded.offset() : 0f;
			}
			computed = compute(modelFile, def, vehicleId, false);
			if (Float.isNaN(computed)) {
				return 0f;
			}
		}
		write(recordFile, new Recorded(gear.isEmpty() ? "none" : "parts", model, gearNames, METHOD, computed, computed));
		return computed;
	}

	/** The landing gear's OBJ groups, each with the toggle parts that move it, innermost (its own, when it is one) first: every toggle part with the landing_gear or landing_gear_reversed trigger, and every group moving with one (PartLinks - its child, or its child's child). legacy: the gear toggle parts alone, each with only itself (method 1). */
	static Map<String, List<TogglePart>> gearGroups(VehicleDefinition def, Identifier vehicleId, boolean legacy) {
		Map<String, TogglePart> toggles = new HashMap<>();
		for (TogglePart part : def.toggleParts()) {
			toggles.putIfAbsent(part.part(), part);
		}
		Map<String, List<TogglePart>> gear = new HashMap<>();
		if (legacy) {
			for (TogglePart part : def.toggleParts()) {
				if (isGear(part)) {
					gear.put(part.part(), List.of(part));
				}
			}
			return gear;
		}
		Map<String, String> parents = PartLinks.of(vehicleId).parentOfPart();
		Set<String> groups = new HashSet<>(toggles.keySet());
		groups.addAll(parents.keySet());
		for (String group : groups) {
			List<TogglePart> chain = new ArrayList<>();
			TogglePart own = toggles.get(group);
			if (own != null) {
				chain.add(own);
			}
			String parent = parents.get(group);
			while (parent != null && chain.size() < PartLinks.MAX_DEPTH) {
				TogglePart toggle = toggles.get(parent);
				if (toggle == null || chain.contains(toggle)) {
					break;
				}
				chain.add(toggle);
				parent = parents.get(toggle.part());
			}
			if (chain.stream().anyMatch(BellyLandingOffsets::isGear)) {
				gear.put(group, List.copyOf(chain));
			}
		}
		return gear;
	}

	private static boolean isGear(TogglePart part) {
		return "landing_gear".equals(part.trigger()) || "landing_gear_reversed".equals(part.trigger());
	}

	/** The lowest point of the main body minus the lowest point of the landing gear groups (gearGroups()) in their gear-down pose (0 when the gear isn't below the body, or either is missing from the model; NaN when the model can't be read). Plain OBJ read (v/o/g/f, negative indices), group names as ObjModel takes them (the first word after o/g). legacy: the working-out of method 1. */
	static float compute(Path modelFile, VehicleDefinition def, Identifier vehicleId, boolean legacy) {
		Set<String> animated = animatedPartNames(def);
		ElevatorParts.of(vehicleId).forEach(part -> animated.add(part.part()));
		ElevatorParts.rudders(vehicleId).forEach(part -> animated.add(part.part()));
		// Groups moving with a toggle part (PartLinks) aren't the static body either.
		animated.addAll(PartLinks.of(vehicleId).parentOfPart().keySet());
		Map<String, List<TogglePart>> gear = gearGroups(def, vehicleId, legacy);
		List<float[]> vertices = new ArrayList<>();
		Map<String, Set<Integer>> gearVertices = new HashMap<>();
		float bodyMinY = Float.MAX_VALUE;
		String group = "";
		try {
			for (String rawLine : Files.readAllLines(modelFile)) {
				String[] parts = rawLine.strip().split("\\s+");
				switch (parts[0]) {
					case "v" -> {
						if (parts.length >= 4) {
							vertices.add(new float[]{Float.parseFloat(parts[1]), Float.parseFloat(parts[2]), Float.parseFloat(parts[3])});
						}
					}
					case "o", "g" -> group = parts.length > 1 ? parts[1] : "";
					case "f" -> {
						boolean isGear = gear.containsKey(group);
						if (!isGear && animated.contains(group)) {
							continue;
						}
						for (int i = 1; i < parts.length; i++) {
							String indexPart = parts[i].split("/")[0];
							if (indexPart.isEmpty()) {
								continue;
							}
							int index = Integer.parseInt(indexPart);
							int resolved = index > 0 ? index - 1 : vertices.size() + index;
							if (resolved < 0 || resolved >= vertices.size()) {
								continue;
							}
							if (isGear) {
								gearVertices.computeIfAbsent(group, k -> new HashSet<>()).add(resolved);
							} else {
								bodyMinY = Math.min(bodyMinY, vertices.get(resolved)[1]);
							}
						}
					}
					default -> {
					}
				}
			}
		} catch (IOException | NumberFormatException e) {
			LOGGER.warn("Failed to read {} for its belly landing offset", modelFile, e);
			return Float.NaN;
		}
		float gearMinY = Float.MAX_VALUE;
		Vector3f point = new Vector3f();
		for (Map.Entry<String, Set<Integer>> entry : gearVertices.entrySet()) {
			// The pose the group is drawn in with the gear down (gear progress 0, every other toggle part at rest): the toggle parts it moves with, outermost first, then its own - the renderer's own matrices (AbstractVehicleEntity.tudursvehiclemod$togglePartMatrix() turns a landing_gear_reversed part round itself).
			List<TogglePart> chain = gear.get(entry.getKey());
			Matrix4f pose = new Matrix4f();
			for (int i = chain.size() - 1; i >= 0; i--) {
				pose.mul(com.example.tudursvehiclemod.entity.AbstractVehicleEntity.tudursvehiclemod$togglePartMatrix(chain.get(i), 0f));
			}
			for (int index : entry.getValue()) {
				float[] v = vertices.get(index);
				pose.transformPosition(v[0], v[1], v[2], point);
				gearMinY = Math.min(gearMinY, point.y);
			}
		}
		if (gearMinY == Float.MAX_VALUE || bodyMinY == Float.MAX_VALUE) {
			return 0f;
		}
		float offset = bodyMinY - gearMinY;
		return offset > 0f ? Math.round(offset * 10000f) / 10000f : 0f;
	}

	/** Every OBJ group a part of the definition animates (as VehicleEntityRenderer leaves out of the static body). */
	private static Set<String> animatedPartNames(VehicleDefinition def) {
		Set<String> names = new HashSet<>();
		def.spinningParts().forEach(part -> names.add(part.part()));
		def.toggleParts().forEach(part -> names.add(part.part()));
		def.weaponParts().forEach(part -> names.add(part.part()));
		def.ammoParts().forEach(part -> names.add(part.part()));
		def.wheelParts().forEach(part -> names.add(part.part()));
		def.steeringWheelParts().forEach(part -> names.add(part.part()));
		def.crawlerTracks().forEach(part -> names.add(part.part()));
		def.trackRollerParts().forEach(part -> names.add(part.part()));
		def.vtolRotorParts().forEach(part -> names.add(part.part()));
		return names;
	}

	private static void write(Path file, Recorded recorded) {
		GeneratedRecords.write(file, FILE_FORMAT_VERSION + "\n"
				+ "source " + recorded.source() + "\n"
				+ "model " + recorded.model() + "\n"
				+ "gear " + recorded.gear() + "\n"
				+ "method " + recorded.method() + "\n"
				+ "computed " + recorded.computed() + "\n"
				+ "offset " + recorded.offset() + "\n");
	}

	private static Recorded readRecord(Path file) {
		GeneratedRecords.Read read = GeneratedRecords.read(file);
		if (read == null || read.version() < 1 || read.version() > FILE_FORMAT_VERSION) {
			return null;
		}
		try {
			float offset = Float.parseFloat(read.field("offset", "x"));
			if (!Float.isFinite(offset) || offset < 0f) {
				return null;
			}
			int method = read.version() == 1 ? 1 : Integer.parseInt(read.field("method", "x"));
			float computed = read.version() == 1 ? Float.NaN : Float.parseFloat(read.field("computed", "x"));
			return new Recorded(read.field("source", ""), read.field("model", ""), read.field("gear", ""), method, computed, offset);
		} catch (NumberFormatException e) {
			return null;
		}
	}
}
