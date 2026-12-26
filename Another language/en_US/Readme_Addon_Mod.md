# Readme_Addon_Mod.md - Building an addon mod

A guide to extending this mod with code (an addon mod), as opposed to an
addon pack (data only, `Readme_Addon.md`).

> **Important**: regarding models, textures, and sounds you bundle in an
> addon mod, read `GUIDELINES.md` on handling data that other people hold
> the rights to.

Everything here goes through what this mod deliberately exposes - no
mixins into it are needed.

---

## Contents

1. What an addon mod can do
2. Setting up the project
3. Adding a new kind of vehicle
4. Implementing new autonomous behavior
5. Changing a dummy pilot's targets
6. Using the tiered spawner items
7. Bundling weapon files
8. Firing weapons from outside a vehicle
9. Adding variables to the HUD
10. Cleanup on removal and chunk force-loading
11. Controlling position and attitude from outside
12. Taking part in loading definitions on a server
13. Other hooks
14. Limitations

---

## 1. What an addon mod can do

All of the following are genuinely extensible.

| What you want | How |
|---|---|
| Add a new kind of vehicle | Extend `AbstractVehicleEntity` and register with `ModEntityTypes.registerAddonVehicleType()` |
| Change an existing vehicle's behavior | Extend the existing class (`AircraftEntity` etc.) and override `updateVehicleMovement()` |
| Implement new autonomous behavior | Override `tudursvehiclemod$updateDroneAutopilot()` and similar |
| Change a dummy pilot's targets | Extend `DummyPilotEntity` and override `tudursvehiclemod$targetClass()` / `tudursvehiclemod$isValidTarget()` |
| Support conversion from the base item | Implement `VehicleConverterTarget` and register with `VehicleConverterTargets.register()` (optional) |
| Use the spawner items and vehicle selection screen | Pass your own `VehicleConverterTarget` to `TieredVehicleSpawnerItem` |
| Add your own weapons | Bundle `assets/<namespace>/weapons/<weapon_name>.txt` in your jar |
| Fire weapons from outside a vehicle (handheld equipment, etc.) | Create projectiles with `WeaponProjectileFactory` and aim or lock on with `WeaponTargeting` |
| Add your own variables to HUD scripts | Register a listener with `HudVariableProvider.EVENT` |
| Control a vehicle's position and attitude directly | Set a controller with `tudursvehiclemod$setExternalMotionController()` (it can give throttle, steering and aim too) |
| Fly an unmanned aircraft along a route through its normal flight physics | Set an `AircraftGuidance` with `AircraftEntity`'s `tudursvehiclemod$setGuidance()` ("11. Controlling position and attitude from outside") |
| Create an aircraft that is already flying | `AircraftEntity`'s `tudursvehiclemod$startInFlight()` ("11.") |
| Fly an unmanned helicopter through its normal physics | Set a `RotorcraftGuidance` with `tudursvehiclemod$setRotorcraftGuidance()` ("11.") |
| Aim a seat's guns, whatever moves the vehicle | Register a `SeatAimProvider` with `tudursvehiclemod$setSeatAim()` ("11.") |
| Drive an unmanned car, ship or submarine along a route through its normal physics | Set a `SurfaceGuidance` with `tudursvehiclemod$setSurfaceGuidance()` ("11.") |
| Check whether this mod's own autopilot is moving a vehicle, or end it | `tudursvehiclemod$getBuiltInAutopilot()`, `tudursvehiclemod$releaseBuiltInAutopilot()` ("11.") |
| Keep some projectiles from damaging blocks | Register a listener on `VehicleProjectileEvents.ALLOW_BLOCK_DAMAGE` |
| Make your own projectiles and explosions follow the server's damage and explosion multipliers | Use `DamageScaling.hitEntity()` and `DamageScaling.explode()` ("13. Other hooks") |
| Replace a Drone Center's pilot | Override `tudursvehiclemod$createDummyPilot()` of `DroneCenterBlockEntity` |
| Set health, fuel and weapon state directly | `tudursvehiclemod$setHealth()`, `setFuel()`, `setWeaponStates()` and others ("13. Other hooks") |
| Hit detection for geometry built in code | `ServerObjModelHitboxes.registerGeneratedModel()` |
| Take part in loading definitions on a server (pack sync, etc.) | Register listeners on `ClientDefinitionEvents.LOAD`/`MISMATCH` |

The shared parts - model display, mesh hit detection, durability/destruction
handling, seats, weapons, the HUD, and translucent rendering - are inherited
as-is from `AbstractVehicleEntity` in every case.

---

## 2. Setting up the project

### Publish the base mod locally

Run this in this mod's own directory to install it into your local Maven
repository.

```
./gradlew publishToMavenLocal
```

### The addon's own `build.gradle`

```gradle
repositories {
    mavenLocal()
}

dependencies {
    minecraft "com.mojang:minecraft:1.21.11"
    mappings loom.officialMojangMappings()
    modImplementation "net.fabricmc:fabric-loader:0.18.2"
    modImplementation "net.fabricmc.fabric-api:fabric-api:0.139.4+1.21.11"

    // The base mod itself
    modImplementation "com.example.tudursvehiclemod:tudursvehiclemod:1.1.1-fabric-1.21.11"
}
```

The base mod is developed with Mojang's official mappings, and the code
examples here use Mojang names (`Level`, `Player`, `Vec3`, ...).

The addon does not need the same mappings as the base mod. Loom remaps a
`modImplementation` mod from intermediary names into the addon's own
mappings, so a Yarn-mapped addon can use the base mod too, and existing
addons built with Yarn keep working (see "14. Limitations").

The base mod's jar name and Maven version carry the loader and the
Minecraft version (`tudursvehiclemod-1.1.1-fabric-1.21.11.jar`, version
`1.1.1-fabric-1.21.11`). The version in `fabric.mod.json` (the one
`depends` compares) is `1.1.1`.

### The addon's own `fabric.mod.json`

List the base mod under `depends`. This guarantees load order and
produces a clear error in an environment without it.

```json
{
  "depends": {
    "fabricloader": ">=0.18.0",
    "fabric-api": "*",
    "minecraft": "1.21.11",
    "java": ">=21",
    "tudursvehiclemod": ">=1.1.1"
  }
}
```

---

## 3. Adding a new kind of vehicle

### The entity class

Extend `AbstractVehicleEntity` (or a closer existing class). There's only
one abstract method, `updateVehicleMovement()`.

```java
public class HovercraftEntity extends AbstractVehicleEntity {

    public HovercraftEntity(EntityType<?> type, Level world) {
        super(type, world);
    }

    @Override
    protected void updateVehicleMovement(VehicleDefinition def) {
        // Per-tick movement. Called on both client and server.
        // def supplies the configured values - max_speed, turn_speed, etc.
    }
}
```

### Registering (common side)

```java
public class MyAddon implements ModInitializer {

    public static EntityType<HovercraftEntity> HOVERCRAFT;

    @Override
    public void onInitialize() {
        HOVERCRAFT = ModEntityTypes.registerAddonVehicleType(
                Identifier.fromNamespaceAndPath("myaddon", "hovercraft"),
                HovercraftEntity::new,
                2.0f, 1.5f);
    }
}
```

