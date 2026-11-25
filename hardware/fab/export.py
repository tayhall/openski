"""Builds the PCBWay fabrication package from hardware/board/boot_board_routed.kicad_pcb.

Run with KiCad's Python (ships pcbnew); it calls kicad-cli from the same install:
  "%LOCALAPPDATA%\Programs\KiCad\10.0\bin\python.exe" hardware/fab/export.py

Writes hardware/fab/out/ (git-ignored): gerbers/, drill files, boot_board_bom.csv,
boot_board_cpl.csv, and boot_board_pcbway.zip (Gerbers + drill only, for the PCB order).
Refuses to build if DRC reports an electrical error or an unconnected pad (silkscreen-only items are allowed).
"""
import csv, glob, os, re, shutil, subprocess, sys, zipfile
import pcbnew

HERE = os.path.dirname(os.path.abspath(__file__))
PCB = os.path.join(HERE, "..", "board", "boot_board_routed.kicad_pcb")
OUT = os.path.join(HERE, "out")
KC = os.path.join(os.path.dirname(sys.executable), "kicad-cli.exe")
COSMETIC = ("silk_over_copper", "silk_overlap", "silk_edge_clearance")
# Manufacturer part numbers. Keyed by (value, footprint). Chosen 25 Nov 2026 from memory of common catalogue parts and NOT yet
# stock-checked: PCBWay's sourcing (or Digi-Key/LCSC) must confirm each one, and any that is out of stock needs an equivalent.
# Third column is the requirement an equivalent must meet.
MPN = {
    ("1uF", "C_0603_1608Metric"): ("CL10B105KA8NNNC", "1uF 25V X7R 0603 (VBUS input cap, 25 V rating required)"),
    ("10uF", "C_0805_2012Metric"): ("CL21A106KPFNNNE", "10uF 10V X5R 0805 (SYS)"),
    ("1uF", "C_0402_1005Metric"): ("CL05A105KA5NQNC", "1uF 25V X5R 0402"),
    ("4.7uF", "C_0402_1005Metric"): ("CL05A475MP5NRNC", "4.7uF 10V X5R 0402 (SYS reaches ~5V, so a 6.3V part is not acceptable)"),
    ("10uF", "C_0603_1608Metric"): ("CL10A106KP8NNNC", "10uF 10V X5R 0603 (3V3 output cap needs 10V rating)"),
    ("100nF", "C_0402_1005Metric"): ("CL05B104KO5NNNC", "100nF 16V X7R 0402"),
    ("5.1k", "R_0402_1005Metric"): ("RC0402FR-075K1L", "5.1k 1% 0402 (USB-C CC)"),
    ("4.7k", "R_0402_1005Metric"): ("RC0402FR-074K7L", "4.7k 1% 0402 (I2C pull-up)"),
    ("1.2k", "R_0402_1005Metric"): ("RC0402FR-071K2L", "1.2k 1% 0402 (BQ25185 ISET, 250 mA)"),
    ("18k", "R_0402_1005Metric"): ("RC0402FR-0718KL", "18k 1% 0402 (BQ25185 ILIM/VSET, 4.2 V)"),
    ("267k", "R_0402_1005Metric"): ("RC0402FR-07267KL", "267k 1% 0402 (TPS62840 VSET, 3.3 V; must be 1%)"),
    ("10k", "R_0402_1005Metric"): ("RC0402FR-0710KL", "10k 1% 0402"),
    ("1k", "R_0402_1005Metric"): ("RC0402FR-071KL", "1k 1% 0402 (LED)"),
    ("100k", "R_0402_1005Metric"): ("RC0402FR-07100KL", "100k 1% 0402 (battery divider)"),
    ("LED", "LED_0402_1005Metric"): ("", "green 0402 LED, Vf under 3V at 1-2 mA; PCBWay to pick a stocked one"),
    ("1S LiPo", "JST_PH_S2B-PH-SM4-TB_1x02-1MP_P2.00mm_Horizontal"): ("S2B-PH-SM4-TB(LF)(SN)", "JST PH 2.0mm 2-pin side-entry SMT header for an off-the-shelf 1S LiPo plug; polarity must match the cell (see boot_board.py PIN1_IS_POSITIVE)"),
    ("NTC_10k", "R_0402_1005Metric"): ("NCP15XH103F03RC", "10k NTC 0402, beta 3435 K (B25/85 3434 K), 1% or 3%"),
    ("SW_Push", "Panasonic_EVQPUJ_EVQPUA"): ("EVQ-PUJ02K", "Panasonic sealed tactile SMD switch (check the exact variant against the footprint)"),
    ("2.2uH", "L_Murata_DFE201610P"): ("DFE201610P-2R2M=P2", "2.2uH power inductor 2.0x1.6 mm, Isat 1A or more (TPS62840)"),
    ("ESP32-S3-MINI-1-N8", "ESP32-S3-MINI-1"): ("ESP32-S3-MINI-1-N8", "Espressif module"),
    ("LSM6DSOX", "LGA-14_3x2.5mm_P0.5mm_LayoutBorder3x4y"): ("LSM6DSOXTR", "ST IMU, tape and reel"),
    ("LIS3MDL", "LGA-12_2x2mm_P0.5mm"): ("LIS3MDLTR", "ST magnetometer, tape and reel"),
    ("BQ25185", "BQ25185_DLH0010A_WSON-10"): ("BQ25185DLHR", "TI charger"),
    ("TPS62840DLC", "TPS62840_DLC0008B_VSON-HR-8"): ("TPS62840DLCR", "TI buck, DLC (3.3V via 267k) variant"),
    ("SMF5.0A", "D_SOD-123F"): ("SMF5.0A", "unidirectional TVS 5V stand-off, SOD-123F/SOD-123FL, cathode to VBUS (Littelfuse or equivalent)"),
    ("USBLC6-2SC6", "SOT-23-6"): ("USBLC6-2SC6", "ST USB ESD array"),
    ("USB-C", "SAMESKY_UJ20-C-H-G-MSMT-P16-TR-67"): ("UJ20-C-H-G-MSMT-P16-TR-67", "Same Sky sealed USB-C; confirm PCBWay can source it"),
}

