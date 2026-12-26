# Readme_Addon_Mod.md - アドオンMODの作り方

このMODを**前提MOD**として、その仕組みを流用しながら独自の乗り物・挙動を
追加する「アドオンMOD」を作るための資料です。

> **重要**: アドオンMODに同梱するモデル・テクスチャ・音声について、他者が
> 権利を有するデータの取り扱いは`GUIDELINES.md`を必ず確認してください。

`Readme_Addon.md`が扱うのは**アセットのみのアドオンパック**(JSONとOBJ
モデルだけで乗り物を追加する方法)です。こちらはそれとは別に、**Javaの
コードを書いて機能そのものを拡張する**場合を扱います。

---

## 目次

1. アドオンMODでできること
2. プロジェクトの準備
3. 新しい乗り物の種類を追加する
4. 新しい自律動作を実装する
5. ダミーパイロットの攻撃対象を変更する
6. ティア別スポーンアイテムを利用する
7. 武器ファイルを同梱する
8. 車両以外から武器を発射する
9. HUDに変数を追加する
10. 削除時の後始末とチャンクの強制ロード
11. 外部から位置と姿勢を制御する
12. サーバー接続時の定義の読み込みに関わる
13. そのほかのフック
14. 制限事項

---

## 1. アドオンMODでできること

以下はいずれも実際に拡張可能な形になっています。

| やりたいこと | 方法 |
|---|---|
| 新しい乗り物の種類を追加 | `AbstractVehicleEntity`を継承し、`ModEntityTypes.registerAddonVehicleType()`で登録 |
| 既存の乗り物の挙動を変更 | 既存クラス(`AircraftEntity`等)を継承し、`updateVehicleMovement()`をオーバーライド |
| 新しい自律動作を実装 | `tudursvehiclemod$updateDroneAutopilot()`等をオーバーライド |
| ダミーパイロットの攻撃対象を変更 | `DummyPilotEntity`を継承し、`tudursvehiclemod$targetClass()`/`tudursvehiclemod$isValidTarget()`をオーバーライド |
| ベースアイテムからの変換に対応 | `VehicleConverterTarget`を実装し、`VehicleConverterTargets.register()`で登録(任意) |
| スポーンアイテムと車両選択画面を使う | `TieredVehicleSpawnerItem`に自分の`VehicleConverterTarget`を渡す |
| 独自の武器を追加 | `assets/<namespace>/weapons/<weapon_name>.txt`をjarに同梱 |
| 車両以外(携帯装備など)から武器を発射 | `WeaponProjectileFactory`で弾体を生成し、`WeaponTargeting`で照準・ロックオンを行う |
| HUDスクリプトに独自の変数を追加 | `HudVariableProvider.EVENT`にリスナーを登録する |
| 機体の位置・姿勢を外部から直接制御 | `tudursvehiclemod$setExternalMotionController()`でコントローラーを設定(スロットル・操舵・照準も指定可) |
| 無人の航空機を通常の飛行物理のまま経路に沿って飛ばす | `AircraftEntity`の`tudursvehiclemod$setGuidance()`で`AircraftGuidance`を設定(「11. 外部から位置と姿勢を制御する」) |
| 航空機を飛行中の状態で生成する | `AircraftEntity`の`tudursvehiclemod$startInFlight()`(「11.」) |
| 無人のヘリコプターを通常の物理のまま飛ばす | `tudursvehiclemod$setRotorcraftGuidance()`で`RotorcraftGuidance`を設定(「11.」) |
| 座席の銃座を照準する(機体の移動とは独立) | `tudursvehiclemod$setSeatAim()`で`SeatAimProvider`を登録(「11.」) |
| 無人の車両・船・潜水艦を通常の物理のまま経路に沿って走らせる | `tudursvehiclemod$setSurfaceGuidance()`で`SurfaceGuidance`を設定(「11.」) |
| このMOD自身の自動操縦が機体を動かしているか確認する・終わらせる | `tudursvehiclemod$getBuiltInAutopilot()`・`tudursvehiclemod$releaseBuiltInAutopilot()`(「11.」) |
| 弾のブロック破壊を条件付きで無効にする | `VehicleProjectileEvents.ALLOW_BLOCK_DAMAGE`にリスナーを登録する |
| 独自の弾・爆発をサーバーのダメージ・爆発の倍率に従わせる | `DamageScaling.hitEntity()`・`DamageScaling.explode()`を使う(「13. そのほかのフック」) |
| ドローンセンターのパイロットを差し替える | `DroneCenterBlockEntity`の`tudursvehiclemod$createDummyPilot()`をオーバーライド |
| 体力・燃料・武器の状態を直接設定 | `tudursvehiclemod$setHealth()`・`setFuel()`・`setWeaponStates()`など(「13. そのほかのフック」) |
| コードで作った形状を命中判定に使う | `ServerObjModelHitboxes.registerGeneratedModel()` |
| サーバー接続時の定義の読み込みに関わる(パック同期など) | `ClientDefinitionEvents.LOAD`/`MISMATCH`にリスナーを登録する |

モデル表示・メッシュ命中判定・耐久値/破壊処理・座席・武装・HUD・半透明
描画といった共通部分は、いずれの場合も`AbstractVehicleEntity`から
そのまま引き継がれます。

---

## 2. プロジェクトの準備

### 前提MODをローカルへ公開する

このMODのディレクトリで以下を実行すると、ローカルのMavenリポジトリへ
インストールされます。

```
./gradlew publishToMavenLocal
```

### アドオン側の`build.gradle`

```gradle
repositories {
    mavenLocal()
}

dependencies {
    minecraft "com.mojang:minecraft:1.21.11"
    mappings loom.officialMojangMappings()
    modImplementation "net.fabricmc:fabric-loader:0.18.2"
    modImplementation "net.fabricmc.fabric-api:fabric-api:0.139.4+1.21.11"

    // 前提MOD本体
    modImplementation "com.example.tudursvehiclemod:tudursvehiclemod:1.1.1-fabric-1.21.11"
}
```

前提MODはMojang公式マッピングで開発しています。この資料のコード例もMojang名
(`Level`・`Player`・`Vec3`など)で書いています。

アドオン側のマッピングは前提MODと揃える必要はありません。Loomは`modImplementation`で
指定したMODを中間名(intermediary)から自分のマッピングへ変換するため、Yarnマッピングの
アドオンからも前提MODを使えます。Yarnマッピングで作られた既存のアドオンも、そのまま
動作します(「14. 制限事項」参照)。

前提MODのjar名とMavenのバージョンには、ローダー名とMinecraftのバージョンが付きます
(`tudursvehiclemod-1.1.1-fabric-1.21.11.jar`、バージョン`1.1.1-fabric-1.21.11`)。
`fabric.mod.json`のバージョン(`depends`で比較する値)は`1.1.1`です。

### アドオン側の`fabric.mod.json`

前提MODを`depends`に記載します。これにより読み込み順が保証され、
前提MODが無い環境では明確なエラーになります。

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

## 3. 新しい乗り物の種類を追加する

### エンティティクラス

`AbstractVehicleEntity`(またはより近い既存クラス)を継承します。
抽象メソッドは`updateVehicleMovement()`の1つだけです。

```java
public class HovercraftEntity extends AbstractVehicleEntity {

    public HovercraftEntity(EntityType<?> type, Level world) {
        super(type, world);
    }

    @Override
    protected void updateVehicleMovement(VehicleDefinition def) {
        // 毎tickの移動処理。クライアント・サーバー双方で呼ばれます。
        // def から max_speed / turn_speed 等の設定値を取得できます。
    }
}
```

### 登録(共通側)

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

登録IDはアドオン自身の名前空間(上記なら`myaddon`)にしてください。

### 登録(クライアント側)

