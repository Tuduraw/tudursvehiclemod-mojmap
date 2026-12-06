package com.example.tudursvehiclemod.entity;

import com.example.tudursvehiclemod.asset.MeshVoxelGrid;
import com.example.tudursvehiclemod.asset.VehicleDefinition;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Contact detection by the vehicles' own shapes: which other vehicles and which living entities a vehicle is touching or overlapping, judged by its model (asset.MeshVoxelGrid - the mesh as solid cells) rather than by its entity bounding box (a fixed small box, AbstractVehicleEntity.getDimensions(), that has nothing to do with the vehicle's size).
 *
 * <p><b>Vehicle against vehicle.</b> The two vehicles' boxes in the world (their grids' bounds, turned with them) are intersected, and points are sampled through the intersection a cell apart: a point solid in both is a point of contact. A pair whose boxes don't meet costs one box test. A large intersection is sampled more coarsely (at most MAX_PAIR_SAMPLES points), and each grid throws away empty space with its coarse layer first.
 *
 * <p><b>Vehicle against a living entity.</b> The entity's bounding box is sampled the same way against the vehicle's grid.
 *
 * <p><b>Cost.</b> Nothing runs on its own: contacts are worked out when asked for (contactsFor()), once per vehicle per tick at most. Aircraft ask when flying fast enough for a collision to do damage (AircraftEntity.tudursvehiclemod$checkEntityCrashDamage()); an addon can ask for any vehicle; the debug display (/tvm debug contacts) asks for every loaded vehicle each tick.
 *
 * <p><b>What a contact doesn't do (yet).</b> Nothing is pushed apart: a vehicle still passes through another, and a mob through a vehicle, as before - this only tells who is touching what, and where. A grid is the vehicle at rest: animated parts that move (spinning, toggling, VTOL rotors, ammo parts) are left out, turrets are taken at their rest position.
 *
 * <p>Server thread only. */
public final class VehicleContacts {

	/** One contact: what the vehicle touches, roughly where (the average of the overlapping sample points), and how many sample points overlap - a rough measure of how deep; and the same for the sample points that count as a collision (between two vehicles, those outside both one's mesh collision exclusion areas - asset.MeshContactExclusions; collisionPoint null when there are none). */
	public record Contact(Entity other, Vec3 point, int overlap, Vec3 collisionPoint, int collisionOverlap) {
		/** A contact all of which counts as a collision. */
		public Contact(Entity other, Vec3 point, int overlap) {
			this(other, point, overlap, point, overlap);
		}

		/** Whether any of it counts as a collision: between two vehicles, some of the overlap is outside both one's mesh collision exclusion areas (asset.MeshContactExclusions). */
		public boolean isCollision() {
			return this.collisionPoint != null;
		}
	}

	/** Most points sampled for one pair of vehicles. */
	private static final int MAX_PAIR_SAMPLES = 32768;

	private static final Map<VehicleDefinition, Optional<MeshVoxelGrid>> VOXELS = Collections.synchronizedMap(new IdentityHashMap<>());
	private static final Map<ServerLevel, Set<AbstractVehicleEntity>> LOADED = new HashMap<>();
	/** Contacts already worked out this tick, by vehicle. */
	private static final Map<AbstractVehicleEntity, List<Contact>> CACHE = new IdentityHashMap<>();
	private static long cacheTick = Long.MIN_VALUE;
	private static ServerLevel cacheWorld;

	private VehicleContacts() {
	}

	// ---------------------------------------------------------------- grids

	/** Builds def's contact grid (if it isn't already) - called from entity.HitMeshPreloader, in the background. */
	public static void tudursvehiclemod$buildVoxels(VehicleDefinition def) {
		if (VOXELS.containsKey(def)) {
			return;
		}
		Set<String> moving = new java.util.HashSet<>();
		def.spinningParts().forEach(part -> moving.add(part.part()));
		def.toggleParts().forEach(part -> moving.add(part.part()));
		def.vtolRotorParts().forEach(part -> moving.add(part.part()));
		def.ammoParts().forEach(part -> moving.add(part.part()));
		Optional<MeshVoxelGrid> grid = com.example.tudursvehiclemod.asset.ServerObjModelHitboxes.getMeshExcludingGroups(def.model(), moving)
				.map(mesh -> MeshVoxelGrid.build(mesh, def.scale()));
		VOXELS.put(def, grid);
	}

	/** def's contact grid, or empty if there is none or it isn't built yet (it's asked for then, and is there in a moment). */
	public static Optional<MeshVoxelGrid> tudursvehiclemod$voxels(VehicleDefinition def) {
		Optional<MeshVoxelGrid> grid = VOXELS.get(def);
		if (grid == null) {
			HitMeshPreloader.request(def);
			return Optional.empty();
		}
		return grid;
	}

