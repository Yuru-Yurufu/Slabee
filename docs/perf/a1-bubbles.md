# A1 bubble feasibility experiment

Install the matching Slabee and `*-a1-spike.jar` in a test world, on the host and each client. The add-on derives the current from the source underneath ordinary bubble column blocks. It adds no saved state or network messages.

## Contact and source thickness

A swimmer touching a source receives its velocity update even at the edge of the footprint. Both directions apply in collision order. At each cell Y, an entity receives the strongest Slabee update in each direction once per tick, even when it spans horizontally adjacent cells. Each additional water cell touched vertically contributes its own update. Full-block vanilla columns retain their individual callbacks. At a mixed vertical seam a submerged swimmer starting at rest gains 0.03 blocks/tick per contacted height before reaching a velocity cap.

| Contact | Up endpoint | Down endpoint |
| --- | --- | --- |
| Submerged | min(0.7 × strength, v + 0.06 × strength) | max(−0.3 × strength, v − 0.03 × strength) |
| At air surface | min(1.8 × strength, v + 0.10 × strength) | max(−0.9 × strength, v − 0.03 × strength) |

Strength is 0.5 for an exposed horizontal half. A contiguous matching half or full block directly underneath makes it 1. A vertical half is full strength over its half-width. Only the top of a horizontal Double can supply the column. Particle tracks follow the local direction and move half as fast over a half-strength source.

A boat at the surface selects the single source with the largest intersection with its footprint. Equal areas select the later X, then Z. The vanilla surface callback controls wobble, the 60-tick timer and passenger ejection. A rising boat launches at 2.7 with a player aboard or 0.6 otherwise. A sinking boat adds −0.7 to its vertical velocity and ejects its passengers. Half-strength sources halve these impulses.

One boat case remains open. A horizontal source over a matching vertical half can have two thicknesses within that single source. If the boat selects it and overlaps both thicknesses, the spike retains the vanilla impulse pending a strength rule. Swimmers use the strongest thickness they touch.

## Tests and instruments

- GameTests cover both axes and slot orders, grazing contacts, vanilla velocity caps, same-direction deduplication across cells, contiguous thickness, boat majorities and ties, dismounts, particle paths, initial chunk payload and an actual chunk unload/reload.
- In the five-block travel tests, survival players start submerged at rest and receive no input. Each server tick compares position and velocity in the full-strength vertical half, same-material horizontal Double, stacked halves and offset vertical pair against the vanilla source. All five fixtures take 13 ticks upward and 24 downward. A single horizontal half takes 23 and 43 ticks respectively.
- Two survival riders on eight-high tanks compare vanilla magma and mixed magma/soul. After the boats eject them, a separate player simulation supplies 84 successive movement packets to each server play handler. The test counts actual position-correction packets. Client rendering, input, network delay and LAN reconciliation require a client run.
- On Purin, mount a boat before entering the surface of an eight-high column and run `/a1boat <label>`. Compare the maximum observed boat rise against the corresponding vanilla control. For magma, also compare the dismount tick and the next 84 ticks of corrections. Repeat on the joining LAN client, recording from the rider.
- The graphical B4 scenario (`SLABEE_B4_SCENARIO=bubble` with `runB4`) compares 64 eight-high columns per fixture at a fixed camera and checks six client/server velocity samples. Use `/a1frames <label>` to record 1,200 frame intervals after 120 warm-up frames on a live client.
- The dedicated timing test rotates through four eight-high fixtures. Each tick it applies 1,000 underwater contact callbacks to distinct players, pigs, items and boats at heights 1/3/5/7. After 40 warm-up batches it reports 100 samples per fixture. A separate probe measures particle direction lookups at heights 8 and 64. Neither measurement includes drawing.

The source lookup follows contiguous bubble blocks down the same x/z on each query. Its cost grows with height. Mods and sounds that directly inspect the vanilla water cell's single `DRAG` property still see one value for the cell. The [five-trial timing archive](a1-headless.csv) describes the earlier area-weighted experiment.
