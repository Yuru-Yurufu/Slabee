# Huge mushroom faces and slab UVs

**Stage 11 steps 1–2, 2026-12-13. The existing textures and UV crops suffice.**
All three materials can express every face with one of four vanilla sprites and a rectangle already used by a slab model. The missing work is selecting that sprite from the component's stored face state and binding it to the appropriate quad. This review covers Minecraft 1.21.1, Yarn `1.21.1+build.3`, and Slabee at `1a15d0fe`.

## What a vanilla face remembers

`Blocks` registers brown cap, red cap and stem as three distinct instances of `MushroomBlock`. Its constructor sets all six booleans to true. Each property names a world direction. Rotation and mirroring move the values to the corresponding transformed directions.

| Event | Result in Minecraft 1.21.1 |
| --- | --- |
| Item placement | `getPlacementState` checks each of the six adjacent cells. The new face is false exactly when that neighbor is the same block instance. Brown against red, or cap against stem, counts as different even though all three use the same Java class. |
| Neighbor update | `getStateForNeighborUpdate` clears only the bit toward an identical neighbor. Otherwise its superclass returns the existing state. Placing a second red cap beside the first therefore clears both touching faces. |
| Breaking or replacing the neighbor | Removing the second cap exposes the first cap's **false** face. Air, stone or a different mushroom does not turn it true again. Breaking and placing the surviving block as an item runs placement afresh. The vanilla Silk Touch loot entries return the block item without copying the face flags. |

Generation supplies states directly. `HugeMushroomFeature.generate` builds the cap and then the stem. The two vanilla configured features supply caps with up true and down false, and stems with the four horizontal faces true and both ends false. `generateStem` uses that provider state. Bone meal on a small mushroom uses the same configured feature via `MushroomPlantBlock`. A generated stem end has the inside pattern even where it touches a cap rather than another stem.

| Generated cap | Face values from the feature |
| --- | --- |
| Brown, radius 3 | One top layer, a 7×7 footprint with the four corners omitted. Up stays true and down false. Horizontal faces are true along the outer rim, including those facing an omitted corner. The center has only up true. |
| Red, radius 2 | A solid 3×3 top and three hollow 5×5 perimeter layers with corners omitted. Up is true on the top two layers. Down stays false. With X/Z offsets from the stem, west/east are true for negative/positive X and north/south for negative/positive Z. For example, the east-center block of the lowest cap layer has only east true. |

## Which pixels a half needs

In the vanilla multipart blockstates, each direction selects exactly one single-face model. True selects `brown_mushroom_block`, `red_mushroom_block` or `mushroom_stem` according to material. False selects `mushroom_block_inside` for **all three**, including the stem. All four PNGs are 16×16. The template is a north-facing quad rotated into position. The rotated outer parts use UV lock and the inner parts use unlocked rotations. Use the corresponding vanilla face orientation when taking its crop, especially on up/down faces.

The following rectangles are in 0–16 model UV units. A band keeps the texel scale of the full face. Directions on a vertical slab refer to the side it occupies.

| Single or occupied Double slot | Faces and UV evidence |
| --- | --- |
| Bottom / horizontal negative | Four upright sides use full U, V 8–16. Down and the inset up face at Y=8 use the full square. |
| Top / horizontal positive | Four upright sides use full U, V 0–8. Up and the inset down face at Y=8 use the full square. |
| West / X negative | The west template occupies X=0–8. North uses U 8–16, south uses U 0–8, and up/down use U 0–8, all with full V. West and the inset east face at X=8 each use the full square. |
| East / X positive, north / Z negative, south / Z positive | The same west element rotates about Y by 180°, 90° and 270° respectively with UV lock. Both faces perpendicular to the split axis use a full square, including the inset face. Each of the other four uses the corresponding half of its world face. |

A half-height side is a **strip of the original directional face**. For example, the lower half of a true red north face shows the lower eight rows of the spotted cap. A false north face shows the same strip of the inside sprite. A true stem side uses the stem pattern.

The **plane between two halves** spans a full 16×16 face. For a red/red pair, removing the upper half should reveal the shared inside sprite on the survivor's up face. The same reasoning applies at X=8 and Z=8 and to stem/stem pairs. A stone or different-mushroom partner leaves the bit as it was. Removing it should reveal the survivor's stored cap, stem or inside pattern. A freshly placed isolated half following vanilla placement starts with true faces. These half-block examples apply vanilla face history to Slabee geometry. All outcomes use the same UV rectangles.

## Slabee model path and remaining work

The nine slab models for `brown_mushroom`, `red_mushroom` and `mushroom_stem` bind every texture slot to the material's outer sprite. Their parents supply the geometry in the table. A model-wide `#side` substitution cannot show north inside and south outside simultaneously. Step 3 needs per-direction model selection, including for inset faces revealed by removing a partner. The vertical template declares a cull face even on its inset east quad. The rendering check should include a lone vertical half with an opaque neighbor beyond the gap. [Slabee block models](../../src/main/resources/assets/slabee/models/block) · [Vertical template](../../src/main/resources/assets/slabee/models/block/vertical_slab.json)

The ordinary mushroom halves are opaque. For a Slabee Double, `BakedHalvesModel.emitBlockQuads` reads both stored states and `emitHalf` emits each half's own block model. The same crops therefore cover mixed materials and both slots on both vertical axes. The horizontal JSON's `type=double` variant is a different path from the two-component container. The six booleans still need implementation on singles, preservation through Double storage and singleization, and verification after reload and client synchronization. Rendered orientation, seams and visibility remain to be tested in steps 3–6. [BakedHalvesModel](../../src/client/java/com/forestotzka/yurufu/slabee/model/BakedHalvesModel.java) · [ComponentGeometry](../../src/main/java/com/forestotzka/yurufu/slabee/component/ComponentGeometry.java)

## Evidence and how to repeat the comparison

- In Loom's Yarn-named 1.21.1 common JAR, use `javap -classpath <named-common.jar> -p -c` with `net.minecraft.block.MushroomBlock` and `net.minecraft.world.gen.feature.{HugeMushroomFeature,HugeBrownMushroomFeature,HugeRedMushroomFeature}` (one class at a time). Compare the providers in the client JAR's `data/minecraft/worldgen/configured_feature/huge_{brown,red}_mushroom.json` and the three block loot tables under `data/minecraft/loot_table/blocks/`.
- Under the client JAR's `assets/minecraft/`, trace each material's `blockstates/<block>.json` through `models/block/template_single_face.json` to `textures/block/`. The static check enumerated all 64 boolean masks for each material, matched six parts per mask and checked their sprite names and PNG dimensions.
- Compare the face rectangles of vanilla `models/block/slab.json` and `slab_top.json` and Slabee's west vertical template against the two dimensions of each physical face. For all three materials the rectangles matched. The four vertical blockstate entries also matched the rotations in the table. The later model snapshots will exercise actual baking and culling. [Slabee blockstates](../../src/main/resources/assets/slabee/blockstates)