	/** With the other per-definition caches, on a resource reload. */
	public static void tudursvehiclemod$clearVoxels() {
		VOXELS.clear();
	}

	// ---------------------------------------------------------------- loaded vehicles

	/** Called by every vehicle on each server tick: the set of vehicles to test against is the ones that are ticking (ENTITY_LOAD alone missed vehicles spawned into a chunk that only became entity-ticking later). Cheap - a set insertion. */
	public static void tudursvehiclemod$markTicking(AbstractVehicleEntity vehicle, ServerLevel world) {
		LOADED.computeIfAbsent(world, w -> Collections.newSetFromMap(new IdentityHashMap<>())).add(vehicle);
	}

	public static void onLoad(Entity entity, ServerLevel world) {
		if (entity instanceof AbstractVehicleEntity vehicle) {
			LOADED.computeIfAbsent(world, w -> Collections.newSetFromMap(new IdentityHashMap<>())).add(vehicle);
		}
	}

	public static void onUnload(Entity entity, ServerLevel world) {
		if (entity instanceof AbstractVehicleEntity vehicle) {
			Set<AbstractVehicleEntity> loaded = LOADED.get(world);
			if (loaded != null) {
				loaded.remove(vehicle);
			}
			CACHE.remove(vehicle);
		}
	}

	public static void clear() {
		LOADED.clear();
		CACHE.clear();
		cacheWorld = null;
	}

	/** The vehicles world has loaded. Live view. */
	public static Set<AbstractVehicleEntity> loadedIn(ServerLevel world) {
		Set<AbstractVehicleEntity> loaded = LOADED.get(world);
		if (loaded == null) {
			return Set.of();
		}
		loaded.removeIf(Entity::isRemoved);
		return loaded;
	}

	// ---------------------------------------------------------------- contacts

	/** Everything vehicle touches this tick: other vehicles first, then living entities. Not its own passengers. Empty while its grid isn't built yet. */
	public static List<Contact> contactsFor(AbstractVehicleEntity vehicle) {
		if (!(vehicle.level() instanceof ServerLevel world)) {
			return List.of();
		}
		long now = world.getGameTime();
		if (now != cacheTick || world != cacheWorld) {
			CACHE.clear();
			cacheTick = now;
			cacheWorld = world;
		}
		List<Contact> cached = CACHE.get(vehicle);
		if (cached != null) {
			return cached;
		}
		Pose self = Pose.of(vehicle);
		if (self == null) {
			CACHE.put(vehicle, List.of());
			return List.of();
		}
		List<Contact> contacts = new ArrayList<>();
		for (AbstractVehicleEntity other : loadedIn(world)) {
			if (other == vehicle || other.isRemoved() || other.hasPassenger(vehicle) || vehicle.hasPassenger(other)) {
				continue;
			}
			// The other half of a pair already worked out this tick.
			List<Contact> otherContacts = CACHE.get(other);
			if (otherContacts != null) {
				for (Contact contact : otherContacts) {
					if (contact.other() == vehicle) {
						contacts.add(new Contact(other, contact.point(), contact.overlap(), contact.collisionPoint(), contact.collisionOverlap()));
					}
				}
				continue;
			}
			Pose pose = Pose.of(other);
			if (pose == null || !self.worldBox().intersects(pose.worldBox())) {
				continue;
			}
			Contact contact = tudursvehiclemod$overlap(self, pose, other);
			if (contact != null) {
				contacts.add(contact);
			}
		}
		for (LivingEntity living : world.getEntitiesOfClass(LivingEntity.class, self.worldBox(),
				entity -> entity.isAlive() && !entity.isPassenger())) {
			Contact contact = tudursvehiclemod$entityOverlap(self, living);
			if (contact != null) {
				contacts.add(contact);
			}
		}
		List<Contact> result = List.copyOf(contacts);
		CACHE.put(vehicle, result);
		return result;
	}

