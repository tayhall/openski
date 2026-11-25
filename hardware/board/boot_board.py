"""OpenSki production boot board: net list generated with SKiDL.

Source of truth for the connections is docs/production-board-parts.md, whose pin tables come from the
datasheets (BQ25185 SLUSF65B, TPS62840 SLVSEC6D, LIS3MDL DS9463, LSM6DSOX DS12814, ESP32-S3-MINI-1 v1.7).
Every part is declared here with explicit pins, so no KiCad symbol library is needed.

Run:  python hardware/board/boot_board.py     (writes boot_board.net and erc.txt next to this file)

Draft. Footprints: Espressif:ESP32-S3-MINI-1 is Espressif's official one (CC-BY-SA 4.0, see footprints/README.md);
OpenSki:BQ25185_* and OpenSki:TPS62840_* are written by make_footprints.py from the TI package drawings; the rest are
stock KiCad library names. Library paths are in fp-lib-table. Nothing here has been laid out or built.
"""
import os
import re
import sys

# SKiDL warns when it cannot find KiCad libraries; this script does not use them.
os.environ.setdefault("KICAD_SYMBOL_DIR", os.path.dirname(os.path.abspath(__file__)))

import skidl  # noqa: E402
from skidl import Part, Net, Pin, SKIDL, ERC, POWER, generate_netlist  # noqa: E402

HERE = os.path.dirname(os.path.abspath(__file__))
KINDS = {
    "io": Pin.types.BIDIR,
    "in": Pin.types.INPUT,
    "out": Pin.types.OUTPUT,
    "pwr": Pin.types.PWRIN,
    "pass": Pin.types.PASSIVE,
    "nc": Pin.types.NOCONNECT,
}


def make(name, ref, footprint, pins, value=None):
    """Create a part from (number, name, kind) rows."""
    p = Part(
        name=name,
        tool=SKIDL,
        ref_prefix=ref,
        footprint=footprint,
        pins=[Pin(num=str(n), name=nm, func=KINDS[k]) for n, nm, k in pins],
    )
    if value:
        p.value = value
    return p


def two_pin(ref, value, footprint):
    return make(ref + "_" + value, ref, footprint, [(1, "1", "pass"), (2, "2", "pass")], value)


def R(value):
    return two_pin("R", value, "Resistor_SMD:R_0402_1005Metric")


def C(value, fp="Capacitor_SMD:C_0402_1005Metric"):
    return two_pin("C", value, fp)


# ---------------------------------------------------------------- nets
GND, VBUS, VBAT, SYS, V3V3 = (Net(n) for n in ("GND", "VBUS", "VBAT", "SYS", "3V3"))
SDA, SCL = Net("SDA"), Net("SCL")
IMU_INT2, MAG_INT = Net("IMU_INT2"), Net("MAG_INT")
BATT_ADC, BATT_EN = Net("BATT_ADC"), Net("BATT_EN")
BTN, LED, NTC, EN = Net("BTN"), Net("LED_GPIO"), Net("NTC"), Net("EN")
USB_DP, USB_DN = Net("USB_DP"), Net("USB_DN")
CC1, CC2 = Net("CC1"), Net("CC2")
ISET, ILIM, VSET, SW = Net("ISET"), Net("ILIM_VSET"), Net("VSET"), Net("SW")
TXD0, RXD0 = Net("TXD0"), Net("RXD0")
MAG_C1 = Net("MAG_C1")
LED_A = Net("LED_A")
for n in (GND, VBUS, VBAT, SYS, V3V3):
    n.drive = POWER  # supply nets are fed by the charger and buck, which are modelled as passive sources

# ---------------------------------------------------------------- U1 ESP32-S3-MINI-1-N8 (datasheet Table 3-1)
esp_pins = [(3, "3V3", "pwr"), (45, "EN", "in")]
gpio_pin = {  # pin number: GPIO name, from the datasheet pin table
    4: "IO0", 5: "IO1", 6: "IO2", 7: "IO3", 8: "IO4", 9: "IO5", 10: "IO6", 11: "IO7", 12: "IO8", 13: "IO9",
    14: "IO10", 15: "IO11", 16: "IO12", 17: "IO13", 18: "IO14", 19: "IO15", 20: "IO16", 21: "IO17", 22: "IO18",
    23: "IO19", 24: "IO20", 25: "IO21", 26: "IO26", 27: "IO47", 28: "IO33", 29: "IO34", 30: "IO48", 31: "IO35",
    32: "IO36", 33: "IO37", 34: "IO38", 35: "IO39", 36: "IO40", 37: "IO41", 38: "IO42", 39: "TXD0", 40: "RXD0",
    41: "IO45", 44: "IO46",
}
used_io = {4, 5, 6, 8, 9, 10, 11, 23, 24, 30, 39, 40}  # GPIO0,1,2,4,5,6,7, USB D-/D+, LED, TXD0, RXD0
for num, nm in gpio_pin.items():
    esp_pins.append((num, nm, "io" if num in used_io else "nc"))