Use the addon's own namespace for the registration id (`myaddon` above).

### Registering (client side)

The existing `VehicleEntityRenderer` can be used directly for rendering,
so OBJ models, textures, translucency handling, part animation, and the
rest of the display side all work exactly as they do for the base mod.

```java
public class MyAddonClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(MyAddon.HOVERCRAFT, VehicleEntityRenderer::new);
    }
}
```

### Referencing it from a vehicle JSON

Put the addon's own id in `entity_type`. The base mod resolves this
dynamically from the registry, so no extra registration is needed.

```json
{
  "entity_type": "myaddon:hovercraft",
  "model": "myaddon:models/obj/hovercraft.obj",
  "texture": "myaddon:textures/vehicle/hovercraft.png"
}
```

The tiered spawner items and the vehicle selection screen work with an
addon's own vehicles too (see "6. Using the tiered spawner items"). If
you'd rather have your own acquisition route, you can equally spawn them
from your own item or command.

---

## 4. Implementing new autonomous behavior

The hooks for the drone feature (autonomous flight via the Drone Center)
are `protected`, so you can extend and override them.

```java
public class PatrolAircraftEntity extends AircraftEntity {

    public PatrolAircraftEntity(EntityType<?> type, Level world) {
        super(type, world);
    }

    /** Called every tick while linked to a Drone Center and enabled. */
    @Override
    protected void tudursvehiclemod$updateDroneAutopilot(VehicleDefinition def) {
        // Call super to keep the default waypoint following as-is,
        // or skip it and write your own flight logic.
        super.tudursvehiclemod$updateDroneAutopilot(def);
    }
}
```

Waypoint following for ground vehicles is likewise `protected`, as
`tudursvehiclemod$updateGroundWaypointAutopilot()`.

The Drone Center's own settings (cruise speed, turn radius, orbit
altitude, the waypoint list, and so on) are readable from
`DroneCenterBlockEntity`, so you can also read those and layer your own
decisions on top.

---

## 5. Changing a dummy pilot's targets

By default `DummyPilotEntity` targets **the nearest hostile mob
(`Monster`) within range and in line of sight**. That decision is
split across two hooks, each independently replaceable.

| Method | Role | Default |
|---|---|---|
| `tudursvehiclemod$targetClass()` | Which entity type to search for | `Monster.class` |
| `tudursvehiclemod$isValidTarget()` | Whether an individual candidate is worth targeting | Alive and not removed |

The line-of-sight check and the "pick the nearest" logic remain shared
even when you replace these.

### Example: include players as targets

```java
public class HostilePilotEntity extends DummyPilotEntity {

    public HostilePilotEntity(EntityType<? extends LivingEntity> type, Level world) {
        super(type, world);
    }

    @Override
    protected Class<? extends LivingEntity> tudursvehiclemod$targetClass() {
        return LivingEntity.class;
    }

    @Override
    protected boolean tudursvehiclemod$isValidTarget(LivingEntity candidate) {
        if (!super.tudursvehiclemod$isValidTarget(candidate)) {
            return false;
        }
        // Hostile mobs plus players (excluding creative and spectator)
        if (candidate instanceof Player player) {
            return !player.isCreative() && !player.isSpectator();
        }
        return candidate instanceof Monster;
    }
}
```

### Example: target one specific mob

```java
@Override
protected Class<? extends LivingEntity> tudursvehiclemod$targetClass() {
    return Zombie.class;
}
```

The attack behavior itself (attack start/stop altitude, search range,
which weapon is used, the descent target Y offset) carries over from
whatever is configured on the Drone Center's own "dummy pilot settings"
screen.

---

## 6. Using the tiered spawner items

The base item (`vehicle_base_tN`) and converter block mechanism is
available to an addon too, **by registration**.

Registering adds the addon's own vehicles to the converter block's page
cycling, letting them be converted from the existing base items. It also
enables packing a placed vehicle back up from the vehicle menu.

**Registration is optional.** If you'd rather have a costlier,
independent acquisition route for balance reasons, simply don't register
and nothing about your vehicle appears in the converter at all. Not
registering doesn't affect how the vehicle itself behaves.

### The spawner item works as-is

`TieredVehicleSpawnerItem` takes a `VehicleConverterTarget`, so you can
pass your addon's own target to it directly.

Right-clicking then opens **the base mod's own vehicle selection
screen**, listing your addon's vehicles at or below that tier, with
search. You don't have to write a selection screen or any networking.

Registering the item itself is the addon's own job. Its settings, model,
and whether it has a recipe are all up to you.

```java
public class MyAddonSpawners {

    public static final Item[] HOVERCRAFT_SPAWNERS = new Item[5];

    /** Also used as the selection screen's own filter, so pass the same target. */
    public static final HovercraftTarget TARGET = new HovercraftTarget();

    public static void register() {
        for (int tier = 1; tier <= 5; tier++) {
            Identifier id = Identifier.fromNamespaceAndPath("myaddon", "hovercraft_spawner_t" + tier);
            ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, id);
            HOVERCRAFT_SPAWNERS[tier - 1] = Registry.register(BuiltInRegistries.ITEM, key,
                    new TieredVehicleSpawnerItem(
                            new Item.Properties().setId(key).stacksTo(1), TARGET, tier));
        }
    }
}
```

What appears in the selection screen is every vehicle whose
`entity_type` matches the target's own `entityTypeId()` and whose
`spawn_item.tier` is at or below the item's own tier.

### Registering as a converter target

Implement `VehicleConverterTarget` and pass it to
`VehicleConverterTargets.register()`.

```java
public record HovercraftTarget() implements VehicleConverterTarget {

    @Override
    public Identifier entityTypeId() {
        return Identifier.fromNamespaceAndPath("myaddon", "hovercraft");
    }

    @Override
    public String translationKey() {
        return "item.myaddon.category.hovercraft";
    }

    @Override
    public Identifier id() {
        return Identifier.fromNamespaceAndPath("myaddon", "hovercraft");
    }

    @Override
    public Item[] tieredSpawnerItems() {
        return MyAddonSpawners.HOVERCRAFT_SPAWNERS;
    }
}
```

```java
@Override
public void onInitialize() {
    MyAddonSpawners.register();
    VehicleConverterTargets.register(MyAddonSpawners.TARGET);
}
```

Provide the translation that `translationKey()` points at in the addon's
own language file.

### Notes

- Register **only at mod init**. The converter block stores its current
  page as a **position (index)** into the list, so a list that changes
  later shifts every stored selection.
- The seven built-in categories are registered first by the base mod
  itself, so existing page positions never move regardless of addon
  registration order.
- Registering the same `id()` twice ignores the second and later
  registrations.

---

## 7. Bundling weapon files

An addon that wants its own weapons can **bundle the weapon config file
inside its own jar**.

```
src/main/resources/assets/<namespace>/weapons/<name>.txt
```

The format is the same MC Heli directive format the base mod reads (see
`Readme_Weapon.md`). A vehicle JSON's `weapons` refers to it by **file
name, without the extension**.

