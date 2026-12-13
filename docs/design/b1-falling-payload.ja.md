# B1 試作記録 — 落下するハーフの受け渡し

**試作完了・所有者レビュー通過（2026-12-13）**。Minecraft 1.21.1 Fabric で、砂・赤い砂・砂利・白いコンクリートパウダーを各1枚ずつ運べた。着地の前後でワールド内の枚数を照合し、実チャンクをまたいで保存されたパウダーが、再読込後に同じ向きの白いコンクリートになることを確認した。この記録は B1 の試作時点の結果。末尾に本番の所有者決定を記す。

方式は [Virtual components](virtual-components.md) と [所有者ガイド B1](../roadmap/beta4-owner-guide.ja.md) に従った。試作時の運搬処理と Mixin は `src/gametest`、撮影は `src/devclient` にある。PR 1 で運搬処理と Mixin を本番へ移した。

## 所有権が移るタイミング

1. 試験用の支えを取り除くと、その直上のセルだけを調べる。横 Double の上側は下側に支えられる。縦は直下の上面との重なりを調べる。一枚を外したら、次の一枚は残った Single から読み直す。
2. バニラの `FallingBlockEntity.spawnFromBlock` は元セル全体を流体または空気にし、`spawnEntity` の成否を呼び出し元に伝えない。試作は同じエンティティのコンストラクタで、描画用 BlockState を持つ1体を作る。登録成功後も支えと参照を再確認し、`ComponentMutations.removeComponent(..., fallingTransfer())` の成功で受け渡しを確定する。登録拒否なら元の BE がそのまま残り、元セルへの書き込み拒否なら予約した1体を破棄する。
3. 通常の entity NBT に compound `slabee:falling_component` を加える。v1 のフィールドは `version`、`state`（名前と全 property）、`kind`（4種）、`slot`（SINGLE／POSITIVE／NEGATIVE）、`axis`（横 Y、縦 X/Z）。読み込み時にバニラが復元した BlockState と照合し、素材・形・スロット・軸の整合を検査する。飛行時の水没は解除し、着地先の水から再判定する。対象は代表素材の横・縦8ブロックを明示登録した。他 MOD 用 adapter の登録はゼロ。
4. 移動と衝突はバニラが実行する。タグ付きの生存個体だけ、移動後、バニラが着地処理に入る前に受け取る。空きセルには Single を置き、対向する Single があれば両方の状態と外側を揃えて Double にする。縦ではエンティティの当たり判定が1マス幅のため、足元の一段下にある対向半分も調べる。設置成功後に運搬個体を破棄するので、同じ着地でバニラの設置・ドロップは続かない。
5. パウダーは現在セルの水を調べ、高速なら移動前後の間もバニラと同じ source-water raycast で調べる。着地先が水没した対向半分なら、そのセルの水で硬化する。白パウダーから白コンクリートに BlockState の向きを移し、相方の素材を保持する。

## GameTest で観測したこと

`FallingGameTests` は、元セル・通過区間・着地セルを含む範囲で、設置済みの全ハーフ、生きている全落下ブロック、落ちているアイテムのスタック個数を数える。枚数に加え、元と先の BlockState、スロット、運搬個体の NBT とバニラの spawn packet を照合する。

| 試験メソッド | 確認した結果 |
| --- | --- |
| `singlesAndMixedPairsConserveEveryHalf` | 4素材 × 6方向 × Single／木との混在 Double の48配置。44配置は対象だけが落ち、全て飛行中の NBT から別個体に復元した。座標・速度・向きが一致し、着地後の枚数は開始時と同じ。残り4配置は横 Double の上側で、下の木が支え続けた。全配置で床を外す前の開始も拒否した。 |
| `complementarySlotsMergeOnce`、`projectedSupportReleasesOnlyUnsupportedSide` | 横上側と縦4方向で対向する Single と再結合。西に赤い砂、東に砂利、直下に東だけの支えを置くと、西だけがその空き半分へ落ちた。 |
| `twoGravityHalvesLandIndependently` | 同じ Double から砂・砂利の2体が出発。各 tick で両方を進め、同じセルに左右1枚ずつ着地。余分な entity・item は0。 |
| `powderCrossesWaterOrLandsInWater`、`reloadedPowderMergesWithWaterloggedComplement` | 1 tick の始点・終点がどちらも乾いた空気でも、途中の1層の水で硬化。ゆっくり水へ入る場合、最下層の水を通過して同じ tick でワールド下限を越える場合も硬化。別試験では飛行中の NBT から新個体を生成し、速度・UUID を保持したまま水没したシラカバと再結合した。元のオークも着地先のシラカバも残った。 |
| `crossingPowderSurvivesRealChunkUnload` | 遠隔2チャンクを Entity tick 可能にし、西の x=15 から東の x=0 へ実際に飛行させた。水平速度を止め、下向き速度を持ったままチケットを外した。両チャンクの未ロードと元個体の `UNLOADED_TO_CHUNK` を確認して再ロード。同じ UUID の**別インスタンス**1体と元の相方を確認した後、通常のサーバー tick で水中に着地。最後は相方1枚・硬化した1枚・entity 0・item 0。 |
| `spawnRejectionAndFailedSourceWriteLeaveOriginalPair` | 横の砂と縦のパウダーで、重複 UUID による実際の spawn 拒否、生成後の元セル書き込み拒否、生成中の支えの復帰を検査。元の2枚と BE を保ち、再試行は1回だけ着地。 |
| `rejectedMergePreservesDestinationAndCarrier`、`blockedLandingAndVoidRetainOneSavedCarrier` | 再結合の書き込み拒否、同じスロットの障害物、ワールド下限で元・先を上書きせず、運搬個体1体に現物を保持。障害物と奈落の試験では保留 NBT を再読込し、さらに620 tick 進めても個数が変わらない。 |
| `singleLeavesSourceWaterBehind` | 水没した縦 Single から、水は元セルに残り、乾いた砂だけが乾いた床へ着地した。 |
| `unadaptedHalfAndUntaggedVanillaAreUnaffected`、`unknownVersionAndInvalidSlotArePreservedForReview` | 未登録の他 MOD ハーフの運搬・再結合を拒否。payload のないバニラ砂は通常の砂1ブロックとして着地。未知の版・不整合な slot／axis／state は試験用の保留個体に原データを保持。 |

