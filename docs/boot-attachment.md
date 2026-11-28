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

## The strap
Needs: about 25 mm wide, up to 2.0 mm thick (ASSUMED), no sewing, tough in the cold, long enough for the cuff.
- **Length:** one reviewer measured a loosely buckled cuff top at about 18 in (46 cm); a typical boot is designed for calves up to 15 to 16 in (38 to 41 cm)
  (secondary sources, one boot, a rough benchmark). A 63 cm (25 in) strap gives about 17 cm of slack at 46 cm, enough to thread through the pod and the buckle.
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
- **The strap-position measurements still needed from the real boot:** cuff circumference at the intended spot, power-strap width and thickness, and the room between the top buckle and the power strap.