```json
"weapons": [
  {
    "seat_index": 1,
    "weapon_name": "sidecar_mg",
    "projectile_item": "minecraft:iron_nugget",
    "offsets": [
      { "x": 0.72, "y": 1.06, "z": 0.80, "mount_yaw": 0.0, "mount_pitch": 0.0 }
    ]
  }
]
```

A file of the same name in the external `tudursvehiclemod-addons/` folder
**takes priority**, preserving the user's ability to override and tune.

### Firing sound

The `Sound` directive takes a **bare file name, without namespace or
extension**. Sounds can be bundled the same way.

```
src/main/resources/assets/<namespace>/sounds/<name>.ogg
```

If the named sound isn't found, the weapon **fires silently** - it isn't
an error.

---

## 8. Firing weapons from outside a vehicle

These APIs let a shooter that is **not on a vehicle**, such as handheld
equipment, fire a weapon file's projectile. They share their code with
vehicle weapons, so every weapon file setting means the same thing.

### Creating the projectile

`WeaponProjectileFactory.create()` creates a projectile and configures it
from the weapon file. **It does not spawn it.**

```java
WeaponStats stats = WeaponStatsLoader.get("my_launcher");
VehicleProjectileEntity projectile = WeaponProjectileFactory.create(
        level, player, new ItemStack(Items.IRON_NUGGET), stats, mode);

projectile.setPos(muzzlePos.x, muzzlePos.y, muzzlePos.z);
Vec3 velocity = WeaponTargeting.applyAccuracySpread(
        player.getViewVector(1.0f).scale(stats.velocity()),
        stats.accuracyDegrees(), level.getRandom());
projectile.setDeltaMovement(velocity);

level.addFreshEntity(projectile);
projectile.tudursvehiclemod$forceLoadSpawnChunk();
```

`create()` sets everything that the weapon file alone decides:

- Damage, explosion (block damage, fire, in water), every fuse type, bounce,
  piercing and fuel-air explosive
- Bullet model, colour and trail particle, and the Dispenser item
- Bomblets
- `ModeNum` switching (MachineGun mode 1 = HE round, Rocket mode 0 = no
  bomblets). Pass the selected mode index as `mode` (0 for a weapon without
  modes)

The caller sets the spawn position, velocity, direction and guidance.
Guidance uses the same public methods as vehicle weapons:

| Weapon type | How to set it up |
|---|---|
| ASMissile / MkRocket | `setGuidanceTargetPos(WeaponTargeting.raycastGroundPoint(level, player), stats.turnRateDegreesPerTick())` |
| AAMissile / ATMissile / Missile | `setMissileGuidanceTuning(...)`, then `setGuidanceTargetEntity(target.getId(), ...)`. Use `setTopAttack(true)` for AT top attack |
| TVMissile | `setTvControlled(player)` (see below) |

Unlike vehicle weapons, do not call `tudursvehiclemod$setFiringVehicle()`.
The caller also manages ammo, reloading, heat and cooldown.

### Aiming and lock-on

`WeaponTargeting` holds the same logic vehicle weapons use.

| Method | What it does |
|---|---|
| `findLockOnTarget(level, shooter, weaponType, lockRange, excluded)` | The target closest to the line of sight, within 15 degrees and `LockRange`. AA only locks airborne targets; AT only locks targets on the ground or water surface |
| `classifyTargetPosition(entity)` | Whether a target is airborne, on the ground/water surface, or underwater |
| `raycastGroundPoint(level, shooter)` | The point hit along the line of sight, within 128 blocks |
| `applyAccuracySpread(velocity, accuracyDegrees, random)` | Projectile spread from `Accuracy` |

The caller measures and displays the lock time (`LockTime`, `LockTimePerBlock`).

### TV missiles

A player can also steer a TV missile fired from outside a vehicle. Control
ends when the player dies, logs out, changes dimension, or mounts anything.
The range and chunk-loading limits are the same as for vehicles.

### Hit detection

A `VehicleProjectileEntity` hits vehicles against their model shape and
applies its configured damage and blast, as usual. Flares can also defeat
its guidance.

### Drawing OBJ models (client)

To draw an OBJ model, for example as an item, combine the following:

```java
ObjModel model = ObjModelLoader.get(Identifier.fromNamespaceAndPath("myaddon", "models/obj/my_launcher.obj")).orElse(null);
RenderType layer = DitherCutoutLayers.entityDitherCutout(Identifier.fromNamespaceAndPath("myaddon", "textures/item/my_launcher.png"));
VehicleEntityRenderer.renderTriangles(collector, poseStack, layer, model.getTriangles(), light, overlay, 0xFFFFFFFF);
```

A layer from `DitherCutoutLayers` always matches both the Config settings
(translucency mode, triangle rendering) and the model's format.

---

## 9. Adding variables to the HUD

An addon mod can add variables that HUD scripts can use, by registering a listener
with `client.hud.HudVariableProvider.EVENT` (a Fabric API event). Numeric variables
are used in expressions and string variables through `%s` in `DrawString`, exactly
like the built-in ones.

```java
// Register from your client entrypoint (ClientModInitializer)
HudVariableProvider.EVENT.register(new HudVariableProvider() {
    @Override
    public void provideNumeric(Minecraft client, Player player,
            AbstractVehicleEntity vehicle, Map<String, Double> vars) {
        if (vehicle instanceof MyRobotEntity robot) {
            vars.put("myaddon_arm_angle", (double) robot.getArmAngle());
        }
    }

    @Override
    public void provideString(Minecraft client, Player player,
            AbstractVehicleEntity vehicle, Map<String, String> vars) {
        vars.put("myaddon_mode", "ATTACK");
    }
});
```

In a HUD script they are written just like the built-in variables:

```
DrawString = -100, 80, "ARM %3.0f", myaddon_arm_angle
DrawString = -100, 92, "%s", myaddon_mode
```

- `provideNumeric` and `provideString` both default to doing nothing. Implement only
  the one you need.
- They are called after every built-in variable has been put in. The map you are
  handed already holds the built-in variables, so you can also read them for your
  own calculations.
- They are called on the client every time the HUD is drawn (every frame). Avoid
  heavy work.
- **Variable names**: putting in the same name as a built-in variable (`speed`, `hp`,
  ...) overwrites the built-in value. You may do that on purpose to adjust one, but
  doing it by mistake changes every HUD that reads that variable. Prefix your own
  variables, e.g. `myaddon_`. HUD script variable names are matched in lower case, so
  use lower-case names.
- When several addons register, they are called in registration order. If two put
  in the same name, the one registered later wins.
- If a listener throws, the exception is logged (once per listener) and the HUD
  still draws. The listeners after it still run.

---

## 10. Cleanup on removal and chunk force-loading

### Stopping a Drone Center from force-loading

By default, a `DroneCenterBlockEntity` force-loads:

- its own chunk
- the 3x3 chunks around its linked vehicle
- a chunk to look for the vehicle in while the vehicle isn't loaded

To stop a subclass from doing any of this (an enemy base that should only
run while players are nearby, say), override
`tudursvehiclemod$forceLoadsChunks()` to return `false`. Everything else
the center does (managing its vehicle, waypoints, formations and so on)
is unchanged.

