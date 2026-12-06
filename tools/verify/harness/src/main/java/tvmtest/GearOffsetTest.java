package tvmtest;

import com.example.tudursvehiclemod.asset.BellyLandingOffsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.util.Identifier;

/** /tvmtest gearoffset "&lt;vehicle&gt;" (tvmfx:fx_gearplane): the belly landing offset worked out with the landing gear's child parts (wheels as "child_parts" of the gear legs, a landing_gear_reversed nose leg) - and what happens to a record file written by the earlier working-out (version 1: gear legs alone): one holding that working-out's own value, or 0, is worked out again; one edited by hand is kept. Then a version 2 file edited by hand (kept), and the file deleted (worked out again). Logs "GEAROFFSET". */
final class GearOffsetTest {

	private GearOffsetTest() {
	}

	static void run(String vehicleId) {
		Identifier id = Identifier.of(vehicleId);
		try {
			BellyLandingOffsets.clearResolved();
			float worked = BellyLandingOffsets.of(id);
			Path file = find(id);
			TvmTest.LOG.info("[tvmtest] GEAROFFSET {} worked out {} | file {}", id, worked, file == null ? "(none)" : Files.readString(file).replace("\n", " | "));
			if (file == null) {
				return;
			}
			String model = field(file, "model");
			for (String old : new String[] {"0.4", "0.0", "0.33"}) {
				// What a version 1 file held: the gear toggle parts alone.
				Files.writeString(file, "1\nsource parts\nmodel " + model + "\ngear $gear_l,$gear_n,$gear_r\noffset " + old + "\n");
				BellyLandingOffsets.clearResolved();
				TvmTest.LOG.info("[tvmtest] GEAROFFSET v1 offset {} -> {} | file {}", old, BellyLandingOffsets.of(id), Files.readString(file).replace("\n", " | "));
			}
			Files.delete(file);
			BellyLandingOffsets.clearResolved();
			BellyLandingOffsets.of(id);
			Files.writeString(file, Files.readString(file).replaceAll("offset [0-9.]+", "offset 0.5"));
			BellyLandingOffsets.clearResolved();
			TvmTest.LOG.info("[tvmtest] GEAROFFSET v2 hand-edited 0.5 -> {}", BellyLandingOffsets.of(id));
			Files.delete(file);
			BellyLandingOffsets.clearResolved();
			TvmTest.LOG.info("[tvmtest] GEAROFFSET deleted -> {} | file {}", BellyLandingOffsets.of(id), Files.readString(file).replace("\n", " | "));
		} catch (java.io.IOException | RuntimeException e) {
			TvmTest.LOG.error("[tvmtest] GEAROFFSET failed", e);
		}
		TvmTest.LOG.info("[tvmtest] GEAROFFSET done | expected for fx_gearplane: worked out 0.7; v1 0.4 (the old working-out's own) -> 0.7, v1 0.0 -> 0.7, v1 0.33 (edited) -> 0.33; v2 edited 0.5 -> 0.5; deleted -> 0.7");
	}

	private static String field(Path file, String key) throws java.io.IOException {
		for (String line : Files.readAllLines(file)) {
			if (line.startsWith(key + " ")) {
				return line.substring(key.length() + 1);
			}
		}
		return "";
	}

	private static Path find(Identifier id) throws java.io.IOException {
		Path root = com.example.tudursvehiclemod.asset.AddonPaths.getAddonsRoot();
		String name = id.getPath().substring(id.getPath().lastIndexOf('/') + 1) + ".belly-landing-offset.txt";
		for (Path dir : new Path[] {root, root.resolveSibling("tudursvehiclemod-generated-cache")}) {
			if (!Files.isDirectory(dir)) {
				continue;
			}
			try (var walk = Files.walk(dir)) {
				Path found = walk.filter(f -> f.getFileName().toString().equals(name) && f.toString().contains("/" + id.getNamespace() + "/vehicles/")).findFirst().orElse(null);
				if (found != null) {
					return found;
				}
			}
		}
		return null;
	}
}
