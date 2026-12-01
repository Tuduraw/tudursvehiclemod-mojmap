package com.example.tudursvehiclemod.entity.status;

import com.example.tudursvehiclemod.entity.AbstractVehicleEntity;
import com.example.tudursvehiclemod.network.StatusEffectEventPayload;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;

/** One vehicle's status effects (StatusEffectType): fire, flooding, engine failure, fuel leak - each at severity 1-3 or not at all. Server side; what the client needs (severities, which need a manual repair, the speed multiplier, a repair in progress) is synced through the vehicle's own data (AbstractVehicleEntity.tudursvehiclemod$setStatusSync()).
 *
 * <ul>
 * <li>Caused by hits: a weapon's hit or an explosion (onHit()), at the chances of the difficulty in play (StatusEffectSettings). A worse roll of a kind the vehicle already has makes it worse; a milder one changes nothing.</li>
 * <li>Their effects (tickServer()): fire and flooding cost health, a fuel leak costs fuel, flooding lowers the top speed (speedMultiplier()), an engine failure the highest throttle (engineThrottleCap() - the engine stops at 0), and every hit does more damage while any is severe (damageMultiplier()).</li>
 * <li>Repaired by time (autoRepairSeconds per severity - never, at -1) or by hand (requestManualRepair(): the repair key repairs all of them together, using up repair items by severity - a severity 3 one only with the vehicle standing still). Repairing the vehicle's health doesn't touch them, nor do they touch it.</li>
 * <li>Cleared when the vehicle is destroyed. Saved with the vehicle.</li>
 * </ul> */
public final class VehicleStatusEffects {

	/** Server events told to the vehicle's players (StatusEffectEventPayload): the first four go to chat (client config statusEffectChatNotification), the rest - answers to the repair key - to the action bar.
	 * <ul>
	 * <li>REPAIR_STARTED: a timed repair began - severity: REPAIR_FLAG_* bits, value: the longest one's seconds, extra: how many.</li>
	 * <li>REPAIR_DONE: a repair finished - severity: REPAIR_FLAG_* bits, value: how many were repaired, extra: repair items used up, item: the repair item.</li>
	 * <li>REPAIR_MOVED: the vehicle moved, so the severity 3 one (effect, severity) dropped out of the repair under way.</li>
	 * <li>REPAIR_NOT_STILL: only severity 3 ones, which need the vehicle stopped. REPAIR_NO_ITEM: too few repair items for any (value: the fewest needed, item). REPAIR_NOTHING, REPAIR_CANCELLED.</li>
	 * </ul> */
	public enum Event {
		INFLICTED, WORSENED, AUTO_REPAIRED, REPAIRED,
		REPAIR_STARTED, REPAIR_DONE, REPAIR_CANCELLED, REPAIR_MOVED, REPAIR_NOT_STILL, REPAIR_NO_ITEM, REPAIR_NOTHING
	}

	/** REPAIR_STARTED / REPAIR_DONE flags: severity 3 ones were left out because the vehicle was moving; some were left out for too few repair items; the repair under way includes a severity 3 one (the vehicle must stay still). */
	public static final int REPAIR_FLAG_LEFT_MOVING = 1;
	public static final int REPAIR_FLAG_LEFT_NO_ITEM = 2;
	public static final int REPAIR_FLAG_HOLD_STILL = 4;

	/** The severity whose manual repair needs the vehicle standing still (the worst). */
	public static final int STOPPED_REPAIR_SEVERITY = StatusEffectType.MAX_SEVERITY;

	private static final int TICKS_PER_SECOND = 20;
	/** How slow (blocks a tick, horizontally, as measured from the vehicle's own position each tick - a piloted vehicle's server-side motion vector doesn't always follow its real movement) the vehicle must be to count as standing still for a severity 3 repair, above which a repair of one under way drops it, and how far the vehicle may drift from where that repair started. */
	private static final double STILL_SPEED = 0.05;
	private static final double MOVED_SPEED = 0.12;
	private static final double MOVED_DISTANCE = 1.5;

	private final AbstractVehicleEntity vehicle;
	private final Map<StatusEffectType, Integer> severity = new EnumMap<>(StatusEffectType.class);
	/** Ticks until each repairs itself; -1: it won't (it needs a manual repair). */
	private final Map<StatusEffectType, Integer> autoRepairTicks = new EnumMap<>(StatusEffectType.class);