描画は既存の`VehicleEntityRenderer`をそのまま使えます。これにより、
OBJモデル・テクスチャ・半透明処理・パーツアニメーションなどの表示
まわりは前提MODと同じ仕組みで動作します。

```java
public class MyAddonClient implements ClientModInitializer {

    @Override
    public void onInitializeClient() {
        EntityRendererRegistry.register(MyAddon.HOVERCRAFT, VehicleEntityRenderer::new);
    }
}
```

### 乗り物JSONからの参照

`entity_type`にアドオン側のIDを指定します。前提MODはこの値をレジストリ
から動的に解決するため、追加の登録作業は不要です。

```json
{
  "entity_type": "myaddon:hovercraft",
  "model": "myaddon:models/obj/hovercraft.obj",
  "texture": "myaddon:textures/vehicle/hovercraft.png"
}
```

なお、ティア別スポーンアイテムと車両選択画面は、アドオンの乗り物でも
そのまま利用できます(「6. ティア別スポーンアイテムを利用する」参照)。
独自の入手方法にしたい場合は、アドオン自身が用意したアイテムや
コマンドでスポーンさせることもできます。

---

## 4. 新しい自律動作を実装する

Drone機能(ドローンセンターによる自律飛行)のフックは`protected`に
なっているため、継承してオーバーライドできます。

```java
public class PatrolAircraftEntity extends AircraftEntity {

    public PatrolAircraftEntity(EntityType<?> type, Level world) {
        super(type, world);
    }

    /** ドローンセンターに紐付けられ、有効化されている間、毎tick呼ばれます。 */
    @Override
    protected void tudursvehiclemod$updateDroneAutopilot(VehicleDefinition def) {
        // super を呼べば既定のウェイポイント追従をそのまま使えます。
        // 呼ばずに独自の飛行ロジックを書くこともできます。
        super.tudursvehiclemod$updateDroneAutopilot(def);
    }
}
```

地上車両向けのウェイポイント追従は
`tudursvehiclemod$updateGroundWaypointAutopilot()`が同様に`protected`
です。

ドローンセンター側の設定値(巡航速度・旋回半径・周回高度・ウェイポイント
一覧など)は`DroneCenterBlockEntity`から取得できるため、それらを読んだ
うえで独自の判断を加える、といった実装も可能です。

---

## 5. ダミーパイロットの攻撃対象を変更する

`DummyPilotEntity`は、既定では**敵対mob(`Monster`)のうち、
射程内で視線が通る最も近い個体**を狙います。この判定は2つのフックに
分かれており、それぞれ独立して差し替えられます。

| メソッド | 役割 | 既定値 |
|---|---|---|
| `tudursvehiclemod$targetClass()` | 探索するエンティティの種類 | `Monster.class` |
| `tudursvehiclemod$isValidTarget()` | 個々の候補を狙う価値があるか | 生存していて削除済みでないこと |

視線判定と「最も近いものを選ぶ」処理は、これらを差し替えても共通処理
として維持されます。

### 例: プレイヤーも攻撃対象に含める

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
        // 敵対mobに加えてプレイヤーも対象にする(クリエイティブ・観戦者は除く)
        if (candidate instanceof Player player) {
            return !player.isCreative() && !player.isSpectator();
        }
        return candidate instanceof Monster;
    }
}
```

### 例: 特定のmobだけを狙う

```java
@Override
protected Class<? extends LivingEntity> tudursvehiclemod$targetClass() {
    return Zombie.class;
}
```

攻撃時の挙動(攻撃開始/終了高度・索敵範囲・使用武装・降下目標Y
オフセット)は、ドローンセンターの「ダミーパイロット設定」画面から
設定される値がそのまま引き継がれます。

---

## 6. ティア別スポーンアイテムを利用する

ベースアイテム(`vehicle_base_tN`)と変換ブロックの仕組みは、アドオン
からも**登録制**で利用できます。

登録すると、変換ブロックのページ送りにアドオンの乗り物が追加され、
既存のベースアイテムから変換できるようになります。また、乗り物メニュー
からの回収(パックアップ)にも対応します。

**登録は任意です。** バランス調整の都合などで、より高コストな独自の
入手方法を用意したい場合は、登録しなければ変換対象には一切現れません。
その場合でも乗り物そのものの動作には影響しません。

### スポーンアイテムはそのまま使える

`TieredVehicleSpawnerItem`は`VehicleConverterTarget`を受け取るため、
アドオンの変換対象をそのまま渡せます。

右クリック時には**前提MODの車両選択画面がそのまま開き**、その
ティア以下のアドオン車両が一覧・検索できます。選択画面もネットワーク
処理も、アドオン側に書く必要はありません。

アイテムの登録自体はアドオンが行います。設定・モデル・レシピの有無は
すべてアドオン側の裁量です。

```java
public class MyAddonSpawners {

    public static final Item[] HOVERCRAFT_SPAWNERS = new Item[5];

