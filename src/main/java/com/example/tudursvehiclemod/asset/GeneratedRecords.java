package com.example.tudursvehiclemod.asset;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** The per-vehicle files that record a value worked out from a vehicle's model or definition, so a pack author can see it and adjust it by hand (BellyLandingOffsets, MeshContactExclusions): &lt;addon&gt;/tudursvehiclemod-generated/&lt;namespace&gt;/vehicles/&lt;path&gt;&lt;suffix&gt; in the addon pack holding the vehicle's model, else tudursvehiclemod-generated-cache/ beside the addons folder (ServerObjModelTrackRollerBounds' own convention). Each file is a format version on its first line, then lines of its own. */
final class GeneratedRecords {

	private static final Logger LOGGER = LoggerFactory.getLogger("VehicleMod/GeneratedRecords");

	private GeneratedRecords() {
	}

	static Path path(Identifier vehicleId, Identifier modelId, String suffix) {
		String modelPath = "assets/" + modelId.getNamespace() + "/" + modelId.getPath();
		String recordRelative = "tudursvehiclemod-generated/" + vehicleId.getNamespace() + "/vehicles/" + vehicleId.getPath() + suffix;
		for (Path addonDir : AddonPaths.listSubdirectories(AddonPaths.getAddonsRoot())) {
			if (Files.isRegularFile(addonDir.resolve(modelPath))) {
				return addonDir.resolve(recordRelative);
			}
		}
		return AddonPaths.getAddonsRoot().resolveSibling("tudursvehiclemod-generated-cache").resolve(recordRelative);
	}

	/** Writes text (unless the file already holds exactly that). */
	static void write(Path file, String text) {
		if (file == null) {
			return;
		}
		try {
			if (Files.isRegularFile(file) && Files.readString(file).equals(text)) {
				return;
			}
			Files.createDirectories(file.getParent());
			Files.writeString(file, text);
		} catch (IOException e) {
			LOGGER.warn("Failed to write {}", file, e);
		}
	}

	/** The file's lines after its version line, stripped, blank ones left out, with the version first (as an Integer) - or null when there's no such file or its first line isn't a number. */
	static Read read(Path file) {
		if (file == null || !Files.isRegularFile(file)) {
			return null;
		}
		try {
			List<String> lines = Files.readAllLines(file);
			if (lines.isEmpty()) {
				return null;
			}
			int version = Integer.parseInt(lines.get(0).strip());
			List<String> rest = lines.subList(1, lines.size()).stream().map(String::strip).filter(line -> !line.isEmpty()).toList();
			return new Read(version, rest);
		} catch (IOException | NumberFormatException e) {
			return null;
		}
	}

	record Read(int version, List<String> lines) {
		/** The text after "key " on the first line starting with it (key matched case-insensitively), or def. */
		String field(String key, String def) {
			for (String line : this.lines) {
				int space = line.indexOf(' ');
				String head = space > 0 ? line.substring(0, space) : line;
				if (head.equalsIgnoreCase(key)) {
					return space > 0 ? line.substring(space + 1).strip() : "";
				}
			}
			return def;
		}
	}
}