	/** A timed manual repair under way (empty: none): the status effects in it, each with the repairTicks it joined at, finishing its own time (by its current severity, so one that gets worse takes longer) after that. */
	private final Map<StatusEffectType, Integer> repairing = new EnumMap<>(StatusEffectType.class);
	/** Ticks since the repair under way began. */
	private int repairTicks;
	private UUID repairPlayer;
	/** Where the vehicle stood when a severity 3 one entered the repair under way (at its start, or by getting worse during it) - it must stay within MOVED_DISTANCE of here. Null while the repair has none. */
	private net.minecraft.world.phys.Vec3 stillReference;
	/** The repair under way's running totals, for its REPAIR_DONE: repaired, repair items used up, REPAIR_FLAG_* bits. */
	private int repairDone;
	private int repairItemsUsed;
	private int repairFlags;
	/** Horizontal distance the vehicle moved over the last server tick (tickServer()). */
	private double horizontalSpeed;
	private net.minecraft.world.phys.Vec3 lastPosition;
	private boolean dirty = true;

	public VehicleStatusEffects(AbstractVehicleEntity vehicle) {
		this.vehicle = vehicle;
	}

	// ------------------------------------------------------------------ state

	/** 0: none, else 1-3. */
	public int severityOf(StatusEffectType type) {
		return this.severity.getOrDefault(type, 0);
	}

	public boolean isEmpty() {
		return this.severity.isEmpty();
	}

	public int maxSeverity() {
		int max = 0;
		for (int value : this.severity.values()) {
			max = Math.max(max, value);
		}
		return max;
	}

	/** Hit damage multiplier, by the most severe effect (damageTakenMultiplier) - of those that raise it (StatusEffectType.raisesDamageTaken()). */
	public float damageMultiplier() {
		int max = 0;
		for (Map.Entry<StatusEffectType, Integer> entry : this.severity.entrySet()) {
			if (entry.getKey().raisesDamageTaken()) {
				max = Math.max(max, entry.getValue());
			}
		}
		if (max == 0) {
			return 1f;
		}
		double multiplier = StatusEffectValues.at(StatusEffectSettings.values().damageTakenMultiplier, max, 1.0);
		return Double.isFinite(multiplier) && multiplier > 0 ? (float) multiplier : 1f;
	}

	/** Top speed multiplier from flooding (at least VehicleSpeedScaling.MIN, so nothing divides by 0). Server side - the client reads the synced copy (AbstractVehicleEntity.tudursvehiclemod$getStatusSpeedMultiplier(), which adds an engine failure's for a vehicle flying itself). */
	public float speedMultiplier() {
		if (this.severity.isEmpty()) {
			return 1f;
		}
		StatusEffectValues values = StatusEffectSettings.values();
		double multiplier = 1.0;
		int flooding = this.severityOf(StatusEffectType.FLOODING);
		if (flooding > 0) {
			multiplier *= StatusEffectValues.at(values.floodingSpeedMultiplier, flooding, 1.0);
		}
		if (!Double.isFinite(multiplier)) {
			return 1f;
		}
		return (float) Math.max(com.example.tudursvehiclemod.entity.VehicleSpeedScaling.MIN, Math.min(1.0, multiplier));
	}

	/** The highest throttle an engine failure leaves (engineMaxThrottle by its severity, 0-1): 1 without one, 0 the engine has stopped. Server side - the client reads the synced copy (AbstractVehicleEntity.tudursvehiclemod$getEngineThrottleCap()). */
	public float engineThrottleCap() {
		int engine = this.severityOf(StatusEffectType.ENGINE_FAILURE);
		if (engine <= 0) {
			return 1f;
		}
		double cap = StatusEffectValues.at(StatusEffectSettings.values().engineMaxThrottle, engine, 1.0);
		return Double.isFinite(cap) ? (float) Math.max(0.0, Math.min(1.0, cap)) : 1f;
	}

	// ------------------------------------------------------------------ causes

	/** A hit for damage (after armor) from source: rolls each kind of status effect the vehicle can have. */
	public void onHit(ServerLevel level, float damage) {
		this.onHit(level, damage, 1f);
	}