```java
public class EnemyBaseBlockEntity extends DroneCenterBlockEntity {
    // constructor and so on omitted

    @Override
    protected boolean tudursvehiclemod$forceLoadsChunks() {
        return false;
    }
}
```

- Return the same value for the whole life of the block entity. Switching
  to `false` partway through doesn't release what was already requested
  right away.
- Keeping chunks loaded with the addon's own ticket type
  (`TicketType`) is fine. `/tvm unloadchunks` only releases forced
  chunks (the same kind as `/forceload`).

### Don't mix into calls inside the base mod

Rewriting an individual call inside one of the base mod's methods
(`ServerLevel.setChunkForced()`, say) with `@WrapOperation`, `@Redirect`
and the like **crashes the game at startup** once the base mod's
implementation changes and the injection point is gone (when the mixin
config sets `"defaultRequire": 1`, which is the Fabric template's
default). Compiling doesn't catch this.

This has already happened: the Drone Center's force-loading now goes
through `ChunkForceTracker`, so `DroneCenterBlockEntity` no longer calls
`setChunkForced()` at all. When the `protected` and `public` hooks aren't
enough, consider adding a hook to the base mod before reaching for a
mixin.

### Force-loading chunks yourself

If an addon feature force-loads chunks, use `ChunkForceTracker` rather
than calling `ServerLevel.setChunkForced()` directly.

```java
// request force-loading (loads the chunk first, then forces it)
ChunkForceTracker.request(serverLevel, chunkPos, this);
// withdraw the request
ChunkForceTracker.release(serverLevel, chunkPos, this);
// withdraw everything this requested, Purposes included
ChunkForceTracker.releaseAllOwnedBy(serverLevel, this);
```

- Requests are counted per requester (the third argument), and a chunk
  stops being forced once every requester has withdrawn - one second later
  (`UNFORCE_DELAY_TICKS`); if it is requested again within that second it
  simply carries on (un-forcing costs in proportion to the number of loaded
  chunks, so releasing and re-requesting over and over is avoided). Use
  `releaseImmediately()` where it has to stop being forced at once. Calling
  `setChunkForced(…, false)` directly also releases chunks other features
  are using (a vehicle flying nearby, a Drone Center and so on).
- `/tvm unloadchunks` keeps only the force-loading requested through
  `ChunkForceTracker`. Chunks forced by calling `setChunkForced()`
  directly are released by it.
- When one object manages force-loading for several different purposes,
  use `new ChunkForceTracker.Purpose(this, "purpose name")` as the
  requester. Each purpose is withdrawn on its own, and withdrawing one
  never releases another where they overlap.
- Requests are only kept in memory, not saved with the world (the forced
  state itself is). Request again after the world loads. The base mod's
  Drone Center and Station request again when their block entity loads.
- When the requester is an entity or a block entity (or a `Purpose` owned
  by one), `/tvm unloadchunks` drops the requests of removed requesters.
  With any other object as the requester, always withdraw the requests
  yourself.
- To request a block entity's own chunk while that block entity is
  loading, use `requestWithoutLoading()`. `request()` loads the chunk
  synchronously, and calling it for a chunk that's still loading hangs
  the server (a deadlock).

### Cleaning up entities

To add cleanup on removal (to a vehicle subclass, say), override
`onRemove(Entity.RemovalReason)` and always call `super.onRemove(reason)`.

```java
@Override
public void onRemove(Entity.RemovalReason reason) {
    super.onRemove(reason);
    if (this.level() instanceof ServerLevel serverLevel) {
        if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK) {
            // only being saved with its chunk (it loads back in later)
            ChunkForceTracker.forgetAllOwnedBy(serverLevel, this);
        } else {
            ChunkForceTracker.releaseAllOwnedBy(serverLevel, this);
        }
    }
}
```

- `onRemove` is called on every removal path (`discard()`, `kill()`,
  chunk unloading, changing dimension and so on), on both the server and
  the client.
- `onClientRemoval()` is only called on the client. `remove(RemovalReason)` is
  only called through `discard()` and `kill()`, not on chunk unloading or
  a dimension change. Server-side cleanup written there may not run.
- With `UNLOADED_TO_CHUNK` (which includes a server stop), the entity is
  saved with the world and loads back in later. Don't release its
  force-loading then - only drop the bookkeeping (the forced state is
  saved with the world, so it's still in place when the entity loads back
  in).

### Cleaning up block entities

Put cleanup for when a block is broken in the block entity's
`preRemoveSideEffects(BlockPos, BlockState)`, not in the block's
`affectNeighborsAfterRemoval()`. By the time `affectNeighborsAfterRemoval()` is called, the block
entity has already been removed from the world, and
`level.getBlockEntity(pos)` returns `null`.

```java
@Override
public void preRemoveSideEffects(BlockPos pos, BlockState oldState) {
    if (this.getLevel() instanceof ServerLevel serverLevel) {
        ChunkForceTracker.releaseAllOwnedBy(serverLevel, this);
    }
    super.preRemoveSideEffects(pos, oldState); // drops the inventory's contents
}
```

- In a `DroneCenterBlockEntity` subclass, `super.preRemoveSideEffects()` runs
  the base mod's own cleanup (removing the dummy pilot, unlinking the
  vehicle, breaking up the formation, releasing force-loading and so on).
- When the block is replaced with `/setblock` (without `destroy`),
  `/fill` or `/clone`, vanilla doesn't call `preRemoveSideEffects()`. Leftover
  force-loading from that can be released with `/tvm unloadchunks`.

---

## 11. Controlling position and attitude from outside

Setting an `AbstractVehicleEntity.ExternalMotionController` on a vehicle makes the addon's code run
every tick in place of that vehicle's own physics (`updateVehicleMovement()`) - for example to move it
precisely along keyframes. No subclass is needed; it is set on an existing vehicle instance.

```java
vehicle.tudursvehiclemod$setExternalMotionController(v -> {
    Vec3 pos = ...;              // position for this tick
    Quaternionf attitude = ...;   // attitude for this tick
    v.tudursvehiclemod$applyExternalPose(pos, attitude);
    return true;                  // false = use the normal physics for this tick
});
// when done
vehicle.tudursvehiclemod$setExternalMotionController(null);
```

- The attitude is a quaternion in the same convention as `tudursvehiclemod$getBodyOrientation()`
  (`Ry(-yaw)·Rx(pitch)·Rz(roll)`). `AircraftEntity` (VTOLs included) sets its attitude quaternion
  directly, so loops and large pitch while rolled are kept as they are. Other vehicles split it into
  yaw, pitch and roll (yaw and roll are kept continuous with their previous values, without ±180° jumps)
- `applyExternalPose()` moves without collision. The velocity is set to the distance moved and the fall
  distance is reset
- A controller runs **only on the side it was set on**. Set only on the server, clients show the vehicle
  through the normal position sync; for smooth motion, set a controller computing the same motion on the
  clients too. While one is set on a client, position packets from the server are not applied
  (`getInterpolation()` absorbs them)
