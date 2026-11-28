# Coin-cell pod: options, parts, cost and hardware limits (28 Nov 2026)

Desk research only. Nothing here is measured. (S) = from a listing or data sheet found by search, (E) = my estimate. Prices are
single-unit listings from several currencies and dates, ex VAT unless stated: indicative, to be re-quoted. This revises the power
estimate in `snap-pod-concept.md` (that note assumed an ESP32-class load; with an nRF54L15 and the IMU the load is lower).

## What a coin-cell board has to do
Stream or log 6-axis motion at about 104 Hz, send half-turn events and state over Bluetooth, survive a cold boot cuff, and run for
at least a few ski days on one cell, with no USB and no charger.

## Parts found

### Radio and processor
| Option | Price (S) | Notes |
|---|---|---|
| nRF54L15 bare chip (QFN) | LCSC about $4.34 at 1, $2.64 at 1000; DigiKey UK about GBP 2.77 at 1 | Needs our own RF layout and antenna: not for a first board |
| Raytac AN54LQ-15 / AN54LV-15 (nRF54L15 module) | EUR 3.48 / 3.65 at 1 | Pre-certified module, antenna included |
| Minew ME54BS03 (nRF54L15 module) | GBP 3.61 at 1 (DigiKey UK) | |
| HJSIP HJ-N54L-SM-15 (nRF54L15 module) | EUR 3.31 at 1 | Marketplace seller |
| Fanstel BM15C (nRF54L15 module) | EUR 6.76 at 1, 4.68 at 500 | |
| nRF52832 modules (Fanstel BM832, Arad MN52M-C32) | GBP 5.87 at 1, 4.22 at 250; EUR 4.84 | Older chip: dearer than the nRF54L15 modules and draws more |

The nRF54L15 modules are cheaper than the nRF52832 ones and use less current, so I would base the pod on an nRF54L15 module.
Radio current (Nordic): about 4.8 mA TX at 0 dBm and 3.4 mA RX at 3 V (a DC/DC-specific figure of 3.7 mA TX also appears); CPU about
20 uA/MHz (2.6 mA running CoreMark at 128 MHz); sleep 0.7 to 2.9 uA (S). Supply range not yet checked against the data sheet.

### IMU
| Part | Current (S) | Notes |
|---|---|---|
| LSM6DSOX | 0.55 mA high-performance combo | Same chip as today's boots, so the existing driver carries over |
| LSM6DS3TR-C | 0.90 mA high-performance combo | Cheaper, near-compatible, slightly noisier (E) |
| BMI270 | 0.685 mA typical, normal mode | Different driver |
| ICM-42670-P | about 0.55 mA 6-axis (table messy, verify) | Different driver |
| ICM-45686 | about 0.2 mA, vendor claim | Unchecked |
The IMU is the biggest steady load. A lower-power ODR or the gyro in its low-power mode would cut it; I have no verified figure at our rate.

### Coin cells
| Cell | Size | Capacity | Notes |
|---|---|---|---|
| CR2032 | 20 x 3.2 mm | about 225 mAh | Smallest and thinnest; weakest in the cold |
| CR2450 | 24.5 x 5.0 mm | 620 nominal (Panasonic / Energizer data sheets: 550 to 620 mAh depending on maker and load) | Rated 0.8 mA standard, 3 mA max continuous, 50 mA 1 s pulses |
| CR2477 | 24.5 x 7.7 mm | about 1000 (E) | No data sheet found: unverified |
Cold: Energizer says capacity is lost temporarily in extreme cold because internal resistance rises. I found no numbers at -20 C.
Operating range of a CR2032 listing is -30 to 60 C. The CR2450 data sheets I found list -30 to +70 C.

### Holders and extras
CR2032 SMD holders GBP 0.04 to 0.78 (LCSC, Farnell, Maplin). I found no CR2450 or CR2477 holder prices. Optional SPI flash for
on-pod logging, a bulk capacitor for radio bursts, a few passives: pence each (E).

## Power budget (E, 3 V)
| Mode | IMU | MCU and radio | Total |
|---|---|---|---|
| Live stream at 52 Hz, 30 ms connection interval | 0.55 mA (LSM6DSOX) | about 0.2 to 0.4 mA | about 0.8 to 1.0 mA |
| Events and 1 Hz state only | 0.55 mA | about 0.1 mA | about 0.65 mA |
| Idle, wake on motion | IMU wake-up mode, figure not found | about 0.003 mA | not estimated |
Life on a CR2450 at 0.65 to 1.0 mA: roughly 450 to 550 h at room temperature, perhaps 40 to 60 percent of that in the cold
(Energizer gives no number); CR2032 about a third of that. All unmeasured. The IMU dominates, so the lever is the IMU mode, not the MCU.

## Concepts
1. **Minimal pod:** nRF54L15 module + LSM6DSOX + CR2450, Bluetooth only, the phone records. Fewest parts.
2. **Logger pod:** concept 1 plus a small SPI flash, so the pod records a run itself and the phone downloads it at the lift (as the current boots do). The nRF54L15 has 1.5 MB non-volatile memory shared with the program, so external flash is likely needed for ten-minute runs (E).
3. **Lean pod:** cheaper IMU (LSM6DS3TR-C) and a smaller nRF part (nRF54L05 or nRF52810, not researched): lowest cost, tightest limits.
4. **Buffered pod:** any of the above plus a 100 to 220 uF capacitor across the cell, so a cold cell with high resistance can still feed radio bursts without a brown-out.

## Rough cost per pod at 100 (E, GBP)
Module 3.0 to 3.6 (less at volume); IMU 1.5 to 3.5; holder 0.5 to 1.5 (CR2450, unsourced); cell 0.5 to 1.5 (unsourced); passives, optional flash
0.5 to 1; board 1 to 2; assembly 1 to 3. About **GBP 9 to 13 per pod**, against about 23.50 for the current board and assembly at 10.
Round printed pod 4 to 6 (E). Strap not included. Nothing above has been quoted.

## Hardware limits and open questions
- **Cold and cell resistance:** voltage sags under radio bursts; needs the bulk capacitor and a supply-range check on the chip.
- **No USB:** programming via test pads or a Tag-Connect footprint, updates over Bluetooth (MCUboot). Pads must stay reachable.
- **Antenna:** a module near a metal coin cell and a body or snow-wet boot will detune. Needs the antenna end free of the cell.
- **Firmware:** a port to the nRF Connect SDK (Zephyr). `lib/Motion` is portable; Bluetooth, recorder, sleep and IMU driver are rewrites.
- **Recording:** minutes of storage on 1.5 MB internal memory versus external flash: not calculated against our record size.
- **Wake and sleep:** IMU wake-on-motion current not found.
- **Safety and rules:** coin cells are a swallowing hazard; consumer products need a secure battery compartment. Rules not checked.
- **Certification:** a certified module helps but the finished product still needs its own marking.
- **Size:** CR2450 5.0 mm plus holder, board and module puts a round pod near 36 mm across and 10 to 11 mm thick (E), similar to Movesense (36.6 x 10.6 mm).

## Not found, to research next
CR2450/CR2477 holder prices; CR2477 data sheet; capacity of CR2032 and CR2450 at -10 and -20 C; LSM6DSOX current at 52 and 104 Hz in
low-power modes and its wake-on-motion current; nRF54L15 supply voltage range and System ON idle current; nRF54L05 and nRF52810
module prices; SPI flash prices; module sizes and antenna keep-out.
