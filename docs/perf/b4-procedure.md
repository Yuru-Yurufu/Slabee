# B4 performance procedure — version 4

This is the versioned measurement procedure required by the B4 decision in
[beta4.md](../roadmap/beta4.md#performance-baseline-before-feature-code). Version 2 adds active bubble columns to the Stage 1 pilot,
moves the fixed measuring machine from the owner's Mac to Purin (Windows), and records the machine state during every run.
Version 3 adds combustion. Version 4 adds the four Stage 14 workloads.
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
| Combustion | `fire` | `vanilla`, `single`, `single_vertical`, `horizontal`, `vertical` | Server MSPT, time per scheduled fire tick, time per tick with burn-out, removals and surviving halves. |
| Grass, copper and leaves | `random` | `vanilla`, `single`, `double` | Random callbacks by material, spread, oxidation, decay and callback time per transition. |
| Scheduled and neighbor updates | `burst` | Same three | Block/fluid dispatches, repeated neighbor notifications, peak pending ticks and completed changes. |
| Sponge absorption | `sponge` | Same three | Search visits, overlapping water hits, unique removals, repeated drain attempts and wet components. |
| Mass falling | `falling` | Same three | Released units, carriers, landing time, final material counts, drops, losses and duplicates. |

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

### Combustion

Each fixture has 256 fires in a 16 × 16 grid, four blocks apart. All five
arrays have the same chunk alignment and spacing of 1,024 blocks between origins.
Each normal fire starts at age 15 on full netherrack. Its target is one block
east, with stone on the other five faces of the target to contain spread.
Only the active array is lit. Slabee is loaded for every fixture.

| Fixture | Target | Permitted burn-out observed from the west |
| --- | --- | --- |
| `vanilla` | Full white wool | Whole block |
| `single` | Bottom white wool slab | Whole slab |
| `single_vertical` | East-facing white wool slab | Whole slab even from the west (single-slab rule) |
| `horizontal` | Red wool above white wool | Red alone, white alone, or both |
| `vertical` | Red wool east of white wool | White alone, leaving the red east-facing slab |

The vanilla control matches occupied cells, fire count, fuel material and contact
direction. Vanilla has no vertical wool slab. Every array enables `doFireTick`
and keeps `randomTickSpeed=0`. Minecraft schedules the normal fire updates.
The devclient supplies each source its own Minecraft random stream, seeded by
row-major cell index (0–255) at the start of the window. After each callback,
it observes the target and restores any consumed wool before another source can
tick. This keeps the starting fuel and contact geometry fixed throughout the trial.
The number of callbacks can vary at the edges of a window.

MSPT includes validation, restoration, block-entity ticking and neighbor updates.
The separate timers cover the production scheduled callback up to its return.
The report gives mean µs per callback, per callback with intact fuel and per
callback in which any fuel burned.
The latter includes the contact checks, rolls, mutation and its notifications.
It also reports components removed per second, counting a two-half burn as two.

The devclient checks the source fire and intact targets at both ends of the
window. After each visit it counts an intact target, a whole single/block burn,
a positive-only burn, a negative-only burn, or a two-half burn. A survivor must
match the expected material and orientation. Whole-cell consumption may leave
air or normal fire on the stone base. A valid trial covers every permitted
outcome in the table, has zero mismatches, and accounts for every callback in
each of the five fixtures. Per-source visit counts must fit the measured server
ticks and the normal 30–39 tick rescheduling interval.

Fire uses the fixed idle camera, minimal particles and a 60 FPS cap. The full
netherrack floor holds the flame at normal height and the scene contains no
moving collision probes. Lowered-fire rendering and collision would need a
separate matched camera and entity workload to measure their cost.

### Stage 14 workloads

Each control occupies the same 8 × 8 grid with six blocks between centers.
Vanilla uses full blocks with Slabee loaded. Single uses one active half per
cell. Double uses the same half with the partner specified below. The arrays
share chunk alignment, fixed camera, 60 FPS cap and minimal particles. Each
trial warms up in a separate Double array. Fixture order rotates between trials.
The complete server waves include fixture restoration, work and end-state checks.
MSPT covers all three. Callback and absorption timers exclude fixture setup.

| Scenario | One wave | Evidence required |
| --- | --- | --- |
| `random`, 20 ticks | 22 grass sources each have eight fresh dirt targets of the same fixture type. 21 fresh cut-copper cells and 21 unsupported natural oak-leaf cells complete the grid. Singles face up and Doubles have stone below. Each lane gets up to 16 calls to its live state's random-tick handler, stopping once its source changes. Minecraft random seed = wave number. Ambient random ticking stays off and leaf loot is disabled. | All three controls must agree on per-material callback counts, grass targets converted, exposed copper and decayed leaves. Double must preserve its stone partner. Time per transition divides total callback time by all three transition counts. This measures dispatched behavior at a fixed input rate; natural chunk sampling frequency is outside the measurement. |
| `burst`, 120 ticks | A stone placement/removal sends neighbor updates to each dry tube coral. Beside it, one forced random tick melts ice in a lit two-cell trough. Minecraft schedules the subsequent water and coral updates. Doubles have stone below. | Each lane must melt, fill the second cell and finish with dead coral. Count actual block/fluid dispatches and neighbor notifications inside the fixture. A repeat is the same directed face notified twice or more in one tick. `queueMax` samples the overworld's combined pending block/fluid ticks immediately after fixture enqueue calls. Server ms per 1,000 events includes the whole wave. |
| `sponge`, 20 ticks | Refill eight sources around each dry sponge, then send one neighbor notification. A horizontal Double has two dry sponge halves reaching the same ring. | Count actual breadth-first predicate visits, accepted water positions and drain attempts. Each lane must drain all eight cells once. Double must reach each twice, drain it once and wet both halves. Time per 1,000 wet units includes the triggering notification and search probes. |
| `falling`, 40 ticks | Remove supports under 64 cells eight blocks above a flat landing pad. Sand and red sand alternate. Single faces east. Double adds the other material on the west. | Count distinct observed carriers, peak simultaneous carriers and ticks until the last lands. Check each lane and material separately, including remaining shaft blocks, carriers and item stack counts. Expect 64 landed units per wave for vanilla/single and 128 for Double, with zero drops, missing units or duplicates. |

Each window starts when all lane chunks can tick and runs for a whole number
of waves, rounding a shortened window up. The report rejects missing controls,
incomplete server samples and inconsistent work totals before aggregating times.
For a five-trial run, inspect the per-trial work counts alongside median and MAD.
The timing probes themselves contribute to MSPT. In particular, `queueMax` reads
both schedulers and sponge timings include the traversal counters.

## Fixed controls

- Machine (from v2): Purin, the owner's fixed Windows desktop — Intel Core i9-10850K
  (10 cores, 20 threads, base 3.6 GHz), 32 GB, NVIDIA GeForce RTX 3070, Windows 11 Home,
  wired LAN, one 1920x1080 165 Hz display. It runs in Purin's server mode
  (background apps stopped). Measurements use the Windows power plan "High performance":
  switch to it before the first run and back to "Balanced" after the last one. When
  several measurements follow each other, keep it on until the series ends. The run
  records the plan and the mode, and a run on another plan or mode is not compared
  with one on this.
  Nobody uses Purin during a measurement, and the Minecraft window is not touched.
  The run script keeps the system and display awake (`SetThreadExecutionState`) and
  holds a Purin work lease (`purin-busy`) so that the weekly restart and the
  automatic sleep wait for it.
- Reference machine: the owner's Mac (Apple M3, 8 cores, 16 GB, AC power,
  `caffeinate -dims`, lid open) measured v1. Mac runs are kept as reference only:
  thresholds and pass/fail compare runs from the same machine, and a Mac run is
  never the baseline for a Purin run.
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