    /** 選択画面のフィルタにも使われるため、アイテムと同じ対象を渡します。 */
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

選択画面に並ぶのは、`entity_type`が対象の`entityTypeId()`と一致し、
かつ`spawn_item.tier`がアイテムのティア以下の乗り物です。

独自の入手方法にしたい場合は、この仕組みを使わず自前のアイテムを
用意しても構いません。

### 変換対象として登録する

`VehicleConverterTarget`を実装し、`VehicleConverterTargets.register()`
へ渡します。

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

`translationKey()`が指す翻訳は、アドオン自身の言語ファイルに用意して
ください。

### 注意点

- 登録は**MOD初期化時のみ**行ってください。変換ブロックは現在のページを
  一覧内の**位置(インデックス)**として保存するため、途中で登録内容が
  変わると保存済みの選択がずれます。
- 組み込みの7カテゴリは前提MOD自身が最初に登録するため、アドオンの
  登録順に関わらず、既存のページ位置は変わりません。
- 同じ`id()`で二重に登録した場合、2回目以降は無視されます。

---

## 7. 武器ファイルを同梱する

アドオンが独自の武器を持たせたい場合、武器設定ファイルを**アドオンの
jarに同梱**できます。

```
src/main/resources/assets/<namespace>/weapons/<name>.txt
```

書式は前提MODが読み込むMCHeli形式そのままです(`Readme_Weapon.md`を
参照)。乗り物JSONの`weapons`から、**拡張子なしのファイル名**で参照
します。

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

外部の`tudursvehiclemod-addons/`フォルダに同名のファイルがある場合は、
**そちらが優先されます**。利用者による上書き調整の余地を残すためです。

### 発射音

`Sound`ディレクティブは**名前空間・拡張子なしのファイル名**を指定
します。音声も同様に同梱できます。

```
src/main/resources/assets/<namespace>/sounds/<name>.ogg
```

指定した音が見つからない場合、**無音で発射されます**(エラーには
なりません)。

---

## 8. 車両以外から武器を発射する

携帯装備のように、**車両に載っていない発射者**から武器ファイルの弾を
撃つための機能です。車両の武装と同じ処理を共有しているため、武器
ファイルの設定はそのまま同じ意味になります。

### 弾体を生成する

`WeaponProjectileFactory.create()`は、武器ファイルの設定から弾体を
生成・設定します。**スポーンはしません。**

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

`create()`が設定するのは、武器ファイルだけで決まる項目です。

- 威力、爆発(ブロック破壊・炎上・水中)、各種信管、跳弾、貫通、燃料気化
- 弾のモデル・色・軌跡パーティクル、Dispenserの散布アイテム
- 子弾(Bomblet)
- `ModeNum`による切り替え(MachineGunのモード1=榴弾、Rocketのモード0=子弾なし)。
  `mode`には選択中のモード番号を渡します(モードのない武器は0)

発射位置・速度・向きと誘導は、呼び出し側で設定します。誘導の設定は
車両と同じ公開メソッドを使います。

| 武器の種類 | 設定方法 |
|---|---|
| ASMissile / MkRocket | `setGuidanceTargetPos(WeaponTargeting.raycastGroundPoint(level, player), stats.turnRateDegreesPerTick())` |
| AAMissile / ATMissile / Missile | `setMissileGuidanceTuning(...)`の後、`setGuidanceTargetEntity(target.getId(), ...)`。ATのトップアタックは`setTopAttack(true)` |
| TVMissile | `setTvControlled(player)`(下記参照) |

車両の武装と異なり、`tudursvehiclemod$setFiringVehicle()`は呼びません。
弾薬・リロード・熱・クールダウンの管理も呼び出し側で行ってください。

### 照準・ロックオン

`WeaponTargeting`は、車両の武装が使っているものと同じ処理です。

| メソッド | 内容 |
|---|---|
| `findLockOnTarget(level, shooter, weaponType, lockRange, excluded)` | 視線から15度以内・`LockRange`以内で最も視線に近い対象。AAは空中、ATは地上・水上の対象のみ |
| `classifyTargetPosition(entity)` | 対象が空中・地上(水上)・水中のどれか |
| `raycastGroundPoint(level, shooter)` | 視線の先128ブロック以内の着弾点 |
| `applyAccuracySpread(velocity, accuracyDegrees, random)` | `Accuracy`による弾のばらつき |

ロックオンに必要な時間(`LockTime`、`LockTimePerBlock`)の計測と表示は、
呼び出し側で行ってください。

### TVミサイル

車両以外から発射したTVミサイルも、プレイヤーが操縦できます。操縦は、
プレイヤーが死亡・ログアウト・ディメンション移動したとき、または何かに
搭乗したときに終了します。射程・チャンク読み込みによる終了条件は
車両の場合と同じです。

### 弾の命中判定

`VehicleProjectileEntity`は、車両のモデル形状に対する命中判定と、
設定どおりのダメージ・爆風がそのまま適用されます。フレアによる誘導
妨害の対象にもなります。

### OBJモデルを描画する(クライアント)

アイテムの描画などでOBJモデルを使う場合は、以下を組み合わせます。

```java
ObjModel model = ObjModelLoader.get(Identifier.fromNamespaceAndPath("myaddon", "models/obj/my_launcher.obj")).orElse(null);
RenderType layer = DitherCutoutLayers.entityDitherCutout(Identifier.fromNamespaceAndPath("myaddon", "textures/item/my_launcher.png"));
VehicleEntityRenderer.renderTriangles(collector, poseStack, layer, model.getTriangles(), light, overlay, 0xFFFFFFFF);
```

`DitherCutoutLayers`のレイヤーを使うと、Config(半透明の描画方式・
三角形描画)の設定とモデルの形式が常に一致します。

---

## 9. HUDに変数を追加する

アドオンMODは、`client.hud.HudVariableProvider.EVENT`(Fabric APIのイベント)に
リスナーを登録すると、HUDスクリプトで使える変数を追加できます。数値の変数は
式の中で、文字列の変数は`DrawString`の`%s`で、組み込みの変数と同じように使えます。

```java
// クライアント側のエントリポイント(ClientModInitializer)で登録する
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

HUDスクリプト側では、組み込みの変数と同じように書けます。

```
DrawString = -100, 80, "ARM %3.0f", myaddon_arm_angle
DrawString = -100, 92, "%s", myaddon_mode
```

- `provideNumeric`・`provideString`は、どちらも既定で何もしないメソッドです。
  必要な方だけを実装してください
- 組み込みの変数をすべて入れ終えた後に呼ばれます。渡されたmapには組み込みの
  変数が入っているため、読み取って計算に使うこともできます
- HUDが描画されるたび(毎フレーム)、クライアント側で呼ばれます。重い処理は
  避けてください
- **変数名**: 組み込みの変数(`speed`・`hp`など)と同じ名前を書くと、組み込みの値を
  上書きします。調整のために意図的に上書きすることもできますが、誤って上書きすると、
  その変数を使うすべてのHUDの表示が変わります。独自の変数には、`myaddon_`のような
  接頭辞を付けてください。また、HUDスクリプトの変数名は小文字で照合されるため、
  小文字の名前で入れてください
- 複数のアドオンが登録した場合は、登録順に呼ばれます。同じ名前を入れた場合は、
  後から登録したものが優先されます
- リスナーが例外を投げた場合、その例外はログに記録され(同じリスナーにつき1回)、
  HUDの描画は続行されます。後続のリスナーも実行されます

---

## 10. 削除時の後始末とチャンクの強制ロード

### ドローンセンターの強制ロードを止める

`DroneCenterBlockEntity`は、既定で次のチャンクを強制ロードします。

- 自身のあるチャンク
- 紐付けた機体の周囲3×3チャンク
- 機体が読み込まれていないときに、機体を探すためのチャンク

継承したブロックエンティティでこれらの強制ロードを行わせたくない場合
(プレイヤーが近くにいるときだけ動く敵拠点など)は、
`tudursvehiclemod$forceLoadsChunks()`をオーバーライドして`false`を返します。
強制ロード以外の動作(機体の管理・ウェイポイント・編隊など)は変わりません。

```java
public class EnemyBaseBlockEntity extends DroneCenterBlockEntity {
    // コンストラクタなどは省略

