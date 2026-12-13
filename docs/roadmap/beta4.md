# Slabee 1.0.0-beta.4 Roadmap

Status: scope definition and implementation checklist

Target platform: Minecraft 1.21.1 with Fabric

Code baseline reviewed: `0db615b292e3950158db8cd3aec864c386d81ddc`

## Release policy

Beta.4 is a large core-behavior update after a long release interval. It is not a
small patch. The release will be published only after the required behavior groups
in this document are complete, integrated, and validated together.

Implementation must still be incremental. The numbered list defines 14 roadmap
stages, not exactly 14 pull requests. Each stage uses one or more small branches
and pull requests as needed to remain reviewable. Every feature PR must include
focused automated tests and a short manual test plan. No feature branch should
become a second long-lived integration branch.

The normative technical component model is defined in
[`virtual-components.md`](../design/virtual-components.md). Issue #6 is a useful
historical memo, not the beta.4 specification. The Windows backup branch is design
material only: commit `9c8b932` may inform a clean implementation, while the WIP
commit `705cbdf` must not be cherry-picked.

Owner-approved product decisions and the canonical unresolved-decision registry
are maintained in [`beta4-owner-guide.ja.md`](beta4-owner-guide.ja.md). An unresolved
item is not decided by more specific wording elsewhere in this roadmap.

## Scope rules

- Preserve the illusion that a Double contains two independent half-blocks.
- Apply behavior to the selected or contacted component whenever Minecraft exposes
  enough information to identify it.
- Record Minecraft constraints and adopted approximations in this checklist before
  merging the affected feature.
- Prefer direct events, neighbor updates, scheduled ticks, random ticks at vanilla
  frequency, and existing entity/item callbacks.
- Do not add unconditional continuous ticking to all Double block entities.
- Preserve old worlds and the existing unversioned Double NBT layout through an
  explicit migration path.
- Use the scope classification below, not table membership or row count, to decide
  whether a behavior is release-blocking.
- Audit additional mapped-block obligations before release. A beta.4-required or
  beta.4-planned item must become `Complete`; a deferred item receives a documented
  future-work note; an unresolved item requires an owner answer in the owner guide.

## Status definitions

| Status | Meaning |
| --- | --- |
| `Blocked by design decision` | An Owner Decision or Technical Decision is unanswered. The row must name the unanswered Decision. |
| `Pending feasibility spike` | The Decision is approved, but an independent spike must succeed before production implementation begins. The row must name the spike. |
| `Pending dependency` | The Decision is approved, but a preceding PR, common foundation, or another Stage must complete first. The row or section must name the dependency. |
| `Not started` | The Decisions and every mandatory dependency are complete, so work can begin now, but implementation has not started. |
| `In progress` | Implementation or its mandatory validation is actively being worked on. |
| `Complete` | Implementation and every mandatory validation are complete. |
| `Deferred` | The feature is outside beta.4 scope. |

No current row is marked `Complete` because the repository has no GameTest suite
yet. Existing partial code and verification gaps remain documented in `Current
implementation`; they do not define readiness status.
At this Stage 1 documentation baseline, no checklist row is `Blocked by design
decision`, `Not started`, `In progress`, or `Complete`: named independent gates use
`Pending feasibility spike`, out-of-scope rows use `Deferred`, and the remaining
rows use `Pending dependency` until their common foundation and ordered prerequisite
Stages complete.
For huge mushrooms, passing the asset/UV feasibility gate alone does not advance
the row to `Complete`; implementation and the full automated,
manual, persistence, synchronization, and rendering checks are still required.

## Beta.4 scope classification

The initial reviewed inventory grouped behavior into 31 core rows and 10 additional
parity rows. Leaf loot is now separated from leaf lifecycle, and the additional
pillar/hay and static/particle rows are split where their approved scopes differ,
so the current checklist has 32 core rows and 12 additional rows.
Both counts are snapshots, not permanent targets, measures of completeness, or
rules that every row is release-blocking.

### Beta.4 required

- Component foundation, removal/singleization, replacement, state persistence,
  legacy migration, GameTests, and performance baseline.
- Grass survival/dirt conversion/spread/bone meal, snow, and dirt paths.
- Sponge absorption/wet conversion/drying and coral death.
- Ignition/flammability, copper transitions, fixed-orientation log stripping,
  leaf lifecycle **and leaf loot parity**, concrete hardening, ice slipperiness,
  magma damage, soul-sand contact, Soul Speed, mud, mycelium/podzol, nylium, and
  moss/rooted-dirt behavior. Normal CI verifies the owner-approved leaf loot rules.
- Mangrove-root waterlogging and regression verification for static source settings,
  including luminance, transparency/occlusion, slipperiness, strength, sounds,
  tool requirements, and relevant tags.
- Stability-only Sculk verification: placement, breaking, save/reload, and mob death
  nearby must not crash, lose block entities, duplicate experience, or corrupt the
  world. Full catalyst propagation and bloom are not required.

### Planned for beta.4

- Simultaneous combustion, component falling, ice-melt fluid results, and split
  bubble behavior. Their product-level behavior is owner-approved. The B1 payload spike passed owner
  review on 2026-12-13. The owner accepted the A1 contact model on
  Purin. Stage 9 implements the final per-cell and boat-order rules.
- Soul Fire, using the owner-approved contact and priority rules.
- Huge mushroom face-state parity for red mushroom blocks, brown mushroom blocks,
  and mushroom stems. An asset/UV feasibility review must finish before code or
  model changes begin.
- Hoe/water-bottle/mud-to-clay transformations, hay fall-damage reduction, special
  non-leaf loot/experience/guarded interactions, and decorative source particles.
  These rows have no independent feasibility gate; their existing work unit is the
  first bullet of Stage 14 after its ordered common dependencies complete.

These items are intended for beta.4. Only the named gates in the traceability table
below apply; the list itself does not create another design or asset gate. Work must
not bypass a retained spike/review, silently change an approved fallback, or create
placeholder assets.

### Out of beta.4 and future candidates

- Log-family `AXIS` and selectable grain direction. Existing Slabee log Slabs keep
  their intentional fixed texture/model direction. This does not remove axe
  stripping from beta.4.
- Full Sculk Catalyst propagation, charge, bloom, or component conversion.
- Component-only piston movement. Beta.4 retains and verifies cell-level behavior;
  unsafe movement may be explicitly rejected without implementing half movement.
- Non-log pillar `AXIS` parity and wool vibration occlusion.
- Pumpkin carving and the Carved Pumpkin Slab families. Ordinary Pumpkin Slabs
  remain. Carving is only a post-gate stretch candidate after every Required and
  normal Planned item is complete, and requires a new owner approval before work.
  Here `post-gate` refers to the existing Stage 14 release completion; it is not a
  separate beta.4 gate or work unit.
- The platform, shape, fluid, and architecture exclusions listed later in this
  document.

The canonical owner decisions and approved technical choices are maintained in
[`beta4-owner-guide.ja.md`](beta4-owner-guide.ja.md).

### Named gate traceability

No gate below creates a new PR or feature scope. Each is completed by an existing
roadmap work unit and leaves the listed reviewable evidence. A Stage exit condition
is evidence produced by that Stage, not a second gate under another name.

| Retained gate | Existing work unit | Deliverable / passing evidence |
| --- | --- | --- |
| B2 persistence feasibility | Stage 1 B2 persistence spike PR | Reviewed spike commit/PR plus versioned-schema, validated `NbtHelper`, registry/property-filter, legacy/malformed fixture, fallback, and round-trip results. |
| B4 baseline pilot | Stage 1 B4 baseline PR and pilot | Versioned measurement procedure, fixed-environment fixture/configuration, raw/JFR output, comparison report, and pilot-versioned thresholds. |
| A1 bubble feasibility | Stage 9 bubble feasibility spike task | Passed on Purin with the contact model. The Stage 9 progress log records production behavior and accepted vanilla variability. |
| Huge-mushroom asset/UV feasibility | Stage 11 steps 1–2 | Passed. The [Stage 11 asset/UV review](../design/huge-mushroom-faces.md) traces all three materials and both slots on each axis to four vanilla sprites and the existing slab crops. |
| B3 leaf loot | Stage 12 GameTests in normal CI | Fixed-seed checks of vanilla table evaluations, independent per-stack rolls, intact counts, and guaranteed or suppressed drops. |
| B1 falling-payload feasibility | Stage 13 opening spike | **Passed owner review on 2026-12-13.** The [B1 spike record](../design/b1-falling-payload.ja.md) covers in-flight chunk reload, partner retention, landing/recombination, conservation, powder hardening, and rollback. |

Soul Fire and combustion use Stage 10, ice-melt behavior uses Stage 9, and the
additional Planned rows named above use Stage 14. They retain their existing scope
and order but have no separate feasibility gate.

## Current implementation baseline

The following observations describe the reviewed baseline, not the target design:

- `ModBlockMap` contains 265 vanilla-to-horizontal-to-vertical mappings.
- Doubles currently persist component block IDs and a block-entity copy of the
  vertical axis, while DoubleVertical also has an outer block-state `AXIS`. Most
  component states are rebuilt from block defaults, and arbitrary component
  `BlockState` properties are not preserved. Beta.4 makes the outer `AXIS`
  authoritative after legacy migration.
- Player-driven removal can singleize a Double, and dirt-path replacement can
  update selected components in some shapes. There is no general component API.
- Grass and snowy single classes exist. Grass random-tick logic is incomplete, the
  registrations do not currently opt into random ticks, failure replaces the
  entire position with full dirt, spread only targets vanilla full dirt, and bone
  meal `grow` methods are empty.
- Dirt-path creation and reversion exist for single slabs. The current Slabee dirt
  tags include Rooted Dirt, so the generic shovel mixin also maps its single shapes
  to Dirt Path. Horizontal Doubles only expose/convert the positive upper
  component; vertical Doubles have per-side code.
- Ice slipperiness, magma damage, soul-sand movement, soul speed data, and bubble
  creation have partial special handling. Bubble columns and their `DRAG` state
  are still cell-wide, mixed vertical soul-sand/magma chooses one whole-column
  result, and the soul-speed data references the wrong DoubleVertical block ID in
  several conditions.
- Sponge, falling blocks, concrete hardening, vertical copper transitions, log
  stripping, leaf lifecycle, and coral death use ordinary Slab/VerticalSlab classes
  or settings and do not yet reproduce their source behavior.
- Current log Slabs intentionally use fixed grain direction; generic log `AXIS`
  parity is not a beta.4 target.
- The mapping contains ordinary `SCULK` Slabs, but no `SCULK_CATALYST` mapping or
  Slabee catalyst Block Entity. Beta.4 therefore verifies Sculk safety around a
  vanilla catalyst instead of implementing catalyst propagation/bloom parity.
- Many material settings copy sound, hardness, map color, slipperiness, velocity,
  luminance, or burnability. Copied settings alone do not establish component-level
  vanilla parity.
- The Double block entity currently has a continuous server ticker used for
  initialization and a small conversion queue. Beta.4 should replace new delayed
  behavior with scheduled/random/event-driven work and remove continuous ticking
  when no longer necessary.
- Both outer Double registrations use default `NORMAL` piston behavior and create
  Block Entities; Minecraft 1.21.1's normal piston movement path rejects states
  with Block Entities. No Slabee-wide piston override was found. This is code
  evidence, not a substitute for auditing every Single mapping and exercising
  Single, DoubleSlab, and DoubleVerticalSlab behavior in GameTests.

## Current mapped-block behavior inventory

This inventory groups all current `ModBlockMap` entries by parity obligation.
Color and wood-species variants are grouped because their gameplay rule is shared.
The checklist below expands every behavior that requires beta.4 work.

| Mapped vanilla family | Included targets | Source behavior that must be preserved or explicitly dispositioned |
| --- | --- | --- |
| Planks and bamboo mosaic | All overworld plank species, bamboo, crimson, warped | Fire ignition/spread for flammable woods; crimson and warped immunity; instrument, sound, tool, and drops. |
| Logs, wood, stems, hyphae, bamboo blocks, and stripped forms | All mapped species and both barked/stripped families | Intentional fixed grain direction; component-local axe stripping where applicable; species-specific flammability, tool, and drops. Full source `AXIS` parity is future work. |
| Vanilla slab-backed stone families | Stone, cobblestone, masonry, deepslate, tuff, brick, mud brick, sandstone, prismarine, nether brick, blackstone, end stone, purpur, quartz | Existing vanilla horizontal slab behavior where reused; vertical and heterogeneous-Double parity for settings, drops, tool rules, sounds, and relevant axes. |
| Custom static stone-like blocks | Cracked blocks, reinforced deepslate, netherrack, basalt variants, end stone, quartz brick, amethyst, calcite, dripstone, obsidian | Hardness/blast resistance, required tools, drops, note-block instrument, piston reaction, spawning/portal/support implications, and source-specific sounds or resonance. The current reinforced-deepslate Slabs are extremely resistant but not configured as unbreakable. |
| Gilded blackstone | Gilded blackstone | Special drops/fortune behavior and piglin-guarded interaction in addition to stone settings. |
| Copper | Four cut-copper oxidation stages and four waxed stages | Random oxidation, waxing, axe scraping/deoxidation, state-preserving component replacement, and correct drops. |
| Wool | All 16 colors | Flammability, vibration occlusion/dampening, note-block instrument, shears/tool behavior, and drops. |
| Terracotta and concrete | Base terracotta plus 16 colors; 16 concrete colors | Primarily settings/tool/drop parity; concrete is the hardened result for concrete powder. |
| Concrete powder | All 16 colors | Gravity, falling-entity state, water contact, and hardening to matching concrete. |
| Glass | Clear, tinted, and all 16 stained colors | Transparency/culling, tint, skylight/light blocking, no-drop or silk-touch behavior, beacon interaction where applicable, and connected rendering already implemented by Slabee. |
| Spreadable soils | Grass block, podzol, mycelium | Survival/decay, spread, snow state, color/rendering, and grass bone meal behavior. |
| Dirt family | Dirt, coarse dirt, rooted dirt, dirt path | Shovel path creation, path support/reversion, hoe and bone-meal transformations where applicable, and component-local replacement. |
| Mud family | Mud, packed mud, mud bricks, muddy mangrove roots, clay | Reduced top/collision height where applicable, sinking/contact behavior, mud-to-clay conversion conditions, and normal static behavior for packed forms. |
| Gravity blocks | Sand, red sand, gravel | Falling, support, falling-entity landing, item/drop behavior, and per-component removal/singleization. |
| Ice | Ice, packed ice, blue ice | Variant slipperiness; normal ice light-based melting and water result; tool/drop behavior. |
| Moss and rooted dirt | Moss block and rooted dirt | Bone-meal growth/conversion behavior, exposed-face requirements, and component-local changes. |
| Magma | Magma block | Hot-floor damage, crouch/frost-walker immunity, bubble-column drag, light/tool behavior. |
| Nether ground | Crimson and warped nylium, soul sand, soul soil, netherrack | Nylium decay and bone meal; soul-sand slowdown/collision and bubbles; soul speed; valid soul-fire base behavior. |
| Luminous and particle blocks | Glowstone and crying obsidian | Luminance/drop parity and crying-obsidian ambient particles. |
| Roots and mushroom blocks | Mangrove roots, muddy roots, mushroom stem, red/brown mushroom blocks | Waterlogging audit for mangrove roots; vanilla 1.21.1 six-direction mushroom face states, outer/inner/stem textures, and state persistence. |
| Leaves | Ten mapped leaf variants | `DISTANCE`, `PERSISTENT`, waterlogging where supported, scheduled distance updates, random decay, drops, flammability, particles, and species differences. |
| Wart and dried kelp blocks | Nether wart block, warped wart block, dried kelp block | Flammability distinctions, sounds, tools, and drops. |
| Coral | Five living and five dead coral blocks | Water survival checks, scheduled death, matching dead variant, and cell-fluid constraints. |
| Sponge | Sponge and wet sponge | Bounded water absorption, wet conversion, Nether drying, sounds/particles, and component-local replacement. |
| Crops stored as blocks | Melon, pumpkin, hay bale | Special drops, pumpkin carving, hay fall-damage reduction/axis, flammability, tools, and sounds. |
| Honeycomb | Honeycomb block | Settings, sound, tool, and flammability audit; it is not itself a copper-wax operation target. |
| Sculk | Sculk | Beta.4 stability around a vanilla catalyst, plus experience drops, tool requirements, sounds, and corruption/duplication checks. Full catalyst spread/charge/bloom is future work. |
| Bedrock | Bedrock | Unbreakability/blast/piston/spawn behavior and no-drop rules; do not broaden survival availability. Reinforced deepslate remains in the resistant stone-like audit, not this category. |
| Petrified oak slab | Petrified oak slab | Stone-like nonflammable behavior despite its wood appearance. |

