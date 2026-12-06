package com.example.tudursvehiclemod.asset;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.resources.Identifier;

/** Where a vehicle's shape doesn't count in collisions between vehicles ("mesh_collision_exclusions"): a contact between two vehicles' shapes (entity.VehicleContacts) at a point inside either vehicle's areas is no collision - an aircraft takes no crash damage from it (AircraftEntity.tudursvehiclemod$checkEntityCrashDamage()), nor does the other vehicle.
 *
 * <p>Two kinds of area, in the model's own coordinates (as damage_zones - before scale; they turn with the body):
 * <ul>
 * <li>a box: "center" [x, y, z] and "size" [x, y, z];</li>
 * <li>"lowest": a share (0 to 1) of the vehicle's own shape, from its bottom up (its shape's height, in its own frame) - the underside an aircraft rests on.</li>
 * </ul>
 *
 * <p>Where they come from:
 * <ul>
 * <li>The vehicle file's "mesh_collision_exclusions" (an array of areas), when it has one - [] included (none at all). It replaces everything below.</li>
 * <li>Without one, worked out from the definition: over each runway, a box covering the runway from DECK_DEPTH under its surface to DECK_CLEARANCE above it (and, for a runway with a hatch offset - an elevator - all the way it travels). A runway is solid already (entity.RunwayDeckCollision's boxes: an aircraft rests on them, and lands on them with landing damage), but there its shape and the ship's deck cells touched too - an aircraft rolling along the deck, its tail dipping into the deck as it lifts its nose to take off, a wing brushing a fitting on the deck - which counted as flying into the ship. Plus the vehicle type's own default "lowest" (AbstractVehicleEntity.tudursvehiclemod$getDefaultMeshContactLowest(): an aircraft's lowest 0.2, what the crash test used to leave out on its own), when no "lowest" is set.</li>
 * </ul>
 * The worked-out boxes are recorded per vehicle in a generated file (GeneratedRecords): &lt;addon&gt;/tudursvehiclemod-generated/&lt;namespace&gt;/vehicles/&lt;path&gt;.mesh-collision-exclusions.txt - "box cx cy cz sx sy sz" lines (and "lowest f", if added). Without a value in the vehicle file, the recorded areas are used as they are - so they can be adjusted by hand there - while they still match the vehicle's model, scale and runways; otherwise they are worked out again. Read by VehicleDefinitionReloadListener from the same file as the definition - as BellyLandingOffsets is - rather than kept in the VehicleDefinition record (addon mods build VehicleDefinitions themselves). */
public final class MeshContactExclusions {

	private static final String RECORD_SUFFIX = ".mesh-collision-exclusions.txt";
	private static final int FILE_FORMAT_VERSION = 1;
	/** How far under a runway's surface its box reaches (blocks): past the runway tiles' own block (RunwayDeckCollision), for an aircraft's tail sinking into the deck as it lifts its nose. Something driving into the hull from the side still hits it where the hull is outside the runway's width - a collision needs only some of the overlap outside the areas. */
	public static final double DECK_DEPTH = 2.0;
	/** How far above a runway's surface its box reaches (blocks). A shape's cells reach up to about half a block past its surface (MeshVoxelGrid), and an aircraft's as far down past its own: on a deck the two overlap within a block of it, and an aircraft lifting off a block above the deck touched deck fittings (a launcher, a gun mount) standing a block and a half high on the runway. The runway is the aircraft's to roll along; what stands higher on it still counts. */
	public static final double DECK_CLEARANCE = 2.0;

	private MeshContactExclusions() {
	}

	/** A box, model coordinates. */
	public record Box(float minX, float minY, float minZ, float maxX, float maxY, float maxZ) {
		public boolean contains(float x, float y, float z) {
			return x >= this.minX && x <= this.maxX && y >= this.minY && y <= this.maxY && z >= this.minZ && z <= this.maxZ;
		}

		static Box of(float cx, float cy, float cz, float sx, float sy, float sz) {
			sx = Math.abs(sx) / 2f;
			sy = Math.abs(sy) / 2f;
			sz = Math.abs(sz) / 2f;
			return new Box(cx - sx, cy - sy, cz - sz, cx + sx, cy + sy, cz + sz);
		}

		String describe() {
			return r((this.minX + this.maxX) / 2f) + " " + r((this.minY + this.maxY) / 2f) + " " + r((this.minZ + this.maxZ) / 2f) + " "
					+ r(this.maxX - this.minX) + " " + r(this.maxY - this.minY) + " " + r(this.maxZ - this.minZ);
		}
	}