    @Override
    protected boolean tudursvehiclemod$forceLoadsChunks() {
        return false;
    }
}
```

- 戻り値は、そのブロックエンティティが存在する間ずっと同じにしてください。
  途中で`false`に切り替えても、それまでに要求した強制ロードはすぐには解除されません
- アドオン独自のチケット(`TicketType`)で読み込みを維持するのは自由です。
  `/tvm unloadchunks`が解除するのは強制ロード(`/forceload`と同じ種類)だけです

### 内部の呼び出しにMixinを当てない

前提MODのメソッドの中にある個々の呼び出し(`ServerLevel.setChunkForced()`など)を
`@WrapOperation`・`@Redirect`などで書き換えると、前提MOD側の実装が変わったときに
注入先が見つからず、**起動時にクラッシュ**します(Mixin設定で`"defaultRequire": 1`と
している場合。Fabricのテンプレートの既定です)。これはコンパイル時には検出できません。

実際に、ドローンセンターの強制ロードは`ChunkForceTracker`経由に変更されたため、
`DroneCenterBlockEntity`の中から`setChunkForced()`の呼び出しはなくなっています。
`protected`・`public`のフックで足りない場合は、Mixinで対処する前に、前提MOD側に
フックを追加することを検討してください。

### 独自に強制ロードする場合

アドオンの機能でチャンクを強制ロードする場合は、`ServerLevel.setChunkForced()`を
直接呼ばずに`ChunkForceTracker`を使ってください。

```java
// 強制ロードを要求する(チャンクを読み込んでから強制ロードする)
ChunkForceTracker.request(serverLevel, chunkPos, this);
// 要求を取り下げる
ChunkForceTracker.release(serverLevel, chunkPos, this);
// thisが要求したものを、Purposeを含めてすべて取り下げる
ChunkForceTracker.releaseAllOwnedBy(serverLevel, this);
```

- 要求は要求者(第3引数)ごとに数えられ、すべての要求者が取り下げたときに
  強制ロードが解除されます。解除は取り下げの1秒後(`UNFORCE_DELAY_TICKS`)で、その間に
  もう一度要求されればそのまま引き継がれます(解除は読み込み中のチャンク数に比例して
  重い処理のため、解除と再要求の繰り返しを避けています)。すぐに解除する必要がある場合は
  `releaseImmediately()`を使ってください。`setChunkForced(…, false)`を直接呼ぶと、ほかの機能
  (近くを飛ぶ機体やドローンセンターなど)が使っているチャンクまで解除してしまいます
- `/tvm unloadchunks`は、`ChunkForceTracker`経由で要求されている強制ロードだけを
  残します。`setChunkForced()`を直接呼んで強制ロードしたチャンクは、このコマンドで
  解除されます
- 1つのオブジェクトが用途の異なる強制ロードを別々に管理する場合は、
  `new ChunkForceTracker.Purpose(this, "用途名")`を要求者にします。用途ごとに
  取り下げられ、重なったチャンクで一方の取り下げがもう一方を解除することは
  ありません
- 要求の記録はメモリ上にだけあり、ワールドには保存されません(強制ロードの状態は
  ワールドに保存されます)。ワールドを読み込み直したときは、要求し直してください。
  前提MODのドローンセンター・Stationは、ブロックエンティティの読み込み時に
  要求し直しています
- 要求者がエンティティかブロックエンティティ(または、それらを所有者とする
  `Purpose`)であれば、`/tvm unloadchunks`の実行時に、削除済みの要求者の要求は
  破棄されます。それ以外のオブジェクトを要求者にした場合は、必ず自分で
  取り下げてください
- ブロックエンティティの読み込み中に、そのブロックエンティティ自身のチャンクを
  要求する場合は、`requestWithoutLoading()`を使ってください。`request()`は
  チャンクを同期的に読み込むため、読み込み中のチャンクに対して呼ぶとサーバーが
  停止します(デッドロック)

### エンティティの後始末

継承した乗り物などで削除時の後始末を追加する場合は、`onRemove(Entity.RemovalReason)`を
オーバーライドし、必ず`super.onRemove(reason)`を呼んでください。

```java
@Override
public void onRemove(Entity.RemovalReason reason) {
    super.onRemove(reason);
    if (this.level() instanceof ServerLevel serverLevel) {
        if (reason == Entity.RemovalReason.UNLOADED_TO_CHUNK) {
            // チャンクと一緒に保存されるだけ(後で読み込み直される)
            ChunkForceTracker.forgetAllOwnedBy(serverLevel, this);
        } else {
            ChunkForceTracker.releaseAllOwnedBy(serverLevel, this);
        }
    }
}
```

- `onRemove`は、すべての削除経路(`discard()`・`kill()`・チャンクのアンロード・
  ディメンション移動など)で、サーバーとクライアントの両方で呼ばれます
- `onClientRemoval()`はクライアント側でしか呼ばれません。`remove(RemovalReason)`は
  `discard()`・`kill()`を経由したときにしか呼ばれず、チャンクのアンロードや
  ディメンション移動では呼ばれません。サーバー側の後始末をこれらに書くと、
  実行されない場合があります
- `UNLOADED_TO_CHUNK`(サーバー停止時を含む)では、エンティティはワールドに保存され、
  後で読み込み直されます。このときは強制ロードを解除せず、記録だけを破棄します
  (強制ロードの状態はワールドに保存されるため、読み込み直したときにそのまま
  使えます)

### ブロックエンティティの後始末

ブロックが壊されたときの後始末は、ブロックの`affectNeighborsAfterRemoval()`ではなく、
ブロックエンティティの`preRemoveSideEffects(BlockPos, BlockState)`に書いてください。
`affectNeighborsAfterRemoval()`が呼ばれる時点では、ブロックエンティティはすでにワールドから
取り除かれており、`level.getBlockEntity(pos)`は`null`を返します。

```java
@Override
public void preRemoveSideEffects(BlockPos pos, BlockState oldState) {
    if (this.getLevel() instanceof ServerLevel serverLevel) {
        ChunkForceTracker.releaseAllOwnedBy(serverLevel, this);
    }
    super.preRemoveSideEffects(pos, oldState); // インベントリの中身を落とす
}
```

- `DroneCenterBlockEntity`を継承する場合は、`super.preRemoveSideEffects()`で前提MOD側の
  後始末(ダミーパイロットの削除・機体の紐付け解除・編隊の解除・強制ロードの解除など)が
  行われます
- `/setblock`(`destroy`指定なし)・`/fill`・`/clone`で置き換えた場合は、バニラの
  仕様で`preRemoveSideEffects()`が呼ばれません。このとき残った強制ロードは
  `/tvm unloadchunks`で解除できます

---

## 11. 外部から位置と姿勢を制御する

`AbstractVehicleEntity.ExternalMotionController`を機体に設定すると、その機体の
物理演算(`updateVehicleMovement()`)の代わりにアドオン側の処理が毎tick呼ばれます。
キーフレームに沿って機体を正確に動かす、といった用途に使えます。継承は不要で、
既存の機体インスタンスにそのまま設定できます。

```java
vehicle.tudursvehiclemod$setExternalMotionController(v -> {
    Vec3 pos = ...;              // このtickの位置
    Quaternionf attitude = ...;   // このtickの姿勢
    v.tudursvehiclemod$applyExternalPose(pos, attitude);
    return true;                  // falseを返すと、このtickは通常の物理演算を使う
});
// 終了時
vehicle.tudursvehiclemod$setExternalMotionController(null);
```

- 姿勢は`tudursvehiclemod$getBodyOrientation()`と同じ規約(`Ry(-yaw)・Rx(pitch)・Rz(roll)`)
  のクォータニオンです。`AircraftEntity`(VTOLを含む)は姿勢クォータニオンを直接設定する
  ため、宙返りやロール中の大きなピッチもそのまま表現できます。その他の機体は
  ヨー・ピッチ・ロールに分解して設定します(ヨーとロールは前回値から連続するように
  ±180°の飛びを補正します)
- `applyExternalPose()`は衝突判定なしで移動します。速度は移動量に設定され、落下距離は
  リセットされます
- コントローラーは**設定した側でのみ**動きます。サーバーだけに設定すると、クライアントでは
  通常の位置同期で表示されます。滑らかに表示するには、クライアントにも同じ動きを計算する
  コントローラーを設定してください。クライアントで設定されている間は、サーバーからの
  位置パケットは適用されません(`getInterpolation()`が受け流します)
- コントローラーが設定された機体に乗っているプレイヤーの`ServerboundMoveVehiclePacket`は破棄されます
  (位置はサーバーが決めるため)
- 保存されません。再読み込みされた機体(別のインスタンス)には設定し直す必要があります
- 破壊された機体の沈没など、他の処理との兼ね合いはアドオン側で判断してください
  (`tudursvehiclemod$isDestroyed()`のときに`false`を返す、など)

### スロットル・操舵・照準も指定する

コントローラーは、機体が報告するスロットル・操舵・座席ごとの照準も指定できます。
位置と姿勢だけを動かすと、エンジン音・ローター・HUD・砲塔は元の入力のままになるため、
見た目を動きに合わせたい場合に使います。いずれも既定では`null`(元のまま)を返します。

| メソッド | 置き換わるもの |
|---|---|
| `tudursvehiclemod$throttle(vehicle)` | `getThrottle()`・`getSyncedThrottleInput()`。回転部品の速度も、機体の種類が独自に計算していなければこの値になります |
| `tudursvehiclemod$steering(vehicle)` | `getSyncedSidewaysInput()` |
| `tudursvehiclemod$aim(vehicle, seatIndex, tickProgress)` | その座席の乗員の視線。`{機体から見たヨー, ピッチ}`(度)を返します。その座席に追従する武器パーツ(`getWeaponAimYaw()`・`getWeaponAimPitch()`)がこの向きを使います。座席に乗員がいるときだけ呼ばれます |

```java
public class PathController implements AbstractVehicleEntity.ExternalMotionController {
    @Override
    public boolean tudursvehiclemod$tickMotion(AbstractVehicleEntity vehicle) { ... }

    @Override
    public Float tudursvehiclemod$throttle(AbstractVehicleEntity vehicle) {
        return 0.8f;   // nullを返すと元の値
    }

