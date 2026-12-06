# 検証キット(tvmtest)

Yarn版(1.1.1まで)とMojang版のjarを、同じ手順で動かして比べるためのものです。2026-10-31の移行時の検証(`claude/mojmap-verification-2026-10-31.md`)で使いました。どちらか一方のjarだけを動かして、全機種・全武装の動作確認に使うこともできます。Linux(bash)で動かすことを前提にしています。

## 構成

| 場所 | 内容 |
|---|---|
| `harness/` | 検証用mod `tvmtest`。公開版と同じYarnマッピングでビルドし、アドオンmodと同じ立場で本体を呼ぶ |
| `scripts/setup_server.sh` | 本番構成のテストサーバーを作る(Fabric API・パック・ハーネスを配置、RCON有効) |
| `scripts/run_server.sh` | サーバーでのシナリオ実行 → 全機を並べて保存 → 再起動 → 再読み込み |
| `scripts/rcon.py` | 最小のRCONクライアント |
| `scripts/compare_reports.py` | 結果JSON同士の差分 |
| `client/launch.py` | 画面なし(Xvfb)でクライアントを起動する最小ランチャー |
| `client/options.txt` | クライアント用の設定(描画距離6、音量0、初回案内なし) |

## ハーネスのビルド

```
cd harness
./gradlew build -PtvmJar=<比べるtudursvehiclemodのjar>
```

`-PtvmJar`を省略すると`../../../build/libs/tudursvehiclemod-1.1.1-fabric-1.21.11.jar`を参照します。コンパイルに使うだけなので、どちらのjarに対してビルドしても同じハーネスになります。

## サーバーでの比較

作業フォルダ(既定は`tools/verify/work`、環境変数`VT`で変更可)に次を置きます。

- `dl/fabric-server-launch.jar`(meta.fabricmc.netの1.21.11/0.19.3用サーバーランチャー)
- `dl/fabric-api-<版>.jar`
- `packs/`(テストに使うアドオンパック。例: FictionalWW2Pack、`tools/sample_pack_generator`で作ったsample_pack)

```
scripts/setup_server.sh work/srv-yarn <Yarn版jar> 0
scripts/setup_server.sh work/srv-moj  <Mojang版jar> 10   # 2台同時ならポートをずらす
scripts/run_server.sh work/srv-yarn yarn1
scripts/run_server.sh work/srv-moj  moj1
python3 scripts/compare_reports.py work/srv-yarn/tvmtest-yarn1.json work/srv-moj/tvmtest-moj1.json
```

`LIMIT=3 scripts/run_server.sh ...`で、先頭3機だけに絞れます。

結果はサーバーフォルダに出力されます。

- `tvmtest-<名前>.json`: 機体ごとの待機・前進・全武装の無人発射(標的への被害・弾数)・ダミーパイロット搭乗
- `-park.json` / `-parkcheck.json`: 再起動の前後の状態
- `log-run.log` / `log-restart.log`: サーバーログ

乱数(弾のばらつき、爆発)で回ごとに値が揺れます。各jarで2回ずつ実行し、jar間の差が回ごとの揺れの範囲に収まるかで判断してください。

## クライアントでの比較

```
python3 client/launch.py prepare      # ライブラリ・client.jar・アセット(効果音を除く)を取得
```

ゲームフォルダを用意します。

- `mods/`: Fabric API、本体、ハーネス
- `tudursvehiclemod-addons/`: 比較に使うパック
- `saves/tvm/`: 平坦ワールド
- `options.txt`

起動:

```
LIBGL_ALWAYS_SOFTWARE=1 xvfb-run -a -s "-screen 0 1280x720x24" \
  python3 client/launch.py run <ゲームフォルダ> -Dtvmtest.gallery=1
```

起動するとワールドに入り、次の順で自動的に進んで終了します。

1. `/tvmtest gallery`: 全機をダミーパイロット搭乗状態で並べる
2. 1機ずつ撮影: `screenshots/tvm_NN_a.png`(通常時)、`_b.png`(発射直後)
3. 実プレイヤーとして右クリックで搭乗し、前進100tick+発射20tick。撮影: `_c.png`
4. 結果を`tvmtest-ride.json`に出力