	/** One vehicle's areas: its boxes, its "lowest" share (NaN: not set) and whether they're from its file (explicit - then nothing else applies, the type's default lowest included). */
	public record Areas(List<Box> boxes, float lowest, boolean explicit) {
		public static final Areas NONE = new Areas(List.of(), Float.NaN, false);

		/** The lowest share that applies, given the vehicle type's own default. */
		public float lowestOr(float typeDefault) {
			return !Float.isNaN(this.lowest) ? this.lowest : this.explicit ? 0f : typeDefault;
		}

		public String describe() {
			StringBuilder text = new StringBuilder(this.explicit ? "json" : "auto");
			for (Box box : this.boxes) {
				text.append(" box(").append(box.describe()).append(')');
			}
			if (!Float.isNaN(this.lowest)) {
				text.append(" lowest ").append(this.lowest);
			}
			return text.toString();
		}
	}

	/** The vehicle files' own values, by vehicle id. */
	private static volatile Map<Identifier, Areas> explicit = Map.of();
	private static final Map<Identifier, Areas> RESOLVED = new ConcurrentHashMap<>();

	/** The vehicle's areas: its file's, or the recorded/worked-out ones. None for an unknown vehicle. */
	public static Areas of(Identifier vehicleId) {
		if (vehicleId == null) {
			return Areas.NONE;
		}
		return RESOLVED.computeIfAbsent(vehicleId, MeshContactExclusions::resolve);
	}

	/** The vehicle files' values, from a reload (before VehicleRegistry.setAll(), which works out the rest). */
	public static void setExplicit(Map<Identifier, Areas> values) {
		explicit = Map.copyOf(values);
		RESOLVED.clear();
	}

	/** Forgets the resolved values (VehicleRegistry.setAll()): the definitions changed. */
	public static void clearResolved() {
		RESOLVED.clear();
	}

	/** Resolves (and records) the vehicle's areas now rather than on first use - VehicleRegistry.setAll() calls this for every vehicle. */
	public static void pregenerate(Identifier vehicleId) {
		of(vehicleId);
	}

	static Map<Identifier, Areas> newMap() {
		return new HashMap<>();
	}

