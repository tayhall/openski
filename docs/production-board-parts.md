# Production board: parts and net list

Input to the schematic for the design in [the spec](superpowers/specs/2026-11-15-production-board-design.md). Draft, not released: nothing here has been drawn, laid out or built.

**How this was checked.** Figures marked *datasheet* were read from the manufacturer's datasheet text (BQ25185 SLUSF65B, TPS62840 SLVSEC6D, LIS3MDL DS9463 rev 7, LSM6DSOX DS12814 rev 4, ESP32-S3-MINI-1 v1.7). Figures marked *derived* are my arithmetic from datasheet numbers. Anything marked *open* has not been read and must not be drawn from memory. Pins and I2C addresses were checked against this repo's firmware.

## Parts

| Ref | Part | Role | Status |
|---|---|---|---|
| U1 | Espressif ESP32-S3-MINI-1-N8 | MCU, BLE, Wi-Fi, onboard antenna. 15.4 x 20.5 x 2.4 mm, 8 MB flash, no PSRAM (*datasheet*) | Pins confirmed (below); footprint from Espressif's official KiCad library. **Open:** antenna keep-out distances (the module datasheet defers to Espressif's Hardware Design Guidelines), the FCC ID and CE report for this revision |
| U2 | ST LSM6DSOX | Accelerometer and gyro, wake-on-motion; I2C 0x6A with SDO/SA0 low. LGA-14L, 2.5 x 3.0 x 0.83 mm (*datasheet*) | Pins confirmed (below); **open:** the land pattern from the package drawing |
| U3 | ST LIS3MDL | Magnetometer; I2C 0x1C with SDO/SA1 low | Pins confirmed (below) |
| U4 | TI BQ25185 | 1S charger, power path, NTC input; 10-pin WSON, package DLH0010A, 2.2 x 2.0 mm, exposed pad 11 to GND | Pins, values and land pattern confirmed (below) |
| U5 | TI TPS62840DLC | 3.3 V buck, 60 nA typ Iq, 8-pin SON (package DLC0008B, 1.5 x 2 mm, no exposed pad) | Pins and values confirmed (below), including the 3.3 V resistor read from the datasheet table image |
| BT1 | 1S LiPo pouch about 500 mAh, with protection circuit and a 10 kohm NTC (25 degC) with beta 3435 | Cell | **Open:** a real part number with UN38.3 and IEC 62133 reports. The NTC must be the 10 kohm / 3435 type the charger is configured for, or the TS network needs compensating resistors |
| J1 | Same Sky UJ20-C-H-G-MSMT-P16-TR-67 | Sealed (IPX7) mid-mount USB-C receptacle, USB 2.0, charge and USB flash | Chosen 19 Nov 2026. Needs a **1.0 mm** board and sits in a notch in the board edge (sealing flange 1.5 mm past the edge, seals against the case wall). Footprint and STEP from the vendor via SnapMagic (licence: not redistributable standalone, so `hardware/board/footprints/SameSky.pretty/` is git-ignored; download from the Same Sky product page, KiCad format). The vendor's signal pads sit 0.15 mm from the notch wall, under PCBWay's 0.25 mm standard, so our copy of the footprint shortens them by 0.15 mm on the wall side (0.30 mm clearance) and lengthens the two small shield slots to 1.0 mm (PCBWay needs plated slot length/width of 2 or more); **check the connector's solder tails still land on the shortened pads**. **Open:** PCBWay sourcing / stock of this exact part |
| D1 | USB ESD array and TVS on VBUS | Protection | **Open:** part numbers |
| SW1, LED1 | Sealed tactile switch, 0402 LED | Boot/wake button on GPIO0, status LED on GPIO48 | |

## U1 ESP32-S3-MINI-1 pins used (*datasheet* Table 3-1)