## コマンド一覧(サーバーコンソール/RCON)

| コマンド | 内容 |
|---|---|
| `/tvmtest run <名前> [台数]` | サーバーシナリオ |
| `/tvmtest park <名前>` / `parkcheck <名前>` | 再起動前後の記録 |
| `/tvmtest gallery` / `view <i>` / `fire <i>` / `ride <i>` / `rideend <i>` | クライアント用 |
| `/tvmtest probe` | 搭乗・発射の簡易確認 |
| `/tvmtest stress <名前> <セット数> <tick数> [fire\|manned\|idle]` | 負荷の計測(下記) |
| `/tvmtest carriers <名前> <隻数> <tick数> park\|sail` | 空母(滑走路のある艦)の負荷の計測(下記) |
| `/tvmtest deck <名前>` | 甲板に防具立て・ゾンビ・ボート・豚を落とし、静止位置を記録 |
| `/tvmtest deckwalk setup\|board\|sail\|report` | クライアントの甲板歩行テスト用(下記) |
| `/tvmtest dmgscale setup` → `/tvmtest dmgscale <名前>` | ダメージ・爆発の倍率(サーバー設定)を6通りに切り替え、ハスクへの命中・石ブロック上の爆発(威力3)で、体力・ノックバック速度・壊れたブロック数・火の数を記録。setupで(3000, 3000)付近を強制ロードしてから数秒待って実行。終了後は倍率を1に戻す(ファイルには保存しない) |
| `/tvmtest speedtest setup` → `/tvmtest speedtest <名前>` | 全車両の最高速度(倍率込み、km/h)を記録。偽プレイヤーは座席に乗れないため、実際の走行は下の`speeddrive`で確認 |
| `/tvmtest setspeed <倍率>` | 車両の速度倍率をメモリ上だけ変更(ファイルには保存しない)。接続中のクライアントへの送信の確認用 |
| `/tvmtest setspeedtype <種類> <倍率>` | 種類ごとの速度倍率をメモリ上だけ変更(0で項目を消して共通に戻す)。キーはファイルと同じ書き方 |
| `/tvmtest destroyride <プレイヤー名> "<車両ID>" <高さ>` | そのプレイヤーを新しい車両に乗せ、40tick後に破壊し、その後200tickのあいだ搭乗し続けているかを20tickごとにログに出す(`-Dtvmtest.speedsync=1`のクライアントで接続しておく) |
| `/tvmtest takeoff <プレイヤー名> "<艦ID>" "<機体ID>" [sail]` | (-3200, 40)の水路に艦を浮かべ、60tick後に最初の滑走路の後端へ機体を置いてプレイヤーを乗せる。`-Dtvmtest.speedsync=1`のクライアントが200tick全速前進し、速度・艦からの前後(`rel`)と左右(`relX`)の位置・ピッチ・甲板からの高さ・体力を5tickごとにログに出す。クライアントを`-Dtvmtest.rotate=<度>`で起動すると、航空機が50km/hを超えたところで操縦者がその角度だけ上を向く(機首上げで離陸)。`sail`では艦が0.2ブロック/tickで前進しつつ±0.3ブロック上下する。プレイヤーがいなければ駐機のみ。`/tvmtest takeoffx <x>`で置く位置を左右にずらせる |
| `/tvmtest deckcontact "<艦ID>"` | 艦と各航空機の形状の接触と、そのうち衝突として扱うもの(`mesh_collision_exclusions`、`MeshContactExclusions`)。(4400, 40)の水槽の艦に対し、すべての航空機定義を順に、艦と同じ向き・1.5ブロック/tickで: 最初の滑走路の中心線上で機首上げ0/4/8/12/16°(自身の位置を中心に回転、尾部が甲板に入る)×甲板への沈み込み0/0.3(`deck`)、`sample_ship`では艦橋(x 5.25〜7.75、z -10〜-2)の後面へ機首を1ブロック入れて甲板上・1.5・3ブロック上(`island`)、`tvmfx:fx_gearplane`で機体ファイルの指定を再読み込みと同じく設定(艦は`[]`、艦は後半(z -30〜0)だけの直方体、機体は`[]`、`json`)。接触ごとに重なりの平均の機体の高さ方向の位置(`frac`)・甲板からの高さ・標本点数、旧方式(機体の高さの20%未満なら駐機)の判定(`old`)と現在の判定(`new`、範囲外の標本点数とその平均の甲板からの高さ)を`DECKCONTACT`で出す。`COUNTED`がダメージになる接触。最後に範囲を自動設定に戻す |
| `/tvmtest gearoffset "<航空機ID>"` | 胴体着陸オフセットの自動設定(ギアの子パーツを含む)と記録ファイルの移行。`tvmfx:fx_gearplane`で: 計算値(0.7)、以前の版の記録(1行目が`1`、ギアの開閉パーツのみ)で以前の計算方法の値0.4・0は再計算(0.7)、手で書き換えた0.33はそのまま、現在の版の記録を0.5に書き換え(そのまま)、記録の削除(0.7)を`GEAROFFSET`で出す。試験機`tvmfx:fx_gearplane`は直方体で作った機体: 主脚`$gear_l`/`$gear_r`(`landing_gear`)の子に車輪`$wheel_l`/`$wheel_r`、前脚`$gear_n`(`landing_gear_reversed`、格納状態でモデリング)の子に`$wheel_n`。本体の最下点0.6、展開時の車輪の最下点-0.1(脚だけなら0.2)、後部に細い胴体(尾部) |
| `/tvmtest farveh <プレイヤー名>` | プレイヤーを(-3020, 0)に東向きで立たせ、200ブロック先(-2820)に旋回する航空機(脚を格納、スロットル0.8)・空中に止まるヘリ・地上のハーフトラックを、20ブロック先にハーフトラックを置き、30tickごとに(-2840, -40)の上空からミサイルのモデルの弾を+Z方向へ撃つ(遠方のチャンクは強制ロード)。サーバーの描画距離を4程度、`farVehicleSyncEnabled`をオンにして使う。`-Dtvmtest.farveh=1`のクライアントは遠方の機体の描画をオン・霧オフ・描画距離2にし、40tickごとに遠方の機体(エンジン音の強さ`engine=`、脚のある機体はその開閉の進み具合、1で格納)を記録、400・600tickでスクリーンショット、700tickで終了(`-Dtvmtest.farveh.off=1`で描画オフの比較)。サーバーは120tickごとに、遠方のハーフトラックの発射音を受け取るプレイヤー数を`FARVEH farListeners=`として出す(1になること)。320tick後にプレイヤーを(-2860, -20)へ移し、描画距離内に入った航空機の脚の進み具合を、クライアントが最初の1・3・10・30tickに`FARVEH real`として出す(旋回機は最初から1.0のまま変わらないこと) |
| `/tvmtest speeddrive <プレイヤー名>` | そのプレイヤーを(-3000, 0)のハーフトラックの運転席に乗せる。`-Dtvmtest.speedsync=1`のクライアントが200tick全速前進し、クライアント側での最高速度と倍率をログに出す |
| `/tvmtest carmob <プレイヤー名> "<車両ID>"` | そのプレイヤーを(-3000, 0)の新しい車両に乗せ、12・22・32ブロック先にAIなしのゾンビを置く(`-Dtvmtest.speedsync=1`のクライアントが全速前進)。260tick後に車両の体力とゾンビの体力を`CARMOB end`としてログに出す。`weight_type`が`tank`の車両は体力が減らないこと。航空機を指定し、クライアントを`-Dtvmtest.standby=1`で起動すると、20tick目に待機モードへ切り替えてから全速を入れ、50tickごとに`STANDBY standby= throttle= moved=`を出す(スロットル0.3以下・ほぼ動かないこと)。`-Dtvmtest.runs=<回数>`でクライアントが終了するまでの走行回数を変えられる |
| `/tvmtest zone "<車両ID>"` | 機体の損傷範囲(`damage_zones`)の確認。(3000, 2900)に毎回新しい機体を置き、モデル座標で指定した位置(または位置なし・爆発)に1回ダメージを与えて、減った体力を`ZONE <ケース> lost=`として出す。`tudur_sample:test_zone_halftrack`(`sample_halftrack.json`の複製に`"damage_zones": [{"center":[0,0,2],"size":[20,20,4],"damage_factor":3.0}, {"center":[0,0,-2],"size":[20,20,4],"damage_factor":0.1,"min_damage":5}]`を加えたもの)では front20=40(60だが`armor_max_damage`40で頭打ち)、rear20=0、rear100=10、outside20=14、nopoint20=14、small2=0、front2=6、blastFront20=40、yawedFront20=40 になること |
| `/tvmtest farshot <プレイヤー名> <速度>` | 読み込み範囲外を飛ぶ弾の確認。プレイヤーを(-3020, 0)に置き、200ブロック先の上空からモデル付きの弾(重力なし)を+X方向へ指定の速度(ブロック/tick)で飛ばす。弾は毎回まだ生成されていないチャンクを通る別の経路を飛ぶ。10tickごとに位置と`age`を`FARSHOT`として出す(`t`と`age`の差が、読み込み待ちで止まっていたtick数。0になること)。クライアントを`-Dtvmtest.farveh=1`で起動すると、遠方の弾の描画位置も記録される |
| `/tvmtest seat <プレイヤー名> "<車両ID>" <座席番号> <ピッチ> <ロール> <旋回速度>` | 座席位置・視点位置(`camera_positions`)の確認。(-3000, 0)の30ブロック上に機体を置き、指定のピッチ・ロールで固定したまま毎tick指定の角度だけ旋回させ、プレイヤーを指定の座席に乗せる。クライアントを`-Dtvmtest.seatcheck=<ピッチ>,<ロール>,<旋回速度>`(サーバーと同じ値)で起動すると、同じ動きを手元でも行い、プレイヤーの位置と目の位置(カメラが使う位置)を、モデルの描画と同じ変換で求めた座席・視点位置と毎tick比べ、40tickごとに最大の差(`seatErr`・`eyeErr`、tick進み1と0.5)と、実際のカメラ位置をモデル座標に直した値(`cameraModel`)を`SEATCHECK`として出す(差が0、静止時の`cameraModel`が設定値と一致すること)。`-Dtvmtest.seatcount=<台数>`台で終了。`-Dtvmtest.seatcheck.verbose=true`で0.3ブロック以上の差を個別に出す。40tickごとに、視点の向き(機体に対するyaw・pitch)・自分の姿を表示しているか(`detached`)・使っている視点位置も`SEATVIEW`として出す。`-Dtvmtest.seatcheck.cycle=true`で100tick目に次の視点位置へ切り替える(`force_camera`・`fixed_yaw`/`fixed_pitch`の確認用) |
| `/tvmtest zoneat "<車両ID>" <x> <y> <z> <ダメージ>` | 任意の機体の損傷範囲の確認。新しい機体のモデル座標(x, y, z)の位置に指定のダメージを1回与え、減った体力を`ZONE at … lost=`として出す(MCヘリ変換ツールで`BoundingBox`から作った範囲の確認など)。※航空機は出現直後の無敵時間のため、このコマンドではダメージを受けない |
| `/tvmtest zonepart "<車両ID>"` | 可動パーツに追従する損傷範囲(`part`)の確認。`tudur_sample:test_zone_part_halftrack`(`sample_halftrack.json`の複製に`"damage_zones": [{"center":[0,2.0,4.0],"size":[0.6,0.6,0.6],"damage_factor":1.5,"part":"$canopy"}]`を加えたもの)で、キャノピーを閉じたまま範囲に当てると`closedAtBox lost=30`、開けてから元の位置に当てると`openWhereBoxWas lost=14`(範囲外)、パーツと一緒に動いた位置に当てると`openWhereBoxIs lost=30`になること |
| `/tvmtest zoneshow "<車両ID>"` | `/tvmtest farveh`でプレイヤーを置く位置の10ブロック東に機体を置く。クライアントを`-Dtvmtest.farveh=1 -Dtvmtest.hitmesh=1`で起動すると、当たり判定メッシュのデバッグ表示(損傷範囲の黄色い枠を含む)をオンにして撮影する |
| `/tvmtest status "<車両ID>"` | 状態異常のサーバー側の確認。(3000, 2900)に毎回新しい機体を置き、ケースごとに`STATUS <ケース> …`を出す。`rolls-<難易度>`: 難易度ごとに最大耐久値の1割の被弾を2000回与え、発生した状態異常の数を期待値と並べる。`fire`/`flooding`/`leak`: 重大度ごとの10秒間の体力・燃料の減少量を毎秒の設定値と比べる。`autorepair`: 軽度が自動回復の時間後に消え、重度は残ること。`damagex`: 軽度・重度のときの被ダメージ倍率。`throttle`: 搭乗できる偽プレイヤーが全開(ヘリコプター・VTOLは上昇も)を120tick続けたときの機関損傷の重大度ごとのスロットル値(`engineMaxThrottle`以下。ヘリコプターは-1〜1の上昇力で2×値−1、重度は停止)、最高速度は不変。`speed`: 無人のときの機関損傷(最高速度×`engineMaxThrottle`、下限0.05)・浸水との組み合わせの最高速度の倍率。`save`: 保存形式の読み戻し。`world`: ワールド独自の難易度の設定・適用・削除。`repair-*`: 搭乗できる偽プレイヤー(未接続)に鉄インゴットを持たせて手動修理を確認する。Normalで一括・即時(`repair-normal-still`)、移動中は重度だけ残る(`repair-normal-moving`)、アイテム不足時は自動回復までの残り時間が長いものから(`repair-priority-time`/`-never`)、Hardで重大度ごとの時間で順に完了(`repair-hard-t*`)、移動で重度だけ外れる(`repair-hard-moved`)、修理中の追加(`repair-hard-added-*`)・中止(`repair-hard-cancel`)・悪化(`repair-hard-worse-*`)、Realisticで自動回復なし。各行の`expected:`と一致すること。サーバー設定の難易度は実行前の値に戻す |
| `/tvmtest statusinflict <プレイヤー名> <種類> <重大度>` | プレイヤーが乗っている機体に状態異常を付与する(被弾時と同じく搭乗者に通知される)。`-Dtvmtest.statuscheck=1`のクライアントは、搭乗中20tickごとに同期された状態異常(スロットル値・機関損傷による最大スロットル値・重大度・手動修理フラグ・速度倍率・修理の進捗とHUD変数)を`STATUSCHECK`として出し、搭乗60tickと400tickに修理キーを押し(修理要求を送信。`repairing=`は修理中の種類のビット)、90・300tickでスクリーンショット、700tickで終了する |
| `/tvmtest handoff "<航空機ID>"` | 自動操縦への受け渡し時の姿勢の連続性の確認。(3200, 2900)の高度80でドローン周回を100tick → ExternalMotionController(アドオンの自前操縦に相当)が120°先・バンク60°で40tick保持 → 周回へ戻す。`HANDOFF tick 1〜10`に各tickのヨー・ロールの変化量、`HANDOFF result`に最大値。ロールは6°/tick以内、ヨーは自動操縦の旋回率以内(バンク中は機体のピッチ追従率まで上がる)で、周回が残した姿勢へ戻らないこと |
| `/tvmtest crash "<航空機ID>"` | 航空機の墜落のサーバー側の確認。(3100, 2900)に毎回新しい機体を置き、`CRASH <ケース> …`を出す。残り耐久値を30%超えるダメージで撃破(直接墜落)、5%超え(墜落しない→追加10%で墜落せず、追加25%で墜落)、直接墜落の確率1、地上での撃破(墜落せず、残骸はダメージを受けない)、墜落無効。続いて各墜落パターンを高度80から: 着地までのtick数、最大落下速度、水平移動量、ヨー・ロールの回転量、最小ピッチ、着地後に静止すること。サーバー設定は実行前の値に戻す |
| `/tvmtest belly "<航空機ID>"` | 胴体着陸の確認。最初に自動設定値の確認(`offset-auto`: 読み込み時のパーツからの値と記録ファイル、機体JSONの値0.5・0の記録、値の削除後の再計算、手で書き換えた値の採用、ギアのパーツ名が食い違う場合の再計算)。続けて搭乗できる偽プレイヤーを操縦者にして高度3から緩やかに降下させ、ギア格納(胴体着陸: ダメージ・状態異常・`groundPitch`が0)、続けて手動修理(鉄3個消費・ギア展開)、`belly_landing_offset`=0.8を一時設定した無人機(`offset-*`: 胴体着陸で0.8下がり当たり判定の底は動かない、Gキー相当の操作が無効、修理後にギアに合わせて戻る)、ギア展開(胴体着陸なし)、`autoDeployLandingGear`有効(なし)、無人(なし・ギアが自動展開)。損失には降下角度による既存の着陸ダメージも含まれる |
| `/tvmtest fx "<機体ID>" "<比較用の機体ID>"` | 曳光弾・照明弾・状態異常の発生率の倍率のサーバー側の確認(1台目は武器0が曳光弾、武器1が照明弾で`status_effect_chance`あり、2台目は記載なし)。`FX effects`: 武器設定の読み取り値。`FX tracers`: 9発中どれが曳光弾か(`TracerRatio`ごとに1発目から)。`FX flare`: 高度40から1発追跡し、`IlluminationTime`で照明弾に変わり`IlluminationFallSpeed`で落下、`IlluminationDuration`後に消えること。`FX chance`: 全確率の被弾1000回の状態異常の数(武器倍率0/1/5、機体倍率込み)。`FX chance-hits`: 実際のダメージ処理で`StatusEffectChance`0/5の弾の300回 |
| `/tvmtest fxscene <プレイヤー名> "<機体ID>"` / `/tvmtest fxride <プレイヤー名> "<機体ID>"` | 実クライアント用の場面。`fxscene`: 深夜、(3600, 3300)の高度12で機首を上下させる機体が曳光弾を撃ち続け、照明弾を2発撃つ(プレイヤーは横30ブロック)。`-Dtvmtest.fxscene=beam`または`dynamic_light`のクライアントが探照灯の表示モードを切り替え、20tickごとに見えている曳光弾・照明弾の数・昇降舵の追従量・地面の明るさを`FXSCENE`として出し、スクリーンショット(`fx-<モード>-<tick>.png`)を撮る。`fxride`: プレイヤーを高度60で機体に乗せる。`-Dtvmtest.fxscene=ride`のクライアントが前方からの三人称視点でピッチを±20度で振り、昇降舵を撮る(`fx-ride-pitch-<tick>.png`)。`-Dtvmtest.fxride.axis=yaw`を加えるとヨーを±20度で振り、方向舵を撮る(`fx-ride-yaw-<tick>.png`) |
| `/tvmtest wingchild "<機体ID>"` / `/tvmtest wingshow <プレイヤー名> "<機体ID>"` | 開閉パーツの子パーツ・子武器(`child_parts`/`child_weapons`)。`wingchild`(サーバー): 武器`fx_wing_gun`の発射位置(実際に撃った弾の位置)、`$aam_l`(弾薬パーツ)・`$aileron_l`(キー開閉パーツで、それ自体も子)の変換を、翼の折りたたみ(`tryToggleWingFold`)とキー開閉(`toggleHatch`)の前後で`WINGCHILD`として出し、発射位置の手計算値(`WINGCHILD expected`)と比べる。`wingshow`: 昼、(3600, 3300)の地上の機体を真上14ブロックから見下ろし、100tick後に翼とキー開閉パーツを動かす。`-Dtvmtest.fxscene=wing`のクライアントが前後を撮る(`fx-wing-50.png`/`fx-wing-160.png`) |
| `/tvmtest navlight "<機体ID>"` / `/tvmtest navshow <プレイヤー名> "<機体ID>"` | 航法灯(`nav_light_parts`)と左右入力の同期。`navlight`(サーバー): (3500, 3100)の地上の機体で、召喚時の灯火スイッチ(オフ)と1回切り替えた後(オン)を`NAVLIGHT switch`で出し、各灯の位置(`getModelPointWorld`、照明の基準)を機首方位0/90/180/-45°・ピッチ30°で手計算(ピボットを回転)と比べ(`NAVLIGHT … err`、0が正。`old`は旧実装の回転しない位置とのずれ)、翼の後退後(`$wing_l`の子の灯が45°動く)も確認し、サーバーで設定した左右入力が全員向けの値(`getVisualSidewaysInput`)になるかを出す。`navshow`: 深夜、(3600, 3300)の地上に灯火を点けた機体、プレイヤーを左翼後方に置く。左右入力を40tickから+1、120から-1、200から0(サーバー側で設定)、220で機首方位90の機体に置き換え、300で翼を後退。`-Dtvmtest.fxscene=nav`(`-Dtvmtest.navmode=beam`/`dynamic_light`)の搭乗していないクライアントが10tickごとに`NAVSHOW`(見えている左右入力・`steering_wheel_parts`の角度、各灯の位置とその位置/旧位置での光レベル、着色の数)を出し、`fx-nav-<モード>-<tick>.png`を撮る。試験機`tvmfx:fx_navplane`(`fx_plane`の複製。灯を翼端へ移し、`$aileron_l`を`steering_wheel_parts`に) |
| `/tvmtest roll` | 機体のロール設定(`roll_rate`/`max_roll`/`roll_response`、`RollSettings`)。各機体に疑似パイロットを乗せて位置を固定し、左右入力+1を60tick保持→離して300tick。保持中1/2/3/5/10/20/60tick目のロール、最大値、10〜20tick目の1tickあたりの変化、離した後のロールを`ROLL`で出す。航空機は`tvmfx:fx_plane`(設定なし)と`tvmfx:fx_roll`(ファイルで3, 45, 0.5)を(4100, 地上30)で水平飛行。ヘリ通常モード(なし/最大35・追従0.5)、ヘリ手動モード(なし/速さ2・最大30)、船・浮上中の潜水艦(なし/最大15・追従0.2、(4200, 0)の水槽)は`RollSettings.setAll`で設定し、終了後に戻す |
| `/tvmtest fxride <プレイヤー名> "<機体ID>"` + `-Dtvmtest.fxscene=launch` / `/tvmtest launchwatch <プレイヤー名> "<機体ID>" <速度>` + `-Dtvmtest.fxscene=launchwatch` | 発射直後の弾の表示(`ProjectileLaunchCompensation`)。`launch`: 搭乗したクライアント(遅延を入れるには遅延プロキシ経由で接続)がスロットル全開・水平で飛び、40〜160tickに武器0を毎tick発射(`FireWeaponPayload`)。`launchwatch`: 操縦者なし、サーバーが機体を+Z方向に指定速度で水平に動かして40〜160tickに武器0を発射し、プレイヤーは68tick目に機体が通る位置の16ブロック横に立つ。どちらもクライアントが新しい弾ごとに1回`LAUNCH`(発射からの経過tick=同期した発射位置からの距離÷速度、見えている機体の発射口(`fx_plane`の機首砲)からの前方距離の期待値・実位置・描画位置、横ずれ、光跡の上限、ping)を出し、`fx-launch-<-Dtvmtest.launch.tag>-<tick>.png`を撮る |
| `/tvmtest airmount <プレイヤー名> "<航空機ID>" <高度>` / `/tvmtest crashon <プレイヤー名> <パターン>` / `/tvmtest gear <プレイヤー名> <up\|down>` | 実クライアントでの墜落の確認用。プレイヤーを指定高度の新しい機体に乗せる / 乗っている航空機を撃破して墜落状態にする(1〜4、0でランダム) / 乗っている機体のギアを格納・展開する(胴体着陸中も可)。`-Dtvmtest.statuscheck=1`のクライアントの`STATUSCHECK`行に航空機の`crash=`・`ypr=`・`vy=`・`y=`・`boxY=`(当たり判定の底)・`bellyOffset=`が出る |
| `/tvmtest avoid <on\|off> "<障害物の機体ID>" "<航空機ID>" <高さ>` | (-2600, 0)に障害物の機体を置き、その中を通るCASの経路で航空機を飛ばす(`autopilotCollisionAvoidance`をon/offに切り替える)。通過後に`AVOID … contactTicks minCentreDistance passHeight health`をログに出す。onでは接触0になること |

