# Snap pod concept: coin cell, nRF52, standard two-snap strap (28 Nov 2026)

Status: CONCEPT. No board is designed, nothing is printed, no strap or boot has been measured. Every figure marked (est.) is my
estimate, not a measurement. Case geometry: `hardware/enclosure/snap_pod.scad`.

## The idea
A heart-rate-strap pod: the user clicks it onto a cheap two-snap chest strap and wraps the strap round the boot cuff. No
threading, no sewing, no USB port to seal, no charger, no lithium pack to ship. The cell is a replaceable coin cell, like a
Polar or Garmin pod.

## Why it cannot reuse the current board
The ESP32-S3 draws radio peaks of well over 100 mA, which a coin cell cannot supply, so this is a different board: a small
certified nRF52 module, an LSM6DS3TR-C IMU, a CR2450 holder, no charger, no USB. The portable maths in `lib/Motion` carries
over; `BluetoothService`, the recorder, sleep and the IMU driver need an nRF port (see the XIAO nRF52840 discussion).

## Battery and power budget (est.)
Published figures used:
- CR2450: 620 mAh nominal, 24.5 mm diameter, 5.0 mm tall, rated 0.8 mA standard and 3 mA maximum continuous, 50 mA pulses
  (the data sheets I found; one lists -30 to +70 C; I found no capacity-at-low-temperature figure).
- LSM6DS3TR-C: 0.90 mA in combined high-performance mode (ST product page).
- Polar H10 for comparison: CR2025, 165 mAh, about 400 h (Polar), so about 0.41 mA average, rated down to -10 C.

My estimate for our pod: IMU 0.9 mA, plus MCU and BLE about 1 to 1.5 mA while streaming, so about 2 to 2.5 mA. That is under the
cell's 3 mA maximum, but well above the 0.8 mA standard load, so expect to get well under 620 mAh out of it. Roughly 170 h at room
temperature and perhaps half that in the cold (est., unverified). A recording-only mode (radio off) or the IMU in low-power mode
would stretch it. Needs a real measurement on a prototype and a cold test before any claim is made.

## Mechanical: the finding that matters
A standard pod is about 65 mm long along the strap (Polar H10: 65 x 34 x 10 mm). The snaps sit about 45 mm apart along the
strap (generic "universal" spacing; the Polar H10 is NOT the same). On a chest that is fine. On a boot cuff of about 60 mm radius
(ASSUMED) a 65 mm rigid pod would rock: the ends drop about 9.6 mm below the centre. `snap_pod.scad` shows what following the
surface costs: the pod ends up 15 mm thick at the centre and about 24.6 mm tall at the ends, a bridge shape. Options:
1. Mount it somewhere flatter or larger in radius (thigh, shin front, a back plate), not the cuff.
2. Make the pod shorter than 45 mm snap spacing allows, which means non-standard snaps and a non-standard strap.
3. Keep a flat back and rely on a soft strap and foam pad. It will rock.
4. Rotate the pod so the SHORT axis follows the strap. That is the loop-through strap case, not snaps.
This needs a real boot measurement before it goes further.

Thin-wall check (PCBWay's 1 mm rule, sliced at several heights): the shell passes; the back plate passes at the centre but shows
thin slivers 5 mm below the centre, where the curved back meets the snap pockets and the corners. A flatter back or a different
snap layout removes them.

Other mechanical points in the file: two-part (shell plus back plate), a flat sheet gasket, four M2 x 6 screws from the underside,
the back plate comes off to change the cell, and the two snap sockets are plain pockets that must be redesigned around the
real socket hardware once a strap is in hand.

## Cost (est.)
Parts per pod at 100: nRF52 module 3 to 5, IMU 1.5 to 2, coin holder 0.5 to 1, cell about 1, board and assembly 5 to 8
(far fewer parts than rev 2.2), case 5 to 7 (smaller), strap 2 to 11 depending on whether the strap is custom or generic. About
GBP 18 to 35 per boot, two per skier. No quotes behind these.

## What is unverified or missing
- All power figures above; real nRF52 current; coin-cell performance at -10 C and below with BLE bursts (needs a bulk capacitor).
- Snap spacing, socket size and strap width: buy a cheap strap and measure.
- Programming without USB: pogo pads or a Tag-Connect footprint, and Bluetooth DFU for updates.
- Compliance: the module's radio certification, plus the product's own marking.
- The board: 52 x 26 mm outline with four notches for the screw posts at x = +/-18, y = +/-12.8, and the nRF52 module away from metal.

## Recommended next steps
1. Buy one generic two-snap strap and measure snap pitch, stud size, strap width and thickness.
2. Measure the real cuff radius and decide where the pod sits (see mechanical finding).
3. Bench-measure an nRF52 dev board plus an LSM6DS3TR-C running our recording loop on a CR2450, at room temperature and in a freezer.
4. Only then design the board and finish the case.