| Net | GPIO | Module pin |
|---|---|---|
| 3V3 | | 3 |
| Button / boot | GPIO0 | 4 |
| Divider bottom leg (enable) | GPIO1 | 5 |
| Battery ADC | GPIO2 | 6 |
| IMU INT2 (wake) | GPIO4 | 8 |
| I2C SDA | GPIO5 | 9 |
| I2C SCL | GPIO6 | 10 |
| Mag INT | GPIO7 | 11 |
| USB D- / D+ | GPIO19 / GPIO20 | 23 / 24 |
| Status LED | GPIO48 | 30 |
| TXD0 / RXD0 (serial pads) | GPIO43 / GPIO44 | 39 / 40 |
| EN | | 45 |
| GND | | 1, 2, 42, 43, 46 to 65 |

Strapping (*datasheet* Table 4-1): GPIO0 weak pull-up (default 1); GPIO3 floating with no internal pull, so leave it unconnected; GPIO45 and GPIO46 weak pull-down. GPIO0 and GPIO46 select boot mode. EN: 10 kohm to 3V3 with 1 uF to GND (the datasheet summary states this; confirm against the module reference schematic).

## U2 LSM6DSOX pins, mode 1 (*datasheet* DS12814 Table 1)

1 SDO/SA0 (GND for 0x6A); 2 SDx (connect to VDDIO or GND: GND); 3 SCx (connect to VDDIO or GND: GND); 4 INT1 (unused, leave open); 5 VDDIO; 6 GND; 7 GND; 8 VDD; 9 INT2 (to GPIO4, the wake interrupt); 10 OCS_Aux (leave unconnected); 11 SDO_Aux (connect to VDDIO or leave unconnected: leave unconnected); 12 CS (tie to VDDIO: I2C mode); 13 SCL; 14 SDA. Decoupling: 100 nF ceramic on VDD and on VDDIO, close to the pins. These match the pin numbering I expected from the LSM6DSM family, but the KiCad `LSM6DSM` symbol still names pins differently, so draw U2 from this table.

## U3 LIS3MDL pins (*datasheet* Table 1)

1 SCL; 2 Reserved, connect to GND; 3 GND; 4 C1, 100 nF to GND; 5 Vdd; 6 Vdd_IO; 7 INT; 8 DRDY (leave open, unused); 9 SDO/SA1 (tie to GND for 0x1C); 10 CS (tie to 3V3: I2C mode); 11 SDA; 12 Reserved, connect to GND. Caps: 100 nF at Vdd, 1 uF low-frequency on the supply, plus C1 above.

## U4 BQ25185 (*datasheet*)

Pins: 1 SYS; 2 BAT; 3 STAT2; 4 CE (active low); 5 GND; 6 TS/MR; 7 ILIM/VSET; 8 ISET; 9 STAT1; 10 IN.

| Setting | Value | Source |
|---|---|---|
| Charge current | ICHG = 300 A.ohm / RISET, so **RISET = 1.2 kohm for 250 mA** (0.5 C of 500 mAh). The datasheet's 600 ohm gives 500 mA and 2.0 kohm gives 150 mA | KISET in the electrical table |
| Battery voltage and input limit | **RILIM/VSET = 18 kohm: VBATREG 4.2 V, ILIM500**. An open pin disables charging; a short leaves it in battery-only mode | Table 6-1 |
| CE | Tie to GND to enable charging | pin table |
| STAT1, STAT2 | Open-drain; leave floating (unused), or pull up to 3V3 through 10 kohm to read from a GPIO later | pin table |
| NTC | 10 kohm at 25 degC, beta(25/85) = 3435 K, on TS/MR. The pin sources 38 uA (ITSMR) | 6.3.9.1, electrical table |
| Cold trip | 1.0075 V rising (0.9575 to 1.0575 V). At 38 uA that is about 26.5 kohm, which on a 10 kohm / 3435 NTC is about **+2 degC** (range about 0.3 to 3 degC). *Derived* with the beta model; check against the NTC's resistance table. Charging stays off while the cell is colder than this, which meets the rule of no charging below 0 degC | electrical table |
| Hot trip | 0.115 V falling, about 3.0 kohm, about **60 degC** (*derived*). This is above the usual 45 degC LiPo charge limit, so a compensating resistor network may be wanted | electrical table |
| Capacitors | CIN at least 1 uF, 25 V rated; CSYS 10 uF nominal (1 to 100 uF); CBAT at least 1 uF | 7.2.2.3 |
| SYS | With VBATREG at 4.2 V (not above 4.3 V) SYS does not run in battery-tracking mode; below 3.6 V on the battery with an input present SYS is regulated to VMINSYS | 6.3.5 |