	/** A vehicle file's "mesh_collision_exclusions" into values (replacing whatever an earlier file with the same id had). Not an array: left out (worked out). A malformed entry is skipped; several "lowest" - the largest. */
	static void read(Identifier vehicleId, JsonElement json, Map<Identifier, Areas> values) {
		values.remove(vehicleId);
		if (!json.isJsonObject() || !(json.getAsJsonObject().get("mesh_collision_exclusions") instanceof JsonArray array)) {
			return;
		}
		List<Box> boxes = new ArrayList<>();
		float lowest = Float.NaN;
		for (JsonElement element : array) {
			if (!(element instanceof JsonObject entry)) {
				continue;
			}
			JsonElement value = entry.get("lowest");
			if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isNumber()) {
				float share = Math.max(0f, Math.min(1f, value.getAsFloat()));
				lowest = Float.isNaN(lowest) ? share : Math.max(lowest, share);
			}
			float[] center = vector(entry.get("center"));
			float[] size = vector(entry.get("size"));
			if (center != null && size != null) {
				boxes.add(Box.of(center[0], center[1], center[2], size[0], size[1], size[2]));
			}
		}
		values.put(vehicleId, new Areas(List.copyOf(boxes), lowest, true));
	}

	private static float[] vector(JsonElement element) {
		if (!(element instanceof JsonArray array) || array.size() != 3) {
			return null;
		}
		float[] values = new float[3];
		for (int i = 0; i < 3; i++) {
			JsonElement value = array.get(i);
			if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber() || !Float.isFinite(value.getAsFloat())) {
				return null;
			}
			values[i] = value.getAsFloat();
		}
		return values;
	}

	private static Areas resolve(Identifier vehicleId) {
		Areas fromFile = explicit.get(vehicleId);
		VehicleDefinition def = VehicleRegistry.get(vehicleId).orElse(null);
		if (def == null) {
			return fromFile != null ? fromFile : Areas.NONE;
		}
		Path recordFile = GeneratedRecords.path(vehicleId, def.model(), RECORD_SUFFIX);
		String model = def.model().toString();
		String runways = runwaySignature(def);
		if (fromFile != null) {
			write(recordFile, "json", model, runways, fromFile);
			return fromFile;
		}
		GeneratedRecords.Read recorded = GeneratedRecords.read(recordFile);
		if (recorded != null && recorded.version() == FILE_FORMAT_VERSION && !"json".equals(recorded.field("source", ""))
				&& model.equals(recorded.field("model", "")) && runways.equals(recorded.field("runways", ""))) {
			Areas areas = parseRecorded(recorded);
			if (areas != null) {
				return areas;
			}
		}
		Areas computed = new Areas(runwayBoxes(def), Float.NaN, false);
		write(recordFile, computed.boxes().isEmpty() ? "none" : "runways", model, runways, computed);
		return computed;
	}

	/** Over each runway, from DECK_DEPTH under its surface to DECK_CLEARANCE above it, the whole of its travel when it has a hatch offset - in model coordinates (a runway's own are blocks from the vehicle's position, so divided by the scale). */
	static List<Box> runwayBoxes(VehicleDefinition def) {
		float scale = def.scale() > 0f ? def.scale() : 1f;
		List<Box> boxes = new ArrayList<>();
		for (RunwayDefinition runway : def.runways()) {
			RunwayDefinition moved = runway.tudursvehiclemod$withHatchProgress(1f);
			double halfWidth = runway.width() / 2.0;
			double minX = Math.min(runway.centerX(), moved.centerX()) - halfWidth;
			double maxX = Math.max(runway.centerX(), moved.centerX()) + halfWidth;
			double minZ = Math.min(Math.min(runway.startZ(), runway.endZ()), Math.min(moved.startZ(), moved.endZ()));
			double maxZ = Math.max(Math.max(runway.startZ(), runway.endZ()), Math.max(moved.startZ(), moved.endZ()));
			double minY = Math.min(runway.heightY(), moved.heightY()) - DECK_DEPTH;
			double maxY = Math.max(runway.heightY(), moved.heightY()) + DECK_CLEARANCE;
			boxes.add(new Box((float) (minX / scale), (float) (minY / scale), (float) (minZ / scale), (float) (maxX / scale), (float) (maxY / scale), (float) (maxZ / scale)));
		}
		return List.copyOf(boxes);
	}

	/** What the worked-out boxes depend on besides the model: how they're worked out (DECK_DEPTH, DECK_CLEARANCE), the scale and every runway's geometry. */
	private static String runwaySignature(VehicleDefinition def) {
		StringBuilder text = new StringBuilder("depth=").append(DECK_DEPTH).append(";clearance=").append(DECK_CLEARANCE).append(";scale=").append(def.scale());
		for (RunwayDefinition runway : def.runways()) {
			text.append(String.format(Locale.ROOT, ";%s,%s,%s,%s,%s,%s,%s,%s", runway.width(), runway.centerX(), runway.heightY(), runway.startZ(), runway.endZ(),
					runway.hatchOffsetX(), runway.hatchOffsetY(), runway.hatchOffsetZ()));
		}
		return text.toString();
	}

	private static void write(Path file, String source, String model, String runways, Areas areas) {
		StringBuilder text = new StringBuilder().append(FILE_FORMAT_VERSION).append('\n')
				.append("source ").append(source).append('\n')
				.append("model ").append(model).append('\n')
				.append("runways ").append(runways).append('\n');
		for (Box box : areas.boxes()) {
			text.append("box ").append(box.describe()).append('\n');
		}
		if (!Float.isNaN(areas.lowest())) {
			text.append("lowest ").append(areas.lowest()).append('\n');
		}
		GeneratedRecords.write(file, text.toString());
	}

	/** A record's "box" and "lowest" lines; null if one is malformed (then it's worked out again). */
	private static Areas parseRecorded(GeneratedRecords.Read recorded) {
		List<Box> boxes = new ArrayList<>();
		float lowest = Float.NaN;
		try {
			for (String line : recorded.lines()) {
				String[] parts = line.split("\\s+");
				if (parts[0].equalsIgnoreCase("box")) {
					if (parts.length != 7) {
						return null;
					}
					float[] v = new float[6];
					for (int i = 0; i < 6; i++) {
						v[i] = Float.parseFloat(parts[i + 1]);
						if (!Float.isFinite(v[i])) {
							return null;
						}
					}
					boxes.add(Box.of(v[0], v[1], v[2], v[3], v[4], v[5]));
				} else if (parts[0].equalsIgnoreCase("lowest") && parts.length == 2) {
					float share = Math.max(0f, Math.min(1f, Float.parseFloat(parts[1])));
					lowest = Float.isNaN(lowest) ? share : Math.max(lowest, share);
				}
			}
		} catch (NumberFormatException e) {
			return null;
		}
		return new Areas(List.copyOf(boxes), lowest, false);
	}

	private static String r(float value) {
		return Float.toString(Math.round(value * 10000f) / 10000f);
	}
}
