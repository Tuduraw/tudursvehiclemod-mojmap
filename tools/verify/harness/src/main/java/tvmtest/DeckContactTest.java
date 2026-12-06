package tvmtest;

import com.example.tudursvehiclemod.asset.RunwayDefinition;
import com.example.tudursvehiclemod.asset.VehicleRegistry;
import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import com.example.tudursvehiclemod.entity.VehicleContacts;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Vec3d;

/** /tvmtest deckcontact "&lt;ship&gt;": the mesh contacts (VehicleContacts) between a carrier and each aircraft, and which of them count as collisions (asset.MeshContactExclusions). The ship in a pool at (4400, 40); every aircraft definition in turn, heading as the ship, moving at 1.5 blocks a tick:
 * <ul>
 * <li>"deck": on the first runway's centre line, at nose-up pitch 0, 4, 8, 12 and 16 (as it rotates for take-off, pivoting about its own position - the tail dips into the deck) and sunk 0 and 0.3 blocks into the deck;</li>
 * <li>"island" (sample_ship only): its nose a block into the back of the island (x 5.25 to 7.75, z -10 to -2), rolling on the deck and 1.5 and 3 blocks above it;</li>
 * <li>"json" (tvmfx:fx_gearplane): areas from a vehicle file, set as a reload would - the ship with none ([]), with one box of its own over the runway's after half (z -30 to 0), and the aircraft with none (no lowest share either).</li>
 * </ul>
 * For each contact with the ship: where its overlap's average is on the aircraft's height (heightFraction) and above the deck, how many sample points, what the old rule made of it (under 0.2 of the aircraft's height: resting on the deck, else a collision) and what counts now (Contact.isCollision() - the sample points outside both vehicles' areas: how many, and their average height above the deck). "COUNTED" is what hurts the aircraft. Then the areas back as worked out. */
final class DeckContactTest {

	private static final int X = 4400;
	private static int ticks = -1;
	private static AbstractVehicleEntity ship;
	private static String shipId;
	private static TvmTest tester;

	private DeckContactTest() {
	}

	static void start(TvmTest t, ServerWorld world, String id) {
		t.forceChunks(world, X, true);
		t.buildPool(world, X);
		if (ship != null) {
			ship.discard();
		}
		tester = t;
		shipId = id;
		ship = t.spawn(world, Identifier.of(id), new Vec3d(X + 0.5, TvmTest.WATER_TOP, 40.5));
		// Asks for every aircraft's contact grid now (built in the background).
		VehicleContacts.tudursvehiclemod$voxels(ship.getDefinition());
		VehicleRegistry.getAll().forEach((vid, def) -> VehicleContacts.tudursvehiclemod$voxels(def));
		ticks = 0;
	}

	static void tick() {
		if (ticks < 0 || ship == null) {
			return;
		}
		ticks++;
		if (ticks < 100) {
			return;
		}
		ticks = -1;
		ServerWorld world = (ServerWorld) ship.getEntityWorld();
		try {
			measure(world);
		} catch (RuntimeException e) {
			TvmTest.LOG.error("[tvmtest] DECKCONTACT failed", e);
		}
		ship.discard();
		ship = null;
		TvmTest.LOG.info("[tvmtest] DECKCONTACT done");
	}