Risk to resolve: TS/MR doubles as a manual-reset input, and holding it low longer than tLPRESS enters factory mode (battery disconnect). The datasheet gives a button-press detection level of 90 mV with the adapter present (about 2.4 kohm, roughly 65 degC on this NTC by the same arithmetic). Check what an NTC reading below that level does with and without an adapter, and add a series resistor if a very hot cell could trigger factory mode.

## U5 TPS62840DLC (*datasheet*, older revision SLVSEC6D)

Pins: 1 GND; 2 VIN (4.7 uF ceramic required); 3 MODE (must be terminated: low is automatic PFM/PWM, high is forced PWM; tie low); 4 EN (tie to SYS); 5 VSET (resistor to GND); 6 STOP (DLC only, internal 450 kohm pull-down, tie to GND); 7 SW (to the inductor); 8 VOS (to the output capacitor); exposed pad to GND on the DGR package only.

| Setting | Value |
|---|---|
| Output | **3.3 V: VSET resistor 267 kohm (E96, 256.32 to 277.68 kohm)**, read from Table 1 (the TPS62840DLC column, last row) in the rendered datasheet page. No more than 100 pF of parasitic capacitance on VSET. The value is read once at start-up |
| Inductor | 2.2 uH, muRata DFE201612E (2.0 x 1.6 x 1.2 mm) or DFE201210S |
| Input capacitor | 4.7 uF |
| Output capacitor | Effective 3 to 40 uF; TI's example is 10 uF / 4 V X5R 0402, but 4 V is too low a rating for a 3.3 V rail once DC bias derates it, so use a 10 uF 10 V part |
| Dropout | Below VOUT + 30 mV in the input the device goes to 100 % duty cycle; Iq about 120 nA in that mode |

## Other passives

I2C pull-ups SDA/SCL to 3V3: 4.7 kohm (standard practice, not from a datasheet). Battery divider: 100 kohm from VBAT to the ADC node (GPIO2), 100 kohm from the ADC node to GPIO1, 100 nF from the ADC node to GND; the firmware drives GPIO1 low to read and floats it in sleep. J1 CC1 and CC2: 5.1 kohm to GND each. SW1: GPIO0 to GND with a 10 kohm pull-up to 3V3.

## Logical net list

| Net | Connections |
|---|---|
| GND | all grounds, U1 pins 1, 2, 42, 43, 46 to 65 |
| VBUS | J1 VBUS via protection, U4 IN |
| VBAT | BT1 +, U4 BAT, divider top |
| SYS | U4 SYS, U5 VIN and EN |
| 3V3 | U5 VOS and output capacitor, U1 3V3, U2 supply, U3 Vdd and Vdd_IO, I2C and EN and button pull-ups, U3 CS |
| NTC | BT1 NTC, U4 TS/MR (plus compensation network if needed) |
| SDA / SCL | U1 GPIO5 / GPIO6, U2, U3 pin 11 / pin 1 |
| IMU_INT2 | U2 INT2, U1 GPIO4 |
| MAG_INT | U3 pin 7, U1 GPIO7 |
| BATT_ADC / BATT_EN | divider midpoint to GPIO2, divider bottom to GPIO1 |
| LED, BTN | GPIO48, GPIO0 |
| USB_DP / USB_DN | J1, ESD array, GPIO20 / GPIO19 |
| Address straps | U2 pin 1 SDO/SA0 to GND (0x6A), U3 pin 9 SDO/SA1 to GND (0x1C) |

## Power budget (unmeasured)