	/** onHit() with the hitting weapon's StatusEffectChance (WeaponEffects) - multiplied with the vehicle's own status_effect_chance (asset.StatusEffectChances) onto every chance: 0 none, above 1 more often (a chance still tops out at certain). */
	public void onHit(ServerLevel level, float damage, float weaponChanceMultiplier) {
		if (damage <= 0f || this.vehicle.tudursvehiclemod$isDestroyed()) {
			return;
		}
		double chanceMultiplier = (double) weaponChanceMultiplier
				* com.example.tudursvehiclemod.asset.StatusEffectChances.of(this.vehicle.getVehicleDefinitionId());
		if (!(chanceMultiplier > 0.0)) {
			return;
		}
		StatusEffectValues values = StatusEffectSettings.values();
		double scale = chanceMultiplier;
		double fullAt = values.fullChanceDamageFraction * this.vehicle.getMaxHealth();
		if (fullAt > 0) {
			scale *= Math.min(1.0, damage / fullAt);
		}
		for (StatusEffectType type : StatusEffectType.values()) {
			if (!type.fromHits() || !type.appliesTo(this.vehicle)) {
				continue;
			}
			for (int s = StatusEffectType.MAX_SEVERITY; s >= 1; s--) {
				double chance = values.chance(type, s) * scale;
				if (chance > 0 && this.vehicle.getRandom().nextDouble() < chance) {
					if (s > this.severityOf(type)) {
						this.inflict(type, s, true);
					}
					break;
				}
			}
		}
	}

	/** Whether a damage source is a hit that can cause status effects: a weapon's projectile or an explosion (not a crash, fire, drowning...), or one with a known point of impact. */
	public static boolean isHit(DamageSource source, boolean hasImpactPoint) {
		if (hasImpactPoint) {
			return true;
		}
		return source != null && (source.is(net.minecraft.tags.DamageTypeTags.IS_EXPLOSION) || source.is(net.minecraft.tags.DamageTypeTags.IS_PROJECTILE)
				|| source.getDirectEntity() instanceof net.minecraft.world.entity.projectile.Projectile);
	}

	/** Gives the vehicle type at severity (1-3; worse than it has, or the same to restart its repair time - one with a fixed severity always at that), or removes it (0). */
	public void inflict(StatusEffectType type, int newSeverity, boolean notify) {
		int clamped = Math.max(0, Math.min(StatusEffectType.MAX_SEVERITY, newSeverity));
		if (clamped == 0) {
			this.remove(type, null);
			return;
		}
		if (type.fixedSeverity() > 0) {
			clamped = type.fixedSeverity();
		}
		int previous = this.severityOf(type);
		this.severity.put(type, clamped);
		int seconds = type.repairsItself() ? StatusEffectValues.at(StatusEffectSettings.values().autoRepairSeconds, clamped, -1) : -1;
		this.autoRepairTicks.put(type, seconds < 0 ? -1 : seconds * TICKS_PER_SECOND);
		// One in a repair under way stays in it: its time and repair items follow its new severity (tickRepair()).
		this.dirty = true;
		if (notify) {
			this.notifyPlayers(previous > 0 ? Event.WORSENED : Event.INFLICTED, type, clamped, 0, null);
		}
	}

	/** Removes it; event (or null: silently) told to the players. */
	public void remove(StatusEffectType type, Event event) {
		Integer previous = this.severity.remove(type);
		this.autoRepairTicks.remove(type);
		// Out of a repair under way (the rest of it goes on - tickRepair() ends it once it's empty).
		this.repairing.remove(type);
		if (previous != null) {
			this.dirty = true;
			if (event != null) {
				this.notifyPlayers(event, type, previous, 0, null);
			}
		}
	}

	public void clearAll() {
		if (!this.severity.isEmpty() || !this.repairing.isEmpty()) {
			this.severity.clear();
			this.autoRepairTicks.clear();
			this.resetRepair();
			this.dirty = true;
		}
	}

	// ------------------------------------------------------------------ every tick

