# Readme_Weapon.md - Weapon config files (common fields)

Target file: `assets/<namespace>/weapons/<weapon_name>.txt`

An MC Heli-compatible `Key = Value` text format (not JSON). Key names
are case-insensitive. A line starting with `;`, and a line containing no
`=`, are treated as a comment/ignored. If `;` appears partway through a
value, everything after it on that same line is ignored as an inline
comment.

The vehicle's own JSON definition (the `weapons` array) references this
file's own name (without extension) via `weapon_name`. The file itself
can be edited at any time and takes effect immediately via `/reload` (no
need to respawn the vehicle).

For fields that only have meaning for a specific type, see the
corresponding `Readme_Weapon_<Type>.md`.

- `Readme_Weapon_Bomb.md` — drop weapons (`Bomb` / `Depth`)
- `Readme_Weapon_Torpedo.md` — torpedoes (`Torpedo`)
- `Readme_Weapon_Missile.md` — guided weapons (`ASMissile` / `MkRocket` /
  `AAMissile` / `ATMissile` / `Missile` / `ASWeapon` / `TVMissile`)
- `Readme_Weapon_Special.md` — special weapons (`Dispenser` / `Smoke` /
  `Dummy` / `TargetingPod`)
- `Readme_Weapon_Cas.md` — support-aircraft/midget-submarine launch
  weapons (`CAS` / `Carrier` / `Midget`)

Only fields that are partially or fully incompatible with MC Heli are
listed below. For every other field, see MC Heli's own documentation
(fully documenting those here is still pending).

### `Type`
- **Format**: string
- **Description**: The weapon's own behavior type. Required. Some
  implementations differ from MC Heli, and some weapon types are unique
  to this mod, so see each `Readme_Weapon_<Type>.md` for the accepted
  values and details:
  `MachineGun`/`Rocket` (no dedicated document - see MC Heli's own documentation; MC Heli's `MachineGun1`/`MachineGun2` are read as `MachineGun`), `Bomb`/`Depth`
  (`Readme_Weapon_Bomb.md`), `Torpedo` (`Readme_Weapon_Torpedo.md`),
  `ASMissile`/`MkRocket`/`AAMissile`/`ATMissile`/`Missile`/`ASWeapon`/`TVMissile`
  (`Readme_Weapon_Missile.md`), `Dispenser`/`Smoke`/`Dummy`/`TargetingPod`
  (`Readme_Weapon_Special.md`), `CAS`/`Carrier`/`Midget` (`Readme_Weapon_Cas.md`).
  Any unsupported or unrecognized value is treated as "other" and never
  fires a live round.
- **Example**: `Type = MachineGun`

### `DisplayMortarDistance`
- **Format**: boolean (default: `false`)
- **Description**: Whether to show the predicted impact distance on the
  HUD (for `Bomb`/`Rocket`, instead of a HUD number this becomes a
  circular marker on the ground showing the predicted impact point).
- **Combined with `CasTargetMode`**: setting `CasTargetMode` (default
  `Ballistic`, see `Readme_Weapon_Cas.md` for details) to `Collision`
  makes `MachineGun`, `AS_MISSILE`, `MK_ROCKET`, `Bomb`, and `Rocket` all
  compute and display the distance to the point where the round would
  actually strike a block, instead of each type's own normal (default)
  calculation. For `Bomb`/`Rocket`, this distance value is shown
  alongside the existing circular marker rather than replacing it.
- **Example**: `DisplayMortarDistance = true`

### Tracer rounds (`TracerRatio` / `TracerColor` / `TracerBrightness`)
Unique to this mod. Works with any weapon type.
- **`TracerRatio`**: integer (default: none). One tracer in every this
  many rounds. `1` makes every round a tracer, `5` rounds 1, 6, 11...
  `0` or absent: no tracers
- **`TracerColor`**: colour (`A, R, G, B`, each 0-255, or `0xAARRGGBB`;
  default `255, 255, 144, 48`, orange). The alpha is the glow's strength
- **`TracerBrightness`**: 0-15 (default `8`). How brightly it lights its
  surroundings as it flies (on the block light scale). It lights
  entities (vehicles, mobs...) only, not the terrain. `0`: the glow only
- **Look**: a streak trailing back along its flight (about 1.5 ticks of
  its travel, bright at the head and fading towards the tail) with a
  glow at its head. Night doesn't dim it, and it adds its light to what
  is behind it. The streak is never longer than the round has actually
  come from the muzzle (measured from the muzzle as it moves on with the
  vehicle), so a fresh round's streak doesn't reach back through the gun
  or behind the vehicle
- **Just after firing** (every round fired from a vehicle, tracer or
  not): a round is fired on the server and reaches a client a network
  trip later, by when the vehicle has moved on - on the pilot's own
  screen above all, rounds from a fast vehicle used to appear behind the
  muzzle. A round just fired is now drawn coming out of the muzzle where
  that client shows the vehicle, the difference fading back to its real
  position over about 10 ticks (hits and impacts still happen where it
  really is)
- **Counting rounds**: per weapon of a vehicle (a reloaded vehicle starts
  again from round 1). Fired other than from a vehicle (an addon mod's
  handheld weapon, say), only `TracerRatio = 1` (every round) applies
- **Example**:
  ```
  TracerRatio = 4
  TracerColor = 255, 255, 80, 40
  TracerBrightness = 10
  ```

### Illumination rounds (`IlluminationTime` and others)
Unique to this mod. Works with any weapon type. Fired as an ordinary
round; once `IlluminationTime` has passed it stops being a weapon (no
hits, explosion, guidance or bomblets) and becomes a flare that glows
and drifts slowly down.
- **`IlluminationTime`**: ticks (default: none). Time from firing until
  it turns into a flare. Absent: an ordinary round
- **`IlluminationDuration`**: ticks (default `600`, 30 seconds). How long
  it burns. It dies away over the last 2 seconds
- **`IlluminationFallSpeed`**: blocks a tick (default `0.06`). The speed
  it falls at - it settles to it from whatever speed it had, losing its
  horizontal speed
- **`IlluminationColor`**: colour (default `255, 255, 240, 208`, a whitish
  yellow). The colour of its light and of the flare itself
- **`IlluminationBrightness`**: 0-15 (default `15`). Its brightness at the
  centre
- **`IlluminationRadius`**: blocks (default `32`, at most `64`). How far
  it lights, dimming with distance from it
- **Lighting**: the terrain and entities really are lit (the search
  lights' own lighting, reused) - with the search light display mode
  (`searchLightMode`) either `beam` or `dynamic_light`. Each time the flare
  moves a block or its brightness changes, the chunks around it are
  redrawn (at most every half second)
- **Landed**: on the ground it keeps burning where it lies, and it floats
  on water. It's gone once burnt out
- **Example**:
  ```
  IlluminationTime = 40
  IlluminationDuration = 600
  IlluminationFallSpeed = 0.05
  IlluminationRadius = 40
  ```

### `StatusEffectChance`
Unique to this mod.
- **Format**: number, 0 or more (default `1`)
- **Description**: A multiplier on the chances of the status effects this
  weapon's hits (its explosion included) cause a vehicle: below `1`
  rarer, `0` never, above `1` more often (a chance tops out at certain).
  Multiplied with the struck vehicle's own `status_effect_chance`
  (`Readme_Vehicle.md`). The chances themselves come from the server's
  status effect difficulty (`Readme_cfg.md`)
- **Example**: `StatusEffectChance = 2.0`

---