for g in [1, 2, 42, 43] + list(range(46, 66)):
    esp_pins.append((g, "GND", "pwr"))
U1 = make("ESP32-S3-MINI-1-N8", "U", "Espressif:ESP32-S3-MINI-1", esp_pins, "ESP32-S3-MINI-1-N8")

# ---------------------------------------------------------------- U2 LSM6DSOX, mode 1 (DS12814 Table 1)
U2 = make("LSM6DSOX", "U", "Package_LGA:LGA-14_3x2.5mm_P0.5mm_LayoutBorder3x4y", [
    (1, "SDO/SA0", "in"), (2, "SDx", "in"), (3, "SCx", "in"), (4, "INT1", "nc"), (5, "VDDIO", "pwr"),
    (6, "GND", "pwr"), (7, "GND", "pwr"), (8, "VDD", "pwr"), (9, "INT2", "out"), (10, "OCS_Aux", "nc"),
    (11, "SDO_Aux", "nc"), (12, "CS", "in"), (13, "SCL", "io"), (14, "SDA", "io"),
], "LSM6DSOX")

# ---------------------------------------------------------------- U3 LIS3MDL (DS9463 Table 1)
U3 = make("LIS3MDL", "U", "Package_LGA:LGA-12_2x2mm_P0.5mm", [
    (1, "SCL", "io"), (2, "Reserved", "in"), (3, "GND", "pwr"), (4, "C1", "pass"), (5, "Vdd", "pwr"),
    (6, "Vdd_IO", "pwr"), (7, "INT", "out"), (8, "DRDY", "nc"), (9, "SDO/SA1", "in"), (10, "CS", "in"),
    (11, "SDA", "io"), (12, "Reserved", "in"),
], "LIS3MDL")

# ---------------------------------------------------------------- U4 BQ25185 (SLUSF65B pin table, DLH 10-pin WSON)
U4 = make("BQ25185", "U", "OpenSki:BQ25185_DLH0010A_WSON-10", [
    (1, "SYS", "out"), (2, "BAT", "io"), (3, "STAT2", "nc"), (4, "CE", "in"), (5, "GND", "pwr"),
    (6, "TS/MR", "io"), (7, "ILIM/VSET", "pass"), (8, "ISET", "pass"), (9, "STAT1", "nc"), (10, "IN", "pwr"),
    (11, "EP", "pwr"),  # exposed thermal pad, tied to GND
], "BQ25185")

# ---------------------------------------------------------------- U5 TPS62840DLC (SLVSEC6D pin table)
U5 = make("TPS62840DLC", "U", "OpenSki:TPS62840_DLC0008B_VSON-HR-8", [
    (1, "GND", "pwr"), (2, "VIN", "pwr"), (3, "MODE", "in"), (4, "EN", "in"), (5, "VSET", "pass"),
    (6, "STOP", "in"), (7, "SW", "out"), (8, "VOS", "in"),
], "TPS62840DLC")

# ---------------------------------------------------------------- connectors and protection
# J1: sealed mid-mount USB-C receptacle, Same Sky UJ20-C-H-G-MSMT-P16-TR-67 (IPX7, USB 2.0, 1.0 mm PCB, board notch).
# Pad names follow the vendor footprint (SnapMagic KiCad model, kept out of git: see footprints/README.md), where the
# VBUS and GND pairs are merged pads. USB 2.0 and power only.
usbc = [("B12_A1", "GND"), ("A12_B1", "GND"), ("A4_B9", "VBUS"), ("B4_A9", "VBUS"),
        ("A5", "CC1"), ("B5", "CC2"), ("A6", "D+"), ("B6", "D+"),
        ("A7", "D-"), ("B7", "D-"), ("A8", "SBU1"), ("B8", "SBU2"),
        ("SH1", "SHIELD"), ("SH2", "SHIELD"), ("SH3", "SHIELD"), ("SH4", "SHIELD")]