Deep sleep is the sum of U4 battery Iq (4 uA typ, 5 uA max, *datasheet*), U5 Iq (60 nA typ), U1 deep sleep (Espressif quotes about 7 uA, not read here), U2 in wake-on-motion (open), U3 power-down, and the divider at zero. Measure it on the first board (bring-up step 10) before quoting a battery life.

## Open points that block release

1. Decide the TS network: confirm the cell NTC, whether the hot trip needs compensating, and what a very hot NTC does to the factory-mode input.
2. Antenna keep-out distances from Espressif's Hardware Design Guidelines (the module datasheet only shows a figure and defers to them), and the certificate for the exact revision.
3. Pick a real cell with transport and safety reports, and the USB-C and ESD parts.

## Generated net list

`hardware/board/boot_board.py` declares every part with the pins above and writes `hardware/board/boot_board.net` (KiCad netlist) and `erc.txt`. Run it with `python hardware/board/boot_board.py` (needs `pip install skidl`). It checks the connections that matter (GPIO4 to INT2, the two I2C devices on GPIO5/6, address straps, CS lines high, charger and buck wiring, no shorts between supply nets) and SKiDL's ERC reports no warnings or errors. Footprints: U1 uses Espressif's official footprint, U4 and U5 are generated from the TI package drawings by `make_footprints.py`, the rest are stock KiCad names (see `hardware/board/footprints/README.md`). This is a net list, not yet a drawn schematic or a PCB layout.

## Draft PCB: placement and routing

`hardware/board/make_pcb.py` (run with KiCad's own Python, which ships `pcbnew`) builds `boot_board.kicad_pcb` from the net list: a 42 x 28 mm rectangular outline, all 47 footprints placed, nets assigned, an antenna keep-out rule area at the -x end (4 mm deep, up to the module's first pad row; a placeholder until Espressif's guidelines give distances), `boot_board.kicad_pro` with a 0.15 mm clearance and track-width rule. `check_footprints.py` first confirms every net list pin exists as a pad in its footprint (it does). The module sits at the left with its antenna end at the -x edge, the USB-C at the +x edge with its opening facing the edge, the IMU toward the middle and the magnetometer at the top, away from the buck inductor and the charge input; the production test pads are on the underside, far from the antenna as Espressif's layout notes require for test points and USB/UART lines.

`route_pcb.py` exports the board to Specctra DSN, runs Freerouting 2.5.0 headless (it needs Java 25; the jar and a JDK are not in the repo, see the script's docstring), imports the result and adds GND pours on both layers, writing `boot_board_routed.kicad_pcb`: 635 track segments and 50 vias, all connections routed.

KiCad's design-rule check on the routed file (`kicad-cli pcb drc`, re-run 16 Nov 2026) gives no unconnected items, no shorts, and no clearance, track-width or thermal errors (the router is given a 0.15 mm default track width and GND pads are tied to the pour solid). What it still reports is silkscreen overlap and silk-over-copper noise (reference designators are crowded; the silk needs tidying before fab). The case's LED and button holes now sit over D2 and SW1 in the wall facing the board's y = 28 edge. The GCT USB-C receptacle has through-hole shield tabs and pegs that protrude below the board by an amount only its drawing gives; the cell is 0.4 mm below the PCB, so check that against the real part.

What this does **not** settle:

- It is an autorouted draft: nothing has been reviewed for signal integrity, return paths, the antenna region or the charger and buck current loops, and the router chose its own track widths. A person has to review and hand-tune it.
- The USB-C part is a placeholder from KiCad's library, the GCT USB4105-xx-A (16-pin, USB 2.0, four through-hole shield tabs and two locating pegs). It is not IP-rated, and its tabs and pegs protrude below the board, so the cell clearance in the case has to be checked. Choose the real sealed receptacle and swap the footprint.
- The antenna keep-out depth is a placeholder; the module datasheet only shows a figure and Espressif's Hardware Design Guidelines have to give the distances.
- The cell connector, button and LED positions follow the case sketch loosely; the case holes in `hardware/enclosure/boot_case.scad` need to be moved to match.
- No stack-up, impedance or controlled-RF-trace decision, and no fab rule set beyond the clearance and width above.
