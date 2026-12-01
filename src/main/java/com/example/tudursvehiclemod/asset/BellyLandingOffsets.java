package com.example.tudursvehiclemod.asset;

import com.google.gson.JsonElement;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** How much lower a belly-landed aircraft sits than on its landing gear (blocks, at the model's own scale - AircraftEntity multiplies it by the definition's scale): the height from where its gear touches the ground up to the bottom of its fuselage. AircraftEntity lowers itself by it on a belly landing, and comes back up with the gear once repaired.
 *
 * <ul>
 * <li>The vehicle file's "belly_landing_offset", when it has one (0 included: no offset). Read by VehicleDefinitionReloadListener from the same file as the definition - as DamageZone is - rather than kept in the VehicleDefinition record, so adding it changes no constructor (addon mods build VehicleDefinitions themselves).</li>
 * <li>Without one, from the model: the lowest point of the main body (every OBJ group no part of the definition animates) minus the lowest point of the landing gear parts (toggle parts with the landing_gear or landing_gear_reversed trigger) as they stand with the gear down - a landing_gear_reversed part is modelled up, so it is turned into its down pose first. None below the body: 0. No landing gear part: 0.</li>
 * </ul>
 * Whichever it is gets recorded per vehicle in a generated file, as the track roller sizes are (ServerObjModelTrackRollerBounds): &lt;addon&gt;/tudursvehiclemod-generated/&lt;namespace&gt;/vehicles/&lt;path&gt;.belly-landing-offset.txt, in the addon pack holding the vehicle's model (else tudursvehiclemod-generated-cache/ beside the addons folder). Without a value in the vehicle file, a recorded one is used as it is - so it can be adjusted by hand there - while it still matches the vehicle's model and landing gear parts; otherwise (or when it was recorded from the vehicle file's own value, since removed) it is worked out again. Delete the file after changing the model's geometry. Worked out once per vehicle per load (VehicleRegistry.setAll()), on the server and on a client alike. */
public final class BellyLandingOffsets {

	private static final Logger LOGGER = LoggerFactory.getLogger("VehicleMod/BellyLandingOffsets");
	private static final int FILE_FORMAT_VERSION = 1;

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

	/** What a generated file holds: where the value came from ("json", "parts", "none"), the model and landing gear parts it was worked out for, and the value. */
	private record Recorded(String source, String model, String gear, float offset) {
	}

	private static float resolve(Identifier vehicleId) {
		VehicleDefinition def = VehicleRegistry.get(vehicleId).orElse(null);
		Float fromFile = explicit.get(vehicleId);
		if (def == null) {
			return fromFile != null ? fromFile : 0f;
		}
		List<TogglePart> gearParts = new ArrayList<>();
		Set<String> gearNames = new TreeSet<>();
		for (TogglePart part : def.toggleParts()) {
			if ("landing_gear".equals(part.trigger()) || "landing_gear_reversed".equals(part.trigger())) {
				gearParts.add(part);
				gearNames.add(part.part());
			}
		}
		String model = def.model().toString();
		String gear = String.join(",", gearNames);
		Path recordFile = recordPath(vehicleId, def.model());
		if (fromFile != null) {
			write(recordFile, new Recorded("json", model, gear, fromFile));
			return fromFile;
		}
		Recorded recorded = recordFile != null && Files.isRegularFile(recordFile) ? readRecord(recordFile) : null;
		if (recorded != null && !"json".equals(recorded.source()) && recorded.model().equals(model) && recorded.gear().equals(gear)) {
			return recorded.offset();
		}
		float computed = 0f;
		if (!gearParts.isEmpty()) {
			Path modelFile = ServerAssetFiles.find(def.model());
			if (modelFile == null) {
				LOGGER.warn("Could not find the model {} of {} - no belly landing offset worked out", def.model(), vehicleId);
			} else {
				computed = compute(modelFile, def, gearParts, vehicleId);
			}
		}
		write(recordFile, new Recorded(gearParts.isEmpty() ? "none" : "parts", model, gear, computed));
		return computed;
	}

	/** The lowest point of the main body minus the lowest point of the landing gear parts in their down pose (0 when the gear isn't below the body, or either is missing from the model). Plain OBJ read (v/o/g/f, negative indices), group names as ObjModel takes them (the first word after o/g). */
	static float compute(Path modelFile, VehicleDefinition def, List<TogglePart> gearParts, Identifier vehicleId) {
		Set<String> animated = animatedPartNames(def);
		ElevatorParts.of(vehicleId).forEach(part -> animated.add(part.part()));
		ElevatorParts.rudders(vehicleId).forEach(part -> animated.add(part.part()));
		Map<String, TogglePart> gearByName = new HashMap<>();
		for (TogglePart part : gearParts) {
			gearByName.put(part.part(), part);
		}
		List<float[]> vertices = new ArrayList<>();
		Map<String, Set<Integer>> gearVertices = new HashMap<>();
		float bodyMinY = Float.MAX_VALUE;
		String group = "";
		try {
			for (String rawLine : Files.readAllLines(modelFile)) {
				String line = rawLine.strip();
				if (line.startsWith("v ")) {
					String[] parts = line.split("\\s+");
					if (parts.length >= 4) {
						vertices.add(new float[]{Float.parseFloat(parts[1]), Float.parseFloat(parts[2]), Float.parseFloat(parts[3])});
					}
				} else if (line.startsWith("o ") || line.startsWith("g ")) {
					String[] parts = line.split("\\s+");
					group = parts.length > 1 ? parts[1] : "";
				} else if (line.startsWith("f ")) {
					boolean isGear = gearByName.containsKey(group);
					if (!isGear && animated.contains(group)) {
						continue;
					}
					String[] parts = line.split("\\s+");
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
			}
		} catch (IOException | NumberFormatException e) {
			LOGGER.warn("Failed to read {} for its belly landing offset", modelFile, e);
			return 0f;
		}
		float gearMinY = Float.MAX_VALUE;
		Vector3f point = new Vector3f();
		for (Map.Entry<String, Set<Integer>> entry : gearVertices.entrySet()) {
			TogglePart part = gearByName.get(entry.getKey());
			// The pose the gear is drawn in with the gear down (VehicleEntityRenderer): a landing_gear part as modelled, a landing_gear_reversed one at the far end of its movement.
			float progress = "landing_gear_reversed".equals(part.trigger()) ? 1f : 0f;
			Quaternionf rotation = progress == 0f || (part.axisX() == 0f && part.axisY() == 0f && part.axisZ() == 0f)
					? new Quaternionf() : new Quaternionf().fromAxisAngleDeg(part.axisX(), part.axisY(), part.axisZ(), part.maxAngle() * progress);
			for (int index : entry.getValue()) {
				float[] v = vertices.get(index);
				point.set(v[0], v[1], v[2]);
				if (!"slide".equals(part.mode())) {
					point.sub(part.pivotX(), part.pivotY(), part.pivotZ());
					rotation.transform(point);
					point.add(part.pivotX(), part.pivotY(), part.pivotZ());
				}
				if ("slide".equals(part.mode()) || "slide_rotate".equals(part.mode())) {
					point.add(part.offsetX() * progress, part.offsetY() * progress, part.offsetZ() * progress);
				}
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

	/** &lt;addon&gt;/tudursvehiclemod-generated/&lt;namespace&gt;/vehicles/&lt;path&gt;.belly-landing-offset.txt in the addon pack holding the model, else tudursvehiclemod-generated-cache/ beside the addons folder (ServerObjModelTrackRollerBounds' own convention). */
	private static Path recordPath(Identifier vehicleId, Identifier modelId) {
		String modelPath = "assets/" + modelId.getNamespace() + "/" + modelId.getPath();
		String recordRelative = "tudursvehiclemod-generated/" + vehicleId.getNamespace() + "/vehicles/" + vehicleId.getPath() + ".belly-landing-offset.txt";
		for (Path addonDir : AddonPaths.listSubdirectories(AddonPaths.getAddonsRoot())) {
			if (Files.isRegularFile(addonDir.resolve(modelPath))) {
				return addonDir.resolve(recordRelative);
			}
		}
		return AddonPaths.getAddonsRoot().resolveSibling("tudursvehiclemod-generated-cache").resolve(recordRelative);
	}

	private static void write(Path file, Recorded recorded) {
		if (file == null) {
			return;
		}
		String text = FILE_FORMAT_VERSION + "\n"
				+ "source " + recorded.source() + "\n"
				+ "model " + recorded.model() + "\n"
				+ "gear " + recorded.gear() + "\n"
				+ "offset " + recorded.offset() + "\n";
		try {
			if (Files.isRegularFile(file) && Files.readString(file).equals(text)) {
				return;
			}
			Files.createDirectories(file.getParent());
			Files.writeString(file, text);
		} catch (IOException e) {
			LOGGER.warn("Failed to record the belly landing offset in {}", file, e);
		}
	}

	private static Recorded readRecord(Path file) {
		try {
			List<String> lines = Files.readAllLines(file);
			if (lines.isEmpty() || Integer.parseInt(lines.get(0).strip()) != FILE_FORMAT_VERSION) {
				return null;
			}
			Map<String, String> fields = new HashMap<>();
			for (int i = 1; i < lines.size(); i++) {
				String line = lines.get(i).strip();
				int space = line.indexOf(' ');
				if (space > 0) {
					fields.put(line.substring(0, space).toLowerCase(Locale.ROOT), line.substring(space + 1).strip());
				} else if (!line.isEmpty()) {
					fields.put(line.toLowerCase(Locale.ROOT), "");
				}
			}
			float offset = Float.parseFloat(fields.getOrDefault("offset", "x"));
			if (!Float.isFinite(offset) || offset < 0f) {
				return null;
			}
			return new Recorded(fields.getOrDefault("source", ""), fields.getOrDefault("model", ""), fields.getOrDefault("gear", ""), offset);
		} catch (IOException | NumberFormatException e) {
			return null;
		}
	}
}