Static appearance alone is not a completion criterion. For every family, the
regression pass must compare collision/outline shape, light and opacity, hardness,
blast resistance, required tool, loot, sound, map color, note-block instrument,
flammability, piston reaction, entity spawning, and relevant block tags with the
mapped vanilla source.

## Checklist notation

The six shape columns report the **current baseline**, not the desired end state.
`Vanilla` means the horizontal mapping directly reuses a vanilla slab implementation;
it still requires regression coverage. `None` means no source-equivalent behavior
was found. `Partial` records known incomplete custom handling. `Settings` means
only copied block settings/tags appear relevant. `N/A covered` means that component
has no exposed surface required by the behavior while the Double is intact.

For DoubleVertical, every row must be tested on both X and Z axes. For every
Double row, tests must run with the target material in the stated slot and with
the partner identities swapped.

## Core behavior tracking checklist

Rows in this table are tracking units. Their release role is defined by
**Beta.4 scope classification**, not by appearing in this section.

### Grass, snow, and paths

| Feature | Target vanilla blocks | Horizontal Slab | Vertical Slab | DoubleSlab Positive | DoubleSlab Negative | DoubleVertical Positive | DoubleVertical Negative | Current implementation | Target behavior | Minecraft constraint | Planned approximation | Required automated tests | Required manual tests | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Grass survival and conversion to dirt | Grass block | Exposed | Exposed | Exposed | Converts to dirt | Exposed | Exposed | Grass and mycelium check projected cover, opacity and full water on their cell’s random tick. Failed halves turn into matching dirt in one transaction. A single bottom slab has air above it, so an opaque block in the cell above does not kill it. | Each exposed grass component evaluates vanilla survival; a failed component becomes matching dirt without changing its partner, shape, axis, or valid state. A buried lower component does not survive as grass. | Light and opacity APIs are cell-oriented; the lower horizontal component is covered by its partner. | Use component top-face exposure plus vanilla light/fluid checks. Treat the covered negative horizontal component as unable to survive. | Survival under air, snow layer, opaque cover, full water, and partial Slabee cover; every shape/slot/axis; partner preservation; save/reload. | Compare timing and visible conversion with vanilla grass; inspect snow and water edge cases. | `In progress` — Windows gameplay and visual checks pending |
| Grass spread to dirt components | Grass block; dirt | Implemented | Implemented | Implemented | Buried | Implemented | Implemented | Each ticking source cell shares four vanilla position samples. Full grass and mycelium can reach dirt halves using the positions already sampled by vanilla. Loaded target cells supply at most one eligible half per sample. | Eligible grass spreads to eligible exposed dirt components. Only the target component becomes grass; slot, orientation, partner, and valid state are retained. | Vanilla random tick samples block positions, not components; two eligible targets may share one cell. | Expand each sampled position into eligible component references, select deterministically with seeded randomness, and keep vanilla attempt count/frequency. | Seeded spread/no-spread tests for all source/target shape pairs, both Double slots and axes, light/water blockers, no duplicate attempts, save/reload. | Observe natural spread density and symmetry in a controlled mixed-slab plot. | `In progress` — Windows gameplay and visual checks pending |
| Grass bone meal | Grass block | Implemented | Implemented | Implemented | Buried | Implemented | Implemented | The item hit selects exposed grass. Dispensers test the facing cell. Both use vanilla bone-meal feedback and biome vegetation features with one successful placement per destination. | Bone meal applied to an exposed grass component runs vanilla-like vegetation generation without modifying the partner. | Plants occupy whole cells and cannot be limited to a half-cell; one destination cell cannot host results from two components. | Hit position selects the source component. Use vanilla vegetation placement in whole cells above exposed top regions and de-duplicate destination positions. | Success/failure and consumption; top/bottom and four vertical facings; both Double slots; blocked space; deterministic seeded vegetation set. | Compare density, sound/particles, and item use with vanilla grass in open and cramped areas. | `In progress` — Windows gameplay and visual checks pending |
| Snow support, `SNOWY` state, and appearance | Grass block, podzol, mycelium; snow and snow layers | Implemented | Implemented | Exposed | Covered | Exposed | Exposed | The server updates snowy grass, mycelium and podzol on contact changes. Double render data carries the result. Snow layers require support across their whole footprint, including vanilla material exceptions. | Recalculate `SNOWY` from snow contact with each exposed top region. Horizontal Double positive may be snowy; its covered negative component may not. Both vertical halves may be snowy when their top regions contact snow. | Snow occupies a cell/layer rather than a component region; vanilla has one snow state above the pair. | Treat snow presence as cell-wide, then project contact onto exposed component top faces. Store no historical `SNOWY` value. | Placement/removal neighbor updates; snow layer counts; grass/podzol/mycelium; path, mud, soul-sand support; all slots/axes; chunk reload. | Inspect tint/model seams and collision with one and multiple snow layers in each orientation. | `In progress` — Windows gameplay and visual checks pending |
| Dirt-path creation, including Rooted Dirt | Grass, dirt, coarse dirt, podzol, mycelium, and rooted dirt where the Minecraft 1.21.1 shovel mapping permits | Implemented | Implemented | Implemented | Covered | Implemented | Implemented | The shovel uses its vanilla path mapping and the click position on both sides. Rooted Dirt becomes Dirt Path with one flatten sound, block-change event and durability use, and no Hanging Roots. | A shovel changes only an eligible target component to the matching Dirt Path shape and leaves its partner unchanged. Covered horizontal negative dirt is not path-eligible. Rooted Dirt follows the same shovel result and feedback as vanilla, including no Hanging Roots drop. Hoe behavior is tracked separately under Stage 14 soil transformations. | Vanilla checks one whole above cell and returns one whole replacement state; it cannot express a top region blocked over only one vertical half. | Route item use through `ComponentRef`. A normal full block above blocks all components; a Slabee above blocks only the component whose top projection it overlaps. Horizontal negative components covered by their partner are rejected. Use hit projection for explicit Vertical/Double selection and the documented fallback policy only when no component is selected. Emit flatten sound, `BLOCK_CHANGE`, and one durability use once for a successful transaction, with no shovel-generated Hanging Roots. | Every listed source including Rooted Dirt; successful Rooted Dirt result is Dirt Path with zero Hanging Roots; hoe behavior kept in its separate test/scope; click from down; full-air/full-block/partial-Slabee space above; horizontal top/bottom; all vertical facings; both Double slots and axes; target and partner identities; sound, `BLOCK_CHANGE`, durability, and item result exactly once. | Shovel Rooted Dirt beside vanilla controls with clear, fully blocked, and half-blocked space above; inspect Dirt Path result, absence of Hanging Roots, feedback, tool wear, precise hit positions, and unchanged mixed partners. | `In progress` — Windows gameplay and visual checks pending |
| Dirt-path survival and reversion | Dirt path | Implemented | Implemented | Implemented | Covered | Implemented | Implemented | A scheduled block tick rechecks projected obstruction and changes all due paths together. A fence gate leaves a path intact. Reversion raises collision only over the changed surface. | Every exposed path component checks vanilla placement support and becomes matching dirt independently when obstructed. | Scheduled ticks target the container position, not a stored slot. | Schedule a container tick and recompute all path components at execution; commit all due replacements atomically. Do not retain a permanent block-entity ticker. | Obstruction added/removed before tick; both vertical sides due together; partner preservation; unloaded/reloaded scheduled tick; sound/event count. | Place gates, solids, slabs, and vertical slabs above each orientation and inspect height/collision. | `In progress` — Windows gameplay and visual checks pending |

### Sponge and coral

| Feature | Target vanilla blocks | Horizontal Slab | Vertical Slab | DoubleSlab Positive | DoubleSlab Negative | DoubleVertical Positive | DoubleVertical Negative | Current implementation | Target behavior | Minecraft constraint | Planned approximation | Required automated tests | Required manual tests | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Sponge absorption and wet conversion | Sponge; wet sponge | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Each dry half searches from its contacting faces against the same unchanged world. The cell wets all qualifying halves together and drains the union before publishing the change. | A dry sponge component with exposed water contact performs a vanilla-bounded search and becomes wet independently. Both components are evaluated symmetrically from the unchanged pre-transaction snapshot; if both qualify, both become wet. | Fluid removal is cell-wide, and the two reachable-water sets may overlap. Mutating one slot before testing the other would make the result order-dependent. | Compute both qualification results and bounded reachable-water sets from one snapshot. Remove the union so each water position is mutated once, then wet every qualifying component in one transaction. Overlap does not prevent either qualifying sponge from becoming wet. | Vanilla radius/count limits per component; overlapping and disjoint water sets; both/one/neither qualifies; flowing/source/waterlogged targets; slot swap/axes; one transaction notification; per-component wet effects once; partner/save preservation. | Compare absorption reach, sound/particles, ocean edge cases, and nearby waterlogged blocks with vanilla; repeat after swapping slots to prove symmetry. | `In progress` — Windows gameplay and visual checks pending |
| Wet sponge drying | Wet sponge; sponge | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Ultrawarm placement and material replacement dry only the new wet halves. One drying sound and steam event cover the cell. | In an ultrawarm dimension, only the placed or exposed wet-sponge component dries with vanilla sound/particles; its partner is preserved. Non-ultrawarm drying behavior remains vanilla-equivalent. | Dimension checks and particles are cell-position based. | Select the newly placed/replaced component; emit one cell event per transaction and replace only that component. | All six shape/slot cases in ultrawarm and normal dimensions; wet+wet and wet+other pairs; reload. | Verify Nether feedback and that the other half neither dries nor changes visually. | `In progress` — Windows gameplay and visual checks pending |
| Living coral survival and death | Five living coral blocks and matching dead variants | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Living halves use cell waterlogging and exposed-face contact. A saved block tick rechecks both slots and commits all due color-matched replacements together. | Each living coral component remains alive when its own exposed geometry has valid water contact and otherwise schedules conversion to its matching dead component. | A Double cannot be waterlogged per side, and adjacent water is represented for a whole cell. Scheduled ticks do not identify a slot. | Project cell water contact onto exposed faces; on the scheduled tick recompute both components and replace only dry living coral. | Waterlogged singles; adjacent water on every face; partner shielding; water removed/restored before tick; five colors; slots/axes; reload. | Observe delayed death timing and texture transition in mixed live/dead Doubles. | `In progress` — Windows gameplay and visual checks pending |

### Fire

| Feature | Target vanilla blocks | Horizontal Slab | Vertical Slab | DoubleSlab Positive | DoubleSlab Negative | DoubleVertical Positive | DoubleVertical Negative | Current implementation | Target behavior | Minecraft constraint | Planned approximation | Required automated tests | Required manual tests | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Ignition and flammability classification | Planks, logs/wood, leaves, wool, dried kelp, hay, and every other mapped flammable; crimson/warped and petrified exceptions | Mapped rates | Mapped rates | Projected | Projected | Projected | Projected | Slabee singles register the source fire rates. Air-cell ignition uses the highest burn chance on the contacting faces. Fire survival, attachment and the age-15 floor check use those same faces. Lava checks the contacted material's burnable setting. | Each component uses its mapped vanilla source's ignition and burn chance. Nonflammable partners and fireproof wood families remain unaffected. | Vanilla fire APIs query one block at a cell face and do not expose a component hit. | Resolve components through fire-to-cell face projection and delegate rates to a central mapped-source lookup. Evaluate every contacted component independently. | Flammability matrix against source blocks; every face/slot/axis; mixed flammable/nonflammable and crimson/overworld pairs; lava ignition. | Ignite representative wood, leaf, wool, hay, dried kelp, crimson, and petrified pairs from every face. | `In progress` — Stage 10a implemented, manual ignition checks pending |
| Burning, fire spread, and component consumption | Same as ignition targets | Vanilla burn-out | Vanilla burn-out | Contacted | Contacted | Contacted | Contacted | Fire rolls each contacted slot against its source spread chance, then writes the surviving Single, fire, or air once. Each consumed slot emits one destruction event without loot. | Successful burn-out removes only that component and singleizes the partner. If one fire contacts both, each receives an independent random decision calculated from one pre-transaction snapshot; two successes resolve atomically. One success leaves the valid Single and creates no fire in the occupied cell. Only two successes may place normal Fire or Soul Fire when vanilla placement, survival, rain, and fluid conditions allow it; otherwise the cell becomes air. | Fire state and update order are cell-wide; no half-cell fire exists. | Derive order-independent slot results from one snapshot, commit once, and run the owner-approved Soul-priority selection only for a fully cleared cell. Never expose an intermediate Single to neighbor updates. | One/both/neither side burns; deterministic slot-order independence; normal/Soul priority; placement/rain/fluid rejection; fire spread through mixed grids; per-component loot/effects exactly once; transaction notifications once; chunk unload; no duplicate updates. | Long-running burn pens for representative rates; verify remaining shape, orientation, final fire type, and extinguishing against vanilla. | `In progress` — Stage 10b and leaf integration tested, manual burn runs pending |

