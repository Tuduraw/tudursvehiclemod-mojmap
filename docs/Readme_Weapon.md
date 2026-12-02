# Readme_Weapon.md - 武器設定ファイル(共通項目)

対象ファイル: `assets/<namespace>/weapons/<weapon_name>.txt`

MCヘリ互換の`Key = Value`テキスト形式です(JSONではありません)。キー名は大文字・小文字を区別しません。行頭が`;`の行、および`=`を含まない行はコメント/無視されます。値の途中に`;`がある場合、それ以降は同一行内コメントとして無視されます。

機体側のJSON定義(`weapons`配列)からは、`weapon_name`でこのファイル名(拡張子なし)を参照します。ファイル自体はいつでも編集・`/reload`で即座に反映可能です(機体を再召喚する必要はありません)。

特定タイプにのみ意味を持つ項目は、対応する`Readme_Weapon_○○.md`を参照してください。

- `Readme_Weapon_Bomb.md` — 投下兵器(`Bomb`/`Depth`)
- `Readme_Weapon_Torpedo.md` — 魚雷(`Torpedo`)
- `Readme_Weapon_Missile.md` — 誘導兵器(`ASMissile`/`MkRocket`/`AAMissile`/`ATMissile`/`Missile`/`ASWeapon`/`TVMissile`)
- `Readme_Weapon_Special.md` — 特殊武器(`Dispenser`/`Smoke`/`Dummy`/`TargetingPod`)
- `Readme_Weapon_Cas.md` — 支援機発艦武器(`CAS`/`Carrier`/`Midget`)

以下に、MCヘリと部分的または完全に非互換な項目のみ記載します。それ以外の項目についてはMCヘリ側のドキュメントを参照してください(詳細な作業は保留中)。

### `Type`
- **書式**: 文字列
- **説明**: 武器の挙動タイプ。必須項目です。MCヘリと異なる実装や独自の武器タイプも存在するため、使用可能な値と詳細は各`Readme_Weapon_○○.md`を参照してください:
  `MachineGun`/`Rocket`(専用のドキュメントはありません。MCヘリ側のドキュメントを参照。MCヘリの`MachineGun1`/`MachineGun2`も`MachineGun`として扱われます)、`Bomb`/`Depth`(`Readme_Weapon_Bomb.md`)、`Torpedo`(`Readme_Weapon_Torpedo.md`)、`ASMissile`/`MkRocket`/`AAMissile`/`ATMissile`/`Missile`/`ASWeapon`/`TVMissile`(`Readme_Weapon_Missile.md`)、`Dispenser`/`Smoke`/`Dummy`/`TargetingPod`(`Readme_Weapon_Special.md`)、`CAS`/`Carrier`/`Midget`(`Readme_Weapon_Cas.md`)。
  未対応・不明な値は全て「その他」として扱われ、実弾を発射する挙動にはなりません。
- **例**: `Type = MachineGun`

### `DisplayMortarDistance`
- **書式**: 真偽値(既定値: `false`)
- **説明**: 着弾予測距離をHUD上に表示するか(`Bomb`/`Rocket`はHUD上の数値ではなく、地面への着弾予測地点を示す円形マーカー表示になります)。
- **`CasTargetMode`との併用**: `CasTargetMode`(既定値`Ballistic`、詳細は`Readme_Weapon_Cas.md`参照)を`Collision`に設定すると、`MachineGun`・`AS_MISSILE`・`MK_ROCKET`・`Bomb`・`Rocket`の各タイプでも、各タイプ本来の計算方式(既定)の代わりに、実際にブロックへ衝突する地点までの距離を計算して表示します。`Bomb`/`Rocket`の場合、既存の円形マーカー表示に加えて、この距離の数値も併せて表示されるようになります。
- **例**: `DisplayMortarDistance = true`