## 負荷の計測

`/tvmtest stress <名前> <セット数> <tick数> [モード]`は、全定義の機体を`セット数`台ずつ格子状に並べ、サーバーの1tickの所要時間(`START_SERVER_TICK`〜`END_SERVER_TICK`)を計測して`tvmtest-<名前>.json`に出力します(平均・中央値・95%点・最大)。2つのjarの処理の重さを比べるためのものです。

| モード | 内容 |
|---|---|
| `fire`(既定) | 全座席にダミーパイロットを乗せ、標的を置き、全武装を撃ち続ける |
| `manned` | ダミーパイロットと標的だけ(発射はダミーパイロット任せ) |
| `idle` | 無人の機体を並べるだけ |

- 前回の機体が残っていると結果が変わるため、毎回ワールド(`world/`)を消してから実行してください
- `fire`は乱数の影響が大きいので、複数回実行して比べてください
- どこが重いかは、サーバーを`-XX:StartFlightRecording=filename=x.jfr,settings=profile`付きで起動し、`jfr print --events jdk.ExecutionSample x.jfr`の`Server thread`の標本を集計すると分かります

## 空母の負荷計測

`/tvmtest carriers <名前> <隻数> <tick数> park|sail`は、滑走路を持つ艦の定義ごとに`隻数`隻を、それぞれ専用の水路に浮かべ、甲板にゾンビ3体・防具立て3体を乗せて計測します。`sail`では`ExternalMotionController`で各艦を0.3ブロック/tickで前進させ、左右8°で振らせます。結果には1tickの所要時間と、甲板に残った防具立ての数(`standsOnDeck`)が入ります。