	public void tickServer(ServerLevel level) {
		net.minecraft.world.phys.Vec3 position = this.vehicle.position();
		this.horizontalSpeed = this.lastPosition == null ? 0.0 : Math.hypot(position.x - this.lastPosition.x, position.z - this.lastPosition.z);
		this.lastPosition = position;
		if (this.vehicle.tudursvehiclemod$isDestroyed()) {
			this.clearAll();
			this.syncIfDirty();
			return;
		}
		if (!this.severity.isEmpty()) {
			StatusEffectValues values = StatusEffectSettings.values();
			// Repairs by time.
			for (StatusEffectType type : StatusEffectType.values()) {
				Integer ticks = this.autoRepairTicks.get(type);
				if (ticks == null || ticks < 0) {
					continue;
				}
				if (ticks <= 1) {
					this.remove(type, Event.AUTO_REPAIRED);
				} else {
					this.autoRepairTicks.put(type, ticks - 1);
				}
			}
			// Once a second: health and fuel lost.
			if (this.vehicle.tickCount % TICKS_PER_SECOND == 0) {
				float maxHealth = this.vehicle.getMaxHealth();
				double healthLost = 0;
				int fire = this.severityOf(StatusEffectType.FIRE);
				if (fire > 0) {
					healthLost += StatusEffectValues.at(values.fireDamagePerSecond, fire, 0.0) * maxHealth;
				}
				int flooding = this.severityOf(StatusEffectType.FLOODING);
				if (flooding > 0) {
					healthLost += StatusEffectValues.at(values.floodingDamagePerSecond, flooding, 0.0) * maxHealth;
				}
				if (healthLost > 0 && Double.isFinite(healthLost)) {
					this.vehicle.tudursvehiclemod$applyStatusDamage(level, (float) healthLost);
					if (this.vehicle.tudursvehiclemod$isDestroyed()) {
						this.clearAll();
						this.syncIfDirty();
						return;
					}
				}
				int leak = this.severityOf(StatusEffectType.FUEL_LEAK);
				if (leak > 0) {
					double fuelLost = StatusEffectValues.at(values.fuelLeakPerSecond, leak, 0.0) * this.vehicle.getMaxFuel();
					if (fuelLost > 0 && Double.isFinite(fuelLost)) {
						this.vehicle.tudursvehiclemod$drainFuel((float) fuelLost);
					}
				}
			}
		}
		this.tickRepair();
		this.syncIfDirty();
	}

	// ------------------------------------------------------------------ manual repair

