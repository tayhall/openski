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
20 uA/MHz (2.6 mA running CoreMark at 128 MHz); sleep 0.7 to 2.9 uA (S). Supply range 1.7 to 3.6 V (S, data sheet key features), so a
coin cell can feed it directly with no regulator, down to about 1.7 V. System ON idle 2.9 uA (S, quoted from the data sheet in a Nordic forum thread, not
checked in the PDF). Operating temperature: sources conflict, -40 to +85 C in one Nordic answer, -40 to +105 C in the key-features page and on the module listings.

### IMU
| Part | Current (S) | Notes |
|---|---|---|
| LSM6DSOX | 0.55 mA high-performance combo | Same chip as today's boots, so the existing driver carries over |
| LSM6DS3TR-C | 0.90 mA high-performance combo | Cheaper, near-compatible, slightly noisier (E) |
| BMI270 | 0.685 mA typical, normal mode | Different driver |
| ICM-42670-P | about 0.55 mA 6-axis (table messy, verify) | Different driver |
| ICM-45686 | about 0.2 mA, vendor claim | Unchecked |
The IMU is the biggest steady load. In ST's LSM6DSOX data sheet (DS12814 Rev 3, Table 3, read from a SparkFun-hosted copy; supply 1.71 to 3.6 V, -40 to +85 C), the accelerometer alone draws 170 uA in high-performance mode and
about 26 uA at 50 Hz in low-power mode (S, an Alldatasheet copy of ST's data sheet, revision not confirmed), so the gyro accounts for most of the
0.55 mA (about 0.38 mA by subtraction, E). The data sheet gives no gyro-only or per-ODR gyro figure: only the 0.55 mA combo figure. ST says the wake-up and activity/inactivity blocks add negligible power. Lever: run
accelerometer-only until motion is detected and switch the gyro on only while skiing.

### Coin cells
| Cell | Size | Capacity | Notes |
|---|---|---|---|
| CR2032 | 20 x 3.2 mm | about 225 mAh | Smallest and thinnest; weakest in the cold |
| CR2450 | 24.5 x 5.0 mm | 620 nominal (Panasonic Feb 2026 sheet; other makers 550 to 620) | Panasonic rates continuous drain at only **0.2 mA**; other makers quote 0.8 mA standard, 3 mA max, 50 mA 1 s pulses. Operating -30 to +85 C (Panasonic) |
| CR2477 | 24.5 x 7.7 mm | 1000 nominal (Panasonic July 2024 sheet), rated continuous drain 0.2 mA, -30 to +85 C | 2.7 mm thicker than a CR2450 |
Cold: Energizer says capacity is lost temporarily in extreme cold because internal resistance rises. Panasonic's CR2450 sheet (read from the chart
image) shows, at a light 420 uA load (6.8 kohm), run time to 1.8 V at -10 C within about 5 percent of 20 C, with the voltage plateau about 0.15 V
lower (about 2.7 V against 2.85 to 2.9 V). Its capacity-versus-load chart at 20 C gives roughly 500 to 550 mAh at 1 mA (3 kohm), about
580 at 0.65 mA, and about 630 at 0.3 mA or less (cut-off 2.0 V). Nothing below -10 C and nothing for pulses.

Panasonic CR2032 and CR2477 charts, read off the images (rough, plus or minus 10 percent):
- CR2477 at 1.06 mA (2.7 kohm): about 970 h at 20 C and about 800 h at 0 C (about 83 percent); the capacity-versus-load chart gives roughly 850 to 900 mAh at 1 mA at 20 C and about 730 at 0 C.
  Its voltage at 50 percent depth is about 2.5 V at 0 C against about 2.7 V at 20 C.
- CR2032 at 190 uA: about 1100 h at -10 C against about 1150 h at 20 C. At 1 mA the capacity chart gives roughly 160 mAh at 20 C and about 125 at -10 C
  (about 125 to 160 h); at 3 mA about 150 and 110.
- Internal resistance, from the voltage-versus-load charts at 50 percent depth: a CR2032 at -10 C falls from about 2.9 V at light load to about 2.3 V at 2 mA, so
  roughly 300 ohm effective; at 20 C about 120 ohm. A 5 mA radio burst through 300 ohm drops 1.5 V, which takes a 3 V cell below the nRF54L15's 1.7 V minimum.
  So a bare CR2032 will brown out in the cold without a bulk capacitor; the CR2450 and CR2477 have lower resistance (CR2450 curve nearly flat to 2 mA at 20 C).

### Holders and extras
CR2032 SMD holders GBP 0.04 to 0.78 (LCSC, Farnell, Maplin). CR2450 SMD holders: LCSC MYOUNG about $0.15 to $0.37 each (MY-2450-01, MY-2450-03,
BS-24-B5AM007), RS PRO about SGD 2.17 (Singapore listing), Renata SMTU-2450N-1-LF listed at Farnell, price not captured. No CR2477 holder found.
Optional SPI flash for on-pod logging: Winbond W25Q16JV 16 Mbit (2 MB) about $0.20 to $0.35, W25Q32JV 32 Mbit (4 MB) about $0.24 to $0.47 (LCSC, USON8).
A bulk capacitor for radio bursts and a few passives: pence each (E).