## Machine state record

`tools/b4_monitor.py` runs beside the trials (started and stopped by the run
script) and samples the machine every 5 seconds into `<run>/monitor/`:

- **Processes** (`processes.jsonl`): CPU use as a share of the whole machine
  (100% = all logical CPUs), split into the measured game (`-Dslabee.b4=true`),
  Gradle, the recorder itself, and everything else ("others"), plus the eight
  heaviest processes with their working sets. The OS idle process is excluded.
- **Counters** (`counters.csv`, Windows `typeperf`): processor time and utility,
  `% Processor Performance` (actual speed against the 3.6 GHz base, above 100%
  with turbo), `% Performance Limit`, the ACPI thermal zone temperature,
  `% Passive Limit` and throttle reasons, available memory, and disk time. On the
  reference Mac it records `pmset -g therm` (`CPU_Speed_Limit`) and free memory.

After the trials, `b4_monitor.py summarize` reads each trial's `latest.log` to
find every fixture's measurement window ("Measuring fixture" to "Measured") and
writes `monitor.md` and `monitor.json`, with per-window statistics and every
period in which other processes were busy, measured or not. A window is marked:

- **要確認 (check)** when other processes use 5% of the machine or more
  (about one of Purin's 20 threads) for over 10% of the window, or 25% at any sample;
- **制限あり (limited)** when the performance limit or passive limit falls below
  100 or a throttle reason is set;
- **メモリ不足 (low memory)** when available memory drops below 2 GB.

A marked window is not discarded automatically. `report.md` lists the marked
windows; compare their values with the other trials of the same fixture before
using them, and rerun the affected scenario if the marked value is the outlier.
The 5-second samples cannot show bursts shorter than a sample, and the thermal
zone is not the CPU core temperature; the performance limit and the measured
speed are the evidence for thermal throttling.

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

On Purin, the shortened check (2026-12-13) showed about 50 s of startup, world
creation and fixture building per trial. From that, one Purin night is estimated at
about 5 hours 50 minutes for `idle render save` (idle about 38, render 28, save 4
minutes per trial) and about 8 hours for all four scenarios (bubble about 25
minutes per trial). The first full night replaces these estimates with measured times.

**Deviation from the beta4.md starting values, confirmed by the pilot:** the
starting values are a 10-minute warm-up and a 15-minute measurement per full
scenario. Version 1 keeps the 10-minute warm-up and splits the measurement into
per-fixture windows (25 minutes of measurement for `idle`, 15 minutes for
`render`), because five fixtures × 15 minutes × 5 trials would not fit in one
night. The pilot report records each window's MAD so that a later version can
lengthen the windows if the variation is too large. The pilot found the windows
long enough (see [Pilot result](#pilot-result)).

For `fire`, warm up on the horizontal Double for 10 minutes once all 256 fires
have ticked. Rotate the five fixtures by trial number. Settle for at least 30 s,
with all sources ticking, all fixture chunks present on the client and the
server loaded-chunk count stable for 2 s. Fuel restoration continually dirties
render sections, so renderer quiescence is unsuitable here. Measure each fixture
for 3 minutes. The five-trial v3 suite appends `fire` after `bubble` in each
round, adding about 2 h 18 min plus startup and any additional settling.

## Running

On Purin (PowerShell, from a clean checkout of the commit to measure):

```powershell
python tools\b4_run.py D:\Dev\Logs\SlabeePerf\<name> 5
```

To measure an older commit that predates this script (such as the v1 baseline
`45d9a4f9`), check it out in a separate worktree and point the script at it; the
runner, the state record and the report always come from this version:

```powershell
git worktree add D:\Dev\Worktrees\Slabee-b4-base 45d9a4f9
python tools\b4_run.py D:\Dev\Logs\SlabeePerf\<name> 5 "idle render save" --repo D:\Dev\Worktrees\Slabee-b4-base
```

On the reference Mac, `tools/b4_run.sh ~/SlabeePerf/<name> 5` runs the same script.

The script records the machine, power plan, Purin mode and work lease, GPU and
driver, Java, Git commit, and dependency versions in `environment.txt`, runs the
trials, records the machine state (above), writes `events.jsonl` with the start and
end of every trial, notifies when it ends, and keeps for each trial `result.json`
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

The v2 defaults above refer to the v2 checkout. The v3 runner includes `fire`
in its default suite. Short combustion check (one trial, six seconds per fixture):

```bash
SLABEE_B4_WARMUP_SEC=4 SLABEE_B4_SETTLE_SEC=3 SLABEE_B4_MEASURE_SEC=6 tools/b4_run.sh build/b4-fire-smoke 1 fire
```

A normal feature PR runs only its affected scenarios (`tools/b4_run.sh <dir> 5 idle`).
Each Stage completion and the beta.4 release candidate run the full suite.
GitHub Actions never runs or judges this procedure.

### Purin pilot for the four new scenarios

After the current overnight run finishes, use a clean checkout of the recorded
v4 commit, Purin server mode and High performance. Leave the timing overrides
unset and use a fresh output path. From PowerShell:

```powershell
python tools\b4_run.py D:\Dev\Logs\SlabeePerf\stage14-v4-pilot 5 "random burst sponge falling"
```

Allow 7–8 hours for the four new scenarios. At 20 TPS the 20 fresh JVMs
require 20 × (10 min warm-up + 3 × (0.5 min settle + 3 min measurement))
= 6 h 50 min before startup, chunk readiness and reporting. All nine scenarios
take approximately 17–19 hours for five trials using the earlier suite estimates.
A second checkout for comparison takes another run of the same duration.

Check for 20 successful trials and three controls per trial in `summary.json`.
Review `monitor.md`, `environment.txt`, the JFR evidence, the measured waves,
MSPT and frame-time distributions, queue peaks and conservation checks.
Record flagged windows and repeat affected trials under matching conditions.
Retain the raw files and commit the pilot summary as described under Raw data.
After review, generate the separate v4 calibration with:

```powershell
python tools\b4_report.py thresholds D:\Dev\Logs\SlabeePerf\stage14-v4-pilot docs\perf\b4-thresholds-v4.json
```

The existing burst-time rule gives candidate thresholds for MSPT and frame
times. Review the medians, MADs and candidate values before adopting them.
Work counters determine trial validity and describe throughput. Comparisons
without a calibrated file report the new timings as informational.
For a short instrument check use one trial and e.g. 1/2/7 seconds for
warm-up/settle/measure. Keep those results separate from the pilot.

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

Version 3 applies the existing idle time rule to fire MSPT. The per-callback
timings and removal rates are descriptive. Any failed combustion check invalidates
the trial. Versioned fire comparisons require a v3 pilot on Purin.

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

Raw per-trial results, JFR recordings and the machine-state samples (hundreds of
MB per full run) stay outside Git, on Purin under `D:\Dev\Logs\SlabeePerf\<run name>\`
(on the reference Mac, `~/SlabeePerf/<run name>/`), outside `build/` so that
`gradlew clean` cannot delete them. The run's `report.md`, `summary.json`
(which includes every per-trial value), `monitor.md`, and `environment.txt` are committed under
`docs/perf/runs/<run name>/`, and the PR that cites a run names its folder.

## History

- v4 (2026-12-13): Added random, scheduled/neighbor, sponge and falling workloads. Purin calibration pending.

- v3 (2026-12-13): Added five combustion fixtures, scheduled-tick and burn-out
  timings, and checks for the surviving wool slots. Full fire pilot pending.

- v2 (2026-12-12, machine 2026-12-13): Added four active bubble tank fixtures after
  Stage 9b. Moved the fixed measuring machine to Purin (owner's decision, 2026-12-13)
  because the daily-use Mac is exposed to other apps; v1 Mac results become reference.
  Added the machine state record (`tools/b4_monitor.py`) and the cross-platform run
  script (`tools/b4_run.py`). The first Purin nights measure the v1 baseline commit
  `45d9a4f9` (idle, render, save) and then the current version (all scenarios).
  Full pilot and v2 thresholds pending.

- v1 (2026-11-30): Stage 1 pilot. Idle, render, and save/reload scenarios on
  `main` before feature code. Pilot `pilot-v1-2026-11-30` confirmed the
  per-fixture windows and produced `b4-thresholds-v1.json`.