J1 = make("USB_C_USB2", "J", "SameSky:SAMESKY_UJ20-C-H-G-MSMT-P16-TR-67",
          [(n, f, "nc" if f in ("SBU1", "SBU2") else "pass") for n, f in usbc], "USB-C")
# D1: USBLC6-2SC6 (SOT-23-6) pinout: 1 IO1, 2 GND, 3 IO2, 4 IO2, 5 VBUS, 6 IO1. Verify against the part's datasheet.
D1 = make("USBLC6-2SC6", "D", "Package_TO_SOT_SMD:SOT-23-6", [
    (1, "IO1", "pass"), (2, "GND", "pwr"), (3, "IO2", "pass"), (4, "IO2", "pass"), (5, "VBUS", "pwr"),
    (6, "IO1", "pass")], "USBLC6-2SC6")
# J2: JST PH 2-pin side-entry SMD header (S2B-PH-SM4-TB), the plug most off-the-shelf 1S LiPo packs use. Cells with this plug
# have no thermistor, so the NTC is on the board (RT1, below the module side of the cell). PLUG POLARITY VARIES BETWEEN
# SELLERS: set PIN1_IS_POSITIVE from the datasheet of the cell actually bought and check the plug with a meter before first connection.
PIN1_IS_POSITIVE = True
BT1 = make("Battery_1S", "J", "Connector_JST:JST_PH_S2B-PH-SM4-TB_1x02-1MP_P2.00mm_Horizontal",
           [(1, "PIN1", "pass"), (2, "PIN2", "pass"), ("MP", "MP", "pass")], "1S LiPo")
# RT1: 10 kohm NTC, beta 3435 K (Murata NCP15XH103F03RC, B25/85 3434 K), charger TS/MR to GND; sits over the cell, which is 0.8 mm below the board
RT1 = make("NTC_10k", "RT", "Resistor_SMD:R_0402_1005Metric", [(1, "1", "pass"), (2, "2", "pass")], "NTC_10k")
SW1 = make("SW_Push", "SW", "Button_Switch_SMD:Panasonic_EVQPUJ_EVQPUA", [(1, "1", "pass"), (2, "2", "pass")], "SW_Push")
LED1 = make("LED", "D", "LED_SMD:LED_0402_1005Metric", [(1, "K", "pass"), (2, "A", "pass")], "LED")
L1 = make("L", "L", "Inductor_SMD:L_Murata_DFE201610P", [(1, "1", "pass"), (2, "2", "pass")], "2.2uH")
# D3: unidirectional TVS on VBUS (SMF5.0A, SOD-123F: pin 1 cathode, pin 2 anode) against hot-plug and ESD surges ahead of the charger
D3 = make("SMF5.0A", "D", "Diode_SMD:D_SOD-123F", [(1, "K", "pass"), (2, "A", "pass")], "SMF5.0A")

# ---------------------------------------------------------------- wiring
# USB-C and protection
for pin in ("B12_A1", "A12_B1", "SH1", "SH2", "SH3", "SH4"):
    J1[pin] += GND
for pin in ("A4_B9", "B4_A9"):
    J1[pin] += VBUS
J1["A5"] += CC1
J1["B5"] += CC2
J1["A6"] += USB_DP
J1["B6"] += USB_DP
J1["A7"] += USB_DN
J1["B7"] += USB_DN
D1[1] += USB_DP
D1[6] += USB_DP
D1[3] += USB_DN
D1[4] += USB_DN
D1[2] += GND
D1[5] += VBUS
D3["K"] += VBUS
D3["A"] += GND
for cc in (CC1, CC2):
    r = R("5.1k")
    r[1] += cc
    r[2] += GND