    @Override
    public float[] tudursvehiclemod$aim(AbstractVehicleEntity vehicle, int seatIndex, float tickProgress) {
        return seatIndex == 1 ? new float[] {45f, -10f} : null;
    }
}
```

これらは描画のたびにも呼ばれます。重い処理は避けてください。

### 通常の飛行物理のまま経路を飛ばす(AircraftGuidance)

`ExternalMotionController`は物理演算を丸ごと置き換えるため、失速・衝突・墜落も起きません。
無人の航空機を**通常の飛行物理のまま**経路に沿って飛ばしたい場合は、代わりに
`AircraftGuidance`を使います。プレイヤーの代わりに「どちらへ機首を向け、スロットルを
どれだけにするか」を毎tick指示する仮想パイロットで、指示はプレイヤーの操作と同じ箇所
(スロットルと姿勢の更新)にだけ入ります。

```java
HeadingAltitudeGuidance guidance = new HeadingAltitudeGuidance()
        .setSpeedFraction(0.8f);        // 最高速度の80%を保つ
guidance.flyTowards(waypoint);          // その点へ向かい、その高さを保つ
aircraft.tudursvehiclemod$setGuidance(guidance);   // サーバー側で設定

// 毎tick(アドオン側): 到達したら次の点へ
if (guidance.horizontalDistanceTo(aircraft) < 30) {
    guidance.flyTowards(nextWaypoint);
}

// 終了時
aircraft.tudursvehiclemod$setGuidance(null);
```

- **物理はそのまま**: 失速(判定とヒステリシス・機首下げ・墜落)、上昇・降下時の速度変化、
  脚の空気抵抗、燃料消費、エンジン故障、`move()`による衝突と墜落ダメージ、着陸・着水・沈没は
  プレイヤーが操縦するときとまったく同じに動きます。指示も、プレイヤーと同じ制限
  (ヨー・ピッチ・ロールの速さ、`max_roll`、スロットルの増減の速さ、エンジン故障による
  スロットル上限)の範囲で反映されます
- **失速が優先**: 失速中は姿勢の指示は無視され、機体自身の失速処理(機首下げ)が回復まで
  操縦します。スロットルの指示は失速中も反映されます(増速して回復するため)。速度・位置・
  姿勢を直接設定する手段や、失速を解除する手段はありません
- **指示が使われる条件**: サーバー側で、プレイヤーが操縦しておらず、機体が墜落・胴体着陸・
  沈没・破壊のいずれでもなく、本体の自動操縦(ドローンセンター連動・編隊・着陸ルート・
  CAS/艦載機のルートや滑空)にも入っていないとき。VTOLは飛行機モードのときだけで、
  ヘリモードと遷移中は使われません。条件を満たさないtickは、通常の無人機の動作
  (スロットルが下がり、水平飛行へ戻る)になります
- **同期**: サーバーだけで動きます。クライアントは通常のエンティティ同期で表示され、
  位置パケットの扱いは変わりません。スロットル(`THROTTLE`)と左右の操舵入力
  (エルロンなどの可動部品・HUDの`stick_x`)も通常どおり同期されます
- **エンジン故障**: 指示中の機体は「スロットルで速度が決まる機体」として扱われ、
  エンジン故障はスロットルの上限としてだけ1回効きます(最高速度は下がりません)
- **開始・終了**: 開始時も終了時も姿勢や速度は切り替わらず、その時点の運動量・スロットル・
  失速状態のまま続きます。終了すると通常の無人機の動作に戻ります。プレイヤーが乗り込めば
  そのときのスロットルから操縦を引き継ぎます
- `ExternalMotionController`と同時には設定できません(`IllegalStateException`。どちらを先に設定しても同じです)。クライアント側で
  設定しても例外になります
- 保存されません。再読み込みされた機体には設定し直してください
- 指示しているかどうかは`tudursvehiclemod$isGuided()`(両側)で確認できます

#### 独自のガイダンスを書く

`AircraftGuidance`は関数型インターフェースで、毎tick`Command`(目標のヨー・ピッチ・ロール・
スロットル)を返します。`null`を返すと、そのtickは通常の無人機の動作になります。

```java
aircraft.tudursvehiclemod$setGuidance((plane, state) -> {
    if (state.speed() < state.stallRecoverySpeed() * 1.2f) {
        return AircraftGuidance.Command.of(Float.NaN, 0f, 1f);   // 針路はそのまま、水平・全開
    }
    return AircraftGuidance.Command.of(targetYaw, -10f, 0.8f);   // ヨー、ピッチ(負で機首上げ)、スロットル
});
```

| `Command`の値 | 内容 |
|---|---|
| `yaw` | 目標の機首方位(度、`getYRot()`と同じ規約)。`NaN`で現在の方位 |
| `pitch` | 目標のピッチ(度、`getXRot()`と同じ規約で**負が機首上げ**)。`NaN`で現在のピッチ |
| `roll` | 目標のバンク(度)。`NaN`で目標方位への旋回に合わせて自動でバンクする |
| `throttle` | 目標スロットル(0〜1、空中で後進はなし)。`NaN`で現在の値 |

`State`には、そのtick開始時点の`stalling`(失速中)・`surfaced`(接地中)・`speed`(対気速度)・
`maxSpeed`・`stallSpeed`(これを下回ると失速)・`stallRecoverySpeed`(失速がここまで戻ると回復)・
`throttle`・`throttleCap`(エンジンが出せる最大スロットル)が入ります。速度の単位はブロック/tickです。
位置と姿勢は機体から直接読みます(`position()`・`getYRot()`・`getXRot()`・`getRoll()`)。

目標は「設定する値」ではなく「向かう先」です。機体は自分の旋回・ロールの速さで目標へ近づくため、
急な指示でも姿勢が跳ぶことはありません。旋回は機体の座標系で行われるため、バンクした状態では
引き起こしで曲がります(大きく旋回すると、一時的に高度が変わることがあります)。

`HeadingAltitudeGuidance`は、針路(または目標点)・高度・対気速度を保つ標準の実装です。
失速速度に近づくと上昇をやめてスロットルを全開にします。地上からの離陸滑走もできます(直進のみで、地上では向きを変えません)。

| メソッド | 内容 |
|---|---|
| `flyTowards(Vec3)` | その点へ向かい、その高さを保つ。`null`で解除 |
| `setHeading(float)` | その方位を保つ(目標点は解除) |
| `setAltitude(double)` | その高さ(Y)を保つ。`NaN`で水平飛行 |
| `setSpeedFraction(float)` | 保つ対気速度(最高速度に対する割合、既定0.8) |
| `setPitchLimits(float, float)` | 上昇・降下の最大角(度、既定20・30) |
| `horizontalDistanceTo(AircraftEntity)` | 目標点までの水平距離(到達判定用) |

### 飛行中の状態で航空機を生成する(startInFlight)

生成したばかりの航空機は、地面に置かれたものとして最初の3秒間その場で姿勢を整えます。空中に
生成すると、この間は前進せずに落下し、`AircraftGuidance`の指示も反映されません。空中から
始める機体は、生成時に`startInFlight()`を呼びます。

```java
aircraft.snapTo(x, y, z, yaw, 0f);
aircraft.tudursvehiclemod$fillAllWeaponAmmoAndFuel();   // 先に燃料を入れる
aircraft.tudursvehiclemod$setGuidance(guidance);
aircraft.tudursvehiclemod$startInFlight(0.8f);          // 最高速度の80%で飛行中の状態にする
level.addFreshEntity(aircraft);
```

- 機首方位へ水平に、指定した割合の速度とスロットル、脚を格納した状態で始まり、最初のtickから
  通常の飛行物理と`AircraftGuidance`が働きます
- VTOLは遷移を挟まず、飛行機モードで始まります
- サーバー側で1回だけ、機体定義・位置・向き・燃料を設定した後に呼びます(ワールドへの追加の前後
  どちらでも可)。燃料が空だとスロットルは0になります
- `stall_speed`を下回る割合を指定すると、通常どおり失速します
- 飛行中に保存された航空機は、再読み込み後もそのまま飛び続けます(呼び直しは不要)。
  `AircraftGuidance`は保存されないため、設定し直してください

### ヘリコプターを通常の物理のまま飛ばす(RotorcraftGuidance)

ヘリコプター(`HelicopterEntity`)と、ヘリモードのVTOLには`RotorcraftGuidance`を使います。
毎tick「どちらを向き、どの方向へどれだけの速さで動き、上昇・降下するか」を指示します。

```java
HoverRouteGuidance guidance = new HoverRouteGuidance()
        .setSpeedFraction(0.8f)
        .flyTo(waypoint);               // その点へ飛び、その高さでホバリング
vehicle.tudursvehiclemod$setRotorcraftGuidance(guidance);   // サーバー側で設定

guidance.land();                        // その場に着陸
vehicle.tudursvehiclemod$setRotorcraftGuidance(null);       // 終了
```

- **物理はそのまま**: 揚力の増減の速さ、進行方向への傾き、加速、急バンクでの揚力低下、接地中は
  動けないこと、燃料消費、エンジン故障による揚力の上限、着水・衝突・損傷は、プレイヤーが
  操縦するときと同じに動きます
- **指示が使われる条件**: サーバー側で、プレイヤーが操縦しておらず、破壊・墜落・着水不時着しておらず、
  `ExternalMotionController`も、このMOD自身の自動操縦も働いていないとき。VTOLはヘリモードのときだけで、
  遷移中は使われません。条件を満たさないtickは、通常の無人機の動作(水平に戻り、ゆっくり降下)になります
- **旋回の速さ**: 1tickに`turn_speed`の3倍までです(プレイヤーは視点の速さで回ります)
- VTOLには`AircraftGuidance`と両方を設定でき、そのときのモードに合う方が使われます。
  モードの切り替えは行いません
- `ExternalMotionController`と同時には設定できません。保存されません。指示中かどうかは
  `tudursvehiclemod$isRotorcraftGuided()`(両側)で確認できます

| `Command`の値 | 内容 |
|---|---|
| `yaw` | 目標の向き(度、`getYRot()`と同じ規約)。`NaN`で現在の向き |
| `forward` | 前進速度(最高速度に対する割合、-1〜1)。後退は`reverse_throttle`まで(既定では後退できません) |
| `right` | 右への速度(同上、負で左) |
| `climb` | 上昇率(最大上昇率に対する割合、-1〜1)。`0`か`NaN`で高度を保つ |

`State`には`grounded`・`forwardSpeed`・`rightSpeed`・`verticalSpeed`・`maxSpeed`(VTOLはホバリング時の速度)・
`maxClimbSpeed`・`lift`(現在の揚力。-1でなし、0で釣り合い、1で最大)・`throttleCap`(0.5未満では
ホバリングできません)が入ります。

`HoverRouteGuidance`は標準の実装です。`flyTo(Vec3)`(`null`でその場にホバリング)・`setAltitude(double)`・
`setHeading(float)`(`NaN`で進む方向を向く)・`setSpeedFraction(float)`・`land()`・
`horizontalDistanceTo(AbstractVehicleEntity)`があり、目標点の手前で減速して止まります。

### 車両・船・潜水艦を通常の物理のまま走らせる(SurfaceGuidance)

車両(`CarEntity`)・船(`ShipEntity`)・潜水艦(`SubmarineEntity`)には`SurfaceGuidance`を使います。
毎tick「どちらへ向かい、スロットルをどれだけにするか」を指示すると、本体がそれを
プレイヤーのW/S・A/Dキーと同じ入力(Drone Centerの地上ルートと同じ仕組み)に変換し、
通常の操縦時の物理で動かします。

```java
SurfaceRouteGuidance guidance = new SurfaceRouteGuidance()
        .setSpeedFraction(0.8f);        // スロットル80%
guidance.driveTowards(waypoint);        // その点へ向かう(x・zだけを使います)
vehicle.tudursvehiclemod$setSurfaceGuidance(guidance);   // サーバー側で設定

if (guidance.horizontalDistanceTo(vehicle) < 8) {
    guidance.driveTowards(nextWaypoint);
}

vehicle.tudursvehiclemod$setSurfaceGuidance(null);      // 終了
```

- **物理はそのまま**: スロットルの増減の速さ、前進と後進の切り替え時の一時停止、超信地旋回の制限、
  上り坂での減速、履帯の旋回、燃料消費(燃料切れでエンジン停止)、エンジン故障によるスロットル上限
  (1回だけ適用)、損傷、渡河・座礁・沈没は、プレイヤーが操縦するときと同じに動きます。
  位置・速度・向きを直接設定する手段はありません
- **指示が使われる条件**: サーバー側で、プレイヤーが操縦しておらず、破壊・沈没しておらず、
  `ExternalMotionController`がなく、このMOD自身の自動操縦(Drone Centerとのリンクや地上ルート、
  Midgetの航路)にも入っていないとき。条件を満たさないtickは、通常の無人車両の動作
  (スロットルが下がり、操舵が中立に戻る)になります
- **同期**: 入力は同期され、各クライアントも同じ入力で同じ処理を行います(地上ルートと同じ)。
  `tudursvehiclemod$isSurfaceGuided()`(両側)で指示中かどうかを確認できます
- **終了**: 解除しても速度やスロットルは切り替わらず、そこから通常の無人車両の動作
  (スロットルが徐々に下がる)に移ります
- **潜水艦の深度**: `depth`を指定すると、ハッチを閉じて潜航し、バラスト(毎秒4ブロックまで)と、
  前進中は最大15°のピッチでその深度へ向かい、停止中も深度を保ちます。`0`以下で浮上し、水面で
  ハッチを開けます。潜航ダメージ(`submerged_damage_height`)は通常どおり受けます
- 対応する車種は`tudursvehiclemod$getGuidanceKind()`で確認できます(`SURFACE`。航空機は`FIXED_WING`、
  ヘリコプターは`ROTORCRAFT`、VTOLはモードに応じてどちらか、遷移中は`NONE`)。対応しない車種に設定すると`IllegalArgumentException`です
- `ExternalMotionController`と同時には設定できません(`IllegalStateException`)。保存されません

| `Command`の値 | 内容 |
|---|---|
| `yaw` | 目標の向き(度、`getYRot()`と同じ規約)。`NaN`で直進(操舵しない) |
| `speed` | 保つスロットル(最高速度に対する割合。0〜1が前進、負が後進で`reverse_throttle`まで)。`NaN`で現在の値 |
| `depth` | 潜水艦の目標深度(水面から機体の位置までのブロック数。`0`以下で浮上)。`NaN`で指示しない。車両・船では無視 |

`State`には、そのtick開始時点の`speed`(向きに沿った速度、後進中は負)・`maxSpeed`(全開時の最高速度。
潜航中の潜水艦は潜航速度)・`throttle`・`throttleCap`(エンジンが出せる最大スロットル)・`onGround`・
`depth`(潜水艦の現在の深度)・`safeDepth`(潜航ダメージを受け始める深度)が入ります。

`SurfaceRouteGuidance`は標準の実装です。`driveTowards(Vec3)`・`setHeading(float)`・`setSpeedFraction(float)`
(負で後進。目標点へは車体の後ろを向けて下がります)・`setSharpTurnSpeedFraction(float)`
(45°を超える旋回中のスロットル、既定0.3)・`setDepth(float)`(潜水艦の深度。前方の海底や障害物を避けて浅くし、越えたら戻ります。`safeDepth`より
深くは潜りません)・`horizontalDistanceTo(AbstractVehicleEntity)`があります。

### 座席の銃座を照準する(SeatAimProvider)

`SeatAimProvider`を座席に登録すると、機体の移動とは独立に、その座席の銃座の向きを指示できます。
どのガイダンスとも、このMOD自身の自動操縦とも併用できます。

```java
WeaponDefinition gun = vehicle.getDefinition().weapons().get(weaponIndex);
SeatAimProvider aim = (v, seat) -> v.tudursvehiclemod$aimAt(gun, targetPoint);   // nullなら乗員の視線のまま
vehicle.tudursvehiclemod$setSeatAim(seatIndex, aim);     // サーバー側。他の供給者がいれば何もせずfalse

if (vehicle.tudursvehiclemod$canAimAt(gun, targetPoint)) {
    vehicle.tudursvehiclemod$tryFireWeaponAt(weaponIndex, targetPoint);
}

vehicle.tudursvehiclemod$clearSeatAim(seatIndex, aim);   // 自分が登録したものだけを外す
```

- サーバーで1tickに1回、機体の移動の後・砲塔が動く前に呼ばれます。その座席にプレイヤー以外の乗員が
  いるときだけで、プレイヤーは常に自分で照準します
- 返すのは**機体の座標系**の角度です(`yaw`は正で右、`pitch`は正で下)。水平線ではなく、バンクや
  ピッチで傾いた機体を基準にします。`tudursvehiclemod$aimAt(weapon, point)`が銃口から目標点への
  角度を傾き込みで計算します。目標の未来位置は計算しないため、偏差をつけた点を渡してください
- `turret_rotation_speed`・`aim_range`・傾斜マウント・`pitch_zones`・砲塔が向き終わるまでの発射待ち・
  弾薬・リロードはそのまま働きます
- 結果は同期されるため、クライアント側での登録は不要です。保存されないため、再読み込み後は
  登録し直してください
- `ExternalMotionController`がその座席の`aim()`を返す場合は、そちらが優先されます

### このMOD自身の自動操縦を確認する・終わらせる

アドオンが機体を動かす前に、このMOD自身の自動操縦が動かしていないかを確認できます(サーバー側)。

```java
if (vehicle.tudursvehiclemod$getBuiltInAutopilot() != AbstractVehicleEntity.BuiltInAutopilot.NONE) {
    return;   // このMODに任せる
}
```

| `BuiltInAutopilot` | 内容 |
|---|---|
| `NONE` | なし |
| `DRONE_CENTER` | Drone Centerとリンク中(周回・ウェイポイント飛行。車両・船・潜水艦はリンクそのもの) |
| `DRONE_FORMATION` | Drone Centerの編隊の僚機 |
| `DRONE_LANDING` | Drone Centerへの着陸ルートを飛行中 |
| `GROUND_ROUTE` | Drone Centerの地上ルートを走行中 |
| `CAS_ROUTE` | CAS機のルートを飛行中 |
| `CARRIER` | 艦載機(発艦から着艦の滑空まで) |
| `CARRIER_PLAYER` | プレイヤーが母艦から操縦している艦載機 |
| `MIDGET_ROUTE` | Midgetの航路を航行中 |

- `tudursvehiclemod$isOnBuiltInAutopilot()`は`NONE`以外かどうかです
- `tudursvehiclemod$isOwnedByMothership()`: CAS機・艦載機・Midgetのように、発進させた側が回収まで
  管理している機体かどうか。弾数の回復などに関わるため、アドオンは引き取らないでください
- `tudursvehiclemod$releaseBuiltInAutopilot()`: Drone Center系の自動操縦を終わらせ、通常の無人機として
  動くようにします(スロットルが下がり、航空機は滑空・失速して降下します)
  - Drone Centerとのリンクを切り、そのDrone Centerが読み込まれていれば無効にします(着陸はさせません)。
    地上ルート・着陸ルート・編隊・戦闘ロックも終わらせます
  - 発進させた側が管理している機体(上記)は変更せず`false`を返します
  - 戻り値は、自動操縦が残っていないかどうかです。読み込まれていないDrone Centerは、読み込まれたときに
    再びリンクすることがあります

---

## 12. サーバー接続時の定義の読み込みに関わる

専用サーバーや他の人のLANゲームに接続したクライアントは、サーバーから機体定義・武器設定を
受け取らず、自分の環境のパック(MODのjarと`tudursvehiclemod-addons/`)から読み込みます。
読み込んだ内容は、サーバーが送る短いハッシュと照合され、違いがあれば警告が出ます
(`client.ClientDefinitions`)。シングルプレイとLANのホストでは、どちらも行われません。

アドオンMODは`client.ClientDefinitionEvents`(Fabric APIのイベント)で、この流れに関われます。
パックの同期を行うアドオンなどを想定しています。

| イベント | 呼ばれるとき | できること |
|---|---|---|
| `LOAD` | クライアントが自分のパックを読み込んだ直後、使い始める前 | `context.vehicles()`/`context.weapons()`(変更可能なMap)に追加・置き換え・削除。`context.server()`で接続先が分かる |
| `MISMATCH` | サーバーのハッシュと食い違いがあったとき(機体・武器のどちらかがクライアントにない、または内容が違う) | `true`を返すと標準のチャット警告を出さない。`report`に違いのある名前の一覧 |

```java
ClientDefinitionEvents.LOAD.register(context -> {
    // 例: 自分のフォルダにある機体定義を追加する
    context.vehicles().putAll(MySync.loadVehicles());
});
ClientDefinitionEvents.MISMATCH.register(report -> {
    MySync.requestFromServer(report);   // サーバーから足りないファイルを取得するなど
    return true;                        // 標準の警告は出さない
});
// ファイルを取得し終えたら、読み込みと照合をやり直す
ClientDefinitions.reload();
```

- `ClientDefinitions.getServerFingerprint()`で、サーバーが送ったハッシュ(名前→ハッシュの対応)を参照できます。
  サーバー側の現在値は`DefinitionFingerprintPayload.current()`で取れます
- ハッシュは読み込み後の値から計算します。ファイルの書式やコメント、キーの順番の違いは影響しません
- `report`の`vehiclesExtra()`/`weaponsExtra()`はクライアントにだけあるもので、それだけでは警告は出ません
- リスナーはクライアントのメインスレッドで呼ばれます。例外は捕捉してログに出し、後続のリスナーは実行されます

---

## 13. そのほかのフック

以前はMixinやAccessorでしか触れなかった箇所のうち、アドオンから使う場面のあるものを
公開しています。Mixinで同じことをしている場合は、こちらへ置き換えると、前提MODの
内部実装が変わっても影響を受けません。

### 弾がブロックを壊すかどうかを決める

`entity.projectile.VehicleProjectileEvents.ALLOW_BLOCK_DAMAGE`(Fabric APIのイベント)は、
弾が爆発するとき、およびブロックを貫通・破壊しようとするときに呼ばれます。`false`を返すと、
その弾の爆発はブロックを壊さず、火も付けず、当たったブロックも貫通・破壊しません。
エンティティや機体へのダメージは変わりません。

```java
VehicleProjectileEvents.ALLOW_BLOCK_DAMAGE.register(projectile -> {
    AbstractVehicleEntity shooter = projectile.tudursvehiclemod$getFiringVehicle(); // 機体以外が撃った弾はnull
    return !(shooter instanceof MyAiVehicleEntity);
});
```

- サーバー側で呼ばれます。リスナーのうち1つでも`false`を返せば無効になります

### サーバーの車両の速度倍率に従う

サーバー設定の車両の速度倍率(`Readme_cfg.md`)は`entity.VehicleSpeedScaling`から読めます。
倍率は共通の値と、エンティティタイプごとの値(アドオンの車両の種類も、そのIDで指定できます)からなり、
個別の値がない種類には共通の値が使われます。
前提MODの車両は、最高速度を`tudursvehiclemod$getEffectiveMaxSpeed()`(可変翼・弾薬パーツの補正込み)
または`tudursvehiclemod$getScaledMaxSpeed()`(`max_speed`に倍率を掛けた値)で読むと倍率に従います。
`getDefinition().maxSpeed()`は定義そのままの値(倍率なし)です。

| メソッド | 内容 |
|---|---|
| `VehicleSpeedScaling.multiplier(vehicle)` | その車両(のエンティティタイプ)の倍率。サーバーでは設定値、クライアントではサーバーから送られた値(未受信なら1) |
| `VehicleSpeedScaling.multiplier(level, entityType)` | エンティティタイプを指定した倍率 |
| `VehicleSpeedScaling.multiplier(level)` | 共通の倍率 |
| `VehicleSpeedScaling.scale(vehicle, speed)` | 速度にその車両の倍率を掛けた値 |

### サーバーのダメージ・爆発の倍率に従う

サーバー設定の武器ダメージ倍率・爆風倍率・爆発のブロック破壊倍率(`Readme_cfg.md`)は、
`entity.DamageScaling`から読めます。独自の弾や爆発を持つアドオンは、これを通すと
前提MODの武器と同じ設定に従います。

| メソッド | 内容 |
|---|---|
| `weaponDamage()` / `explosionBlast()` / `explosionBlock()` | 現在の倍率(0以上)。呼ぶたびに設定を読み直します |
| `scaleWeaponDamage(float)` | ダメージに武器ダメージ倍率を掛けた値 |
| `hitEntity(level, target, source, baseDamage, projectile)` | 倍率を掛けたダメージを与えます。倍率で0になった場合、生物はノックバックだけを受けます |
| `explode(level, source, x, y, z, radius, fire, interaction)` | `Level.explode()`と同じ爆発を、爆風倍率(エンティティへのダメージ)とブロック破壊倍率(ブロックを壊す・火をつける範囲)を掛けて起こします |

```java
DamageScaling.explode(level, this, x, y, z, 4.0f, false, Level.ExplosionInteraction.TNT);
```

- サーバー側で呼んでください。前提MODの`VehicleProjectileEntity`を使う弾は、何もしなくても倍率が掛かります

### ドローンセンターのダミーパイロットを差し替える

`DroneCenterBlockEntity`を継承したブロックエンティティは、
`tudursvehiclemod$createDummyPilot(ServerLevel)`をオーバーライドすると、機体に乗せる
パイロットを自分の`DummyPilotEntity`のサブクラスにできます。`null`(既定)を返すと
組み込みのダミーパイロットになります。返したエンティティには、位置・スキン・名前などの
設定が前提MOD側で適用され、スポーンと搭乗も前提MOD側で行われます。

```java
@Override
protected DummyPilotEntity tudursvehiclemod$createDummyPilot(ServerLevel level) {
    return new HostilePilotEntity(MyAddon.HOSTILE_PILOT, level);
}
```

### ダミーパイロットの攻撃対象を読み書きする

`DummyPilotEntity`の`tudursvehiclemod$getCurrentTarget()`と
`tudursvehiclemod$setCurrentTarget(LivingEntity)`で、現在の攻撃対象を取得・指定できます。
指定した対象も、通常の判定(死亡・射程外・視線が通らない)で外れます。`null`を指定すると、
次の索敵で対象を探し直します。

### 体力・燃料・武器の状態を直接設定する

| メソッド | 内容 |
|---|---|
| `tudursvehiclemod$setHealth(float)` | 体力を0〜`getMaxHealth()`の範囲で設定します。0にしても破壊処理は行われず、破壊済みの機体も復活しません |
| `tudursvehiclemod$setFuel(float)` | 燃料を0〜`getMaxFuel()`の範囲で設定します(`tudursvehiclemod$addFuel()`は加算のみ) |
| `tudursvehiclemod$receiveAmmoSupply()` / `tudursvehiclemod$receiveHealthSupply()` | 補給機能を持つ機体が1秒ごとに相手へ行う補給1回分を、この機体に適用します |
| `tudursvehiclemod$getWeaponState(int)` / `tudursvehiclemod$setWeaponState(int, WeaponState)` | 武器1つ分の状態(`AbstractVehicleEntity.WeaponState`: 弾倉・予備弾・リロード残り・次の発射位置・熱・モード)を取得・設定します |
| `tudursvehiclemod$setWeaponStates(List<WeaponState>)` | 全武器の状態を、現在の定義の武器の順に一括で設定します |

いずれもサーバー側で呼んでください。

武器の状態は**武器の番号(定義内の順番)ごと**に保持されています。存在している間に
武装構成が変わる機体(パーツの換装など)では、変更後に同じ番号が別の武器を指すため、
変更前に`getWeaponState()`で読み、変更後の順番に並べ直して`setWeaponStates()`で
設定してください。足りない要素は「空(新規スポーン時と同じ)」になります。

### コードで作った形状を命中判定に使う

OBJファイルとして存在しないモデル(実行時にパーツを組み合わせて作る機体など)は、
`ServerObjModelHitboxes.registerGeneratedModel(modelId, groupedTriangles)`で命中判定用の
形状を登録できます。乗り物定義の`model`がその`modelId`であれば、OBJのモデルと同じように
判定されます。

- `groupedTriangles`は「グループ名(名前なしは`""`)→三角形のリスト」です。三角形は
  モデル空間の3頂点を並べた`float[9]`(x,y,z ×3)で、`getGroupedTriangles()`が返す形式と同じです
- 登録は`/reload`をまたいで保持されます。同じIDでもう一度登録すると置き換わります。
  不要になったら`unregisterGeneratedModel(modelId)`で削除してください

### その他

- `DroneCenterConfigScreen#getBlockPos()`(クライアント): 設定画面が対象にしているドローンセンターの位置
- `AbstractVehicleEntity.tudursvehiclemod$clampYawOffsetFromDefault(rawYaw, aimRange)`:
  砲塔のヨーを`default_yaw`からの差として`min_yaw`〜`max_yaw`に収める、前提MODと同じ計算。
  武器の照準をオーバーライドするアドオンが、前提MODと結果を一致させるために使います


---

## 14. 制限事項

### バージョンの一致

前提MODとアドオンは、MinecraftとFabric Loaderのバージョンを揃える必要があります。

マッピング(Mojang・Yarn)は揃える必要はありません。前提MODのjarは中間名で出力され、
Loomがアドオン側のマッピングへ変換します。ただし次の点に注意してください。

- 前提MODは、1.1.1まではYarnマッピングで開発していました。描画クラスで総称型の
  型引数を使ってオーバーライドしたメソッド(`VehicleEntityRenderer`の
  `updateRenderState`・`render`・`getPositionOffset`、`VehicleProjectileRenderer`の
  `updateRenderState`・`render`、`DummyPilotEntityRenderer`の`updateRenderState`・
  `getTexture`・`hasLabel`、`DummyPilotModel`の`setAngles`)は、jarの中でも
  **Yarn名のまま**残っています。Yarn版向けに作られたアドオンがこの名前を直接
  呼んでいるため、互換性のために残しています。Mojang名のメソッド(`extractRenderState`
  など)は、このYarn名のメソッドへ転送します
- Mojangマッピングのアドオンでは、Mojang名(`extractRenderState`・`submit`など)を
  オーバーライドしてください。`super`を呼べば前提MODの処理が実行されます

### 内部実装への依存

`tudursvehiclemod$`で始まるメソッドはこのMOD独自の追加分です。
`protected`・`public`のものは意図的に公開していますが、将来の更新で
シグネチャが変わる可能性はあります。アドオン側でバージョンを明示的に
指定しておくことを推奨します。
