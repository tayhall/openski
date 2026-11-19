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
# Manufacturer part numbers known from docs/production-board-parts.md and the vendor files; everything else is left blank on purpose
MPN = {"ESP32-S3-MINI-1-N8": "ESP32-S3-MINI-1-N8", "LSM6DSOX": "LSM6DSOX", "LIS3MDL": "LIS3MDL", "BQ25185": "BQ25185DLHR",
       "TPS62840DLC": "TPS62840DLCR", "USBLC6-2SC6": "USBLC6-2SC6", "UJ20-C-H-G-MSMT-P16-TR-67": "UJ20-C-H-G-MSMT-P16-TR-67"}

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
    if ref.startswith("TP"):  # copper test pads, not parts
        continue
    key = (f.GetValue(), str(f.GetFPID().GetLibItemName()))
    groups.setdefault(key, []).append(ref)
with open(os.path.join(OUT, "boot_board_bom.csv"), "w", newline="") as fh:
    w = csv.writer(fh)
    w.writerow(["Designator", "Qty", "Value", "Footprint", "Manufacturer Part Number (blank = still to choose)"])
    for (val, fp), refs in sorted(groups.items(), key=lambda kv: kv[1][0]):
        w.writerow([",".join(refs), len(refs), val, fp, MPN.get(val) or MPN.get(fp.replace("SAMESKY_", "")) or ""])
with open(os.path.join(OUT, "boot_board_cpl.csv"), "w", newline="") as fh:
    w = csv.writer(fh)
    w.writerow(["Designator", "Mid X", "Mid Y", "Layer", "Rotation"])
    for f in fps:
        if not f.GetReference().startswith("TP"):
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