# U4 charger
U4["IN"] += VBUS
U4["BAT"] += VBAT
U4["SYS"] += SYS
U4["GND"] += GND
U4["EP"] += GND
U4["CE"] += GND                       # charging enabled (active low)
U4["TS/MR"] += NTC
U4["ISET"] += ISET
U4["ILIM/VSET"] += ILIM
r = R("1.2k"); r[1] += ISET; r[2] += GND      # ICHG = 300 A.ohm / 1.2k = 250 mA
r = R("18k"); r[1] += ILIM; r[2] += GND       # VBATREG 4.2 V, input limit 500 mA (Table 6-1)
c = C("1uF", "Capacitor_SMD:C_0603_1608Metric"); c[1] += VBUS; c[2] += GND   # CIN >= 1 uF, 25 V rated
c = C("10uF", "Capacitor_SMD:C_0805_2012Metric"); c[1] += SYS; c[2] += GND   # CSYS 10 uF nominal
c = C("1uF"); c[1] += VBAT; c[2] += GND                                        # CBAT >= 1 uF
BT1[1 if PIN1_IS_POSITIVE else 2] += VBAT
BT1[2 if PIN1_IS_POSITIVE else 1] += GND
BT1["MP"] += GND
RT1[1] += NTC
RT1[2] += GND

# U5 buck, 3.3 V
U5["VIN"] += SYS
U5["EN"] += SYS
U5["MODE"] += GND
U5["STOP"] += GND
U5["GND"] += GND
U5["VSET"] += VSET
U5["SW"] += SW
U5["VOS"] += V3V3
r = R("267k"); r[1] += VSET; r[2] += GND      # 3.3 V on the DLC option (confirm against the datasheet table)
L1[1] += SW
L1[2] += V3V3
c = C("4.7uF"); c[1] += SYS; c[2] += GND      # CIN
c = C("10uF", "Capacitor_SMD:C_0603_1608Metric"); c[1] += V3V3; c[2] += GND   # COUT, 10 V rated part

# U1 module
U1["3V3"] += V3V3
for p in [1, 2, 42, 43] + list(range(46, 66)):
    U1[str(p)] += GND
U1["EN"] += EN
r = R("10k"); r[1] += V3V3; r[2] += EN
c = C("1uF"); c[1] += EN; c[2] += GND
U1["IO0"] += BTN
r = R("10k"); r[1] += V3V3; r[2] += BTN
SW1[1] += BTN
SW1[2] += GND
U1["IO1"] += BATT_EN
U1["IO2"] += BATT_ADC
U1["IO4"] += IMU_INT2
U1["IO5"] += SDA
U1["IO6"] += SCL
U1["IO7"] += MAG_INT
U1["IO19"] += USB_DN
U1["IO20"] += USB_DP
U1["TXD0"] += TXD0
U1["RXD0"] += RXD0
U1["IO48"] += LED
r = R("1k"); r[1] += LED; r[2] += LED_A
LED1["A"] += LED_A
LED1["K"] += GND
c = C("10uF", "Capacitor_SMD:C_0603_1608Metric"); c[1] += V3V3; c[2] += GND
c = C("100nF"); c[1] += V3V3; c[2] += GND

# battery divider: top to VBAT, bottom to GPIO1 (driven low to read, floating in sleep)
r = R("100k"); r[1] += VBAT; r[2] += BATT_ADC
r = R("100k"); r[1] += BATT_ADC; r[2] += BATT_EN
c = C("100nF"); c[1] += BATT_ADC; c[2] += GND

# I2C pull-ups
for line in (SDA, SCL):
    r = R("4.7k"); r[1] += V3V3; r[2] += line

# U2 LSM6DSOX
U2["VDD"] += V3V3
U2["VDDIO"] += V3V3
U2[6] += GND
U2[7] += GND
U2["SDO/SA0"] += GND      # address 0x6A
U2["SDx"] += GND
U2["SCx"] += GND
U2["CS"] += V3V3          # I2C mode
U2["SCL"] += SCL
U2["SDA"] += SDA
U2["INT2"] += IMU_INT2
for _ in range(2):
    c = C("100nF"); c[1] += V3V3; c[2] += GND

# U3 LIS3MDL
U3["Vdd"] += V3V3
U3["Vdd_IO"] += V3V3
U3[3] += GND
U3[2] += GND
U3[12] += GND
U3["SDO/SA1"] += GND      # address 0x1C
U3["CS"] += V3V3          # I2C mode
U3["SCL"] += SCL
U3["SDA"] += SDA
U3["INT"] += MAG_INT
U3["C1"] += MAG_C1
c = C("100nF"); c[1] += MAG_C1; c[2] += GND   # C1 = 100 nF
c = C("100nF"); c[1] += V3V3; c[2] += GND     # C3 at Vdd
c = C("1uF"); c[1] += V3V3; c[2] += GND       # C2