	/** The repair key from player: repairs every status effect the vehicle has, together.
	 * <ul>
	 * <li>Severity 3 ones only while the vehicle stands still (on the ground or in the water); while it moves the rest are still repaired (REPAIR_FLAG_LEFT_MOVING).</li>
	 * <li>Each uses up repairItemCounts for its severity, all of them the sum. With too few repair items, those that would last longest (the most auto-repair time left; never first, then the worse) are repaired first, as many as the items cover, the rest left (REPAIR_FLAG_LEFT_NO_ITEM).</li>
	 * <li>Each takes manualRepairSeconds for its severity: those at 0 are repaired at once, the rest together as a timed repair (tickRepair()), each finishing after its own time and using up its items then.</li>
	 * <li>During a timed repair, a press adds the status effects not in it yet (ones caused since) - or, with none to add, stops the repair. Only the player who began it can do either; another rider's press just shows it.</li>
	 * </ul> */
	public void requestManualRepair(ServerPlayer player) {
		boolean underWay = !this.repairing.isEmpty();
		StatusEffectValues values = StatusEffectSettings.values();
		if (underWay && !player.getUUID().equals(this.repairPlayer)) {
			this.notifyStarted(player, values, this.repairing.size());
			return;
		}
		java.util.List<StatusEffectType> candidates = this.byRepairPriority();
		candidates.removeIf(this.repairing::containsKey);
		if (candidates.isEmpty()) {
			if (underWay) {
				this.stopRepair(Event.REPAIR_CANCELLED);
			} else {
				this.notifyPlayer(player, Event.REPAIR_NOTHING, null, 0, 0, 0, null);
			}
			return;
		}
		int flags = 0;
		if (!this.isStill()) {
			StatusEffectType stopped = null;
			for (java.util.Iterator<StatusEffectType> it = candidates.iterator(); it.hasNext(); ) {
				StatusEffectType type = it.next();
				if (this.severityOf(type) >= STOPPED_REPAIR_SEVERITY) {
					stopped = stopped == null ? type : stopped;
					it.remove();
				}
			}
			if (candidates.isEmpty()) {
				this.notifyPlayer(player, Event.REPAIR_NOT_STILL, stopped, stopped == null ? 0 : this.severityOf(stopped), 0, 0, null);
				return;
			}
			if (stopped != null) {
				flags |= REPAIR_FLAG_LEFT_MOVING;
			}
		}
		// As many as the repair items cover (less those the repair under way will still use up), in priority order: one that costs more than what's left is skipped, a cheaper one after it may still fit.
		long available = availableRepairItems(player, values) - this.reservedRepairItems(values);
		java.util.List<StatusEffectType> chosen = new java.util.ArrayList<>();
		int cheapest = Integer.MAX_VALUE;
		for (StatusEffectType type : candidates) {
			int cost = repairCost(values, this.severityOf(type));
			cheapest = Math.min(cheapest, cost);
			if (cost <= available) {
				chosen.add(type);
				available -= cost;
			} else {
				flags |= REPAIR_FLAG_LEFT_NO_ITEM;
			}
		}
		if (chosen.isEmpty()) {
			this.notifyPlayer(player, Event.REPAIR_NO_ITEM, null, 0, cheapest, 0, values.repairItem);
			return;
		}
		if (!underWay) {
			this.resetRepair();
			this.repairPlayer = player.getUUID();
		}
		this.repairFlags |= flags;
		// Those that take no time: now.
		for (StatusEffectType type : chosen) {
			if (repairTicksFor(values, this.severityOf(type)) <= 0) {
				this.completeRepair(player, values, type);
			}
		}
		int added = 0;
		for (StatusEffectType type : chosen) {
			if (this.severityOf(type) > 0 && repairTicksFor(values, this.severityOf(type)) > 0) {
				this.repairing.put(type, this.repairTicks);
				added++;
			}
		}
		if (this.repairing.isEmpty()) {
			this.finishRepair(player, values);
			return;
		}
		if (this.stillReference == null && this.repairIncludesStopped()) {
			this.stillReference = this.vehicle.position();
		}
		this.dirty = true;
		this.notifyStarted(player, values, added > 0 ? added : this.repairing.size());
	}

	/** REPAIR_STARTED for the repair under way: count (just added, or all of it), the time left to its longest one. */
	private void notifyStarted(ServerPlayer player, StatusEffectValues values, int count) {
		int ticksLeft = 0;
		for (Map.Entry<StatusEffectType, Integer> entry : this.repairing.entrySet()) {
			ticksLeft = Math.max(ticksLeft, entry.getValue() + repairTicksFor(values, this.severityOf(entry.getKey())) - this.repairTicks);
		}
		this.notifyPlayer(player, Event.REPAIR_STARTED, null, this.repairFlags | (this.repairIncludesStopped() ? REPAIR_FLAG_HOLD_STILL : 0),
				(Math.max(0, ticksLeft) + TICKS_PER_SECOND - 1) / TICKS_PER_SECOND, count, null);
	}

	/** Repair items the repair under way will still use up. */
	private long reservedRepairItems(StatusEffectValues values) {
		long reserved = 0;
		for (StatusEffectType type : this.repairing.keySet()) {
			reserved += repairCost(values, this.severityOf(type));
		}
		return reserved;
	}

	/** The vehicle's status effects, those that would last longest first: never repairing themselves (-1), then the most auto-repair time left; among equals the worse, then StatusEffectType order. */
	private java.util.List<StatusEffectType> byRepairPriority() {
		java.util.List<StatusEffectType> list = new java.util.ArrayList<>(this.severity.keySet());
		list.sort(java.util.Comparator.<StatusEffectType>comparingLong(type -> {
					int ticks = this.autoRepairTicks.getOrDefault(type, -1);
					return ticks < 0 ? Long.MAX_VALUE : ticks;
				}).reversed()
				.thenComparing(java.util.Comparator.<StatusEffectType>comparingInt(this::severityOf).reversed())
				.thenComparingInt(Enum::ordinal));
		return list;
	}