### Falling blocks and concrete powder

| Feature | Target vanilla blocks | Horizontal Slab | Vertical Slab | DoubleSlab Positive | DoubleSlab Negative | DoubleVertical Positive | DoubleVertical Negative | Current implementation | Target behavior | Minecraft constraint | Planned approximation | Required automated tests | Required manual tests | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Sand, red sand, and gravel falling | Sand, red sand, gravel | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Placement, support updates and Double component writes schedule a support check. Each unsupported half transfers to one vanilla carrier. | An unsupported gravity component falls alone. An upper horizontal half rests on its lower partner. Otherwise PR 2 starts a fall when the cell below passes vanilla `FallingBlock.canFallThrough` or one of the two half merges fits. The partner singleizes in place. At the vanilla carrier’s stop cell, apply vanilla replacement, placement and support checks. Place a horizontal half bottom-side and preserve vertical facing. Only a horizontal half stopped in a bottom-slab cell or a vertical half fitting beside the opposite half it landed on merges. An unplaceable half (e.g. at a torch, or a vertical half at a bottom slab) drops one half under vanilla drop rules. The void consumes the falling half. | `FallingBlockEntity` normally carries one block state and lands into one cell. Multiple falling halves may cross chunk/unload boundaries. | **B1 accepted:** extend vanilla `FallingBlockEntity` with a Slabee namespaced payload containing schema version, component BlockState, container kind, slot, and vertical axis. Do not introduce a custom entity or Fabric Data Attachment. Permit modded blocks only through explicit adapters. The reviewed spike supplies the transport. Production replaces its held-carrier path. | Spike: entity save/reload in flight; source-partner retention; landing as Single/recombination; spawn rollback; chunk boundaries; obstruction and void; exact no-loss/no-duplication. Production: full support matrix, slots/axes, floor and bottom-slab landings, blocked drops, void removal, rendering and sounds. | Compare wood/sand pairs over a floor, bottom slab, torch and void. Check orientation in flight, sound, partner retention and reload. | `In progress` — production GameTests passed; owner gameplay and visual checks pending |
| Concrete powder falling | All 16 concrete powders | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | All 32 powder halves share the sand and gravel gravity path. The carrier keeps the powder color and shape across save/reload. | Use the accepted component falling payload while retaining color, persisted geometry, and hardening identity. | Falling powder may harden before, during, or at landing through cell-wide water contact. | B1 demonstrated crossed-water and landing hardening for white powder through the vanilla entity payload. Only the carried component may convert. | All 16 colors: dry and flooded landing shafts, horizontal and vertical singles, and both mixed slots. Additional cases cover fast source-water crossing, flowing endpoints, chunk reload into water and takeoff rollback. | Drop each shape beside and through water and check the matching concrete color in production. | `In progress` — production GameTests passed; owner gameplay and visual checks pending |
| Concrete powder hardening | All 16 powders to matching concrete | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Placement, bucket filling, neighbor updates and landing check contact at the occupied half. **Verified vanilla fact:** Minecraft 1.21.1 hardens powder when its current `FluidState` is water-tagged or qualifying water is found on a non-`DOWN` side. Water only below dry powder is excluded. A water-bearing neighbor is also rejected when its face toward the powder is a solid full square. Landing performs the hardening check through the falling path. | A powder component hardens to matching concrete only under those vanilla conditions, without changing its partner or slot. Below-only water does not harden stationary powder; valid upper/side or current-cell water does. Falling into water is handled by the falling/landing pipeline. | Fluid and neighbor states are cell-wide, while exposure and solid-face overlap can differ per component. A Double cannot contain half-cell water. | Project only non-`DOWN` neighboring contacts onto the component and retain vanilla's neighbor-side `isSideSolidFullSquare` exclusion. Use the current-cell water path for waterlogged singles. Use the selected falling payload's landing check for water entered during descent or at landing. Replace only the qualifying powder component. | For horizontal and vertical singles and every Double slot/axis: water below only (no in-place hardening), each horizontal side, above, source/flowing water, waterlogged current cell, water behind a solid full-square face, exposed versus partner-shielded contact, and falling into/landing in water; color mapping, partner preservation, race handling, and save/reload. | Compare stationary below/side/top arrangements and waterlogged singles with vanilla controls; drop every shape into water, inspect landing result, and verify mixed partners never harden from excluded or shielded contact. | `In progress` — production GameTests passed; owner gameplay and visual checks pending |

### Copper, logs, and leaves

| Feature | Target vanilla blocks | Horizontal Slab | Vertical Slab | DoubleSlab Positive | DoubleSlab Negative | DoubleVertical Positive | DoubleVertical Negative | Current implementation | Target behavior | Minecraft constraint | Planned approximation | Required automated tests | Required manual tests | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Copper oxidation | Cut copper, exposed, weathered, oxidized Slabs | Vanilla | Implemented | Implemented | Implemented | Implemented | Implemented | Only eligible copper halves roll on random ticks. A Double publishes successful transitions together. | Count each neighboring cell with unwaxed copper once. Two unwaxed halves contribute half each; a lone unwaxed half contributes one. Any younger copper in another cell stops this attempt. | Vanilla oxidation samples blocks and age relationships by cell, while two copper ages may share one cell. | Use the vanilla range, rolls and multiplier. Ignore the source cell and unloaded neighbors. Split the cell weight between stages when needed. | Every stage, shape, slot and axis; mixed neighbors, range 4/5, reload and one commit. Identical outcomes and RNG with matched seeds; independent transition rates within three standard errors of the difference. | Observe mixed copper and waxed controls while weathering. Wax and scrape a Double and inspect color and lighting after reload. | `In progress` — Windows gameplay and visual checks pending |
| Copper waxing | All four unwaxed cut-copper stages; honeycomb item | Vanilla | Implemented | Implemented | Implemented | Implemented | Implemented | The honeycomb uses the vanilla wax map on each eligible source stage. | Keep the stage, shape, slot and water. Sneaking targets the mining side; otherwise wax all eligible halves with one honeycomb and one wax event. | Item use selects one cell state, and vanilla block maps do not contain Double containers. | Use the component replacement batch and the existing item-use advancement check. | Every stage/shape/slot/axis; off-center and center hits; creative/survival item use; event/advancement once; partner unchanged. | Wax mixed-stage Doubles from each visible face and inspect particles/sound. | `In progress` — Windows gameplay and visual checks pending |
| Copper axe scraping and deoxidation | Waxed and oxidized cut-copper stages; axe | Vanilla | Implemented | Implemented | Implemented | Implemented | Implemented | Each eligible half independently loses its wax or goes back one oxidation stage. | Sneaking targets the mining side; otherwise apply the vanilla axe operation to all eligible halves. Respect the offhand shield and charge durability once. | One cell can expose both copper components to the same clicked face. | Commit one batch. Use the clicked eligible half for feedback, falling back to the other changed half. | All wax/stage transitions; every exposed face/slot/axis; durability, events, advancement, and partner preservation. | Scrape mixed wax/oxidation pairs and compare sequence and feedback with vanilla. | `In progress` — Windows gameplay and visual checks pending |
| Log, wood, stem, hypha, and bamboo stripping | All mapped unstripped pillar families | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | The vanilla stripping map supplies the stripped material for each mapped shape. | Sneaking strips only the mining target; otherwise strip every eligible half or apply its own copper axe operation. Retain the fixed grain direction and slot. | Item callbacks see the container, and corresponding stripped mappings must exist for every supported fixed-orientation shape. | Use the same axe transaction as copper, with one durability charge and one set of feedback. | Every wood/stem/hypha/bamboo family; all component slots and Double axes; already stripped/no mapping; durability/effects/loot exactly once; fixed direction before/after save/reload. | Strip mixed species and crimson/warped pairs from each exposed face; verify the intended fixed end/side textures. | `In progress` — Windows gameplay and visual checks pending |
| Leaf distance and persistent state | All ten leaf variants | Tested | Tested | Tested | Tested | Tested | Tested | Slab states carry per-half persistence and distance. A scheduled update propagates through overlapping faces, including adjacent vanilla leaves. Legacy halves with no placement history are persistent. | Each leaf component updates vanilla-equivalent environment-derived distance and retains player-placed persistence independently. | Neighbor updates target cells, and a log/leaf component may overlap only half the supporting projection. | Treat legacy halves of unknown origin as persistent. Count touching leaves in the same cell at +0 and across cells at +1. Persist `PERSISTENT`; reconstruct `DISTANCE` after placement/load through component contact graphs, treating full vanilla logs cell-wide and Slabee logs by projected contact. | Natural/player-placed leaves; distance 1-7; mixed components; X/Z paths; log removal/addition; save migration and reload. | Build asymmetric half-log canopies and inspect debug states and stability. | `In progress` — Lifecycle, reload and fire integration tested. Manual canopy checks pending |
| Leaf decay and component removal | All ten leaf variants | Tested | Tested | Tested | Tested | Tested | Tested | Only terminal natural halves qualify for random ticks. Before removal, the cell checks connected support within six steps and defers if a reachable cell is unavailable. A Double removes one or both qualifying halves in one write. | A nonpersistent component at terminal distance decays independently and singleizes its partner. Whether it emits loot is delegated to the separate required leaf-loot contract; lifecycle eligibility does not define loot probabilities. | Random ticks are cell-based, and two leaf components may be independently eligible in one cell. | Evaluate decay eligibility for both components from one snapshot at vanilla frequency, then commit qualifying removals atomically through their natural-decay `MutationCause`. Do not embed a second loot algorithm in the lifecycle implementation. | One/both components decay; persistent mix; every slot/axis; atomic removal; exact natural-decay cause forwarded to leaf loot; no duplicate invocation; save/unload. | Observe a mixed canopy decay and verify timing, remaining geometry, particles, and exactly one leaf-loot invocation per removed component. | `In progress` — Lifecycle, reload and fire integration tested. Manual canopy checks pending |
| Leaf loot parity | All ten leaf variants and their Slabee horizontal/vertical items | Tested | Tested | Tested | Tested | Tested | Tested | Player breaks and natural decay evaluate each removed leaf separately. | Shears or Silk Touch returns the matching half. Ordinary drops from two matching halves average one vanilla leaf. Creative and fire give no loot. | Different species and Fortune affect the source table. One table can return several stacks. | Evaluate each removed half's mapped table once with the original tool and independently keep each stack with 50% probability and its original count. | Fixed-seed GameTests compare against vanilla, including simultaneous stacks, mixed partners, both slots and axes, exact tool drops, and no-loot causes. Natural-decay tests check the loot sequence for two simultaneous removals. | Break oak, non-apple, azalea and mangrove halves with bare hand, Fortune, shears and Silk Touch. Check mixed Doubles and natural decay. | `In progress` — breaking, decay and fire suppression tested, manual checks pending |

### Ice, magma, soul sand, and bubbles

The owner accepted the A1 contact model on Purin. Production resolves the source
under each water column on both the client and the server.

- **Contact, not area.** A swimming entity (Player, Mob, Item) receives a source
  component's vanilla update at full strength whenever its horizontal footprint
  overlaps that component; the overlap area does not scale it. Touching an upward
  and a downward component applies both, so a Soul/Magma seam rises slowly as in
  vanilla.
- **One count per cell, as vanilla.** Within one tick, each water cell applies
  each direction at most once per entity, using the strongest touched component of
  that direction in the cell. Different cells count separately, as vanilla does for
  adjacent full-block columns: an entity straddling two same-direction cells gets
  two updates per tick, which speeds up the start but keeps the same cap. Two
  half-width soul columns offset by half a block therefore behave like a vanilla
  entity straddling two soul columns. (Owner decision 2026-12-12; this replaces
  the earlier once-per-height rule.)
- **Thickness sets strength.** A source component's strength comes from the
  contiguous same-material thickness directly below the column at that footprint:
  0.5 block gives half strength, 1.0 block or more gives full strength. A single
  horizontal Slab is half strength unless the matching material continues below it
  (for example a bottom soul Slab over a top soul Slab, or a horizontal soul/soul
  Double, is full). A covered component is not a source. A VerticalSlab is full
  height and therefore full strength over its half footprint. Half strength scales
  both the per-tick change and the vanilla cap, giving a slower column.
- **Boats choose one source, in vanilla order.** Vanilla overwrites the boat's
  surface direction for every touched surface column, so the last one processed
  wins: larger X, then larger Z, regardless of overlap area. Slabee follows the
  same order among the touched surface sources, including within one cell (the
  component on the larger-X, then larger-Z side). Parts of one component whose
  thickness differs count as separate sources in the same order. The event keeps
  vanilla timing, and the launch/sink result is scaled by the winning source's
  strength. A downward source still dismounts passengers. (Owner decision
  2026-12-12; this replaces the larger-share rule.)
- **Visuals.** Each active half emits bubbles in its own direction. Half-strength
  bubbles travel at half speed. An inactive half emits none.

