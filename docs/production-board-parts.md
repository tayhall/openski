# Production board: parts and net list

Input to the schematic for the design in [the spec](superpowers/specs/2026-11-15-production-board-design.md). Draft, not released: nothing here has been drawn, laid out or built.

**How this was checked.** Part facts below come from web search snippets of the manufacturers' pages and datasheets, not from reading the full datasheets. "Confirmed" means a snippet stated it. "Verify" means it comes from general knowledge or a third-party page and must be checked against the current datasheet before the schematic is released. The software side (pins, I2C addresses) was checked against this repo's firmware.

## Parts

| Ref | Part | Role | Confirmed | Verify before release |
|---|---|---|---|---|
| U1 | Espressif ESP32-S3-MINI-1-N8 | MCU, BLE, Wi-Fi, onboard antenna | 15.4 x 20.5 x 2.4 mm; N8 = 8 MB flash, no PSRAM; MINI-1 has the PCB antenna (MINI-1U is the connector version) ([Espressif datasheet](https://www.espressif.com/sites/default/files/documentation/esp32-s3-mini-1_mini-1u_datasheet_en.pdf)) | Antenna keep-out dimensions, the FCC ID and CE report for the exact revision, that GPIO48 is on a module pin (otherwise move the LED), strapping-pin list |
| U2 | ST LSM6DSOX | Accelerometer and gyro, wake-on-motion | Supply 1.71 to 3.6 V; independent I/O supply; SDO/SA0 high moves the address 0x6A to 0x6B ([ST](https://st.com/content/st_com/en/products/mems-and-sensors/inemo-inertial-modules/lsm6dsox.html)); firmware already drives it at 0x6A | INT2 routing and wake-up thresholds (already working in firmware, so this is a pin-name check only); LGA-14L footprint |
| U3 | ST LIS3MDL | Magnetometer | Core 1.9 to 3.6 V; I/O supply 1.71 V to Vdd+0.1 V; SDO/SA1 high moves 0x1C to 0x1E ([datasheet](https://www.espruino.com/datasheets/LIS3MDL.pdf)); firmware uses 0x1C | LGA-12 footprint; DRDY/INT pin name |
| U4 | TI BQ25185 | 1S charger, power path, NTC input | 3.0 to 18 V input, 25 V tolerant; battery Iq 4 uA typ, 5 uA max; charge current 5 mA to 1 A via ISET; input limit 100/500/1100 mA via ILIM/VSET; Li-ion and Li-poly ([TI datasheet SLUSF65](https://ti.com/lit/gpn/bq25185)) | **TS/MR is shared:** NTC thermistor or manual reset. A third-party page says the thresholds assume a 10 kohm, beta 3435 NTC and that an unused TS needs 10 kohm to GND; confirm both, and confirm the cold charge cut-off is at or above 0 degC, in TI's section 8.3.9. Pin-compatible I2C variant is the BQ25186 |
| U5 | TI TPS62840 | 3.3 V buck, 60 nA Iq | 60 nA typical Iq, up to 750 mA, 16 output steps set at VSET, DLC package 1.8 to 3.3 V in 100 mV steps ([TI](https://www.ti.com/product/TPS62840)) | The VSET resistor value for 3.3 V (not in the snippets), inductor and capacitor values, behaviour at 100 % duty near a 3.0 V cell (one revision says about 120 nA in that mode) |
| BT1 | 1S LiPo pouch, about 500 mAh, with protection and 10 kohm NTC | Cell | | A real part number from a supplier that provides UN38.3 and IEC 62133 reports; size, NTC beta, low-temperature rating |
| J1 | USB-C receptacle, 16-pin, sealed or IP-rated | Charge and USB flash | | Part with a sealing gasket; CC pull-downs 5.1 kohm each |
| D1 | USB ESD array, TVS on VBUS | Protection | | Part with low capacitance on D+/D- |
| SW1 | Sealed tactile switch | GPIO0 boot/wake | | |
| LED1 | One 0402 LED with series resistor | Status | | Light-pipe geometry |
| TP | Test pads: 3V3, GND, VBAT, SDA, SCL, TX0, RX0, D+, D-, GPIO0 | Production jig | | |

## Passive values (standard practice; verify against each datasheet's reference design)

| Where | Value |
|---|---|
| I2C pull-ups SDA/SCL to 3V3 | 4.7 kohm |
| U1 EN: pull-up and delay capacitor | 10 kohm to 3V3 and 1 uF to GND |
| U1 GPIO0 | 10 kohm pull-up; SW1 to GND |
| U1, U2, U3 supply pins | 100 nF each at the pin; 10 uF bulk near U1 |
| Battery divider | 100 kohm from VBAT to the ADC node (GPIO2), 100 kohm from the ADC node to GPIO1, 100 nF from the ADC node to GND (the firmware drives GPIO1 low to read and floats it in sleep, so the divider draws nothing in deep sleep) |
| J1 CC1/CC2 | 5.1 kohm to GND each |
| U4 | ISET, ILIM and TS parts per the TI datasheet. Charge current is a placeholder: 0.5 C of a 500 mAh cell is about 250 mA |

## Logical net list

Pin numbers are left out on purpose: assign them from each datasheet when drawing.

| Net | Connections |
|---|---|
| GND | all grounds, U1 thermal pad, shield |
| VBUS | J1 VBUS via TVS and fuse/protection, U4 IN |
| VBAT | BT1 +, U4 BAT, divider top |
| SYS | U4 SYS, U5 VIN |
| 3V3 | U5 output, U1 3V3, U2 VDD and VDDIO, U3 VDD and VDDIO, I2C pull-ups, pull-ups for EN and GPIO0 |
| NTC | BT1 NTC, U4 TS (with the bias network from the TI datasheet) |
| SDA | U1 GPIO5, U2 SDA, U3 SDA |
| SCL | U1 GPIO6, U2 SCL, U3 SCL |
| IMU_INT2 | U2 INT2, U1 GPIO4 (RTC-capable, wake source), no pull-up (firmware sets a pull-down) |
| MAG_INT | U3 INT/DRDY, U1 GPIO7 (unused by firmware yet) |
| BATT_ADC | divider midpoint, U1 GPIO2 |
| BATT_EN | divider bottom, U1 GPIO1 |
| LED | LED1 via resistor, U1 GPIO48 |
| BTN | SW1, U1 GPIO0 |
| USB_DP / USB_DN | J1, ESD array, U1 GPIO20 / GPIO19 (native USB) |
| U2 SDO/SA0 | tied to GND (address 0x6A) |
| U3 SDO/SA1 | tied to GND (address 0x1C) |
| U2 CS, U3 CS | tied to 3V3 (I2C mode) |

## Power budget (unmeasured targets, not results)

Deep sleep is the sum of: U4 battery Iq (4 uA typ), U5 Iq (60 nA), U1 deep sleep with RTC (Espressif quotes about 7 uA; verify), U2 in wake-on-motion (verify), U3 in power-down, and the divider at zero. Measure it on the first board (bring-up step 10); do not quote a battery life before then.

## Open points that block release

1. Read the TI TS/MR section and pick the NTC and the bias network for a cut-off at or above 0 degC.
2. Get the TPS62840 VSET value for 3.3 V and the recommended inductor.
3. Pick a real cell with transport and safety reports.
4. Confirm the U1 module pin list against the net list above.
5. Confirm the antenna keep-out and the certificate for the exact module revision before the layout is frozen.