	/** A vehicle's grid placed in the world this tick: what's needed to take a world point into its grid. */
	private record Pose(AbstractVehicleEntity vehicle, MeshVoxelGrid grid, Vec3 position, Quaternionf inverseRotation, float scale, AABB worldBox) {
		static Pose of(AbstractVehicleEntity vehicle) {
			VehicleDefinition def = vehicle.getDefinition();
			Optional<MeshVoxelGrid> gridOpt = tudursvehiclemod$voxels(def);
			if (gridOpt.isEmpty()) {
				return null;
			}
			MeshVoxelGrid grid = gridOpt.get();
			float scale = def.scale() > 0f ? def.scale() : 1f;
			Quaternionf rotation = vehicle.tudursvehiclemod$getCurrentRotationForRendering();
			Vec3 position = vehicle.position();
			float[] b = grid.bounds();
			double minX = Double.MAX_VALUE, minY = Double.MAX_VALUE, minZ = Double.MAX_VALUE;
			double maxX = -Double.MAX_VALUE, maxY = -Double.MAX_VALUE, maxZ = -Double.MAX_VALUE;
			for (int corner = 0; corner < 8; corner++) {
				Vector3f p = new Vector3f((corner & 1) == 0 ? b[0] : b[3], (corner & 2) == 0 ? b[1] : b[4], (corner & 4) == 0 ? b[2] : b[5]).mul(scale);
				rotation.transform(p);
				minX = Math.min(minX, p.x);
				minY = Math.min(minY, p.y);
				minZ = Math.min(minZ, p.z);
				maxX = Math.max(maxX, p.x);
				maxY = Math.max(maxY, p.y);
				maxZ = Math.max(maxZ, p.z);
			}
			AABB box = new AABB(position.x + minX, position.y + minY, position.z + minZ, position.x + maxX, position.y + maxY, position.z + maxZ);
			return new Pose(vehicle, grid, position, rotation.conjugate(new Quaternionf()), scale, box);
		}

		boolean isSolidAt(double x, double y, double z) {
			Vector3f local = this.toLocal(x, y, z);
			return this.grid.isSolid(local.x, local.y, local.z);
		}

		/** A world point in the model's own coordinates. */
		Vector3f toLocal(double x, double y, double z) {
			Vector3f local = new Vector3f((float) (x - this.position.x), (float) (y - this.position.y), (float) (z - this.position.z));
			this.inverseRotation.transform(local);
			return local.div(this.scale);
		}

		/** World size of one cell. */
		double cellWorld() {
			return this.grid.cellSize() * this.scale;
		}
	}

	/** A vehicle's mesh collision exclusion areas (asset.MeshContactExclusions) placed as its grid is: its boxes, and the lowest share of its grid's height. */
	private record Exclusions(Pose pose, List<com.example.tudursvehiclemod.asset.MeshContactExclusions.Box> boxes, float lowest) {
		/** null when the vehicle has none. */
		static Exclusions of(Pose pose) {
			AbstractVehicleEntity vehicle = pose.vehicle();
			com.example.tudursvehiclemod.asset.MeshContactExclusions.Areas areas = com.example.tudursvehiclemod.asset.MeshContactExclusions.of(vehicle.getVehicleDefinitionId());
			float lowest = areas.lowestOr(vehicle.tudursvehiclemod$getDefaultMeshContactLowest());
			return areas.boxes().isEmpty() && lowest <= 0f ? null : new Exclusions(pose, areas.boxes(), lowest);
		}

		boolean contains(double x, double y, double z) {
			Vector3f local = this.pose.toLocal(x, y, z);
			if (this.lowest > 0f) {
				float[] b = this.pose.grid().bounds();
				if ((local.y - b[1]) / Math.max(1.0e-6f, b[4] - b[1]) < this.lowest) {
					return true;
				}
			}
			for (com.example.tudursvehiclemod.asset.MeshContactExclusions.Box box : this.boxes) {
				if (box.contains(local.x, local.y, local.z)) {
					return true;
				}
			}
			return false;
		}
	}

	private static Contact tudursvehiclemod$overlap(Pose a, Pose b, Entity other) {
		AABB region = a.worldBox().intersect(b.worldBox());
		double spacing = Math.max(a.cellWorld(), b.cellWorld());
		double volume = region.getXsize() * region.getYsize() * region.getZsize();
		double samples = volume / (spacing * spacing * spacing);
		if (samples > MAX_PAIR_SAMPLES) {
			spacing *= Math.cbrt(samples / MAX_PAIR_SAMPLES);
		}
		Exclusions aAreas = Exclusions.of(a);
		Exclusions bAreas = Exclusions.of(b);
		PointTest excluded = aAreas == null && bAreas == null ? null
				: (x, y, z) -> (aAreas != null && aAreas.contains(x, y, z)) || (bAreas != null && bAreas.contains(x, y, z));
		return tudursvehiclemod$sample(region, spacing, other, (x, y, z) -> a.isSolidAt(x, y, z) && b.isSolidAt(x, y, z), excluded);
	}

	private static Contact tudursvehiclemod$entityOverlap(Pose vehicle, LivingEntity entity) {
		AABB box = entity.getBoundingBox();
		double spacing = Math.min(vehicle.cellWorld(), 0.5);
		return tudursvehiclemod$sample(box, spacing, entity, vehicle::isSolidAt, null);
	}

	@FunctionalInterface
	private interface PointTest {
		boolean test(double x, double y, double z);
	}