| Feature | Target vanilla blocks | Horizontal Slab | Vertical Slab | DoubleSlab Positive | DoubleSlab Negative | DoubleVertical Positive | DoubleVertical Negative | Current implementation | Target behavior | Minecraft constraint | Planned approximation | Required automated tests | Required manual tests | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Ice slipperiness | Ice, packed ice, blue ice | Tested | Tested | Tested | Covered | Tested | Tested | Footprint tests cover all three ice variants. Living entities and items use the contacted component nearest their center. Boats keep the vanilla average, counting each contacted component as one block. | Slipperiness comes only from the component under the entity's support footprint. Horizontal Double normally exposes positive on top; vertical halves select by footprint. | Vanilla movement samples one block below an entity that can overlap both halves. | Sample support projection under the entity; for multi-half overlap use only the actually contacted component nearest the entity's center, matching vanilla's single supporting block (owner decision 2026-12-12). | Entity positions over center/edges; all ice variants and partner swaps; boats and living/items where relevant; horizontal buried ice regression. | Walk, sprint, jump, and boat across striped ice/non-ice Slabee tracks and compare with vanilla. | `In progress` — automated checks pass, Windows checks pending |
| Ice melting | Ice (not packed or blue ice) | Tested | Tested | Tested | Tested | Tested | Tested | Normal ice uses the vanilla block-light threshold. A single cell update preserves the surviving half and schedules the resulting water tick. | Each exposed normal-ice component uses vanilla light/random-tick melt rules. If one melts, a waterloggable partner singleizes with `WATERLOGGED=true`; a non-waterloggable partner remains dry and no water is created. If the entire cell's ice melts, normal dimensions create source water and ultrawarm dimensions create air. | Vanilla melting may replace the whole cell with water; a partner can remain in that cell, and Double water history is not restored. | Apply the approved deterministic cell rule. Never push melt water into an adjacent cell. Packed and blue ice never enter this path. | Light threshold; normal/ultrawarm dimensions; source and neighbor fluid ticks; every slot/axis; partner waterloggable/nonwaterloggable; both components melting; packed/blue non-melt; reload. | Validate flow and partner state in controlled mixed-ice setups against the approved approximation. | `In progress` — automated checks pass, Windows checks pending |
| Magma hot-floor damage | Magma block | Tested | Tested | Tested | Covered | Tested | Tested | The exposed collision faces under the entity select a single vanilla-strength hot-floor hit with the usual exemptions. | Damage applies only while the magma component is the contacted support component nearest the entity's center, with vanilla exemptions. | Entity boxes can span both components and vanilla invokes one block callback. | Resolve contacted top-face regions and apply at most one vanilla-strength damage event per cell callback. | Living/nonliving; crouching, frost walker, immunity/bypass; edge/center positions; all slots/axes; no double damage. | Walk and crouch across mixed magma tracks; verify damage cadence and particles/sounds. | `In progress` — automated checks pass, Windows checks pending |
| Magma bubble source | Magma block; water/bubble column | Tested | Tested | Tested | Covered | Tested | Tested | Production uses the exposed source and local thickness. Vanilla propagates the column above the changed base. | Apply the downward update once per touched water cell at the strongest contacted thickness for that direction. Boats use the last touched surface source. | Water stores one DRAG flag for the cell. A mixed column needs two local directions. | Derive force and particle tracks from component state. Reuse the vanilla boat timer and scale its impulse by the winning thickness. | Single and paired vanilla travel controls, caps, offset cells, mixed contacts, partial thickness, both axes, boat order and dismount, bounded source changes, chunk reload and prediction. | Compare swimming, left/right particles and boat launches at seams with vanilla on the production client. | `In progress` — A1 accepted, production implemented, production-client smoke check pending |
| Soul-sand slowdown and collision | Soul sand | Tested | Tested | Tested | Covered | Tested | Tested | Placement and movement use the combined collision shapes. The strongest slowdown among touching top faces applies once. | Slowdown and lowered support surface apply only to the contacted soul-sand component. | Wide entities can contact both halves; collision is combined for one block. | Compose collision from both components and derive velocity from actual support contacts, using only the contacted component nearest the entity's center when several equal-height faces touch the feet. | Collision heights; entity positions/widths; all slots/axes; mixed path/soul pairs; boats/items/living. | Walk and jump across seams and compare speed/height with vanilla soul sand. | `In progress` — automated checks pass, Windows checks pending |
| Soul Speed | Soul sand and soul soil; enchantment | Tested | Tested | Tested | Covered | Tested | Tested | One contact condition selects sand and soil for the vanilla speed, movement efficiency, boot wear, particles and sound effects. Crossing a seam updates the boots within the same cell. | Soul Speed activates only when the contacted support component nearest the entity's center is soul sand or soul soil, and uses vanilla level effects and durability chance. | Enchantment effect conditions operate on cell block/NBT and may not express entity-position component selection reliably. | Prefer a tested component-aware predicate/injection with the smallest data override; fix IDs only as part of the feature PR. | Levels 1-3; soul sand/soil; every slot/axis and center; mixed partner; speed, particles, and boot durability. | Run timed tracks for singles and mixed Doubles and compare with vanilla. | `In progress` — automated checks pass, Windows checks pending |
| Soul-sand bubble source | Soul sand; water/bubble column | Tested | Tested | Tested | Covered | Tested | Tested | Production uses the exposed source and local thickness. Vanilla propagates the column above the changed base. | Apply the upward update once per touched water cell at the strongest contacted thickness for that direction. Boats use the last touched surface source. | Water stores one DRAG flag for the cell. A mixed column needs two local directions. | Derive force and particle tracks from component state. Reuse the vanilla boat timer and scale its impulse by the winning thickness. | Single and paired vanilla travel controls, caps, offset cells, mixed contacts, partial thickness, both axes, boat order and dismount, bounded source changes, chunk reload and prediction. | Compare swimming, left/right particles and boat launches at seams with vanilla on the production client. | `In progress` — A1 accepted, production implemented, production-client smoke check pending |

### Mud and other required source behavior

| Feature | Target vanilla blocks | Horizontal Slab | Vertical Slab | DoubleSlab Positive | DoubleSlab Negative | DoubleVertical Positive | DoubleVertical Negative | Current implementation | Target behavior | Minecraft constraint | Planned approximation | Required automated tests | Required manual tests | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Mud height, collision, and entity contact | Mud | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Mud has a 2/16 inset on each exposed top. The model, outline and landing surface compose with the partner. Snow rests on the highest supporting surface. | Each mud component exposes vanilla-relative lowered collision/support geometry, composes correctly in Doubles, and affects entities only on its footprint. | Vanilla mud is a lowered full-cell surface; half shapes need a consistent scaled/offset interpretation. | Apply the source height reduction to the component's exposed top, union partner geometry, and use projected entity support. | Collision/outline/support for all orientations; path/soul/mud mixed pairs; snow placement; entities of several widths; suffocation/spawn checks. | Walk, jump, place snow, and inspect selection boxes over mixed mud pairs. | `In progress` — GameTests implemented, Purin check pending |
| Mycelium and podzol spread/survival/snow | Mycelium, podzol, dirt | Verified | Verified | Verified | Verified | Verified | Verified | Stage 7 SoilGameTests cover mycelium survival/spread, podzol, snowy state, mixed beds and reload. Stage 14 checks that selecting either beside moss does not spend bone meal. | Reproduce source-specific survival, spread eligibility, and snow appearance per exposed component; do not incorrectly grant grass-only bone meal behavior. | Random ticks and snowy state are cell-level callbacks. | Reuse the grass component scheduler and environment-state calculation with source-specific strategy rules. | Light/fluid/snow; dirt targets; grass/mycelium competition; all slots/axes; deterministic random ticks; reload. | Observe mixed biome/soil plots and confirm textures and spread boundaries. | `In progress` — automated coverage verified, Purin check pending |
| Nylium decay and bone meal | Crimson nylium, warped nylium, netherrack | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Both colors use footprint-aware decay, including transparent partners, and vanilla bone meal features. Crimson roots, warped roots and Nether sprouts stay in the cell above a single bottom nylium slab and appear half a block lower. Fungi and twisting vines require a touching floor. A bottom slab can still seed vegetation on neighboring valid beds. | Each exposed nylium component decays to matching netherrack under vanilla invalid-cover conditions and grows the correct Nether vegetation when fertilized. | Vegetation and features occupy whole cells; dimension/registry feature lookup is cell-based. | Component-local decay; selected-component bone meal with cell-wide feature placement and destination de-duplication. | Both variants; cover/light conditions; all slots/axes; bone meal feature selection; blocked destinations; partner/reload. | Compare crimson/warped results in Nether test plots and mixed Doubles. | `In progress` — GameTests implemented, Purin check pending |
| Moss and rooted-dirt bone meal | Moss block, rooted dirt | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Moss uses the vanilla vegetation patch and converts one exposed half per sampled position. Hanging roots need an exposed underside and air below. A single bottom moss slab lowers grass, supported flowers, crimson and warped roots and Nether sprouts by half a block, including selection and contact. Azaleas and fungi cannot grow across the gap above a bottom slab. Other bed orientations keep the ordinary height for all plants. | Selected moss uses vanilla-style spreading/vegetation; selected rooted dirt produces hanging roots only when its required exposed face and destination are valid. | Generated blocks occupy cells, and a destination can be shared by both components. | Use hit-selected source and exposed-face projection; perform vanilla whole-cell destination placement once. | Valid/blocked faces; every slot/axis; moss conversion radius; rooted dirt below target; consumption/events; partner preservation. | Compare feature density and hanging-root placement with vanilla. | `In progress` — GameTests implemented, Purin check pending |

**【所有者決定・2026-12-13】植物とハーフの隙間。** 下付きハーフでは、既存の半マス下げに対応する草花・根・スプラウト・耕地の作物を植えられる。対応していない植物は、隙間を残して手置き・生成・結実させない。上付きハーフの下面から離れた垂れ根やしだれツタも生やさない。普通のツタは、天井を上付きハーフに替えると天井から外れ、横に支えがあれば壁に残る。接している相方や周囲のバニラの植生は従来どおり。ツタ・垂れ根を実際の面にくっつけること、苗木・ツツジ・キノコなどを天面に載せて成長させることは将来の課題とする。

## Additional mapped-block parity checklist

These rows come from the current 265 mappings and complement the core inventory
above. Their beta.4 disposition follows the scope classification and the owner
guide. Small static-setting corrections may
join the closest feature PR; any behavior needing substantial new machinery must
receive its own PR or an explicit scope decision.

The owner has classified every additional row. `Status` records current readiness;
existing implementation evidence remains in `Current implementation`. Required and
Planned rows must become `Complete`, while Deferred rows remain `Deferred` and
receive future-work documentation only.

| Feature | Target vanilla blocks | Horizontal Slab | Vertical Slab | DoubleSlab Positive | DoubleSlab Negative | DoubleVertical Positive | DoubleVertical Negative | Current implementation | Target behavior | Minecraft constraint | Planned approximation | Required automated tests | Required manual tests | Status |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| Hoe, water-bottle, and mud-to-clay transformations | Grass/dirt/coarse/rooted dirt, mud, clay | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Tilling and crops are covered under Farmland halves in Stage 14. Vanilla water bottles and dispensers pour onto one selected soil half. A valid stalactite drains the mud underside over its ceiling. | Apply each vanilla transformation to the selected component and preserve its partner. | Water bottles and dripstone inspect whole cells or support chains. | Keep vanilla item exchange, drip chance, tip/chain and dimension checks. Commit the component once. | Bottle tag, invalid face and potion, dispenser hit and fallback, slots/axes, waterlogging, events, tip/ceiling and dimension. | Compare bottle feedback and clay formation on a mixed mud bed with vanilla. | `In progress` — GameTests implemented, Purin check pending |
| Soul-fire base behavior | Soul sand and soul soil families | Upper face | Contacted | Upper face | Covered | Contacted | Contacted | Placement and survival select Soul Fire from the same exposed materials, including mixed vertical bases. | Owner-approved: a horizontal single uses its exposed top; a horizontal Double uses only the positive upper component; vertical singles/Doubles use the contacted component. When one fire cell contacts normal and Soul components, Soul Fire wins. The partner is unchanged and vanilla ignition/extinguishing rules are retained where possible. | Fire type is one state for the whole fire cell, even when it contacts two different components. | Project the fire contact onto components and apply the approved Soul-priority rule. Do not infer eligibility from a covered horizontal negative component. | Soul sand and soul soil; every shape/slot/axis/contact face; mixed Soul/normal contact with Soul priority; covered negative regression; portal/lava/player ignition; extinguishing; transaction notifications once; partner unchanged. | Ignite mixed bases from several positions and inspect type, placement, persistence, and extinguishing against vanilla. | `In progress` — Stage 10b implemented, manual checks pending |
| Pumpkin carving — **Deferred / post-gate stretch candidate** | Pumpkin | None | None | None | None | None | None | Ordinary Pumpkin Slabs remain; carved slab registrations are commented out. | No beta.4 Required or normal Planned implementation. Reconsider only after all release-gate work is complete and a new owner approval is recorded. | The matching carved Slab/VerticalSlab result is not registered and facing needs persisted component state. | Do not make carving a dependency of persistence or Pumpkin Slab maintenance. Document the known omission in release notes. | None for the normal beta.4 gate; retain future test notes for every face/slot/axis, facing, drops, durability, mixed partner, and reload. | Verify ordinary Pumpkin Slabs still work and carving remains intentionally unsupported. | `Deferred` |
| Huge mushroom directional faces and textures | Brown mushroom block, red mushroom block, mushroom stem | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Six world-direction flags on each half. Double slots save and sync these flags in v1. Old saves default to all outside. | Owner decision 2026-12-13. Clear a face only when the same material covers that entire face. Check the two sides independently. Removal preserves its history. | A full block and a bottom slab can cover different fractions of each other's faces. A Double can contribute one or both matching halves. | Reuse four vanilla sprites. Crop each directional face to its occupied band and keep the full square on the inset plane. | GameTests for generated caps/stems, placement and neighbor changes, every slot, partner removal, legacy and v1 data, real chunk reloads and both packet paths. The devclient compares baked geometry, sprites and UVs with vanilla. | Inspect both sides after removing red/red and red/stem partners on Purin. Compare the saved world on re-entry and from a second LAN client. | `In progress` — owner rendering and multiplayer checks pending (step 7). |
| Mangrove-root waterlogging — **Required** | Mangrove roots | Verified | Verified | No historical state | No historical state | No historical state | No historical state | MangroveRootGameTests verify source/flow placement, scheduled water updates, displacement through all slots and axes, and wet single/dry pair chunk reload. | Singles follow normal Slab waterlogging. Doubles hold no per-component water history, and combining expels water according to the virtual-component fluid policy. | Only one cell `FluidState` exists. | Use the common waterlogging contract and GameTest-fixed combine/remove results; do not restore expelled water. | Placement in source/flowing water; combine and singleize; neighbor fluid ticks; every slot/axis; save/reload. | Inspect water flow, sounds, and rendering around root slabs and mixed Doubles. | `In progress` — verified by GameTests, Purin check pending |
| Non-log pillar orientation — **Deferred** | Basalt, purpur/quartz pillars, bone block, other non-log pillars | Fixed/default orientation | Fixed/default orientation | Fixed/default orientation | Fixed/default orientation | Fixed/default orientation | Fixed/default orientation | Source `AXIS` is not persisted. The fixed log contract is tracked separately in the required core row. | No beta.4 axis parity implementation. Keep current fixed/default orientation and document future BlockState/model work. | Selectable orientation needs component-owned state, model variants, persistence, and migration. | Do not add non-log pillar `AXIS` in beta.4. | No release-blocking tests beyond preventing accidental partial migration; retain a future all-axis matrix. | Verify beta.4 does not silently add inconsistent axis behavior. | `Deferred` |
| Hay fall-damage reduction — **Planned** | Hay bale | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | The vanilla landing callback applies its 0.2 multiplier once on the selected supporting hay half. | Landing on an exposed hay component applies the vanilla fall-damage reduction once; landing only on a non-hay partner does not. | Fall callbacks are cell-based and an entity footprint can span both halves. | Project the landing footprint to contacted components and apply at most one vanilla-strength hay reduction. | Every shape/slot/axis; hay/non-hay pairs; boundary and wide entities; no double application. | Compare calibrated falls onto vanilla hay, hay Singles, and mixed Doubles. | `In progress` — GameTests implemented, Purin check pending |
| Wool vibration occlusion — **Deferred** | All 16 wool colors | Settings/tags; verify | Settings/tags; verify | None | None | None | None | Wool shape settings exist, but component-aware vibration paths were not found. | No beta.4 component-aware vibration implementation. Existing behavior must not be represented as parity. | Vibration occlusion checks block states and rays through cells, not virtual components. | Document the gap for future geometry-aware vibration work. | No release-blocking implementation tests; retain future ray cases through wool/empty halves and both axes. | Verify release notes describe the limitation if observable. | `Deferred` |
| Special non-leaf loot, experience, and guarded interaction — **Planned** | See the material audit below | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Source loot uses the removed half, tool, breaker and explosion radius. Each eligible sculk half has an independent 50% chance of vanilla XP. Gilded blackstone uses the vanilla guarded tag and the existing per-break piglin hook. | See the owner-approved exceptions below. | Explosions start with the container's block entity. | Evaluate its two normalized states before removal. | Fixed-seed source comparisons, Fortune 0–III, Silk Touch, explosions, creative, every slot, XP and piglin anger. | Check enchanted tools near a piglin and collect sculk XP. | `In progress` — Purin check pending. |
| Sculk safety near a catalyst; full catalyst behavior deferred | Sculk (the baseline has no Slabee Sculk Catalyst mapping) | Tested | Tested | Tested | Tested | Tested | Tested | GameTests cover a vanilla catalyst beside placed Sculk Singles and mixed Doubles, through mob deaths, mining and two chunk reloads. | Owner-approved beta.4 scope is stability only: placement, breaking, save/reload, and nearby mob deaths must not crash, lose block entities, duplicate experience, or corrupt the world. Full propagation, charge, bloom, and component conversion are future work. | Vanilla catalyst events and experience handling are cell/Block-Entity based even though the mapped Slabee target has no catalyst Block Entity. | Do not implement propagation/bloom parity. Test current mapped Sculk components around a vanilla catalyst and guard only verified crash, corruption, loss, or duplication paths. | Every shape/slot/axis placement and break; save/reload; mob death near vanilla catalyst; no crash, orphan/lost Block Entity, duplicate XP, component loss, or region corruption. | Repeat mob deaths and reloads around mixed Sculk Doubles; inspect XP counts, logs, and world integrity. | `In progress` — automated safety checks pass; Purin checks pending |
| Static light, transparency, friction, and material settings — **Required** | All 266 source families | Audited | Audited | Derived | Derived | Derived | Derived | GameTests compare 532 registered forms with their sources for luminance, opacity, slipperiness, hardness, blast resistance, sound, tool requirement, fire rates, lava ignition, mining/tier, wool, soul-speed and guarded tags. | A Double derives light and collision from its occupied halves. | Sky light and face culling depend on shape. | Preserve vanilla slab strength, the low path/farmland profile, tinted half-face occlusion, and the vanilla reinforced-deepslate profile (no tool requirement, no drops). Functional tags such as logs are resolved by their component features. | Exhaustive material comparison plus clear/tinted skylight, mixed light, slipperiness and inner-face tests. | Inspect mixed glass, glowstone, ice and soul sand on Purin. | `In progress` — automated checks passed, Purin check pending. |
| Decorative source particles — **Planned** | Crying obsidian, wet sponge, mycelium, ten leaf species and nineteen falling materials | Implemented | Implemented | Implemented | Implemented | Implemented | Implemented | Display ticks sample vanilla tear, drip, spore, cherry petal and falling-dust chances. Rain and support are checked at the source. | Emit from the exposed area of the matching half. | A partially covered face can still have exposed points. | Sample a face once, clip to the slot and reject points covered by the partner or the neighbor's collision shape. | Deterministic family, face, slot, rain and partial-coverage tests. | Compare natural rates on Purin. The `particles` runScene fixture increases display samples for still images. | `In progress` — automated and scene checks passed, Purin check pending. |