- `ServerboundMoveVehiclePacket`s from a player riding a controlled vehicle are dropped (the server decides the position)
- Not saved: a reloaded vehicle (a new instance) needs the controller set again
- Interaction with other behaviour, such as a destroyed vehicle sinking, is up to the addon
  (for example, return `false` while `tudursvehiclemod$isDestroyed()`)

### Throttle, steering and aim

A controller can also give the throttle and steering the vehicle reports, and where each seat is
aiming. Moving only the position and attitude leaves the engine sound, rotors, HUD and turrets on the
original inputs; these make them match the motion. Each returns `null` (leave as it is) by default.

| Method | Replaces |
|---|---|
| `tudursvehiclemod$throttle(vehicle)` | `getThrottle()` and `getSyncedThrottleInput()`. The speed of spinning parts follows it too, unless the vehicle type computes its own |
| `tudursvehiclemod$steering(vehicle)` | `getSyncedSidewaysInput()` |
| `tudursvehiclemod$aim(vehicle, seatIndex, tickProgress)` | The view of that seat's occupant: `{yaw relative to the vehicle, pitch}` in degrees. Weapon parts following the seat (`getWeaponAimYaw()`/`getWeaponAimPitch()`) use it. Only asked while the seat has an occupant |

```java
public class PathController implements AbstractVehicleEntity.ExternalMotionController {
    @Override
    public boolean tudursvehiclemod$tickMotion(AbstractVehicleEntity vehicle) { ... }

    @Override
    public Float tudursvehiclemod$throttle(AbstractVehicleEntity vehicle) {
        return 0.8f;   // null = the vehicle's own value
    }

    @Override
    public float[] tudursvehiclemod$aim(AbstractVehicleEntity vehicle, int seatIndex, float tickProgress) {
        return seatIndex == 1 ? new float[] {45f, -10f} : null;
    }
}
```

These are also called for every frame drawn; keep them cheap.

### Flying a route through the normal flight physics (AircraftGuidance)

An `ExternalMotionController` replaces the physics outright, so nothing stalls, collides or crashes. To fly
an unmanned aircraft along a route **through its normal flight physics**, use an `AircraftGuidance` instead:
a stand-in pilot that says, every tick, where the nose should point and how much throttle to use. Its command
goes in only where a player's input does (the throttle and the attitude update).

```java
HeadingAltitudeGuidance guidance = new HeadingAltitudeGuidance()
        .setSpeedFraction(0.8f);        // hold 80% of top speed
guidance.flyTowards(waypoint);          // head for that point and hold its height
aircraft.tudursvehiclemod$setGuidance(guidance);   // on the server

// Every tick (in the addon): on to the next point once there
if (guidance.horizontalDistanceTo(aircraft) < 30) {
    guidance.flyTowards(nextWaypoint);
}

// When done
aircraft.tudursvehiclemod$setGuidance(null);
```

- **The physics are untouched**: the stall (its check and hysteresis, the nose dropping, the crash), the speed
  change in a climb or dive, the landing gear's drag, fuel use, an engine failure, `move()` with its collisions
  and crash damage, landing, ditching and sinking all work exactly as they do for a player. The command is held
  to a player's limits too (yaw/pitch/roll rates, `max_roll`, how fast the throttle moves, an engine failure's
  throttle cap)
- **The stall comes first**: while stalled, the attitude command is ignored and the aircraft's own stall handling
  (nose down) flies it until it recovers. The throttle command still applies (to recover by adding power). There
  is no way to set the speed, position or attitude directly, or to end a stall
- **When the command is used**: on the server, with no player at the controls, the aircraft not crashing,
  belly-landed, sinking or destroyed, and not on one of the base mod's own autopilots (a Drone Center link,
  formation flight, landing route, a CAS/Carrier route or glide). A VTOL only in aircraft mode - not in
  helicopter mode or a transition. On any other tick the aircraft does what an unmanned aircraft always does
  (the throttle spools down, it levels out)