	private void tickRepair() {
		if (this.repairing.isEmpty()) {
			return;
		}
		ServerPlayer player = this.repairingPassenger();
		if (player == null) {
			// They got out (or left the game): the repair ends with them.
			this.resetRepair();
			this.dirty = true;
			return;
		}
		StatusEffectValues values = StatusEffectSettings.values();
		// Gone meanwhile (repaired itself): out of it.
		this.repairing.keySet().removeIf(type -> this.severityOf(type) == 0);
		// A severity 3 one (including one that got that bad during the repair) needs the vehicle to stay still: if it moves, that one drops out and the rest goes on.
		if (!this.repairIncludesStopped()) {
			this.stillReference = null;
		} else if (this.horizontalSpeed > MOVED_SPEED
				|| (this.stillReference != null && this.vehicle.position().distanceTo(this.stillReference) > MOVED_DISTANCE)) {
			for (StatusEffectType type : java.util.List.copyOf(this.repairing.keySet())) {
				if (this.severityOf(type) >= STOPPED_REPAIR_SEVERITY) {
					this.repairing.remove(type);
					this.repairFlags |= REPAIR_FLAG_LEFT_MOVING;
					this.notifyPlayer(player, Event.REPAIR_MOVED, type, this.severityOf(type), 0, 0, null);
				}
			}
			this.stillReference = null;
			this.dirty = true;
		} else if (this.stillReference == null) {
			this.stillReference = this.vehicle.position();
		}
		this.repairTicks++;
		if (this.repairTicks % 10 == 0) {
			this.dirty = true;
		}
		for (StatusEffectType type : java.util.List.copyOf(this.repairing.keySet())) {
			Integer joined = this.repairing.get(type);
			if (joined != null && this.repairTicks - joined >= repairTicksFor(values, this.severityOf(type))) {
				this.repairing.remove(type);
				if (repairCost(values, this.severityOf(type)) > availableRepairItems(player, values)) {
					// The repair items ran short since it started (used up elsewhere): this one is left.
					this.repairFlags |= REPAIR_FLAG_LEFT_NO_ITEM;
				} else {
					this.completeRepair(player, values, type);
				}
				this.dirty = true;
			}
		}
		if (this.repairing.isEmpty()) {
			this.finishRepair(player, values);
		}
	}

	/** Repairs type, using up its repair items (already checked), and counts it towards the REPAIR_DONE. */
	private void completeRepair(ServerPlayer player, StatusEffectValues values, StatusEffectType type) {
		int cost = repairCost(values, this.severityOf(type));
		this.repairItemsUsed += takeRepairItems(player, values, cost);
		this.repairDone++;
		this.remove(type, Event.REPAIRED);
		if (type == StatusEffectType.BELLY_LANDING) {
			// Back on its wheels: the gear comes down with the repair.
			this.vehicle.tudursvehiclemod$setGearDeployed(true);
		}
	}

	/** The end of a repair: tells how it went (REPAIR_DONE - or REPAIR_NO_ITEM when nothing at all could be repaired) and clears it. */
	private void finishRepair(ServerPlayer player, StatusEffectValues values) {
		if (this.repairDone > 0) {
			this.notifyPlayer(player, Event.REPAIR_DONE, null, this.repairFlags, this.repairDone, this.repairItemsUsed, values.repairItem);
		} else if ((this.repairFlags & REPAIR_FLAG_LEFT_NO_ITEM) != 0) {
			int cheapest = Integer.MAX_VALUE;
			for (StatusEffectType type : this.severity.keySet()) {
				cheapest = Math.min(cheapest, repairCost(values, this.severityOf(type)));
			}
			this.notifyPlayer(player, Event.REPAIR_NO_ITEM, null, 0, cheapest == Integer.MAX_VALUE ? 0 : cheapest, 0, values.repairItem);
		}
		this.resetRepair();
		this.dirty = true;
	}

	private void stopRepair(Event event) {
		if (this.repairing.isEmpty()) {
			return;
		}
		ServerPlayer player = this.repairingPassenger();
		this.resetRepair();
		this.dirty = true;
		if (event != null && player != null) {
			this.notifyPlayer(player, event, null, 0, 0, 0, null);
		}
	}