	private static void measure(ServerWorld world) {
		RunwayDefinition runway = ship.getDefinition().runways().get(0);
		double deckY = ship.getY() + runway.heightY();
		TvmTest.LOG.info("[tvmtest] DECKCONTACT ship {} deckY={} areas={}", shipId, r(deckY), com.example.tudursvehiclemod.asset.MeshContactExclusions.of(ship.getVehicleDefinitionId()).describe());
		for (Identifier id : new java.util.TreeSet<>(VehicleRegistry.getAll().keySet())) {
			String entityType = VehicleRegistry.get(id).get().entityType().getPath();
			if (!entityType.equals("aircraft") && !entityType.equals("vtol")) {
				continue;
			}
			AbstractVehicleEntity plane = tester.spawn(world, id, new Vec3d(X + 0.5, deckY, 40.5));
			if (VehicleContacts.tudursvehiclemod$voxels(plane.getDefinition()).isEmpty()) {
				TvmTest.LOG.info("[tvmtest] DECKCONTACT {} no grid", id);
				plane.discard();
				continue;
			}
			TvmTest.LOG.info("[tvmtest] DECKCONTACT {} areas={}", id, com.example.tudursvehiclemod.asset.MeshContactExclusions.of(id).describe() + " defaultLowest=" + plane.tudursvehiclemod$getDefaultMeshContactLowest());
			for (double sink : new double[] {0.0, 0.3}) {
				for (float pitch : new float[] {0f, 4f, 8f, 12f, 16f}) {
					probe(plane, runway.centerX(), (runway.startZ() + runway.endZ()) / 2.0, -sink, pitch, "deck pitch=" + pitch + " sink=" + sink);
				}
			}
			// Into the island (sample_ship's: x 5.25 to 7.75, z -10 to -2, up to 9.5 above the hull's base): the nose a block into its back, rolling on the deck and flying past low.
			if (shipId.equals("tudur_sample:sample_ship")) {
				double nose = plane.getDefinition().scale() * noseZ(plane);
				for (double above : new double[] {0.0, 1.5, 3.0}) {
					probe(plane, 6.5, -10.0 - nose + 1.0, above, 0f, "island above=" + above);
				}
			}
			plane.discard();
		}
		// A vehicle file's own areas replace the worked-out ones (here set as a reload would): the ship with none ([]) - the gear plane's tail on the deck counts again, as it did; the ship with one box of its own over the runway's after half; the gear plane with [] (no lowest share either) and the ship worked out.
		Identifier gearPlane = Identifier.of("tvmfx", "fx_gearplane");
		if (VehicleRegistry.get(gearPlane).isPresent()) {
			AbstractVehicleEntity plane = tester.spawn(world, gearPlane, new Vec3d(X + 0.5, deckY, 40.5));
			Identifier shipKey = ship.getVehicleDefinitionId();
			var none = new com.example.tudursvehiclemod.asset.MeshContactExclusions.Areas(java.util.List.of(), Float.NaN, true);
			com.example.tudursvehiclemod.asset.MeshContactExclusions.setExplicit(java.util.Map.of(shipKey, none));
			probe(plane, runway.centerX(), (runway.startZ() + runway.endZ()) / 2.0, 0.0, 12f, "json ship [] pitch=12");
			probe(plane, runway.centerX(), (runway.startZ() + runway.endZ()) / 2.0, 0.0, 0f, "json ship [] pitch=0");
			var after = new com.example.tudursvehiclemod.asset.MeshContactExclusions.Areas(java.util.List.of(new com.example.tudursvehiclemod.asset.MeshContactExclusions.Box(-7.5f, 3.6f, -30f, 7.5f, 5.6f, 0f)), Float.NaN, true);
			com.example.tudursvehiclemod.asset.MeshContactExclusions.setExplicit(java.util.Map.of(shipKey, after));
			probe(plane, runway.centerX(), -15.0, 0.0, 12f, "json ship box(after half) at z=-15 pitch=12");
			probe(plane, runway.centerX(), 15.0, 0.0, 12f, "json ship box(after half) at z=+15 pitch=12");
			com.example.tudursvehiclemod.asset.MeshContactExclusions.setExplicit(java.util.Map.of(gearPlane, none));
			probe(plane, runway.centerX(), (runway.startZ() + runway.endZ()) / 2.0, 0.0, 0f, "json plane [] pitch=0");
			probe(plane, runway.centerX(), (runway.startZ() + runway.endZ()) / 2.0, 0.0, 12f, "json plane [] pitch=12");
			com.example.tudursvehiclemod.asset.MeshContactExclusions.setExplicit(java.util.Map.of());
			TvmTest.LOG.info("[tvmtest] DECKCONTACT json restored: ship {} plane {}", com.example.tudursvehiclemod.asset.MeshContactExclusions.of(shipKey).describe(),
					com.example.tudursvehiclemod.asset.MeshContactExclusions.of(gearPlane).describe());
			plane.discard();
		}
	}

	/** The aircraft at (localX, deck + above, localZ) on the ship's runway, heading as the ship, nose up by pitch, moving at 1.5 blocks a tick: its contacts with the ship. */
	private static void probe(AbstractVehicleEntity plane, double localX, double localZ, double above, float pitch, String label) {
		RunwayDefinition runway = ship.getDefinition().runways().get(0);
		double yaw = Math.toRadians(ship.getYaw());
		double fx = -Math.sin(yaw), fz = Math.cos(yaw);
		double rx = fz, rz = -fx;
		double deckY = ship.getY() + runway.heightY();
		plane.setPosition(ship.getX() + localX * rx + localZ * fx, deckY + above, ship.getZ() + localX * rz + localZ * fz);
		plane.setYaw(ship.getYaw());
		plane.setPitch(-pitch);
		plane.setVelocity(fx * 1.5, 0, fz * 1.5);
		resetContactCache();
		int counted = 0, total = 0;
		StringBuilder detail = new StringBuilder();
		for (VehicleContacts.Contact contact : VehicleContacts.contactsFor(plane)) {
			if (contact.other() != ship) {
				continue;
			}
			total++;
			double fraction = VehicleContacts.tudursvehiclemod$heightFraction(plane, contact.point());
			if (contact.isCollision()) {
				counted++;
			}
			detail.append(String.format(" [frac=%.3f aboveDeck=%.2f n=%d old=%s new=%s", fraction, contact.point().y - deckY, contact.overlap(), fraction < 0.2 ? "excluded" : "COUNTED",
					contact.isCollision() ? "COUNTED n=" + contact.collisionOverlap() + String.format(" at aboveDeck=%.2f", contact.collisionPoint().y - deckY) : "excluded"));
			detail.append(']');
		}
		TvmTest.LOG.info("[tvmtest] DECKCONTACT {} {} contacts={} counted={}{}", plane.getVehicleDefinitionId(), label, total, counted, detail);
	}

	/** The front of the aircraft's shape (model units). */
	private static double noseZ(AbstractVehicleEntity plane) {
		return VehicleContacts.tudursvehiclemod$voxels(plane.getDefinition()).map(grid -> (double) grid.bounds()[5]).orElse(4.0);
	}

	/** contactsFor() keeps one answer per vehicle per tick; each pose here is in the same tick. */
	private static void resetContactCache() {
		try {
			java.lang.reflect.Field tick = VehicleContacts.class.getDeclaredField("cacheTick");
			tick.setAccessible(true);
			tick.setLong(null, Long.MIN_VALUE);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	private static double r(double d) {
		return Math.round(d * 1000) / 1000.0;
	}
}