def run(*a):
    subprocess.run([KC, *a], check=True, capture_output=True)

shutil.rmtree(OUT, ignore_errors=True)
os.makedirs(os.path.join(OUT, "gerbers"))

# --- DRC gate
rpt = os.path.join(OUT, "drc.rpt")
subprocess.run([KC, "pcb", "drc", "--severity-all", "--format", "report", "-o", rpt, PCB], capture_output=True)
text = open(rpt, encoding="utf-8").read()
bad = [m for m in re.findall(r"^\[(\w+)\]", text, re.M) if m not in COSMETIC]
unconn = int(re.search(r"Found (\d+) unconnected", text).group(1))
if bad or unconn:
    sys.exit(f"DRC blocking: {sorted(set(bad))} unconnected={unconn} (see {rpt})")

# --- Gerbers + drill
layers = "F.Cu,B.Cu,F.Paste,B.Paste,F.Silkscreen,B.Silkscreen,F.Mask,B.Mask,Edge.Cuts"
run("pcb", "export", "gerbers", "--layers", layers, "--subtract-soldermask", "-o", os.path.join(OUT, "gerbers") + os.sep, PCB)
run("pcb", "export", "drill", "--format", "excellon", "--excellon-separate-th", "--drill-origin", "absolute", "--excellon-units", "mm",
    "--generate-map", "--map-format", "gerberx2", "-o", os.path.join(OUT, "gerbers") + os.sep, PCB)

# --- BOM and CPL (from the board itself)
board = pcbnew.LoadBoard(PCB)
fps = sorted(board.GetFootprints(), key=lambda f: (re.sub(r"\d", "", f.GetReference()), int(re.sub(r"\D", "", f.GetReference()) or 0)))
groups = {}
for f in fps:
    ref = f.GetReference()
    if ref.startswith(("TP", "FID")):  # copper test pads and fiducials, not parts
        continue
    key = (f.GetValue(), str(f.GetFPID().GetLibItemName()))
    groups.setdefault(key, []).append(ref)
with open(os.path.join(OUT, "boot_board_bom.csv"), "w", newline="") as fh:
    w = csv.writer(fh)
    w.writerow(["Designator", "Qty", "Value", "Footprint", "Manufacturer Part Number", "Description / requirement"])
    for (val, fp), refs in sorted(groups.items(), key=lambda kv: kv[1][0]):
        mpn, desc = MPN.get((val, fp), ("", ""))
        w.writerow([",".join(refs), len(refs), val, fp, mpn, desc])
with open(os.path.join(OUT, "boot_board_cpl.csv"), "w", newline="") as fh:
    w = csv.writer(fh)
    w.writerow(["Designator", "Mid X", "Mid Y", "Layer", "Rotation"])
    for f in fps:
        if not f.GetReference().startswith(("TP", "FID")):
            p = f.GetPosition()
            w.writerow([f.GetReference(), f"{pcbnew.ToMM(p.x):.4f}mm", f"{-pcbnew.ToMM(p.y):.4f}mm",
                        "Bottom" if f.IsFlipped() else "Top", f"{f.GetOrientationDegrees() % 360:.0f}"])

# --- zip for the PCB order
with zipfile.ZipFile(os.path.join(OUT, "boot_board_pcbway.zip"), "w", zipfile.ZIP_DEFLATED) as z:
    for p in sorted(glob.glob(os.path.join(OUT, "gerbers", "*"))):
        if p.endswith(("-drl_map.gbr", ".gbrjob")):
            continue
        if p.endswith("-NPTH.drl") and "T1" not in open(p).read():   # no non-plated holes: skip the empty file
            continue
        z.write(p, os.path.basename(p))
print("ok:", os.listdir(os.path.join(OUT, "gerbers")))