	/** The player running the repair under way, while they ride the vehicle; else null. */
	private ServerPlayer repairingPassenger() {
		if (this.repairPlayer == null) {
			return null;
		}
		for (Entity passenger : this.vehicle.getPassengers()) {
			if (passenger instanceof ServerPlayer player && this.repairPlayer.equals(player.getUUID())) {
				return player;
			}
		}
		return null;
	}

	private void resetRepair() {
		this.repairing.clear();
		this.repairTicks = 0;
		this.repairPlayer = null;
		this.stillReference = null;
		this.repairDone = 0;
		this.repairItemsUsed = 0;
		this.repairFlags = 0;
	}

	private boolean repairIncludesStopped() {
		for (StatusEffectType type : this.repairing.keySet()) {
			if (this.severityOf(type) >= STOPPED_REPAIR_SEVERITY) {
				return true;
			}
		}
		return false;
	}

	/** How far the repair under way is (0-1): from its earliest one's start to its last one's finish, at their current severities. */
	private float repairProgress(StatusEffectValues values) {
		int first = Integer.MAX_VALUE;
		int last = 0;
		for (Map.Entry<StatusEffectType, Integer> entry : this.repairing.entrySet()) {
			first = Math.min(first, entry.getValue());
			last = Math.max(last, entry.getValue() + repairTicksFor(values, this.severityOf(entry.getKey())));
		}
		if (first == Integer.MAX_VALUE || last <= first) {
			return 0f;
		}
		return Math.max(0f, Math.min(1f, (this.repairTicks - first) / (float) (last - first)));
	}

	private static int repairTicksFor(StatusEffectValues values, int severity) {
		return Math.max(0, StatusEffectValues.at(values.manualRepairSeconds, severity, 0)) * TICKS_PER_SECOND;
	}

	/** Repair items one status effect of severity uses up (none at all when no repair item is set). */
	private static int repairCost(StatusEffectValues values, int severity) {
		if (repairItem(values) == null) {
			return 0;
		}
		return Math.max(0, StatusEffectValues.at(values.repairItemCounts, severity, 1));
	}

	/** Standing still: barely moving, and on the ground or in the water (not hovering in the air). */
	private boolean isStill() {
		return this.horizontalSpeed < STILL_SPEED && (this.vehicle.onGround() || this.vehicle.isInWater() || this.isOnBlocks()
				|| this.vehicle instanceof com.example.tudursvehiclemod.entity.ShipEntity || this.vehicle instanceof com.example.tudursvehiclemod.entity.SubmarineEntity
				|| this.vehicle instanceof com.example.tudursvehiclemod.entity.StaticEmplacementEntity);
	}

	/** Resting on blocks: a block within half a block under the vehicle's box (a vehicle's own movement doesn't always keep onGround() set while it stands still). */
	private boolean isOnBlocks() {
		net.minecraft.world.phys.AABB box = this.vehicle.getBoundingBox();
		net.minecraft.world.phys.AABB below = new net.minecraft.world.phys.AABB(box.minX, box.minY - 0.5, box.minZ, box.maxX, box.minY + 0.05, box.maxZ);
		return !this.vehicle.level().noBlockCollision(this.vehicle, below);
	}

	private static Item repairItem(StatusEffectValues values) {
		if (values.repairItem == null || values.repairItem.isBlank()) {
			return null;
		}
		Identifier id = Identifier.tryParse(values.repairItem.trim());
		return id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
	}

	/** How many repair items player can use: all they carry, or no limit in creative mode or without a repair item. */
	private static int availableRepairItems(ServerPlayer player, StatusEffectValues values) {
		Item item = repairItem(values);
		if (item == null || player.getAbilities().instabuild) {
			return Integer.MAX_VALUE;
		}
		return player.getInventory().countItem(item);
	}

	/** Uses up count repair items (none in creative mode). Returns how many were used up. */
	private static int takeRepairItems(ServerPlayer player, StatusEffectValues values, int count) {
		Item item = repairItem(values);
		if (item == null || count <= 0 || player.getAbilities().instabuild) {
			return 0;
		}
		player.getInventory().clearOrCountMatchingItems(stack -> stack.is(item), count, player.inventoryMenu.getCraftSlots());
		player.containerMenu.broadcastChanges();
		return count;
	}

	// ------------------------------------------------------------------ sync, notifications, saving