## Power budget (E, 3 V)
| Mode | IMU | MCU and radio | Total |
|---|---|---|---|
| Live stream at 52 Hz, 30 ms connection interval | 0.55 mA (LSM6DSOX) | about 0.2 to 0.4 mA | about 0.8 to 1.0 mA |
| Events and 1 Hz state only | 0.55 mA | about 0.1 mA | about 0.65 mA |
| Idle, wake on motion | accelerometer in low power about 0.026 mA at 50 Hz (S, ST DS12814 Rev 3 Table 3) | about 0.003 mA (S, 2.9 uA System ON idle) | about 0.03 mA |
| Live stream with gyro duty-cycled (gyro on while moving only) | 0.03 mA idle, 0.55 mA moving | as above | depends on how long the skier moves |
Life on a CR2477 at about 1 mA: about 970 h at 20 C and about 800 h at 0 C (S, chart at 1.06 mA). Life on a CR2450 at 0.65 to 1.0 mA, using Panasonic's chart: about 520 to 580 mAh, so roughly 520 to 890 h at 20 C (E), and perhaps 80 to 95 percent of that
at -10 C by extrapolating the 420 uA curve (E; nothing colder in the sheet). CR2032 (about 225 mAh nominal) roughly a third of that. All unmeasured. Note
both loads are several times Panasonic's 0.2 mA rated continuous drain, so I would treat the low end as the planning figure. The IMU dominates, so
the lever is the IMU mode, not the MCU.

## Cell choice in one line
CR2032: too weak (about 125 to 160 h at 1 mA, high resistance in the cold, needs a bulk capacitor). CR2450: 5.0 mm tall, about 520 to 890 h. CR2477: 7.7 mm tall, about 800 to 970 h, lowest resistance. For a pod about 10 mm thick the CR2450 is the fit.

## Concepts
1. **Minimal pod:** nRF54L15 module + LSM6DSOX + CR2450, Bluetooth only, the phone records. Fewest parts.
2. **Logger pod:** concept 1 plus a small SPI flash, so the pod records a run itself and the phone downloads it at the lift (as the current boots do). The nRF54L15 has 1.5 MB non-volatile memory shared with the program, so external flash is likely needed for ten-minute runs (E).
3. **Lean pod:** cheaper IMU (LSM6DS3TR-C) and a smaller nRF part: lowest cost, tightest limits. The smaller parts do not save money: nRF54L05 modules are
   Raytac AN54LQ-05 about EUR 3.31 to $3.85, Arad MN54L-P05 EUR 3.97, Fanstel BM05M EUR 4.93 (about 3.40 at 500), about the same as nRF54L15 modules; nRF52810 only
   as a bare chip (LCSC $2.47 at 1, $1.40 at 1000). So stay with the nRF54L15 module.
   Module sizes found: Raytac AN54LQ-15 and -P15 (PCB antenna) 13.7 x 9.5 x 1.8 mm (Nordic lists 2.05 mm tall); Raytac AN54LV-P15 6.4 x 8.4 x 1.5 mm;
   Insight SiP ISP2454 8.0 x 8.0 x 1.0 mm with integrated antenna; Ezurio BL54L15 14 x 10 x 1.6 mm; Minew ME54BS01 and ME54BS03 (U.FL) 23.2 x 17.4 x 2 mm, too big for a 36 mm pod. Antenna keep-out for the Raytac and Minew parts not published in what
   I found; generic guidance is antenna at the board edge with no copper or metal beneath or beside it (one vendor says 10 mm clear). Plan the cell away from the antenna end.
4. **Buffered pod:** any of the above plus a 100 to 220 uF capacitor across the cell, so a cold cell with high resistance can still feed radio bursts without a brown-out.

## Rough cost per pod at 100 (E, GBP)
Module 3.0 to 3.6 (less at volume); IMU 1.5 to 3.5; holder 0.15 to 0.5 (CR2450, LCSC); cell 0.5 to 1.5 (unsourced); passives 0.3; optional 2 MB flash 0.2 to 0.3;
board 1 to 2; assembly 1 to 3. About **GBP 8 to 13 per pod**, against about 23.50 for the current board and assembly at 10.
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

## Still not found
Cell resistance and capacity at -20 C (Panasonic's CR2450 chart stops at -10 C, CR2477 plots -10 and -40 C only for voltage); LSM6DSOX gyro-only current and its
low-power gyro modes (not in the data sheet table; ST application note AN5272 might have it); exact antenna keep-out for the Raytac AN54LQ and
Minew modules; whether radio-burst brown-out behaves as the chart-derived resistance suggests (needs a bench test).
