# B4 performance procedure — version 2

This is the versioned measurement procedure required by the B4 decision in
[beta4.md](../roadmap/beta4.md#performance-baseline-before-feature-code). Version 2 adds active bubble columns to the Stage 1 pilot.
Any change to fixtures, durations, controls, or thresholds
bumps the version and is recorded in the history at the end.

## Scenarios

The first three scenarios retain the v1 fixtures, timings, graphics and metrics.

| Scenario | `SLABEE_B4_SCENARIO` | Fixtures | Measurements |
| --- | --- | --- | --- |
| Idle containers | `idle` | `empty`, `slabee_double_1k`, `slabee_double_10k`, `vanilla_double_10k`, `single_slab_10k` | Server MSPT (mean, p50/p95/p99), block-entity tick time and ticker count, server-thread allocation rate, GC time. Client frame time is informational (60 FPS cap). |
| Client rendering | `render` | same five fixtures | Client frame time p50/p95/p99, render-thread allocation rate. FPS and MSPT are informational. |
| Save and reload | `save` | `empty`, `slabee_double_10k`, `vanilla_double_10k`, `single_slab_10k` | Forced-save duration, join and ready durations after reopening, region size, state mismatches after reload. |
| Active bubble columns | `bubble` | `vanilla`, `single`, `horizontal`, `mixed` | Server MSPT, item update time, velocity checks, measured displacement and frame-time percentiles. |

The remaining scenarios (random ticks, scheduled/neighbor bursts, sponge,
combustion and falling blocks) get a new procedure version when their fixtures
are introduced, each with its vanilla and Single Slab controls.

## Fixtures

The devclient builds fixtures on a flat world (seed `0`) one block above the surface.
Fixture origins are 1,000 blocks apart on the x axis (1,024 for the chunk-aligned
bubble tanks) and `spawnChunkRadius` is `0`, so only the measured fixture's chunks are
loaded while it is measured. The result records the loaded-chunk, block-entity
ticker, and entity counts of every measurement so that this can be checked.

- **Heterogeneous Doubles.** Cell `i` uses palette entries `i mod n` (positive) and
  `(31 i + 7) mod n` (negative) from every Slabee-supported slab, sorted by ID.
  Every fourth cell is a DoubleVertical, alternating X and Z axes.
- **Vanilla control.** The same cell holds the positive material as an ordinary
  `type=double` slab (no container or block entity).
- **Single Slab control.** The same cell holds the positive material as a single
  bottom slab, or a single vertical slab for vertical cells.

### Bubble tank

Each tank has a glass perimeter and 16 × 16 adjacent columns of 40 source-water
cells each. The production column update builds the bubbles. The vanilla control
alternates full soul sand and magma in a checkerboard. The Single control uses the
same checkerboard of top slabs. Horizontal Doubles use the same top material and
stone below. Both slab fixtures produce half strength. Each mixed Double has soul
sand on the positive side and magma on the negative side, alternating X and Z axes.

Only the active tank contains items. Two dropped wooden shovels per column start
at deterministic staggered heights and at quarter-cell offsets. Each tank has 256
ascending and 256 descending items. The shovels start at zero velocity and have
infinite pickup delay. They cannot merge or despawn and have no AI. Before an item reaches the
surface or bottom, the server returns it to the other end of its own lane and
zeros its velocity. The next normal item tick accelerates it again. This keeps
all 512 items submerged without accumulating a motionless group at either end.
Slabee is loaded for all four tanks, including the vanilla control. The camera
and render distance are identical.

The 10,240 water cells are comparable in number to the 10,000 stationary Doubles.
At an average height of about 20 cells above the source, 512 moving items exercise
roughly 10,000 downward lookup steps per tick, before counting items that overlap
two vertical cells. This is a workload estimate. Compare timings between the
four tank fixtures to isolate source differences.

`result.json` stores the sum of the 512 server-side item tick times for each
complete server tick (`bubble.itemTickMicros`). It includes normal item movement,
bubble lookup and the velocity check. MSPT also includes recycling. The check observes vertical velocity before and after block collision.
For each touched water cell it independently applies the expected acceleration
(+0.06 or −0.03) and cap (+0.7 or −0.3), both scaled by the fixture strength.
Tolerance is 0.000001 blocks/tick. The report also gives net distance travelled
per item per tick in each direction, excluding recycling. Missing fixtures,
missing timing samples, population/contact counts other than 512 per tick,
velocity mismatches or non-positive travel in either direction invalidate a trial.

## Fixed controls

- Machine: the owner's Mac (Apple M3, 8 cores, 16 GB), on AC power. Nothing else
  heavy runs during a measurement, and the Minecraft window is not touched. The
  run script holds `caffeinate -dims`. The lid stays open.
- Runtime: Temurin Java 21, `./gradlew runB4` with `-Xms4G -Xmx4G -XX:+UseG1GC` and
  JFR (`settings=default`), window 1280x720. One fresh JVM per trial.
- Game: Minecraft 1.21.1 and the Fabric Loader/API versions from
  `gradle.properties`, creative/peaceful flat world, time 6000, no weather cycle,
  no daylight cycle, no mob spawning, no fire tick, `randomTickSpeed=0`.
- Graphics: render and simulation distance 8, Fancy graphics, smooth lighting on,
  clouds off, particles minimal (all for `bubble`), FOV 70, vsync off, HUD hidden. FPS cap 60 for
  `idle` (so client frames do not compete with the server thread) and unlimited
  (260) for `render` and `bubble`.
- Camera: `idle` looks down at 55° from 10 blocks south of the fixture, 30 blocks
  up. `render` sits 20 blocks above the fixture center at a 35° pitch and turns
  at a constant 6°/s (one full turn per minute). The bubble camera looks straight
  into the tank from 10 blocks north of the first column at source Y + 30.

## Timing

Per trial and scenario:

1. 10-minute warm-up on `slabee_double_10k` for idle/render or the populated mixed tank for bubble.
2. For each fixture, in an order rotated by the trial number: move there, wait at
   least 30 s and until chunk building, lighting, and the loaded-chunk count are
   stable for 2 s, then measure.
3. Measurement window: 5 minutes per fixture for `idle`, 3 minutes per fixture for
   `render` and `bubble`. `save` has no warm-up or window; it measures single operations.

Five trials per scenario, with scenarios interleaved (`idle`, `render`, `save`, `bubble`,
`idle`, …) so that drift over the night does not land on one scenario. A full run
is estimated at about 8 hours on the pilot Mac. Bubble adds 5 × (10 minutes
warm-up + 4 × 3.5 minutes settling/measurement) = 2 hours, plus startup and
chunk settling, to the v1 pilot's 5 hours 43 minutes.

**Deviation from the beta4.md starting values, confirmed by the pilot:** the
starting values are a 10-minute warm-up and a 15-minute measurement per full
scenario. Version 1 keeps the 10-minute warm-up and splits the measurement into
per-fixture windows (25 minutes of measurement for `idle`, 15 minutes for
`render`), because five fixtures × 15 minutes × 5 trials would not fit in one
night. The pilot report records each window's MAD so that a later version can
lengthen the windows if the variation is too large. The pilot found the windows
long enough (see [Pilot result](#pilot-result)).

## Running

```bash
tools/b4_run.sh ~/SlabeePerf/<name> 5
```

The script records the machine, power, Java, Git commit, and dependency versions
in `environment.txt`, runs the trials, and keeps for each trial `result.json`
(raw per-tick and per-frame times in microseconds), `recording.jfr`, and the game
log. Then it writes `summary.json` and `report.md`. For a quick check of the
harness, shorten the timings with `SLABEE_B4_WARMUP_SEC`, `SLABEE_B4_SETTLE_SEC`,
and `SLABEE_B4_MEASURE_SEC`. A shortened run is never used as evidence.

Short bubble check (use a new directory):

```bash
SLABEE_B4_WARMUP_SEC=4 SLABEE_B4_SETTLE_SEC=3 SLABEE_B4_MEASURE_SEC=6 tools/b4_run.sh build/b4-bubble-smoke 1 bubble
```

Pass `"idle render save"` as the third argument to repeat only the v1 scenarios.
For the overnight v2 pilot use a fresh output directory and the defaults. Thermal
load, GPU particles and the uncapped client can affect MSPT. Compare matched
controls and inspect the five trials' MAD before judging a performance change.

A normal feature PR runs only its affected scenarios (`tools/b4_run.sh <dir> 5 idle`).
Each Stage completion and the beta.4 release candidate run the full suite.
GitHub Actions never runs or judges this procedure.

## Thresholds

`tools/b4_report.py` computes, per scenario, fixture, and metric, the median of the
per-trial values and their MAD (median absolute deviation, unscaled). For a
comparison between a baseline run and a candidate run with
`delta = candidate_median - baseline_median`:

| Kind | Threshold | Metrics |
| --- | --- | --- |
| idle (time) | `max(0.05 × baseline, 3 × MAD, 0.5 ms)` | MSPT mean/p50/p95/p99, block-entity and item tick time, frame time p50/p95/p99 |
| burst (time) | `max(0.10 × baseline, 3 × MAD, 2 ms)` | save, join, and ready durations |
| non-time | `max(rate × baseline, 3 × MAD)`, rate 0.05 (idle) or 0.10 (burst), in the metric's own unit | allocation rates, region size |
| zero | must be 0 | state mismatches after reload, bubble force mismatches and incomplete population/contact ticks |

`regression = delta > threshold`. The MAD is never taken below the pilot's MAD
for the same metric (from the versioned thresholds file). Client pass/fail uses
frame time, never FPS. Any server p99 above 50 ms must be investigated.

```bash
python3 tools/b4_report.py compare <baseline-run> <candidate-run> --thresholds docs/perf/b4-thresholds-v2.json
```

After the full five-trial v2 pilot, generate a separate file with
`python3 tools/b4_report.py thresholds <full-v2-pilot> docs/perf/b4-thresholds-v2.json`.
The v1 pilot thresholds remain archived for v1 comparisons.
Changing a threshold or accepting a feature cost is recorded beside its evidence
in a new version. It is never redefined at release time.

## Pilot result

Run `pilot-v1-2026-11-30` (commit `45d9a4f9`, 5 trials per scenario, 0 failures,
00:30–06:14 local time). Summary, per-trial values, and environment:
[runs/pilot-v1-2026-11-30](runs/pilot-v1-2026-11-30/report.md). Thresholds:
[b4-thresholds-v1.json](b4-thresholds-v1.json).

- **Windows are long enough.** For every judged time metric, `3 × MAD` is at or
  below the fixed floor or close to it. The largest is idle `slabee_double_10k` MSPT
  p95 (MAD 0.21 ms, so `3 × MAD` = 0.63 ms against the 0.5 ms floor). Render frame
  time MADs are at most 0.29 ms. Version 1 keeps the 5- and 3-minute windows.
- **Idle cost of Slabee Doubles.** 10,000 Slabee Doubles raise mean MSPT from
  0.20 ms (empty) to 1.01 ms; 0.78 ms of that is block-entity ticking of 10,000
  tickers (the always-ticking Block Entity, #38). The vanilla and Single Slab
  controls are equal to `empty` (0.18 and 0.19 ms). 1,000 Doubles cost 0.04 ms.
- **Rendering.** Frame time p50 is 2.16 ms for 10,000 Slabee Doubles, 2.12 ms for
  vanilla doubles, and 2.16 ms for single slabs; p99 is 6.5, 6.2, and 6.5 ms. In
  the `render` scenario MSPT is higher (2.75 ms for Slabee Doubles) because the
  uncapped client competes for the CPU; it is informational only.
- **Save and reload.** 0 state mismatches in every trial. Region size is 10.71 MB
  for Slabee Doubles versus 10.59 MB vanilla. Reopening until the fixture is ready
  takes 1.95 s versus 1.73 s vanilla. Forced-save times are small (12–25 ms) and
  noisy, so their threshold comes from `3 × MAD` or the 2 ms floor.
- **No server p99 above 50 ms** (the highest is 4.7 ms).
- GC time per minute varies widely between trials (MAD up to 9 ms/min) and stays
  informational. JFR CPU and GC tables cover whole trials including warm-up.

## Raw data

Raw per-trial results and JFR recordings (hundreds of MB per full run) stay
outside Git, on the measuring Mac under `~/SlabeePerf/<run name>/`, outside `build/`
so that `gradlew clean` cannot delete them. The run's `report.md`, `summary.json`
(which includes every per-trial value), and `environment.txt` are committed under
`docs/perf/runs/<run name>/`, and the PR that cites a run names its folder.

## History

- v2 (2026-12-12): Added four active bubble tank fixtures after Stage 9b. Full pilot and v2 thresholds pending.

- v1 (2026-11-30): Stage 1 pilot. Idle, render, and save/reload scenarios on
  `main` before feature code. Pilot `pilot-v1-2026-11-30` confirmed the
  per-fixture windows and produced `b4-thresholds-v1.json`.
