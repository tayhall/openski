# How the pod attaches to a ski boot, end to end (28 Nov 2026)

Status: worked out on paper, nothing tried on a boot. Strap sourced as a specification and candidates, not tested.

## What other products do (sourced)
- **Carv 2** clips onto the boot's existing power strap, anywhere along it, and recalibrates its position every session. Its maker says the clip
  accommodates different strap thicknesses; users report it will not clear a power-strap buckle on the outside and warn against the rear of the cuff
  ([Carv](https://getcarv.com/sensors), [Carv boot compatibility](https://getcarv.com/blog/boot-compatibility)). Carv 1 was a 3 mm insert between shell and liner.
- **PIQ** (Rossignol) ships a separate strap that goes round the boot.
- Research rigs use a strap-mounted IMU on the cuff (Frontiers, Salzburg Research).
Our `docs/poc-plan.md` decision is the top of the boot cuff near the calf; the `boot_pod.scad` concept clipped to the cuff lip with a hinged metal clip.

## Two workable attachment routes
1. **Dedicated strap round the cuff (our case, built):** the strap runs through the 26 mm channel under the pod, round the cuff, and closes with the strap's own
   cam buckle or hook-and-loop. No knots, no sewing, nothing for the case to latch.
2. **Clip onto the power strap (Carv 2 route, not built):** a hooked clip on the pod back grips the power strap. No extra strap, no circumference to
   fit, proven by Carv, but needs a clip designed around the strap's width and thickness, which are unknown here.

## Design envelope: any ski boot (decided 28 Nov 2026)
The pod must fit any boot, so it is designed for a cuff or strap-loop diameter of **10 to 35 cm, nominal 15 cm** (the user's range, not measured from boots).
| Diameter | Loop length (circumference) | Short axis rock (38.8 mm pod, E) |
|---|---|---|
| 10 cm | 31 cm | 3.9 mm |
| 15 cm (nominal) | 47 cm | about 2.5 mm |
| 20 cm | 63 cm | 1.9 mm |
| 35 cm | 110 cm | 1.1 mm |
(rock = how far the pod's long edges sit off the boot on a cylinder; the strap takes up the gap. The pod's long axis runs up the leg, where the boot is straight, so only the short axis matters.)
Strap length needed is the loop plus about 10 to 15 cm for the buckle or overlap: roughly 45 cm at the small end, 60 to 65 cm at 15 cm, 125 cm at 35 cm. One strap cannot do the whole range without a long dangling tail, so plan **two strap lengths**: a short one (about 70 cm, covers 10 to 19 cm) and a long one (about 125 cm, covers 18 to 35 cm), or one hook-and-loop wrap strap long enough to be doubled back on itself. A stretchy hook-and-loop strap also absorbs some of the spread.
The whole range can be tested without a boot: wrap the strap round a 100 mm, a 150 mm and a 350 mm cylinder (pipe, bucket, bin).

## The strap
Needs: about 25 mm wide, up to 2.0 mm thick (ASSUMED), no sewing, tough in the cold, long enough for the cuff.
- **Length:** see the design envelope above. For reference, one reviewer measured a loosely buckled cuff top at about 18 in (46 cm) and boots are made for calves up to about 15 to 16 in (38 to 41 cm), consistent with the 15 cm nominal. A 63 cm (25 in) strap covers roughly 10 to 15 cm diameter.
- **Candidate:** a 25 in (63 cm), 25 mm nylon strap with a nylon cam buckle (Voile style), about GBP 8 to 10. Alternatively a 25 mm hook-and-loop wrap.
  Sewn buckle on one end only: thread the free end through the pod channel, so the buckle never has to pass through it.
- Not yet known: the real webbing thickness of any candidate. Measure before freezing `rail_h`.

## How it goes on (case: `boot_pod_watch.scad` or `boot_case_strap.scad`)
1. Feed the free end of the strap through the channel under the pod (the pod slides along the strap).
2. Wrap the strap round the cuff, pass the end through the buckle, pull tight (or overlap the hook-and-loop end).
3. Tension holds the pod. The short axis of the pod (38.8 mm in the watch case, 37.4 mm in the strap case) follows the cuff.

## Risks that remain, and how to settle them
- **The strap may slide down the tapered cuff** (the cuff widens towards the calf, so a tight strap drifts toward the narrower part). Test positions: just under the
  cuff top rim, just above or below the power strap, or directly on the power strap. An anti-slip TPU or silicone pad under the pod would help.
- **Buckle clearance** with the boot's own buckles and power strap: test on the real boot.
- **Rocking on the curve:** the short axis is 38 mm; on a 60 mm radius cuff that is about 3 mm.
- **Boot dimensions are not needed for the case**, which is designed for the 10 to 35 cm range. The power-strap clip route would still need typical power-strap widths and thicknesses across brands, which I have not found.