### 曳光弾(`TracerRatio`/`TracerColor`/`TracerBrightness`)
本プロジェクト独自。どのタイプの武器でも使えます。
- **`TracerRatio`**: 整数(既定値: なし)。何発に1発を曳光弾にするか。`1`で全弾、`5`で「1発目・6発目・11発目…」。`0`または未記載で曳光弾なし
- **`TracerColor`**: 色(`A, R, G, B`の各0〜255、または`0xAARRGGBB`。既定値: `255, 255, 144, 48`の橙色)。アルファ値が光の強さになります
- **`TracerBrightness`**: 0〜15(既定値: `8`)。飛翔中に周囲を照らす明るさ(ブロックの明るさと同じ段階)。照らされるのはエンティティ(機体・モブなど)だけで、地形は照らしません。`0`で光跡のみ
- **見た目**: 弾の後ろに、飛翔方向へ伸びる光跡(約1.5tick分の移動距離、先端が明るく後ろへ消えていく)と先端の光が描かれます。夜間でも暗くならず、加算合成で光って見えます。光跡は発射口から実際に進んだ距離より長くならないため、撃った直後の光跡が砲身や機体の後ろへ突き抜けることはありません(発射口は機体と一緒に動く位置で測ります)
- **発射直後の表示**(曳光弾に限らず、機体から撃った弾すべて): 弾はサーバーで発射され、通信の遅れの分だけ遅れてクライアントに届きます。その間に機体は先へ進んでいるため、特に操縦者の画面では、速い機体ほど弾が発射口の後ろから現れていました。発射直後の弾は、そのクライアントに見えている機体の発射口から出たように描き、そのずれを約10tickかけて実際の位置へ戻します(当たり判定・着弾位置は実際の位置のままです)
- **発射回数の数え方**: 機体の武器ごとに数えます(機体を読み込み直すと1発目から数え直します)。アドオンmodの携行武器など機体以外からの発射では、`TracerRatio = 1`(全弾)のみ有効です
- **例**:
  ```
  TracerRatio = 4
  TracerColor = 255, 255, 80, 40
  TracerBrightness = 10
  ```

### 照明弾(`IlluminationTime`ほか)
本プロジェクト独自。どのタイプの武器でも使えます。発射は通常の弾と同じで、`IlluminationTime`の時間が経つと武器としての挙動をやめ(命中・爆発・誘導・子弾なし)、光りながらゆっくり落下する照明弾になります。
- **`IlluminationTime`**: tick(既定値: なし)。発射から照明弾に変わるまでの時間。未記載で通常の弾
- **`IlluminationDuration`**: tick(既定値: `600`=30秒)。照明弾として燃える時間。最後の2秒で暗くなって消えます
- **`IlluminationFallSpeed`**: ブロック/tick(既定値: `0.06`)。落下速度。照明弾に変わった時点の速度から徐々にこの速度へ落ち着き、水平方向の速度は失われます
- **`IlluminationColor`**: 色(既定値: `255, 255, 240, 208`の白っぽい黄色)。光と弾の見た目の色
- **`IlluminationBrightness`**: 0〜15(既定値: `15`)。中心の明るさ
- **`IlluminationRadius`**: ブロック(既定値: `32`、最大`64`)。照らす範囲。中心から離れるほど暗くなります
- **照らし方**: 地形・エンティティとも実際に明るくなります(探照灯の照明処理を流用)。探照灯の表示モード(`searchLightMode`)が`beam`でも`dynamic_light`でも同じです。照明弾が1ブロック動くか明るさが変わるたびに、周囲のチャンクの描画を更新します(最短0.5秒間隔)
- **着地後**: 地面に落ちた照明弾はその場で燃え続け、水面では浮きます。燃え尽きると消えます
- **例**:
  ```
  IlluminationTime = 40
  IlluminationDuration = 600
  IlluminationFallSpeed = 0.05
  IlluminationRadius = 40
  ```

### `StatusEffectChance`
本プロジェクト独自。
- **書式**: 0以上の数値(既定値: `1`)
- **説明**: この武器の命中(爆発を含む)で機体に状態異常が発生する確率の倍率。`1`未満で低下、`0`で発生しなくなり、`1`より大きいと上昇します(確率は最大で100%)。命中した機体の`status_effect_chance`(`Readme_Vehicle.md`)と掛け合わされます。発生確率そのものはサーバー設定の状態異常の難易度で決まります(`Readme_cfg.md`)
- **例**: `StatusEffectChance = 2.0`

---