# production test pads
for net in (V3V3, GND, VBAT, SDA, SCL, TXD0, RXD0, USB_DP, USB_DN, BTN):
    tp = make("TestPoint", "TP", "TestPoint:TestPoint_Pad_D1.0mm", [(1, "1", "pass")], "TP_" + net.name)
    tp[1] += net

def members(net):
    return {(pin.part.ref, str(pin.num)) for pin in net.pins}


def check():
    """Connectivity checks beyond SKiDL's ERC. Raises AssertionError listing every failure."""
    problems = []

    def same_net(a, b, label):
        na, nb = a.net, b.net
        if na is None or nb is None or na is not nb:
            problems.append(f"not connected: {label}")

    same_net(U1["IO4"], U2["INT2"], "GPIO4 to LSM6DSOX INT2")
    same_net(U1["IO5"], U2["SDA"], "GPIO5 to LSM6DSOX SDA")
    same_net(U1["IO5"], U3["SDA"], "GPIO5 to LIS3MDL SDA")
    same_net(U1["IO6"], U2["SCL"], "GPIO6 to LSM6DSOX SCL")
    same_net(U1["IO6"], U3["SCL"], "GPIO6 to LIS3MDL SCL")
    same_net(U1["IO7"], U3["INT"], "GPIO7 to LIS3MDL INT")
    same_net(U1["IO20"], D1[1], "GPIO20 (D+) to ESD array")
    same_net(U1["IO19"], D1[3], "GPIO19 (D-) to ESD array")
    same_net(U4["SYS"], U5["VIN"], "BQ25185 SYS to TPS62840 VIN")
    same_net(U4["SYS"], U5["EN"], "BQ25185 SYS to TPS62840 EN")
    same_net(U5["VOS"], U1["3V3"], "buck output to module 3V3")
    same_net(U5["VOS"], U2["VDD"], "buck output to LSM6DSOX VDD")
    same_net(U5["VOS"], U3["Vdd"], "buck output to LIS3MDL Vdd")
    same_net(U4["TS/MR"], RT1[1], "charger TS to the NTC")
    same_net(U4["BAT"], BT1[1 if PIN1_IS_POSITIVE else 2], "charger BAT to cell +")
    same_net(U2["SDO/SA0"], U2[6], "LSM6DSOX address strap to GND (0x6A)")
    same_net(U3["SDO/SA1"], U3[3], "LIS3MDL address strap to GND (0x1C)")
    same_net(U2["CS"], U2["VDDIO"], "LSM6DSOX CS high (I2C mode)")
    same_net(U3["CS"], U3["Vdd_IO"], "LIS3MDL CS high (I2C mode)")
    same_net(U5["MODE"], U5["GND"], "TPS62840 MODE terminated low")
    same_net(U4["CE"], U4["GND"], "BQ25185 CE low (charging enabled)")
    same_net(U4["EP"], U4["GND"], "BQ25185 exposed pad to GND")
    # No supply short: distinct supply nets must not share a pin
    supplies = [VBUS, VBAT, SYS, V3V3, GND]
    for i, a_net in enumerate(supplies):
        for b_net in supplies[i + 1:]:
            both = members(a_net) & members(b_net)
            if both:
                problems.append(f"supply short {a_net.name}/{b_net.name}: {sorted(both)}")
    # Every connected net has at least two pins; list single-pin nets
    lonely = [n.name for n in skidl.default_circuit.nets if len(n.pins) == 1] if hasattr(skidl, "default_circuit") else []
    if lonely:
        problems.append("single-pin nets: " + ", ".join(sorted(lonely)))
    if problems:
        raise AssertionError(chr(10).join(problems))


if __name__ == "__main__":
    check()
    erc_path = os.path.join(HERE, "erc.txt")
    with open(erc_path, "w") as f:
        old = sys.stderr
        sys.stderr = f
        try:
            ERC()
        finally:
            sys.stderr = old
    generate_netlist(file_=os.path.join(HERE, "boot_board.net"))
    net_text = open(os.path.join(HERE, "boot_board.net"), encoding="utf-8").read()
    n_parts = len(re.findall(r'\(comp\s', net_text))
    n_nets = len(re.findall(r'\(net\s+\(code', net_text))
    print(f"checks passed; {n_parts} parts, {n_nets} nets; ERC log: {erc_path}")
