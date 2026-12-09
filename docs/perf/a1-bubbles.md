# A1 bubble feasibility experiment

**Decision remains pending.** The separate `slabee-a1` add-on demonstrates entity-specific motion with ordinary water-column blocks. Install the remapped `*-a1-spike.jar` alongside the matching Slabee jar in a test world. The experiment has no registry entries, saved data, network messages or block entity ticker.

## Physics and particles

At each contacted height the experiment follows contiguous bubble blocks down the same x/z to their source. For a vertical source, each weight is the rectangular intersection of the horizontal entity footprint with that half, divided by the **whole entity footprint**. Part of a boat outside the column contributes zero. Horizontal sources retain the vanilla callback in an isolated column. Adjacent columns contacted at the same height share one initial velocity when a split column participates.

For incoming vertical velocity `v`, each vanilla endpoint is computed separately. The experiment then adds the area-weighted changes to `v`. Changes smaller than `1e-9` blocks/tick in magnitude are treated as zero.

| Contact | Up endpoint | Down endpoint |
| --- | --- | --- |
| Submerged | min(0.7, v + 0.06) | max(-0.3, v − 0.03) |
| At air surface | min(1.8, v + 0.10) | max(-0.9, v − 0.03) |
| Boat at air surface, after 60 contacts | 2.7 with a player aboard, otherwise 0.6 | v − 0.7 |

A final downward boat impulse involving magma ejects the passengers. The vanilla wobble timer resets on leaving the surface. At rest a centered submerged item gains 0.015 blocks/tick. An item overlapping one third soul sand and two thirds magma receives zero. Ambient particles show the two local currents even when they cancel for a particular entity. An inactive half emits nothing. Each sprite moves vertically within one half and checks the source again during its lifetime.

GameTests exercise both axes and slot orders, narrow and wide entities, simultaneous opposite motion, actual vanilla endpoint methods near and beyond the caps, adjacent columns in both callback orders, boat timer interruption and passenger handling, single and same-material sources, seeded particle paths, initial chunk payload reconstruction, source changes and a real chunk unload/reload.

## Failure observations and limits

- In the unprotected eight-high fixture, a scheduled water tick replaced the horizontal soul-sand/stone Double with falling water. The write came from `FlowableFluid.flow`. The experiment vetoes that fill for Doubles with exposed soul sand under water. The endurance fixture checks both materials after 560 loaded ticks. The guard is confined to the add-on.
- A vanilla column exposes one `DRAG` value. A consumer reading that property directly, including the player's vanilla column-entry sound, still sees the same direction on both sides. Split collision handling also bypasses third-party overrides of the vanilla entity impulse methods and the usual surface splash. A client without the experiment predicts whole-column motion.
- Resolving the source scales with column height. The experiment keeps no stale source cache after unloading. An unresolved Double gives zero contribution until its component state is available. Payload parity alone cannot establish agreement while packets are in flight.
- The headless tests cover particle coordinates and their directions. A rendered frame, player reconciliation across a network connection, and Sodium compatibility require a client run. The experiment has not passed the production gate.

## Measurements

The dedicated GameTest pilot uses four eight-high fixtures in one loaded world. Each tick executes 1,000 underwater collision callbacks on a mock player, pig, item and boat at heights 1/3/5/7, resetting velocity before each contact. Fixtures alternate every tick. Each fresh JVM warms each fixture for 40 batches and measures 100 more. Contact time includes the velocity reset and world lookup. MSPT comes from the server's completed-tick buffer. The vanilla control is a normal soul-sand block with the add-on installed. This comparison does not isolate the lookup overhead on ordinary vanilla columns.

| Source | MSPT p50 | MSPT p95 | MSPT p99 | Contact ms/1,000 p50 |
| --- | ---: | ---: | ---: | ---: |
| vanilla | 0.253 | 0.281 | 0.341 | 0.173 |
| single | 0.252 | 0.280 | 0.308 | 0.173 |
| horizontal | 0.253 | 0.283 | 0.304 | 0.172 |
| mixed | 0.289 | 0.336 | 0.351 | 0.209 |

Medians of five JVM trials, macOS 15.7.7 and Temurin 21.0.11. For the mixed-versus-vanilla MSPT p95 comparison, the baseline MAD was 0.008 ms and the delta was +0.055 ms against the B4 burst floor of 2 ms. A separate CPU probe timed 1,000 particle-direction lookups at 0.233 ms at height 8 and 1.171 ms at height 64 (medians). It excludes particle submission and drawing.

See [five-trial timings](a1-headless.csv) for mean and p50/p95/p99 per trial. The additional `-Pa1Jfr` run records `build/gametest/a1.jfr`. Between the first and last of the 560 tagged batches it recorded 10 execution samples, 44 allocation samples and no GC event starting in that interval. Five execution samples included the experimental lookup/contact code. Allocations sampled there included mutable positions, weights and Double render data. These short samples identify work to investigate and cannot establish steady-state allocation rates.

The graphical B4 scenario uses 64 eight-high columns per fixture, separated from the other fixtures by 1,000 blocks, with all particles enabled and the same fixed camera. Set `SLABEE_B4_SCENARIO=bubble` for the existing `runB4` runner. Its JSON records frame intervals and compares six item collision results in loaded client and integrated-server worlds on each fixture. The in-game client command `/a1frames <label>` also reports p50/p95/p99 over 1,200 frames after 120 warm-up frames. The dedicated pilot does not measure frame time.