## 甲板歩行テスト(クライアント)

`-Dtvmtest.deck=1`を付けてクライアントを起動すると、空母の甲板の上で、停泊中に30tick、航行中に40tick前進し、プレイヤーの甲板からの高さと歩いた距離(`walkParkedBlocks`・`walkSailingBlocks`)を`tvmtest-deckwalk.json`に書き出して終了します。

- 環境変数`TVM_SERVER=host:port`を付けると、シングルプレイの代わりにそのサーバーへ接続します。専用サーバーでは移動の検証(`moved wrongly`など)が有効になるため、甲板の運搬はこちらで確認してください
- 専用サーバー側では、`Tester`(オフラインUUID)をOPにし、サーバーとクライアントに同じパックを入れておく必要があります
- サーバー側の記録は`tvmtest-deckwalk-server.json`に出力されます

`scripts/run_server.sh`は、環境変数`JVMARGS`の内容をサーバーのJVM引数に加えます。

## 注意

- Fabric APIの`FakePlayer`は乗り物に乗れないため、サーバー側の操縦は対象外です。走行は実プレイヤー(クライアント)で確認します。
- 召喚直後の武装は弾が空なので、ハーネスがリフレクションで弾倉と燃料を満たします。対象は本体自身のフィールド`weaponAmmo` / `weaponReserveAmmo` / `FUEL`です。名前を変えた場合はハーネスも直してください。
- 空ワールドが無人で一時停止しないよう、`pause-when-empty-seconds=0`にしています。