**Stage 14 material loot audit.** Compared the 266 mapped originals against the Minecraft 1.21.1 block loot tables, including the absence of a bedrock table.

| Source families | Count | Result per removed half |
| --- | ---: | --- |
| Ordinary self drops, including tinted glass | 211 | Own horizontal or vertical half. Vanilla horizontal slabs retain their tables. |
| Glowstone, melon, gilded blackstone, gravel, clay, brown/red mushroom blocks | 7 | Silk gives the half. Otherwise evaluate the source table once, then independently keep each resulting stack with probability ½ and its original count. |
| Glass and 16 stained colors, ice, packed ice, blue ice, mushroom stem, sculk | 22 | Require Silk Touch for the item. Sculk also uses the vanilla XP conditions with a half chance. |
| Stone, deepslate, grass, mycelium, podzol, both nyliums, five live coral blocks | 12 | Own half with ordinary harvestable tools or Silk Touch. |
| Dirt path and farmland | 2 | Dirt half of the same orientation, including with Silk Touch. |
| Leaf species | 10 | Stage 12 B3, including the shears exception. |
| Bedrock | 1 | Unbreakable in survival, no loot table. |
| Reinforced deepslate | 1 | No loot, even with Silk Touch, and no tool requirement, matching vanilla. Owner decision 2026-12-13. Creative players can still craft and place the halves. |

## Cross-cutting acceptance matrix

Every behavior PR must cover the dimensions below. Tests may use parameterized
fixtures rather than duplicate structures.

| Dimension | Required cases |
| --- | --- |
| Shape | Horizontal bottom and top Slab; Vertical east, west, south, and north; horizontal Double; vertical Double X and Z. |
| Slot | Positive and negative, with material order swapped. |
| Partner | Same material, inert solid, behaviorally opposite material, transparent/non-opaque material, and a stateful material where relevant. |
| Surface | Fully exposed, fully covered by partner, partially supported by Slabee, supported by a normal full block, and boundary contact. |
| Fluid | Dry, source water, flowing water, waterlogged single, combine while waterlogged, and remove after water was expelled. |
| Timing | Immediate callback, neighbor update, scheduled tick, random tick, chunk unload before execution, and save/reload after execution. |
| Player/entity | Survival and creative item use; centered and boundary hit; narrow and wide entities; applicable enchantments and exemptions. |
| Persistence | Current unversioned NBT, beta.4 versioned NBT, invalid/missing per-component data, client synchronization, and singleization after reload. |
| Removal result | Double removal returns a remaining single; normal single removal returns air; waterlogged single removal restores its held fluid; no path leaves a Double container or block entity. |
| Mutation cause | Survival and creative player breaks, natural disappearance, combustion, and falling transfer select the correct loot/effect policy without duplicate drops, sounds, particles, or game events. |
| Piston safety | Audit Minecraft 1.21.1 `PistonBehavior` and Block Entity handling for horizontal/vertical Singles, DoubleSlab, and both DoubleVertical axes; verify cell-level push/retract/refusal without component loss, duplication, Block Entity loss, NBT corruption, or client/server divergence. Component-only movement is not a beta.4 case. Automated coverage is recorded in Stage 14 A2; LAN visual checks remain pending. |
| Transaction effects | Dirty/listener/neighbor work exactly once per transaction; loot, game effects, and component-specific outcomes exactly once per affected component. |

## Persistence design gate

Component-state persistence is an architectural prerequisite, even though its full
implementation belongs to Stage 6. Stage 1 must run a small Minecraft 1.21.1 API
spike that proves the accepted B2 Decision. Its readiness is `Pending feasibility
spike`, not `Blocked by design decision`:

- an additive versioned schema using validated `NbtHelper.fromBlockState` and
  `NbtHelper.toBlockState`, including registry lookup, malformed-data, and round-trip
  behavior;
- validation of the registry ID and the expected horizontal or vertical slab class,
  including slabs from other mods;
- a filter that writes only component-owned properties, never treating slot-derived
  `TYPE`/`FACING` or environment-derived `SNOWY`/leaf `DISTANCE` as authoritative;
- explicit container persistence for DoubleVertical `AXIS`;
- legacy block-ID NBT compatibility; known-block property errors use that block's
  default, while invalid/removed/unsupported IDs lose only that component, yielding
  a valid Single partner or air when neither restores;
- rate-limited diagnostics; and
- the new schema, diagnostics, fixtures, and ownership rules that Stage 6 will
  implement completely.

Stages 4 through 13 may prepare unrelated tests or scaffolding, but no
persistence-dependent implementation in those stages may begin until this
B2 spike review passes. This is an implementation-order dependency on an approved
gate, not an unanswered design decision. The spike is not the Stage 6 implementation.

## Progress log

- 2026-10-25: Merged #58 (GameTest foundation and baseline regression tests),
  #59 (scene capture and screenshot comparison, an informal precursor to the B4
  procedure), and the rendering stack #60–#64. Doubles now bake solid/cutout halves
  into chunk meshes instead of using a Block Entity Renderer. On Apple M3, 10,000
  Slabee Doubles went from about 18.0 ms to 3.9 ms per frame (vanilla 3.8 ms).
  Crack overlays and Sodium 0.8.13 were checked before adoption. The owner adopted
  this as an explicit exception to the "large rendering-system redesign" out-of-scope
  item; see the owner guide.
- Stage 1 remaining: the B2 persistence spike PR and the formal B4 performance
  procedure (fixed controls, repetitions, JFR, versioned thresholds). Stage 2 follows.
- 2026-10-25: Opened the B2 persistence spike PR (`spike/b2-persistence`). The
  codec lives in the gametest source set only (`gametest/persistence`), so the
  shipped jar and Block Entities are unchanged apart from two read-only
  `ModBlockMap` lookups. Findings to carry into Stage 6:
  - `NbtHelper.toBlockState` silently returns air for unknown IDs and only logs bad
    property values, so the codec validates the ID, `BlockTriple` family, and each
    property before calling it; `Identifier.tryParse` avoids the exception on bad IDs.
  - The schema is additive: legacy `positive_slab.id`/`negative_slab.id`/`axis` stay
    and the current Block Entity reads the new format unchanged; a future
    `version` falls back to those legacy fields.
  - Besides `TYPE`/`FACING`/`SNOWY`/`DISTANCE`, the filter also drops
    `WATERLOGGED` and `is_double` as container-owned. No current Slabee half owns a
    property, so ownership was proven with vanilla leaves (`PERSISTENT`) through a
    test-only catalog.
  - Legacy reads now lose an invalid ID instead of substituting the default half;
    the `dirt_path_slab` → `dirt_slab` rule stays outside the codec.
  - Stage 1 then has only the B4 baseline PR left once the spike review passes.
- 2026-11-30: The B2 spike review passed and #66 was merged (41 GameTests pass on
  the Mac and in CI). The persistence design gate is open, so Stage 6 may start once
  its earlier stages allow. Stage 1 now has only the B4 performance baseline PR left.
