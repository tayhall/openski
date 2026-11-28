# Compact strap pod case, case first (28 Nov 2026)

File: `hardware/enclosure/boot_pod_watch.scad`; renders in `hardware/fab/review/watch/` (untracked). Not printed or test-fitted.

## What it is
A two-part printable case, 48.8 x 38.8 x 15.8 mm plus 2.4 mm rails underneath, with a 26 mm strap channel across the back (the
same idea as `boot_case_strap.scad`). The strap runs across the short axis, round the leg; any 25 mm strap up to 2.0 mm thick works
(ASSUMED). The user threads the strap through the channel and fastens it: no snaps, bars or sewing. A flat 0.8 mm silicone sheet gasket sits on the rim
(splash resistance only, not an IP rating). Four M2 x 6 non-ferrous screws enter from the underside into posts hanging from the lid.

## The cavity is the retrofit envelope
44 x 34 x 11 mm, corner posts 4.4 mm. Two stacks were checked by cutting the case against solid models of them (the intersection is empty = no interference):
- **A, coin-cell nRF54L15 board:** 34 x 30 x 1 mm board with 1.6 mm corner notches, CR2450 in a holder 6.5 mm under it, a 13.7 x 9.5 x 2.0 mm module (Raytac size) on top. Top of stack 9.5 mm, 1.5 mm to spare.
- **B, XIAO ESP32-S3:** 21 x 17.8 x 3.5 mm on a flat 5 x 20 x 30 mm LiPo (a 502030-size cell is ASSUMED, not a part we have a data sheet for), USB-C at the +x end. Build `usb=true` for the 9.4 x 3.6 mm window in that wall. The XIAO's end face touches the wall flush (zero overlap).
Not for: the rev 2.2 board (56 x 28 mm, 14 mm stack) or the 350 mAh EEMB cell: use `boot_case_strap.scad`.

## Checks run
Fit probes above; thin-feature slices (PCBWay 1 mm rule) on both parts: all nine slices (base z -1.5 to 16.5, lid z 0.5 to 4) came back clear.

## Assumptions and open items
- Cavity heights and board sizes come from data sheets and drawings, not measurement. The XIAO height and the LiPo are estimates.
- No USB window or opening for a wake button on variant A; programming pads and the antenna end need to be planned with the board (keep the module's antenna end away from the cell).
- The USB-C window is unsealed: splash only.
- Strap channel assumes a flat boot surface. On a 60 mm radius cuff the short axis (38.8 mm) rocks about 3 mm; the strap tension should hold it.
- Plastic: nylon (PA12) black, as before. Black ABS is only rated to -10 C and off-white ASA to -30 C for the Takachi SMW case, which is not used here.