	/** Samples region on a grid of the given spacing (always reaching both faces of each axis), returning a contact at the average of the points that pass, or null if none does - its collision point the average of those that excluded (if given) doesn't take out, null if it takes them all. */
	private static Contact tudursvehiclemod$sample(AABB region, double spacing, Entity other, PointTest test, PointTest excluded) {
		int nx = Math.max(1, (int) Math.ceil(region.getXsize() / spacing));
		int ny = Math.max(1, (int) Math.ceil(region.getYsize() / spacing));
		int nz = Math.max(1, (int) Math.ceil(region.getZsize() / spacing));
		double sumX = 0;
		double sumY = 0;
		double sumZ = 0;
		int hits = 0;
		double countedX = 0;
		double countedY = 0;
		double countedZ = 0;
		int counted = 0;
		for (int iz = 0; iz <= nz; iz++) {
			double z = region.minZ + region.getZsize() * iz / nz;
			for (int iy = 0; iy <= ny; iy++) {
				double y = region.minY + region.getYsize() * iy / ny;
				for (int ix = 0; ix <= nx; ix++) {
					double x = region.minX + region.getXsize() * ix / nx;
					if (test.test(x, y, z)) {
						sumX += x;
						sumY += y;
						sumZ += z;
						hits++;
						if (excluded == null || !excluded.test(x, y, z)) {
							countedX += x;
							countedY += y;
							countedZ += z;
							counted++;
						}
					}
				}
			}
		}
		if (hits == 0) {
			return null;
		}
		Vec3 collision = counted == 0 ? null : new Vec3(countedX / counted, countedY / counted, countedZ / counted);
		return new Contact(other, new Vec3(sumX / hits, sumY / hits, sumZ / hits), hits, collision, counted);
	}

	/** Where point is on the vehicle's own vertical axis, from the bottom of its grid (0) to the top (1) - for telling the underside of an aircraft resting on a deck from its nose flying into a superstructure. NaN without a grid. */
	public static double tudursvehiclemod$heightFraction(AbstractVehicleEntity vehicle, Vec3 point) {
		Pose pose = Pose.of(vehicle);
		if (pose == null) {
			return Double.NaN;
		}
		Vector3f local = new Vector3f((float) (point.x - pose.position().x), (float) (point.y - pose.position().y), (float) (point.z - pose.position().z));
		pose.inverseRotation().transform(local);
		local.div(pose.scale());
		float[] b = pose.grid().bounds();
		return (local.y - b[1]) / Math.max(1.0e-6, b[4] - b[1]);
	}

	// ---------------------------------------------------------------- debug display

	private static boolean debugDisplay;

	public static boolean tudursvehiclemod$toggleDebugDisplay() {
		debugDisplay = !debugDisplay;
		return debugDisplay;
	}

	/** "N grids, X cells solid, Y KiB" over every grid built so far. */
	public static String tudursvehiclemod$describeVoxelStats() {
		int grids = 0;
		long solid = 0;
		long bytes = 0;
		synchronized (VOXELS) {
			for (Optional<MeshVoxelGrid> grid : VOXELS.values()) {
				if (grid.isPresent()) {
					grids++;
					solid += grid.get().solidCellCount();
					bytes += grid.get().memoryBytes();
				}
			}
		}
		return grids + " shape grid(s) built, " + solid + " solid cells, " + (bytes / 1024) + " KiB";
	}

	/** End of each world tick: with the debug display on (/tvm debug contacts), every loaded vehicle's contacts are worked out every few ticks and shown as particles. */
	public static void tudursvehiclemod$tickDebugDisplay(ServerLevel world) {
		if (!debugDisplay || world.getGameTime() % 5 != 0) {
			return;
		}
		net.minecraft.core.particles.DustParticleOptions vehicleDust = new net.minecraft.core.particles.DustParticleOptions(0xFF3030, 1.5f);
		net.minecraft.core.particles.DustParticleOptions entityDust = new net.minecraft.core.particles.DustParticleOptions(0xFFD020, 1.2f);
		for (AbstractVehicleEntity vehicle : List.copyOf(loadedIn(world))) {
			for (Contact contact : contactsFor(vehicle)) {
				Vec3 p = contact.point();
				world.sendParticles(contact.other() instanceof AbstractVehicleEntity ? vehicleDust : entityDust,
						true, true, p.x, p.y, p.z, 6, 0.15, 0.15, 0.15, 0.0);
			}
		}
	}

	/** The vehicle's box in the world by its shape (see this class's doc), or null without a grid yet. */
	public static AABB tudursvehiclemod$worldBox(AbstractVehicleEntity vehicle) {
		Pose pose = Pose.of(vehicle);
		return pose == null ? null : pose.worldBox();
	}

	/** Whether the world point is inside vehicle's shape. False without a grid yet. */
	public static boolean tudursvehiclemod$isInside(AbstractVehicleEntity vehicle, Vec3 point) {
		Pose pose = Pose.of(vehicle);
		return pose != null && pose.isSolidAt(point.x, point.y, point.z);
	}
}