- **Sync**: it runs on the server only. Clients show the aircraft through the normal entity sync; position
  packets are handled as usual. The throttle and the left/right input (ailerons and other moving parts, the
  HUD's `stick_x`) are synced as usual too
- **Engine failure**: a guided aircraft counts as throttle-driven, so an engine failure applies once, as a
  throttle cap (its top speed isn't lowered as well)
- **Start and end**: neither changes the attitude or speed; the aircraft carries on with its momentum, throttle
  and stall state. Once it ends, the aircraft behaves as any unmanned aircraft. A player who boards takes over
  from the throttle it had
- It can't be set together with an `ExternalMotionController` (`IllegalStateException`, whichever is set first), nor on the client
- It isn't saved; set it again on a reloaded aircraft
- `tudursvehiclemod$isGuided()` (either side) tells whether it is flying the aircraft right now

#### Writing your own guidance

`AircraftGuidance` is a functional interface returning a `Command` (target yaw, pitch, roll and throttle) every
tick. Returning `null` leaves that tick to the normal unmanned behavior.

```java
aircraft.tudursvehiclemod$setGuidance((plane, state) -> {
    if (state.speed() < state.stallRecoverySpeed() * 1.2f) {
        return AircraftGuidance.Command.of(Float.NaN, 0f, 1f);   // keep the heading, level, full power
    }
    return AircraftGuidance.Command.of(targetYaw, -10f, 0.8f);   // yaw, pitch (negative = nose up), throttle
});
```

| `Command` value | Meaning |
|---|---|
| `yaw` | Target heading (degrees, the `getYRot()` convention). `NaN` keeps the current one |
| `pitch` | Target pitch (degrees, the `getXRot()` convention: **negative is nose up**). `NaN` keeps the current one |
| `roll` | Target bank (degrees). `NaN` banks into the turn towards `yaw` by itself |
| `throttle` | Target throttle (0 to 1, no reverse in the air). `NaN` keeps the current one |

`State` holds, as of the start of the tick: `stalling`, `surfaced` (on the ground), `speed` (airspeed),
`maxSpeed`, `stallSpeed` (below it, it stalls), `stallRecoverySpeed` (a stall ends once back up to it),
`throttle` and `throttleCap` (the most throttle the engine gives). Speeds are in blocks a tick. Read position
and attitude from the aircraft itself (`position()`, `getYRot()`, `getXRot()`, `getRoll()`).

The targets are where to go, not values to set: the aircraft moves towards them at its own turn and roll
rates, so even an abrupt command never makes the attitude jump. Turning happens in the aircraft's own frame,
so a banked aircraft turns by pulling (a hard turn can briefly change its height).

`HeadingAltitudeGuidance` is the standard implementation, holding a heading (or a target point), a height and
an airspeed. Near the stall speed it stops climbing and opens the throttle fully. It can make a takeoff run from
the ground too (straight ahead only - it doesn't turn on the ground).

| Method | Meaning |
|---|---|
| `flyTowards(Vec3)` | Head for that point and hold its height. `null` clears it |
| `setHeading(float)` | Hold that heading (clears the target point) |
| `setAltitude(double)` | Hold that height (Y). `NaN` flies level |
| `setSpeedFraction(float)` | Airspeed to hold (fraction of top speed, default 0.8) |
| `setPitchLimits(float, float)` | Steepest climb and dive (degrees, default 20 and 30) |
| `horizontalDistanceTo(AircraftEntity)` | Horizontal distance to the target point (for arrival checks) |

### Creating an aircraft that is already flying (startInFlight)

A newly created aircraft is taken to have been placed on the ground and settles where it is for its first 3 seconds.
Created in the air, it falls without moving ahead during that time, and an `AircraftGuidance` has no effect. Call
`startInFlight()` for one that starts in the air.

```java
aircraft.snapTo(x, y, z, yaw, 0f);
aircraft.tudursvehiclemod$fillAllWeaponAmmoAndFuel();   // fuel first
aircraft.tudursvehiclemod$setGuidance(guidance);
aircraft.tudursvehiclemod$startInFlight(0.8f);          // flying at 80% of top speed
level.addFreshEntity(aircraft);
```

- It starts level on its heading, at that fraction of top speed with the throttle to match and the gear up; the normal
  flight physics and an `AircraftGuidance` work from the first tick
- A VTOL starts in aircraft mode, without a transition
- Call it once, on the server, after setting the definition, position, heading and fuel (before or after adding the
  aircraft to the world). With an empty tank the throttle is 0
- Below `stall_speed` it stalls, as usual
- An aircraft saved in the air flies on when reloaded (no need to call this again). An `AircraftGuidance` isn't saved;
  set it again

### Flying a helicopter through its normal physics (RotorcraftGuidance)

A helicopter (`HelicopterEntity`), and a VTOL in helicopter mode, take a `RotorcraftGuidance`. Each tick it says which
way to face, which way and how fast to move, and whether to climb.

```java
HoverRouteGuidance guidance = new HoverRouteGuidance()
        .setSpeedFraction(0.8f)
        .flyTo(waypoint);               // fly there and hover at its height
vehicle.tudursvehiclemod$setRotorcraftGuidance(guidance);   // on the server

guidance.land();                        // come down here
vehicle.tudursvehiclemod$setRotorcraftGuidance(null);       // done
```

- **The physics are untouched**: how fast the lift changes, the lean into the direction of travel, acceleration, the
  loss of lift in a steep bank, staying put while on the ground, fuel use, an engine failure's lift cap, ditching,
  collisions and damage work as they do for a player
- **When the command is used**: on the server, with no player at the controls, the vehicle not destroyed, crashed or
  ditched, no `ExternalMotionController`, and none of this mod's own autopilots flying it. A VTOL only in helicopter
  mode, not in a transition. On any other tick it does what an unmanned helicopter always does (levels, settles gently)
- **Turning**: up to 3 times `turn_speed` a tick (a player turns it as fast as they look)
- A VTOL can hold this and an `AircraftGuidance`; the one for its current mode is used. Neither changes the mode
- It can't be set together with an `ExternalMotionController`. It isn't saved. `tudursvehiclemod$isRotorcraftGuided()`
  (either side) tells whether it is flying the vehicle right now

| `Command` value | Meaning |
|---|---|
| `yaw` | Heading to face (degrees, the `getYRot()` convention). `NaN` keeps the current one |
| `forward` | Speed ahead (fraction of top speed, -1 to 1). Backwards only down to `reverse_throttle` (by default not at all) |
| `right` | Speed to the right (likewise; negative = left) |
| `climb` | Climb (fraction of the fastest climb, -1 to 1). `0` or `NaN` holds the height |

`State` holds `grounded`, `forwardSpeed`, `rightSpeed`, `verticalSpeed`, `maxSpeed` (a VTOL's hover speed),
`maxClimbSpeed`, `lift` (-1 none, 0 a hover, 1 full) and `throttleCap` (under 0.5 it can't hold a hover).

`HoverRouteGuidance` is the standard implementation: `flyTo(Vec3)` (`null` hovers where it is), `setAltitude(double)`,
`setHeading(float)` (`NaN` faces the way it flies), `setSpeedFraction(float)`, `land()` and
`horizontalDistanceTo(AbstractVehicleEntity)`. It slows down in time to stop at the point.

### Driving a car, ship or submarine through its normal physics (SurfaceGuidance)

Cars (`CarEntity`), ships (`ShipEntity`) and submarines (`SubmarineEntity`) take a `SurfaceGuidance`. Each tick it
says which way to head and how much throttle to use; this mod turns that into the same inputs a player's W/S and
A/D keys give (the mechanism a Drone Center ground route uses) and runs the vehicle's normal driven physics on them.

```java
SurfaceRouteGuidance guidance = new SurfaceRouteGuidance()
        .setSpeedFraction(0.8f);        // 80% throttle
guidance.driveTowards(waypoint);        // head for that point (only x and z are used)
vehicle.tudursvehiclemod$setSurfaceGuidance(guidance);   // on the server

if (guidance.horizontalDistanceTo(vehicle) < 8) {
    guidance.driveTowards(nextWaypoint);
}

vehicle.tudursvehiclemod$setSurfaceGuidance(null);      // done
```

- **The physics are untouched**: how fast the throttle moves, the pause when switching between forward and
  reverse, the pivot-turn limit, the slowdown uphill, crawler tracks' turning, fuel use (running dry stops the
  engine), an engine failure's throttle cap (applied once), damage, fording, running aground and sinking all work
  as they do for a player. There is no way to set the position, velocity or heading directly
- **When the command is used**: on the server, with no player at the controls, the vehicle neither destroyed nor
  sinking, no `ExternalMotionController`, and not on one of this mod's own autopilots (a Drone Center link or its
  ground route, a Midget route). On any other tick the vehicle does what an unmanned vehicle always does (the
  throttle spools down, the steering centres)
- **Sync**: the inputs are synced and every client runs the vehicle on the same inputs (as for a ground route).
  `tudursvehiclemod$isSurfaceGuided()` (either side) tells whether it is driving right now
- **End**: removing it doesn't change the speed or throttle; the vehicle carries on as any unmanned vehicle (the
  throttle spools down)
- **A submarine's depth**: given a `depth`, it closes its hatch, dives, and heads for the depth with its ballast (up to 4
  blocks a second) and, under way, up to 15 degrees of pitch; it holds the depth when stopped too. `0` or less surfaces it
  and opens the hatch there. Damage from depth (`submerged_damage_height`) applies as usual
- `tudursvehiclemod$getGuidanceKind()` tells which kind a vehicle takes (`SURFACE`; aircraft `FIXED_WING`,
  helicopters `ROTORCRAFT`, a VTOL one or the other by its mode and `NONE` in a transition). Setting it on a vehicle that doesn't take it throws `IllegalArgumentException`
- It can't be set together with an `ExternalMotionController` (`IllegalStateException`). It isn't saved

| `Command` value | Meaning |
|---|---|
| `yaw` | Heading to steer for (degrees, the `getYRot()` convention). `NaN` drives straight on |
| `speed` | Throttle to hold (fraction of top speed: 0 to 1 forward, negative in reverse down to `reverse_throttle`). `NaN` keeps the current one |
| `depth` | A submarine's depth to hold (blocks from the surface down to its position; `0` or less surfaces). `NaN` = no command. Ignored by cars and ships |

`State` holds, as of the start of the tick: `speed` (along the heading, negative going backwards), `maxSpeed` (top
speed at full throttle; a submerged submarine's dive speed), `throttle`, `throttleCap` (the most throttle the engine
gives), `onGround`, `depth` (a submarine's depth now)
and `safeDepth` (where damage from depth starts).

`SurfaceRouteGuidance` is the standard implementation: `driveTowards(Vec3)`, `setHeading(float)`,
`setSpeedFraction(float)` (negative reverses; towards a point it backs up tail first), `setSharpTurnSpeedFraction(float)`
(throttle in a turn sharper than 45 degrees, default 0.3), `setDepth(float)` (a submarine's depth; it comes up over the
seabed or an obstacle ahead and goes back down after, and doesn't go below `safeDepth`) and `horizontalDistanceTo(AbstractVehicleEntity)`.

### Aiming a seat's guns (SeatAimProvider)

A `SeatAimProvider` registered for a seat says where that seat's guns point, independently of what moves the vehicle. It
works alongside any guidance and this mod's own autopilots.

```java
WeaponDefinition gun = vehicle.getDefinition().weapons().get(weaponIndex);
SeatAimProvider aim = (v, seat) -> v.tudursvehiclemod$aimAt(gun, targetPoint);   // null = the occupant's own view
vehicle.tudursvehiclemod$setSeatAim(seatIndex, aim);     // on the server; false (nothing changes) if another has the seat

if (vehicle.tudursvehiclemod$canAimAt(gun, targetPoint)) {
    vehicle.tudursvehiclemod$tryFireWeaponAt(weaponIndex, targetPoint);
}

vehicle.tudursvehiclemod$clearSeatAim(seatIndex, aim);   // removes only your own
```

- Asked once a tick on the server, after the vehicle has moved and before its turrets turn, and only while the seat has
  an occupant that isn't a player - a player always aims for themselves
- The angles are in **the vehicle's own frame** (`yaw` positive = right, `pitch` positive = down): relative to the hull
  as it is banked and pitched, not to the horizon. `tudursvehiclemod$aimAt(weapon, point)` works them out from the
  muzzle to a point. It doesn't lead a moving target; pass the point it will be at
- `turret_rotation_speed`, `aim_range`, tilted mounts, `pitch_zones`, the wait for a turret to settle before firing, ammo
  and reloads all still apply
- The result is synced, so nothing needs registering on clients. It isn't saved; register it again after a reload
- An `ExternalMotionController` that answers `aim()` for the seat comes first

### Checking or ending this mod's own autopilot

Before an addon moves a vehicle, it can check that none of this mod's own autopilots is moving it (server side).

```java
if (vehicle.tudursvehiclemod$getBuiltInAutopilot() != AbstractVehicleEntity.BuiltInAutopilot.NONE) {
    return;   // leave it to this mod
}
```

| `BuiltInAutopilot` | Meaning |
|---|---|
| `NONE` | None |
| `DRONE_CENTER` | Linked to a Drone Center (orbit/waypoint flight; for a car, ship or submarine, the link itself) |
| `DRONE_FORMATION` | A wingman in a Drone Center formation |
| `DRONE_LANDING` | Flying a Drone Center's landing route |
| `GROUND_ROUTE` | Driving a Drone Center's ground route |
| `CAS_ROUTE` | A CAS aircraft on its route |
| `CARRIER` | A carrier-launched aircraft (from launch to its landing glide) |
| `CARRIER_PLAYER` | A carrier-launched aircraft a player is flying from the carrier |
| `MIDGET_ROUTE` | A Midget on its route |

- `tudursvehiclemod$isOnBuiltInAutopilot()` is "not `NONE`"
- `tudursvehiclemod$isOwnedByMothership()`: whether the vehicle belongs to what launched it until recovered (a CAS
  aircraft, a carrier-launched aircraft, a Midget). Ammo comes back when it is recovered, so addons should leave these alone
- `tudursvehiclemod$releaseBuiltInAutopilot()`: ends the Drone Center autopilots so the vehicle carries on as an
  ordinary unmanned one (the throttle spools down; an aircraft glides, stalls and comes down)
  - Unlinks the Drone Center and, if it is loaded, switches it off (no landing first). Also ends a ground route,
    landing route, formation place and combat lock
  - Leaves a vehicle owned by its launcher (above) alone and returns `false`
  - Returns whether no autopilot is left. A Drone Center that isn't loaded can link the vehicle again once it loads

---

## 12. Taking part in loading definitions on a server

A client connected to a dedicated server or someone else's LAN game does not receive vehicle definitions and weapon
configs from the server; it reads them from the packs on its own machine (mod jars and `tudursvehiclemod-addons/`).
What it read is checked against a short hash the server sends, and a warning is shown if they differ
(`client.ClientDefinitions`). Neither happens in singleplayer or on the LAN host.

An addon mod can take part through `client.ClientDefinitionEvents` (Fabric API events) - a pack-sync addon, for example.

| Event | When | What you can do |
|---|---|---|
| `LOAD` | Right after the client has read its own packs, before it starts using them | Add, replace or remove entries in `context.vehicles()`/`context.weapons()` (mutable maps). `context.server()` is the server being joined |
| `MISMATCH` | When the server's hash differs (a vehicle or weapon is missing on the client, or different) | Return `true` to suppress the default chat warning. `report` lists the differing names |

```java
ClientDefinitionEvents.LOAD.register(context -> {
    // e.g. add vehicle definitions from your own folder
    context.vehicles().putAll(MySync.loadVehicles());
});
ClientDefinitionEvents.MISMATCH.register(report -> {
    MySync.requestFromServer(report);   // e.g. fetch the missing files from the server
    return true;                        // no default warning
});
// once the files are in place, load and check again
ClientDefinitions.reload();
```

- `ClientDefinitions.getServerFingerprint()` returns the hashes the server sent (name -> hash). On the server,
  `DefinitionFingerprintPayload.current()` gives the current values.
- Hashes are computed from the loaded values, so file formatting, comments and key order don't matter.
- `report.vehiclesExtra()`/`weaponsExtra()` exist only on the client and don't cause a warning on their own.
- Listeners run on the client's main thread. An exception is caught and logged, and later listeners still run.

---

## 13. Other hooks

Places that used to be reachable only with a Mixin or an Accessor, opened up where addons have a use
for them. If a Mixin of yours does the same thing, switching to these keeps it working when the base
mod's internals change.

### Deciding whether a projectile damages blocks

`entity.projectile.VehicleProjectileEvents.ALLOW_BLOCK_DAMAGE` (a Fabric API event) is asked when a
projectile is about to explode and when it is about to pierce or break a block. Returning `false` makes
its explosion break no blocks and start no fires, and keeps it from piercing or breaking the block it
struck. Damage to entities and vehicles is unchanged.

```java
VehicleProjectileEvents.ALLOW_BLOCK_DAMAGE.register(projectile -> {
    AbstractVehicleEntity shooter = projectile.tudursvehiclemod$getFiringVehicle(); // null if not fired by a vehicle
    return !(shooter instanceof MyAiVehicleEntity);
});
```

- Called on the server. One listener returning `false` is enough

### Following the server's vehicle speed multiplier

The server's vehicle speed multiplier (`Readme_cfg.md`) can be read from `entity.VehicleSpeedScaling`.
It is a common value plus optional values per entity type (an addon's vehicle types can be given by their
ids too); a type without its own value uses the common one.
Reading a base-mod vehicle's top speed with `tudursvehiclemod$getEffectiveMaxSpeed()` (swing wing and
ammo part adjustments included) or `tudursvehiclemod$getScaledMaxSpeed()` (`max_speed` times the
multiplier) follows it; `getDefinition().maxSpeed()` is the definition's own value, without it.

| Method | What it does |
|---|---|
| `VehicleSpeedScaling.multiplier(vehicle)` | The multiplier for that vehicle (its entity type): the setting on the server, on a client the value the server sent (1 until it has) |
| `VehicleSpeedScaling.multiplier(level, entityType)` | The multiplier for an entity type |
| `VehicleSpeedScaling.multiplier(level)` | The common multiplier |
| `VehicleSpeedScaling.scale(vehicle, speed)` | The speed times that vehicle's multiplier |

### Following the server's damage and explosion multipliers

The server's weapon damage, explosion blast and explosion block destruction multipliers
(`Readme_cfg.md`) can be read from `entity.DamageScaling`. An addon with its own projectiles or
explosions that goes through it follows the same settings as the base mod's weapons.

| Method | What it does |
|---|---|
| `weaponDamage()` / `explosionBlast()` / `explosionBlock()` | The current multiplier (0 or more), read from the config on each call |
| `scaleWeaponDamage(float)` | The damage times the weapon damage multiplier |
| `hitEntity(level, target, source, baseDamage, projectile)` | Deals the damage times the multiplier. When the multiplier brings it to 0, a living target is only knocked back |
| `explode(level, source, x, y, z, radius, fire, interaction)` | The same explosion as `Level.explode()`, with the blast multiplier (damage to entities) and the block destruction multiplier (how far it breaks blocks and sets fire) applied |

```java
DamageScaling.explode(level, this, x, y, z, 4.0f, false, Level.ExplosionInteraction.TNT);
```

- Call these on the server. Projectiles that are the base mod's `VehicleProjectileEntity` get the multipliers without anything extra

### Replacing a Drone Center's dummy pilot

A block entity extending `DroneCenterBlockEntity` can override
`tudursvehiclemod$createDummyPilot(ServerLevel)` to seat its own `DummyPilotEntity` subclass in the
vehicle. `null` (the default) gives the built-in pilot. The base mod applies the position, skin, name
and the other pilot settings to the returned entity, spawns it and seats it.

```java
@Override
protected DummyPilotEntity tudursvehiclemod$createDummyPilot(ServerLevel level) {
    return new HostilePilotEntity(MyAddon.HOSTILE_PILOT, level);
}
```

### Reading and setting a dummy pilot's target

`DummyPilotEntity`'s `tudursvehiclemod$getCurrentTarget()` and
`tudursvehiclemod$setCurrentTarget(LivingEntity)` read and set what it is attacking. A target set this
way is still dropped by the usual checks (dead, out of range, out of sight). Setting `null` makes it
look for a target again on its next search.

### Setting health, fuel and weapon state directly

| Method | What it does |
|---|---|
| `tudursvehiclemod$setHealth(float)` | Sets health within 0..`getMaxHealth()`. Setting 0 does not destroy the vehicle, and a destroyed one is not revived |
| `tudursvehiclemod$setFuel(float)` | Sets fuel within 0..`getMaxFuel()` (`tudursvehiclemod$addFuel()` only adds) |
| `tudursvehiclemod$receiveAmmoSupply()` / `tudursvehiclemod$receiveHealthSupply()` | Applies one step of what a supplying vehicle gives a recipient each second |
| `tudursvehiclemod$getWeaponState(int)` / `tudursvehiclemod$setWeaponState(int, WeaponState)` | Reads/sets one weapon's state (`AbstractVehicleEntity.WeaponState`: magazine, reserve, reload ticks left, next firing position, heat, mode) |
| `tudursvehiclemod$setWeaponStates(List<WeaponState>)` | Sets every weapon's state at once, in the order of the current definition's weapons |

Call all of these on the server.

Weapon state is kept **by weapon index** (the order in the definition). For a vehicle whose weapons
change while it exists (swapping parts, say), the same index means a different weapon afterwards: read
the states with `getWeaponState()` before the change, reorder them for the new list and set them with
`setWeaponStates()`. A missing entry leaves that weapon empty, as on a newly spawned vehicle.

### Hit detection for geometry built in code

A model that doesn't exist as an OBJ file (a vehicle assembled from parts at run time, say) can have
its hit-detection geometry registered with
`ServerObjModelHitboxes.registerGeneratedModel(modelId, groupedTriangles)`. A vehicle definition whose
`model` is that `modelId` is then hit-tested like any OBJ model.

- `groupedTriangles` maps a group name (`""` for unnamed) to a list of triangles, each a `float[9]` of
  three x,y,z corners in model space - the form `getGroupedTriangles()` returns
- It stays registered across `/reload`; registering the same id again replaces it. Remove it with
  `unregisterGeneratedModel(modelId)` when it is no longer needed

### Others

- `DroneCenterConfigScreen#getBlockPos()` (client): the Drone Center the screen is configuring
- `AbstractVehicleEntity.tudursvehiclemod$clampYawOffsetFromDefault(rawYaw, aimRange)`: the base mod's
  own clamp of a turret yaw, as an offset from `default_yaw` held within `min_yaw`..`max_yaw` - for an
  addon that overrides weapon aiming and has to agree with it

---

## 14. Limitations

### Version matching

The base mod and the addon must use matching Minecraft and Fabric Loader
versions.

The mappings (Mojang or Yarn) do not need to match: the base mod's jar is
written with intermediary names and Loom remaps it into the addon's own
mappings. Note, though:

- Up to 1.1.1 the base mod was developed with Yarn mappings. Overrides that
  a renderer declares with generic type arguments
  (`VehicleEntityRenderer`'s `updateRenderState`, `render` and
  `getPositionOffset`, `VehicleProjectileRenderer`'s `updateRenderState`
  and `render`, `DummyPilotEntityRenderer`'s `updateRenderState`,
  `getTexture` and `hasLabel`, and `DummyPilotModel`'s `setAngles`) keep
  their **Yarn names** inside the jar, because addons written for the Yarn
  version call those names directly. The Mojang-named methods
  (`extractRenderState`, ...) forward to them
- In a Mojang-mapped addon, override the Mojang names (`extractRenderState`,
  `submit`, ...); calling `super` runs the base mod's own code

### Depending on internals

Methods beginning with `tudursvehiclemod$` are this mod's own additions.
The `protected` and `public` ones are exposed deliberately, but their
signatures may change in a future update. Declaring an explicit version
on the addon's own side is recommended.