- 2026-11-30: The B4 procedure v1 was piloted overnight on the owner's Mac (idle,
  render, save/reload; 5 trials each, 0 failures) and its thresholds were versioned
  in `docs/perf/b4-thresholds-v1.json`. 10,000 Slabee Doubles cost about 0.8 ms of
  idle MSPT, almost all from always-ticking Block Entities (#38); vanilla and Single
  Slab controls cost nothing measurable. Rendering is within 0.1 ms of vanilla at
  p50, and save/reload has no state mismatches. Stage 1 is complete; Stage 2
  (development version) is next.
- 2026-11-30: Stage 2. The owner chose `mod_version=1.0.0-beta.4` with a
  `dev_build=true` flag in `gradle.properties` that only appends `-dev` to the jar
  file names (`Slabee-1.0.0-beta.4+1.21.1-dev.jar`); the version inside
  `fabric.mod.json` stays `1.0.0-beta.4`. Set `dev_build=false` only for the
  release build. No dependency or Minecraft version changed. Stage 3 is next.
- 2026-11-30: Stage 3. Added the read-only component API in
  `com.forestotzka.yurufu.slabee.component`: `ComponentLookup.resolve` returns an
  immutable `ComponentContainer` with one `SINGLE` or two `POSITIVE`/`NEGATIVE`
  `ComponentRef`s (position, `ContainerKind`, location, axis, occupied side,
  normalized single-block state, mapped source block, slot box), plus
  `PropertyOwnership` (same split as the B2 filter) and selection by hit, point, and
  entity position. Adopted rules, fixed by `ComponentRefGameTests` (15 tests, 56
  total pass):
  - Double contents are read through `getBlockEntityRenderData`, so lookup never
    touches the Block Entity directly, works during chunk building, and does not
    mark anything dirty. The outer `AXIS` wins over the Block Entity's axis.
  - Double contents get slot-derived `TYPE`/`FACING` and `WATERLOGGED=false`,
    `is_double=false`; a single keeps its cell state, including `WATERLOGGED`.
  - Hit selection insets the hit point by 1e-4 against the clicked face, then uses
    `> 0.5` along the container axis; an exact center-line hit on a side face is
    `NEGATIVE`, matching the existing `isPositiveSide` and placement checks. Points
    outside the cell go to the nearer slot (feet on top of a horizontal Double are
    `POSITIVE`). A single always selects `SINGLE`.
  - Not treated as components (empty result): vanilla `TYPE=DOUBLE`, a vertical
    `is_double=true`, a Double without readable Block Entity data, and a Double whose
    stored half is from the wrong shape family. Repair stays in Stage 6.
  - The existing negative-slot `dirt_path_slab` → `dirt_slab` rule is unchanged.
  No gameplay code was changed; existing call sites move to the API in the stages
  that rewrite them (the player break path in Stage 4). Stage 4 is next.
- 2026-12-01: Stage 4, first PR (4a). Added the removal primitive in
  `com.forestotzka.yurufu.slabee.component`: `ComponentMutations.removeComponent`
  and `removeAll`, `MutationCause` (survival break, creative break, natural,
  combustion, falling transfer), and `MutationResult` (`SINGLEIZED`, `CELL_CLEARED`,
  `FLUID_RESTORED`, `NO_CHANGE`, with removed/remaining refs, final state, and
  drops). Nothing calls it yet; 4b routes the player break path through it.
  Adopted rules, fixed by `ComponentRemovalGameTests` (11 tests, 67 total pass):
  - One `setBlockState(NOTIFY_ALL)` per transaction. It also removes the Double
    Block Entity, so no outcome leaves a Double container or Block Entity, including
    after chunk save/reload.
  - The remaining half takes its former slot's `TYPE`/`FACING` and is never
    waterlogged. Environment state is recalculated with `Block.postProcessState`;
    for example `SNOWY` follows the block above.
  - A single becomes air, or the held water source if waterlogged.
  - A stale ref (the cell changed since lookup) returns `NO_CHANGE` with no write,
    drops, or effects.
  - Effects are emitted once per removed component, after the write. Survival:
    loot, XP hook, break particles/sound (world event 2001), and `BLOCK_DESTROY`.
    Creative: the same without loot. Natural, combustion, and falling transfer: no
    loot or effects; source-specific loot such as leaf decay stays with its caller.
  - Drops spawn inside the removed slot; a single drops like vanilla.
  - The tests count drops and `BLOCK_DESTROY` events exactly. World event 2001 is
    not counted directly, because it only reaches players.
  - Player-level work stays in 4b: stats, tool durability, exhaustion, and piglin
    anger. 4b also decides whether a same-material full break keeps one combined
    2001 event or uses one per component.
  - Found while planning: the server reads the client-written static
    `LookingPositionTracker` to pick the broken half. A dedicated server always
    breaks the negative half, and on a LAN world the host's view decides for
    everyone. This has not been reproduced on a real server yet. 4b selects the half
    from a server-side raycast. `ShovelItemMixin` has the same problem and moves to
    Stage 7.
- 2026-12-01: Stage 4, second PR (4b). The player break path now goes through
  the primitive: `BreakBlockHandler` calls `component.PlayerBreaks`, and the old
  hand-written drop, effect, and singleization code is gone. Stage 4 is complete;
  Stage 5 is next. Adopted rules, fixed by `HalfBreakGameTests` (rewritten) and
  `PlayerBreakGameTests` (72 tests pass):
  - The broken half is chosen from the player's eye position and look direction
    (`component.BreakTargeting`): the look ray against the full cell, then
    `selectByHit`; if the ray misses, the half nearer the eye. Server, client
    prediction, and sneak mining speed all use it, so they agree. The server no
    longer reads `LookingPositionTracker` for breaking, which fixes the dedicated
    server and LAN bug found in 4a. The tracker stays only for the client outline
    (`WorldRendererMixin`) and `ShovelItemMixin` (Stage 7).
  - The client prediction shows `ComponentMutations.stateAfterRemoval`, the same
    state the server writes.
  - Survival: drops and `Stats.MINED` count only components the tool can harvest
    (`MutationCause.dropsLootFor`, vanilla's `canHarvest` rule, judged with the
    tool before durability loss). Approved policy change: breaking stone halves by
    hand no longer drops them, matching vanilla.
  - Tool durability (`postMine` with the hardest removed state) and exhaustion
    (0.005) apply once per break action, as for one vanilla block. Previously
    both were skipped.
  - Piglins get angry when a removed half is guarded by piglins, also in creative.
    Previously skipped. Not covered by a GameTest.
  - A same-material full break plays one combined world event 2001 (vanilla
    double slab state), so the sound does not stack. Mixed materials play one per
    half. `BLOCK_DESTROY` is still emitted once per half.
  - Test note: `TestContext.createMockCreativeServerPlayerInWorld` players always
    report `isCreative()`; `PlayerBreakGameTests` connects its own survival player.
- 2026-12-08: Stage 5. Added `ComponentMutations.replaceComponent` for Singles
  and Double slots, and `replaceComponents` for an atomic batch in one cell.
  Grass, sponge, copper, coral, concrete powder, and log transitions use the
  same operation in the tests. Stage 6 (persistence and migration) is next.
  - A material change carries compatible component-owned properties forward.
    An explicit state of the same half can change them. The slot supplies geometry,
    a Single keeps its water, and only changed halves acquire new state.
  - Both Double states and their outer summary are ready before listeners or
    neighbors run. One dirty mark and one update reach clients even when only
    the contents changed. Update packets and initial chunk data carry both
    render states. Disk NBT keeps the legacy layout.
  - Invalid batches and rejected writes leave the cell intact. `REPLACED` lists
    the changed halves in slot order. Each emits one `BLOCK_CHANGE`. Item sounds
    and durability stay with the interaction.
  - Blocked paths use a vanilla scheduled tick. It checks the current cover and
    materials and reverts all obstructed paths together. An existing later bubble
    tick cannot delay the check. The Block Entity ticker only handles initialization.
  - 82 GameTests pass, including notification-time reads, rejected writes, light
    propagation, packet-to-render-data checks, and path reversion after a chunk
    unload and reload. For a visual check, cover two vertical paths, then repeat
    with a cover over only one side and inspect the partner and the raised surface.
- 2026-12-08: Stage 6. Both Double containers now save component-owned BlockState
  properties with the B2 version 1 codec. They still write the beta.3 IDs, horizontal
  facings, and vertical axis. Unknown versions read the legacy IDs. Stage 7 is next.
  - A valid unversioned vertical axis repairs the outer state. Versioned cells
    take their axis from the outer state. Slots supply geometry, and the server
    recalculates environment properties after loading. Update packets and initial
    chunk data use the same component format and include those render properties.
  - Registered slabs from other mods restore under the same shape rule as beta.3,
    including blocks outside `BlockTriple`. An unsupported block is one that
    cannot represent a half in the saved container.
  - Only explicit slot data can trigger recovery. An invalid half leaves its
    partner as a Single; two invalid halves yield air. Pending reads retain their
    original input until the server can commit. Changes to the outer block and
    reads of neighboring cells wait for a block-ticking chunk. A format-only
    migration uses the next ordinary save. An unchanged outer block needs no
    neighbor notification. The initialization ticker has been removed.
  - 94 GameTests pass. A beta.3 cell on a chunk edge loads without waking its
    neighbor. A registered foreign slab survives stacking, reload and a sneak
    break of its partner. Fixed beta.3 and version 1 fixtures cover both containers.
    Tests also cover command and structure placement, notification-time reads,
    rejected repairs, and a component-owned property across two real chunk
    unloads, first as a Double and then as a Single. Packet and initial chunk
    snapshots are decoded into fresh render data. For a visual check, open a
    copy of a beta.3 world and compare both halves before and after re-entry.
- 2026-12-08: Stage 7. Grass and mycelium halves now survive, turn to dirt and
  spread between ordinary blocks, Singles and mixed Doubles. The outer state
  marks only grass- or mycelium-bearing Doubles for random ticks. Both halves
  share four position samples. A separate seeded draw breaks ties without
  advancing the vanilla sampler. Older grass Doubles acquire the tick marker
  on load without notifying neighboring blocks. Podzol only responds to snow.
  - Snow updates reach Double render data through the existing component packet.
    Snow layers test the combined supporting face. Shovels use the actual item
    hit, and scheduled path ticks recheck each projected obstruction. Bone meal
    grows biome vegetation over exposed grass through the item and dispenser.
  - 105 GameTests pass. Seeded tests cover spread attempts, unloaded chunk edges, vegetation,
    tool feedback, projected surfaces and natural changes across a chunk reload.
    All six rows await the Windows manual checks.
- 2026-12-08: Stage 8. Single and Double sponge halves absorb from exposed
  water contacts. Each half has its own six-step, 64-water budget. Overlapping
  searches share one removal per water cell and one absorption sound. Wet
  sponges placed in ultrawarm dimensions dry with one cell-wide steam effect.
  - Living coral halves share the water-contact check. Doubles use a separate
    vanilla block tick for coral so an earlier path or bubble tick cannot
    shorten the 60–99 tick delay. The chunk saves that reservation. Loading an
    existing Double does not start an absorption, drying or death check.
  - 118 GameTests pass. They compare the drained cells with a vanilla sponge, check submerged
    plants and drops, exercise mixed partners and both dimensions, and reload
    scheduled and inactive cells after an actual chunk unload. All three rows
    await Windows manual checks.
- 2026-12-08: Horizontal stacking requires both blocks to be `SlabBlock`s in the
  `minecraft:slabs` block tag. Any other pair uses vanilla placement, so an
  untagged slab stays in place. 122 GameTests pass.
- 2026-12-08: Sneak mining shows cracks and plays the hit sound on the targeted
  half. Observers use the server's target and the vanilla mining stages, so two
  players can show different stages on opposite halves. Connections without the
  overlay channel keep whole-cell cracks. 127 GameTests pass. Windows visual
  and sound checks, including Sodium and multiplayer, are pending.
- 2026-12-08: Provisionally adopted option B for grass and flowers on a single
  bottom grass slab. Plants keep their ordinary block states and positions above
  the slab. Their models, selection shapes, break effects and contact effects
  move down half a block, including both parts of a tall plant. Pink petals and
  collisionless modded flowers in `minecraft:flowers` are included. Saplings and
  flowers with collision cannot grow or be planted on this floor. Other floors
  keep their existing rules. Windows visual checks with and without Sodium are pending.
- 2026-12-10: Stage 9, ice and ground contact. Normal ice halves share the
  vanilla block-light threshold and melt in one cell update. A surviving half
  keeps its slot and accepts water only if it can be filled. Whole-cell melts
  produce source water or air according to the dimension.
  - Slipperiness, hot-floor damage, slowdown and Soul Speed use the collision
    faces touching the entity's feet. At a vertical seam, equal-height contacts
    use the higher slipperiness and the stronger slowdown. A lower face across
    the seam contributes only once the entity actually stands on it.
  - Superseded 2026-12-12 by owner decision: when several equal-height
    components touch the feet, only the one nearest the entity's center applies,
    as vanilla picks one supporting block (`findSupportingBlockPos`). A face that
    does not touch the feet still never applies. An exact tie at the seam uses vanilla's order
    (larger Z, then larger X). Boats average friction over every contacted
    component, as vanilla averages over contacted blocks.
  - Existing column updates are scheduled at the changed source under water.
    147 GameTests pass, including an actual chunk reload with a pending fluid
    tick. Windows movement and flow checks are pending. A1 remains a separate
    feasibility spike.
- 2026-12-12: Stage 9 bubble sources. A1 passed owner testing on Purin. The
  production mod uses the final per-cell contact and vanilla-order boat rules.
  Server GameTests compare five-block travel with single and paired vanilla
  columns, including across offset slab seams. Column creation, motion and
  particles share the same component lookup.
- 2026-12-13: Stage 10a, ignition and flammability. Slabee singles use their
  mapped material's burn and spread rates, including Fabric registry entries.
  Fire and lava project each contact onto the exposed Double slots. A fire
  candidate uses vanilla's maximum encouragement across contacted materials.
  GameTests cover both lava ignition paths, age-15 fire, directional attachment,
  waterlogged singles and mixed materials across a chunk unload and reload.
  Manual checks and Stage 10b component consumption remain pending.
- 2026-12-13: Stage 10b, component burn-out and fire support. Fire rolls the
  exposed slots before writing the final cell once. A surviving half keeps its
  slot. Two consumed halves can leave normal fire, soul fire, or air.
  Soul fire takes priority on a contacted soul base. Under the 2026-12-12
  owner decisions, exposed floor materials inherit the dimension's infiniburn
  tag, and every single horizontal bottom slab supports floor fire in the cell
  above, with its model, selection, contact and smoke lowered by half a block.
  Manual burn runs and the B4 combustion scenario remain pending.
- 2026-12-13: Stage 11 steps 1–2, [huge-mushroom asset/UV feasibility](../design/huge-mushroom-faces.md).
  Vanilla placement, generation and neighbor removal explain why an exposed face can
  retain its inside pattern. Four existing sprites cover the full cut planes and
  half-face bands in every slot. Per-component face states and models begin in step 3.
- 2026-12-13: Stage 11 mushroom steps 3–6. A same-material neighbor clears only
  a fully covered face. The surviving half retains its cut face on removal and
  through chunk unload/reload. Face flags use the existing v1 slot properties and
  packet paths. The mushroom scene (`SLABEE_SCENE_ONLY=mushroom ./gradlew runScene`)
  passed for 3 materials × 6 occupied sides × 64 masks before and after resource
  reload. Four screenshots cover Singles, mixed Doubles, exposed red/red and
  red/stem seams, and the vertical gap. All 188 GameTests passed, including 10
  mushroom tests. The chunk test unloads the Double, removes its partner after
  reload, unloads the surviving Single, then checks its exposed inside face again.
  Step 7 remains open for the owner's production client and a second LAN view.
- 2026-12-13: Stage 11a, copper tool use and fixed-direction stripping. Sneaking
  uses the mining target. Otherwise each eligible half receives its own vanilla
  transition in one batch, including mixed stripping, scraping and unwaxing.
  One use pays one item or durability and produces one set of feedback. The
  offhand shield guard and vanilla horizontal copper slab interactions stay on
  their vanilla paths. GameTests cover all stages and stripping families,
  both hands, advancement conditions, transaction counts, reload and drops.
- 2026-12-13: Stage 11b, natural copper oxidation. Each eligible half rolls
  against the unchanged neighborhood. Unwaxed copper contributes one per
  neighboring cell, split equally when both halves are unwaxed. The vanilla
  copper scan applies the same weights to full blocks and horizontal slabs.
  Matched-seed GameTests agree on outcomes and the next RNG value. In 16,384
  independent random ticks per layout, full copper advanced 428 times and the
  vertical slab 430 times, within three standard errors. Windows checks are pending.
- 2026-12-13: Stage 13 [B1 falling-payload spike](../design/b1-falling-payload.ja.md)
  passed owner review. Test-only vanilla carriers moved one half at a
  time, crossed a chunk boundary, reloaded in flight, and landed or recombined.
  Thirteen B1 GameTests cover conservation, powder, rollback, and exceptional
  landings. The owner approved bottom placement on floors, stacking horizontally
  onto a bottom slab, vanilla item drops at blocked landings and disappearance
  in the void. Vertical halves keep the spike's opposite-side merge and drop
  when obstructed, including by a bottom slab. PR 1 replaced the spike's held
  carrier. The [Stage 13 plan](#13-falling-blocks) records the final landing and
  natural-release rules.
- 2026-12-13: Stage 12 leaf loot. Player breaks use the mapped species table and
  thin each returned stack independently. Normal CI compares the roll sequence
  with vanilla and checks exact tool and no-loot outcomes. The lifecycle PR will
  connect natural decay, preserve legacy leaves of unknown origin and propagate
  distance at zero cost within a cell and one across cells.
- 2026-12-13: Stage 12 leaf lifecycle. Legacy and player-placed leaves are
  persistent. Touching halves share distance within a cell and add one across
  a face. Scheduled updates recalculate distance after edits and chunk reload.
  Random decay rechecks reachable support and removes eligible halves together
  through the B3 loot path. GameTests cover unsupported cycles, projected
  contacts, legacy states, water, synchronization and an unloaded chunk border.
  Manual canopy checks remain pending.
- 2026-12-13: Stage 14 leaf and fire integration. Fixed-roll GameTests check a
  single write for burned leaves with stone or leaf partners, zero combustion
  loot, loss of log contact and subsequent natural decay. A real chunk unload
  and reload covers burning before and after saving.
  The owner approved farmland halves, snow layers and carpets on bottom slabs,
  and the non-leaf loot and XP rules below for later Stage 14 PRs.
- 2026-12-13: Stage 14 A2 piston and sculk safety. Powered pistons exercised
  both Single shapes for all 266 materials (532 block registrations). Each has `NORMAL` piston behavior.
  The two bedrock halves refuse movement through hardness −1. Vanilla checks the
  full block IDs for obsidian, crying obsidian and reinforced deepslate, so their
  halves originally moved; the owner chose vanilla parity on 2026-12-14, and those
  six halves now use `BLOCK` piston behavior. All other Singles move. Horizontal and both vertical Double
  containers refuse push and sticky pull because they have block entities.
  Tests cover the 12-cell limit, 13 cells, a blocked destination, moving Singles
  saved mid-stroke, light and mushroom face state in reloaded Doubles, and the
  piston events and block updates delivered to a watching player.
- Sculk GameTests place and mine both horizontal and all four vertical faces,
  as Singles and as one side of a Double. A vanilla catalyst absorbs a mob's
  XP once per death, before and after reload. Silk Touch recovers exactly the
  mined halves. Their item counts and the remaining partners survive a second
  unload/reload. On Purin, compare host and guest views during push/pull and
  after rejoining. Mine mixed Sculk near the catalyst and check drops and XP.
- Dev-environment note: Sodium cannot load in the yarn dev runtime (`getColorIndex`
  name clash in `BakedQuad`). Check it in a production-mapped client instead
  (Loom 1.10+ `ClientProductionRunTask`).

## Pull request roadmap

Each item below is an independently reviewable roadmap stage, not necessarily one
pull request. Split a stage into multiple small branches and PRs whenever that
keeps design, implementation, and tests reviewable. No PR may start by copying the
two Windows backup commits. Dependencies are intentionally ordered around reuse
of the virtual-component foundation, not around apparent feature difficulty.

### 1. GameTest foundation

- Add a Fabric-compatible GameTest source set, run configuration, fixtures, and a
  CI task without changing gameplay.
- Add shape/slot/axis fixture helpers and a test naming convention.
- Capture current placement, combination, removal, fluid, NBT, and chunk-reload
  behavior as baseline tests, marking known defects explicitly rather than encoding
  them as desired behavior.
- Run the B2 persistence spike in its own first PR. Prove the accepted versioned,
  filtered `NbtHelper.fromBlockState`/`toBlockState` path, registry validation,
  property ownership, legacy ID-only input, malformed-data fallback, and round trip.
  This PR adds tests and fixtures but no new gameplay behavior. Stage 6 may not begin
  until its review succeeds.
- Add and pilot the B4 performance procedure in a separate baseline PR: fixed
  hardware/runtime controls, fixtures, warm-up, repetitions, JFR/raw output, and
  comparison reports. Start with the provisional unit-consistent thresholds defined
  in [Performance baseline before feature code](#performance-baseline-before-feature-code),
  including the 5% idle and 10% burst terms after conversion to the measured
  metric's unit. Pilot evidence must version the final thresholds; GitHub Actions
  shared runners never decide performance pass/fail.
- Exit when tests run locally and in CI, failures preserve useful server logs,
  there is no dependency on a pre-existing world, the B2 spike is reviewed, and
  the B4 procedure plus pilot thresholds are versioned.

### 2. Development version

- Change to an owner-approved beta.4 development version in a dedicated PR.
- Verify generated metadata and artifact names only; do not publish artifacts.
- Exit when development builds cannot be confused with public beta.3 and no
  dependency or Minecraft version changes are included.

### 3. Read-only `ComponentRef`

- Introduce immutable component lookup for singles and both Double containers.
- Give singles the explicit location `SINGLE`; reserve `POSITIVE` and `NEGATIVE`
  for Double slots. Normalize location, container kind, shape, container-owned axis,
  mapped source, state ownership, and face geometry without mutating the world or
  block entity.
- Add exhaustive mapping and hit/entity-position selection tests.
- Exit when all later features can identify a component without reading raw NBT or
  duplicating positive/negative branches.

### 4. Component removal and singleization

- Implement one transactional operation that removes a selected component and
  returns a structured `MutationResult`. It must distinguish `SINGLEIZED`,
  `CELL_CLEARED`, `FLUID_RESTORED`, and `NO_CHANGE`-equivalent outcomes.
- Convert a Double partner to the correct single shape. For a `SINGLE` reference,
  clear an ordinary single to air or restore the held `FluidState` from a
  waterlogged single according to Minecraft 1.21.1 behavior. Leave no Double
  container, block entity, or orphaned component data.
- Represent survival break, creative break, natural disappearance, combustion,
  and falling transfer as distinct mutation causes so each receives the correct
  loot, sound, particle, game-event, and follow-up behavior.
- Route the existing player component-break path through it without changing drop
  policy beyond fixing duplicate/lost events.
- Test all slots, axes, state preservation, client updates, neighbor notifications,
  game events, and save/reload. Include horizontal and vertical singles, dry and
  waterlogged removal, every mutation cause, all result variants, exact effect/drop
  counts, restored fluid, and absence of residual block entities.
- Emit dirty/listener/neighbor work once per transaction, while loot and affected-
  component effects occur exactly once for each removed component.
- Exit when no removal leaves an orphaned block entity or changes the partner.

### 5. Component replacement

- Implement transactional identity/state replacement with slot normalization,
  environment-state recalculation, one dirty/update cycle, and atomic two-component
  batches.
- Replace the incomplete conversion enum/queue with scheduled or direct operations
  where appropriate.
- Add rollback/failure, simultaneous replacement, and event-count tests.
- Exit when grass, sponge, copper, coral, hardening, and stripping can share one
  primitive.

### 6. BlockState persistence and legacy NBT migration

- Implement the accepted Decision Record completely: write and restore the new
  versioned, filtered component BlockState NBT for both Double containers.
- Validate decoded blocks by registry ID and slab class, including other mods.
  Restore only component-owned properties. Derive `TYPE`/`FACING`, recalculate environment
  state such as `SNOWY` and leaf `DISTANCE`, and persist container `AXIS` once.
- Read the current unversioned `positive_slab`, `negative_slab`, legacy horizontal
  `facing`, and vertical `axis` layout without requiring a prior resave.
- Make outer `BlockState.AXIS` authoritative for loaded beta.4 DoubleVertical
  containers. Use valid legacy block-entity `axis` only to initialize/repair that
  state during unversioned migration; diagnose versioned duplicates that disagree.
- If a known supported block has only an invalid property, use that block's default
  value for the property. Treat an invalid, removed, unknown, or unsupported block
  ID as a lost component: singleize a valid partner, or replace the cell with air
  if neither component restores. Rate-limit diagnostics and never discard a valid
  partner because the other component is malformed.
- Implement server/client synchronization through update packets and initial chunk
  data. Every committed state mutation must call `markDirty` and notify listeners
  once per transaction with the authoritative post-mutation state.
- Preserve the new state both while the Double remains intact and when one side is
  converted to a Single. Cover forced chunk save/unload/reload and client join or
  chunk re-entry after mutation.
- Check in both legacy and new-format fixtures covering both containers, both axes,
  both slots, valid round trips, missing fields, invalid IDs/properties/values,
  Double-preserving mutation, and singleization. The new-format suite must include
  a Decision-Record-approved representative component-owned property, a filtered
  derived/environment property, and malformed property data so the property path
  is tested before feature-specific extensions exist.
- Exit Stage 6 only when new-format save/restore, legacy reads, fallback,
  server/client update packets, initial chunk data, dirty/listener behavior,
  Double and Single state retention, chunk reload, and every fixture pass. Log
  `AXIS` remains explicitly excluded.
- Later feature stages add and validate their own approved property sets, such as
  leaves or huge-mushroom faces, using this completed mechanism. Those extensions
  are feature-stage requirements and do not defer any Stage 6 exit criterion.

### 7. Grass, snow, and paths

- Complete grass survival, dirt conversion, component-to-component spread, and bone
  meal; add mycelium/podzol parity where the shared strategy applies.
- Make `SNOWY` environment-derived and complete projected snow/path support.
- Cover the verified Minecraft 1.21.1 Rooted Dirt shovel behavior: Dirt Path result,
  no Hanging Roots drop, flatten sound, `BLOCK_CHANGE`, one tool-durability use,
  obstruction above, and component-local partner preservation. Keep the separate
  hoe-to-Dirt plus Hanging Roots behavior under the separate Planned soil-transform
  row.
- Move path creation/reversion to the common component operations and scheduled
  ticks; remove dependency on continuous block-entity ticking for conversions.
- Stop `ShovelItemMixin` reading the client-only `LookingPositionTracker` on the
  server; select the component from a server-side raycast (found in Stage 4).
- Exit when every row in the grass/snow/path table is `Complete`.

### 8. Sponge and coral

- Implement exposed-face water contact, bounded cell-wide sponge absorption,
  component-local wet/dry transitions, and scheduled coral death.
- Evaluate both sponge components and their reachable-water sets symmetrically from
  one pre-transaction snapshot. Wet every qualifying component, remove the union of
  water positions once, and avoid fixed positive/negative priority.
- Share one fluid-contact abstraction while keeping fluid removal cell-wide.
- Exit when absorption limits, mixed partners, ultrawarm drying, all coral colors,
  save/reload, and waterlogged-single cases pass.

### 9. Ice, magma, soul sand, and bubbles

- Implement the approved ice-melt rule: waterlog a compatible singleized partner,
  suppress water for an incompatible partner, create source water only when the
  whole ice cell melts outside ultrawarm dimensions, and never push water sideways.
- A1 passed on Purin. The main mod now implements contact-based bubbles with
  one update per direction per water cell, thickness-scaled velocity changes and
  caps, per-half particle tracks and vanilla-order boat launches.
- Acceptance includes two observations from vanilla control runs. Ejected riders
  can linger at the magma surface for varying durations, and boats occasionally
  miss a launch at 30 FPS.
- Correct projected slipperiness alongside the approved ice rules.
- Consolidate magma damage, soul-sand collision/slowdown, and Soul Speed selection.
- Keep source propagation bounded and avoid an unconditional Double BE tick.
- Exit when source changes propagate through existing columns, center behavior is
  documented, and all affected checklist rows are `Complete`.

### 10. Combustion

- Add mapped-source flammability, projected fire contact, independent random burn
  decisions from one snapshot, component removal, and deterministic simultaneous
  burn-out whose result is independent of slot evaluation order.
- When one component burns, singleize its partner and create no fire in the occupied
  cell. Only when both burn may vanilla placement/survival/rain/fluid rules produce
  normal Fire or Soul Fire; otherwise leave air. Commit once with no observable
  intermediate Single state.
- Implement the owner-approved Soul Fire rules, including upper-only horizontal
  Double selection, contacted vertical components, and Soul priority on mixed
  contact.
- Exit when the flammability matrix, mixed pairs, fireproof exceptions, lava, save
  boundaries, and long manual burn runs pass without continuous ticking.

### 11. Copper, logs, and huge mushrooms

- Add component copper oxidation, wax, axe scraping/deoxidation, and log/wood/stem/
  hypha/bamboo stripping.
- Keep Slabee's intentional fixed log grain direction; sneaking strips the targeted half;
  otherwise the axe transforms all eligible halves in one transaction. Do not add log `AXIS`.
- Complete huge-mushroom work in this order:
  1. Verify Minecraft 1.21.1 placement, generation, neighbor, break, six-direction
     state, and outer/inner/stem texture behavior, then compare the existing assets
     with Slabee's current UV extraction.
  2. If existing assets are insufficient, stop before implementation and report
     the exact gap to the owner; do not create placeholder textures.
  3. After the asset decision, implement the required single BlockStates,
     per-component Double persistence, models, UVs, and vanilla-equivalent neighbor
     behavior.
  4. Test horizontal Slabs, VerticalSlabs, DoubleSlabs, and DoubleVerticalSlabs on
     every slot and X/Z axis.
  5. Remove each partner and verify the newly exposed face against the corresponding
     Minecraft 1.21.1 behavior and intended inner/outer/stem texture.
  6. Verify save/reload, client synchronization, singleization, and final rendering
     for every required state combination.
  7. Mark the checklist row `Complete` only after implementation and every step
     above passes. Passing the asset gate alone is not a completed feature.
- Exit the stage only when copper stages/wax, fixed-direction stripping, all seven
  huge-mushroom steps, item feedback, and mixed-partner tests pass.

### 12. Leaves

- Treat lifecycle and loot as separate required workstreams. Add persisted
  `PERSISTENT`, environment-recalculated `DISTANCE`, projected support graph updates, random decay, and
  flammability without embedding loot probability rules in the lifecycle code.
- Implement the accepted B3 algorithm: evaluate the mapped vanilla leaf loot once
  per removed component with its Fortune context, then give every generated
  ordinary `ItemStack` its own independent 50% keep/drop roll. Never roll once for
  the entire result and never change the `count` in a retained stack. Distribution
  equality is not required; expected-value equality is. Make fixed-seed runs
  reproducible. Bypass thinning for exact Shears/Silk Touch one-Slab drops and emit
  nothing for creative, Fire, and other no-loot causes.
- **【所有者決定・2026-12-13】** Each stack contributes half its count in expectation,
  so two matching halves together average one vanilla leaf. Individual yields
  can vary. Use short fixed-seed GameTests in normal CI to verify the table and
  roll counts and exact results described in [Leaf loot](../design/virtual-components.md#leaf-loot).
- For lifecycle, preserve all legacy leaf halves of unknown origin as persistent.
  Touching leaf halves within one cell add zero distance. Crossing into the next
  cell adds one.
- Cover all ten leaf variants and natural versus player-placed components.
- Exit only when the separate lifecycle and leaf-loot checklist rows are both
  `Complete`: asymmetric canopies update and decay across chunk save/load without
  broad per-tick scans, and the fixed-seed loot GameTests
  pass for every relevant tool, cause, species, shape, slot, and axis.

### 13. Falling blocks

- B1 passed owner review on 2026-12-13. The independent spike adds a Slabee
  namespaced payload to vanilla `FallingBlockEntity`. Store schema version,
  component BlockState, container kind, slot, and vertical axis. Do not register a
  custom entity or use Fabric Data Attachment. Accept non-Slabee blocks only through
  explicit adapters.
- The spike demonstrated entity save/reload while falling, source-partner retention,
  landing as a Single and recombination, exact no-loss/no-duplication, representative
  Concrete Powder hardening in crossed/landing water, spawn-failure rollback, and
  chunk-boundary behavior. The remaining bullets are production work.
- Owner decision (2026-12-13): use the stop cell of the vanilla carrier. Place a
  horizontal half bottom-side or a vertical half in its original facing when the
  cell passes vanilla downward `canReplace`, the state passes `canPlaceAt`, and
  the cell below fails `FallingBlock.canFallThrough`. The two merge exceptions
  are a horizontal half stopped in the cell of a bottom slab (stack on top) and
  a vertical half stopped on an opposite, same-axis vertical half (fill its free side).
  Blocked landings use vanilla drop settings. The void consumes the falling half.
- For natural release in PR 2, an upper horizontal half rests on its lower
  partner. Otherwise start a fall if the cell below passes `canFallThrough`
  or admits one of the two merges. A vertical half landed on stairs or a fence
  stays there even when its own half-width footprint overhangs the support.
- Preserve the verified concrete-powder split: water below stationary dry powder
  does not harden it, while entering or landing in water uses the falling hardening
  path and the vanilla side-solid/contact rules.
- Cover sand, red sand, gravel, and every concrete-powder color through parameterized
  tests.
- Exit when the complete gravity and hardening tables are `Complete` and no falling
  case duplicates or deletes the partner.

### 14. Integrated regression, performance, and release preparation

- Complete every Required and Planned additional parity row under its approved
  scope. Keep non-log pillar `AXIS`, wool vibration occlusion, and Pumpkin carving
  out of normal implementation PRs and document them as Deferred. Pumpkin may be
  reconsidered only after all normal release-gate work and a new owner approval.
- Owner decision (2026-12-13): add farmland halves with hoe tilling, water
  hydration and crop growth in beta.4. Also support snow layers and carpets on
  bottom slabs. Plan these additions separately before implementation.
- Owner decision (2026-12-13): implement the following non-leaf drops in C2.
  - For glowstone, melon, gilded blackstone, gravel, clay and brown/red mushroom
    caps, evaluate the vanilla table once per removed half. Independently keep
    each stack with 50% probability and preserve its count. Silk Touch yields
    one matching half. Scale XP to half the vanilla expectation per half
    (e.g. sculk's one point averages 0.5).
  - Stone, deepslate, grass block, mycelium, podzol, nylium and coral blocks
    ordinarily drop their original half, like vanilla stone slabs. Dirt path
    and farmland, which Silk Touch cannot recover, drop dirt halves.
  - For materials whose vanilla table gives no item without Silk Touch, keep
    that requirement for the half (clear and 16 stained glasses, ice, packed
    ice, blue ice, mushroom stem, sculk). This applies to items separately from XP.
- Audit the actual Minecraft 1.21.1 piston behavior selected by every current
  Single mapping and both Double containers, then run extension, sticky retraction,
  push-limit, blocked-destination, chunk save/reload, and client synchronization
  tests. Preserve the verified cell-level result; if a current container path is
  unsafe, explicitly refuse that movement rather than implementing component-only
  movement.
- Run the required Sculk safety checks around a vanilla catalyst without adding
  catalyst propagation/bloom parity.
- Run the full automated matrix, migration fixtures, clean-world and upgraded-world
  manual plans, dedicated server smoke test, and client smoke test. The normal CI
  suite includes the Stage 12 leaf-loot regression checks.
- Run the complete fixed-environment B4 measurement and compare it with current
  main, matching vanilla controls, Single Slabs, and work per 1,000 events. Apply
  the pilot-versioned thresholds; do not use GitHub Actions shared-runner timings
  for pass/fail. Feature PRs use only the relevant shortened scenario set.
- Remove debug output, review warnings/deprecations, verify documentation and
  metadata, and produce release notes that explain intentional approximations.
- Exit only when every beta.4-required and beta.4-planned item is `Complete`, every
  Deferred item is documented, no spike or release-blocking gate remains, CI is
  green, and the owner approves publication. Publishing is
  a later, explicit operation and is not part of these implementation PRs.

### Farmland halves in Stage 14

**【所有者決定・2026-12-13】** Till each exposed soil half independently. A horizontal bottom or top farmland half supports one crop. A vertical cell supports one central crop only when both sides are farmland. A lone vertical farmland half or a farmland/stone pair can still be tilled, hydrated and trampled. Breaking farmland drops the corresponding dirt half, including with Silk Touch.

Tilling, drops, moisture, reversion, lowered snow and carpets, and crop growth are implemented. Crops occupy the ordinary block above. Only a single bottom bed lowers the crop by half a block, including both halves of a pitcher crop. For growth, each exposed soil surface contributes its area times the vanilla dry or wet value. The surrounding eight cells keep the vanilla quarter weight, even when the central bed is vanilla. Melons and pumpkins form at their ordinary height above a full footprint of eligible soil at the upper face of the cell.

## Performance baseline before feature code

Record the baseline on a fixed Java 21 runtime, fixed JVM arguments, fixed render
distance/simulation distance, and a committed test-world generator or command set.
Capture warm-up separately from measurements and retain raw logs with the PR or a
linked artifact. Record CPU, memory, OS, power mode, Minecraft/Fabric/Slabee commits,
world seed, gamerules, graphics settings, loaded chunks, and entity counts. The
initial procedure uses a 10-minute warm-up, 15-minute measurement, and five fresh-JVM
trials per full scenario unless the pilot justifies and versions a change.

| Scenario | Suggested fixture | Measurements |
| --- | --- | --- |
| Idle containers | Grids of 0, 1,000, and 10,000 heterogeneous Doubles in loaded chunks | Server MSPT distribution, block-entity tick time/count, client frame-time, informational FPS, and allocations if available. |
| Random-tick behavior | Fixed-size grass/copper/leaf grids at a fixed random-tick speed | MSPT, callbacks per second, successful transitions, and work per transition. |
| Scheduled/neighbor burst | Fixed-count fluid, coral, ice, and command-driven updates beside a large mixed grid | Total update time, scheduled tick count, duplicate notifications, maximum queue depth, and time per 1,000 events. |
| Sponge | Recreated equal-volume water tanks with single and paired sponges | MSPT, cells visited/removed, duplicate reachability, and time per 1,000 qualifying component operations. |
| Bubble columns | Equal-height water columns over singles, horizontal Doubles, and vertical mixed sources | MSPT, entity update cost, force correctness, and client frame-time. |
| Combustion | Controlled flammable/nonflammable mixed grid with a fixed fire-tick configuration | MSPT, fire/component updates, removals per second, and neighbor-event count. |
| Falling blocks | Release a fixed grid of single and paired gravity components | Entity count, MSPT/frame-time, landing time, drops, and lost/duplicated components. |
| Client rendering | Fixed camera path across 0, 1,000, and 10,000 visible/loaded Single and Double fixtures | Frame-time p50/p95/p99, draw/render work where available, allocations, and visible correctness. |
| Save and reload | Same worlds before and after state persistence, with a forced save and restart | Region/chunk size, save duration, load duration, migration diagnostics, and state mismatches. |

Every report includes server MSPT and client frame-time p50/p95/p99 where applicable,
JFR CPU/allocation/GC evidence, the matching vanilla control, Single Slab control,
and time per 1,000 events. An unimplemented-main run is an absence-of-work baseline,
not sufficient evidence by percentage alone for a completed feature.

For every declared comparison, let `baseline_ms` and `candidate_ms` be the baseline
and candidate values of the same time metric, and let
`delta_ms = candidate_ms - baseline_ms`. Convert the percentage term to milliseconds
before taking a maximum:

- `idle_threshold_ms = max(0.05 * baseline_ms, 3 * MAD_ms, 0.5 ms)`;
- `burst_threshold_ms = max(0.10 * baseline_ms, 3 * MAD_ms, 2 ms)`; and
- `regression = (delta_ms > corresponding_threshold_ms)`.

Calculate server MSPT and client frame time separately, each with its own baseline,
MAD, delta, and threshold. Client pass/fail uses frame time in milliseconds, never
FPS; FPS may be reported only as informational output. For a non-time metric such
as allocations, first express the percentage term and MAD in that metric's own
unit and use `max(rate * baseline_metric, 3 * MAD_metric)` without the `0.5 ms` or
`2 ms` absolute floor. Never compare a dimensionless percentage directly with
milliseconds or another metric unit. Mandatory investigation whenever server p99
remains above 50 ms is unchanged.

The first baseline PR pilots and versions scenario-level thresholds from these
starting values; they are not final release limits before pilot evidence. A normal
feature PR runs only its shortened affected scenarios. Each Stage completion and
the beta.4 release candidate run the full fixed-environment suite. GitHub Actions
shared runners may execute correctness tests but never decide performance pass/fail.
The release gate cites the approved procedure/version and also requires no unbounded
queue or scan. Any threshold change or accepted feature cost must be reviewed and
recorded beside its evidence rather than being redefined at release time.

## Out of scope for beta.4

- Other Minecraft versions.
- NeoForge.
- New shapes such as stairs, fences, walls, or panes.
- A true half-cell fluid implementation.
- A large Block Entity or rendering-system redesign.
- Adding large numbers of vanilla blocks that Slabee does not currently map.
- Selectable log-family `AXIS` and new grain-direction model variants; existing
  fixed Slabee log direction remains intentional.
- Non-log pillar `AXIS` and component-aware wool vibration occlusion.
- Pumpkin carving and Carved Pumpkin Slab families, unless a separate post-gate
  owner approval promotes the stretch candidate after normal beta.4 work is done.
- Full Sculk Catalyst propagation, charge, bloom, and component conversion. The
  beta.4 stability checks around a vanilla catalyst remain in scope.
- Component-only piston movement, moving-component payloads, and component-level
  push-chain/recombination logic. Beta.4 verifies cell-level safety only.
  Owner ideas for a later update (2026-12-13; Double movement targeted at
  beta.5): a pushed half could join an opposite half in the destination cell to
  form a Double; a Double could move as one unit, with both halves following a sticky piston or slime block like a
  vanilla double slab; a Double containing an immovable half stays immovable.

These exclusions do not excuse regressions in current mappings. They prevent the
core-behavior project from expanding into ports, new geometry families, a fluid
engine, or a wholesale architecture rewrite.

## Release gates

Beta.4 may be published only when all of the following are true:

- every beta.4-required and beta.4-planned item in the scope classification is
  `Complete`;
- every deferred item is accurately described as future work and excluded from
  normal implementation dependencies;
- every accepted approximation has an automated regression test and a manual test;
- huge-mushroom asset/UV feasibility has been followed by the required BlockState,
  component persistence, model/UV, neighbor, every-shape, newly-exposed-face,
  save/reload, client-sync, and rendering implementation and tests; the asset gate
  alone is not completion evidence;
- current-main and beta.3-era Double NBT fixtures load without component loss;
- normal and waterlogged single-component removal produces the documented
  `MutationResult`, final air/fluid state, cause-specific effects, and no residual
  Double container or block entity;
- the B2 persistence spike was reviewed before dependent implementation, and Stage
  6 independently passes new/legacy fixtures, property-default fallback,
  invalid/removed/unsupported-ID component loss with correct Single/air results,
  rate-limited diagnostics, server/client packets, initial chunk data,
  dirty/listener checks, Double and Single retention, and chunk save/reload;
- combine, replace, remove, singleize, save/reload, and client synchronization pass
  for both container types and axes;
- piston safety is verified for Single Slabs, VerticalSlabs, DoubleSlabs, and both
  DoubleVertical axes with no component/Block Entity loss, duplication, NBT damage,
  or client/server mismatch; any unsafe container movement is explicitly refused,
  and component-only movement is not required;
- leaf loot passes normal CI for independent per-stack 50% rolls, unchanged stack
  counts and exact Shears/Silk Touch/Creative/Fire results. Lifecycle completion
  is assessed separately;
- the B1 falling-payload spike passed save/reload, partner preservation, landing
  recombination, no-loss/no-duplication, Concrete Powder hardening, spawn rollback,
  and chunk-boundary checks before production falling implementation;
- the accepted A1 contact model is present in the production mod, including
  per-cell swimmer updates, vanilla-order boat impulses and matching particles;
- no unconditional continuous tick was added to all Doubles, and the remaining
  existing block-entity ticker has been removed or justified with measurements;
- the integrated performance comparison uses and passes the fixed-environment B4
  procedure and pilot-versioned thresholds, includes vanilla/Single/per-1,000-event
  controls, and does not use GitHub Actions shared-runner timing as pass/fail;
- no failed or unreviewed spike blocks a beta.4-required or beta.4-planned item;
- a clean client and dedicated server complete smoke validation on Minecraft
  1.21.1 Fabric with Java 21; and
- CI is green on the release candidate commit.

## Decision registry

The canonical owner decisions, approved technical Decisions, and remaining spike
gates are maintained in [`beta4-owner-guide.ja.md`](beta4-owner-guide.ja.md). This
roadmap tracks their implementation readiness without reopening them. `Blocked by
design decision` is used only for an unanswered Owner or Technical Decision.
`Pending feasibility spike` names an approved Decision's independent spike gate.
`Pending dependency` identifies an approved item waiting for a preceding PR, common
foundation, or another Stage. `Not started` means all Decisions and mandatory
dependencies are complete and work can begin immediately. `In progress` means work
is active, `Complete` requires implementation plus mandatory validation, and
`Deferred` is outside beta.4. Ordinary Stage/PR ordering is never a design-decision
blocker.