再現は `./gradlew build runGametest compileDevclientJava`。Mac／Java 21 で B1 **13件**、既存 **178件**、計 **191件**。各試験の結果は `build/gametest/report.xml` に出る。通常の移動・着地の比較では実エンティティの tick を固定回数進め、チャンク境界試験ではサーバーの Entity tick とチャンク・エンティティストレージを使った。

検出力も確認した。縦の砂利が着地時に余計な1アイテムを落とし、縦の赤い砂が設置前に消える故障を一時的に入れると、4件が失敗した。たとえば再結合後の「設置／飛行／アイテム」は期待値 3／0／0 に対して 3／0／1、赤い砂の着地先は空気だった。故障を取り除いて再検証した。

## 飛行中の表示

![左から上付きの砂、東側の赤い砂、北側の砂利、下付きの白いパウダー](b1-falling-render.jpg)

Mac の開発クライアントで、バニラの落下エンティティに同じ BlockState を渡し、空中で重力を止めて撮影した。横の厚みと縦2軸の向きが見える。撮影は `SLABEE_SCENE_ONLY=falling ./gradlew runScene`、原寸は `build/scene/slabee-b1-scene/screenshots/b1_falling.png`。タグ付き個体については GameTest が spawn packet の状態 ID を照合する。

## 本番の着地と自然落下の開始条件

**【所有者決定・2026-12-13】** 横・縦とも、まずバニラと同じ箱が止まった位置（`FallingBlockEntity.getBlockPos()`）を使う。通常設置の条件は、そのマスの `canReplace`（下向きの `AutomaticItemPlacementContext`）、到着状態の `canPlaceAt` が真で、直下の `FallingBlock.canFallThrough` が偽であること。横は下付き、縦は飛行中と同じ向きで置く。階段や柵では上のマスに乗り、土の道や松明ではドロップし、短い草は置き換える。

合体の例外は、横が下付きハーフのあるマスで止まって上に重なる場合と、縦が同軸・反対側の縦ハーフの上に止まって空き半分にはまる場合の2つ。既存の1枚はそのまま残す。縦が下付きのマスに止まる場合を含め、置けないときは個体のドロップ設定と `doEntityDrops` の両方が有効なら該当ハーフ1枚。奈落は0枚。着地・消滅後の運搬個体は0体。

PR 2 の落ち始めも直下のマスの `canFallThrough` と、この2つの合体可能性で判断する。横 Double の上側は下の相方に支えられる。階段や柵に一度乗った縦ハーフは、片側の足元のすき間だけで再落下させない。

## 本番に持ち越す範囲

試作の支えブロックは1回の支え変更を起こすためのもの。本番の neighbor／scheduled tick の配線、複雑な支持形状や斜め移動時の半幅衝突、静止パウダーの隣接水・遮蔽判定、全色、ゲームルールとドロップ、他 MOD adapter、効果音・動画での動きは後続作業。上表の障害物・奈落での保留（`held=true`）は保存性を測った試作の結果。本番では上記の決定に置き換える。

チャンクの通常アンロードは通った。プロセス強制終了により、元チャンクと entity の別ストレージの片方だけが保存された場合の整合性は未検証。今回の枚数保存の証明範囲は、表の入力・正常な保存／再読込・注入した失敗に限る。