	private void syncIfDirty() {
		if (!this.dirty) {
			return;
		}
		this.dirty = false;
		int bits = 0;
		for (StatusEffectType type : StatusEffectType.values()) {
			int s = this.severityOf(type);
			bits |= s << (type.ordinal() * 2);
			if (s > 0 && this.autoRepairTicks.getOrDefault(type, -1) < 0) {
				bits |= 1 << (MANUAL_BIT + type.ordinal());
			}
		}
		int repairingBits = 0;
		for (StatusEffectType type : this.repairing.keySet()) {
			repairingBits |= 1 << type.ordinal();
		}
		float progress = this.repairing.isEmpty() ? 0f : this.repairProgress(StatusEffectSettings.values());
		this.vehicle.tudursvehiclemod$setStatusSync(bits, this.speedMultiplier(), repairingBits, progress, this.engineThrottleCap());
	}

	/** Whether type is in the timed repair under way, from the synced bits (AbstractVehicleEntity.tudursvehiclemod$getStatusRepairingBits()). */
	public static boolean isRepairingFromBits(int repairingBits, StatusEffectType type) {
		return (repairingBits & (1 << type.ordinal())) != 0;
	}

	/** Where the manual-repair flags start in the synced bits (after 2 severity bits for each of up to 8 types). */
	private static final int MANUAL_BIT = 16;

	/** Severities and manual-repair flags packed as the vehicle syncs them: severity in 2 bits per type (ordinal x 2), and bit MANUAL_BIT + ordinal set when that one won't repair itself. */
	public static int severityFromBits(int bits, StatusEffectType type) {
		return (bits >> (type.ordinal() * 2)) & 3;
	}

	public static boolean needsManualRepairFromBits(int bits, StatusEffectType type) {
		return (bits & (1 << (MANUAL_BIT + type.ordinal()))) != 0;
	}

	/** Horizontal distance the vehicle moved over the last server tick, from its own positions (blocks a tick). */
	public double measuredHorizontalSpeed() {
		return this.horizontalSpeed;
	}

	private void notifyPlayers(Event event, StatusEffectType type, int severity, int value, String item) {
		for (Entity passenger : this.vehicle.getPassengers()) {
			if (passenger instanceof ServerPlayer player) {
				this.notifyPlayer(player, event, type, severity, value, 0, item);
			}
		}
	}

	private void notifyPlayer(ServerPlayer player, Event event, StatusEffectType type, int severity, int value, int extra, String item) {
		if (ServerPlayNetworking.canSend(player, StatusEffectEventPayload.ID)) {
			ServerPlayNetworking.send(player, new StatusEffectEventPayload(event.ordinal(), type == null ? -1 : type.ordinal(), severity, value, extra, item == null ? "" : item));
		}
	}

	/** "fire:2:340,engine_failure:1:-1" (type, severity, ticks until it repairs itself). */
	public String save() {
		StringBuilder sb = new StringBuilder();
		for (Map.Entry<StatusEffectType, Integer> entry : this.severity.entrySet()) {
			if (!sb.isEmpty()) {
				sb.append(',');
			}
			sb.append(entry.getKey().id).append(':').append(entry.getValue()).append(':').append(this.autoRepairTicks.getOrDefault(entry.getKey(), -1));
		}
		return sb.toString();
	}

	public void load(String saved) {
		this.severity.clear();
		this.autoRepairTicks.clear();
		this.resetRepair();
		if (saved != null && !saved.isBlank()) {
			for (String part : saved.split(",")) {
				String[] fields = part.split(":");
				if (fields.length < 2) {
					continue;
				}
				StatusEffectType type = StatusEffectType.byId(fields[0]);
				if (type == null) {
					continue;
				}
				try {
					int s = Integer.parseInt(fields[1]);
					if (s < 1 || s > StatusEffectType.MAX_SEVERITY) {
						continue;
					}
					this.severity.put(type, type.fixedSeverity() > 0 ? type.fixedSeverity() : s);
					this.autoRepairTicks.put(type, fields.length >= 3 && type.repairsItself() ? Integer.parseInt(fields[2]) : -1);
				} catch (NumberFormatException ignored) {
					// A broken entry is dropped.
				}
			}
		}
		this.dirty = true;
	}
}
