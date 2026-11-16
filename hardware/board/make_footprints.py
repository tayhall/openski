"""Writes the two TI footprints that KiCad's stock libraries lack.

Dimensions are read off TI's package drawings: BQ25185 DLH0010A (SLUSF65B, "Example board layout") and
TPS62840 DLC0008B (SLVSEC6D). Pads are the drawings' land pattern; the body outline is the nominal package size.
Run:  python hardware/board/make_footprints.py
"""
import os

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(HERE, "footprints", "OpenSki.pretty")


def pad(num, x, y, w, h, shape="roundrect"):
    extra = " (roundrect_rratio 0.25)" if shape == "roundrect" else ""
    return (f'  (pad "{num}" smd {shape} (at {x:.3f} {y:.3f}) (size {w} {h}) '
            f'(layers "F.Cu" "F.Paste" "F.Mask"){extra})')


def footprint(name, descr, pads, body_w, body_h, pin1):
    cx, cy = body_w / 2 + 0.25, body_h / 2 + 0.25
    lines = [
        f'(footprint "{name}" (version 20221018) (generator openski)',
        '  (layer "F.Cu")',
        f'  (descr "{descr}")',
        '  (attr smd)',
        f'  (fp_text reference "REF**" (at 0 {-cy - 0.7:.2f}) (layer "F.SilkS") (effects (font (size 0.8 0.8) (thickness 0.12))))',
        f'  (fp_text value "{name}" (at 0 {cy + 0.7:.2f}) (layer "F.Fab") (effects (font (size 0.8 0.8) (thickness 0.12))))',
        f'  (fp_rect (start {-body_w / 2:.3f} {-body_h / 2:.3f}) (end {body_w / 2:.3f} {body_h / 2:.3f}) '
        '(stroke (width 0.1) (type default)) (fill none) (layer "F.Fab"))',
        f'  (fp_circle (center {pin1[0]:.3f} {pin1[1]:.3f}) (end {pin1[0] + 0.08:.3f} {pin1[1]:.3f}) '
        '(stroke (width 0.12) (type default)) (fill none) (layer "F.SilkS"))',
        f'  (fp_rect (start {-cx - 0.5:.3f} {-cy - 0.2:.3f}) (end {cx + 0.5:.3f} {cy + 0.2:.3f}) '
        '(stroke (width 0.05) (type default)) (fill none) (layer "F.CrtYd"))',
    ] + pads + [")"]
    return "\n".join(lines) + "\n"


# BQ25185 DLH0010A: pads 0.5 x 0.2, 0.4 pitch, columns 2.1 apart; pins 1-5 left top to bottom,
# 6-10 right bottom to top; exposed pad 11 is 0.9 x 1.5 and goes to GND. Body 2.2 x 2.0.
bq = []
for i in range(5):
    y = -0.8 + 0.4 * i
    bq.append(pad(i + 1, -1.05, y, 0.5, 0.2))
    bq.append(pad(10 - i, 1.05, y, 0.5, 0.2))
bq.append(pad(11, 0, 0, 0.9, 1.5, "rect"))
open(os.path.join(OUT, "BQ25185_DLH0010A_WSON-10.kicad_mod"), "w", newline="\n").write(
    footprint("BQ25185_DLH0010A_WSON-10", "TI BQ25185 WSON-10, package DLH0010A, land pattern from SLUSF65B",
              bq, 2.2, 2.0, (-1.5, -1.25)))

# TPS62840 DLC0008B: pads 0.6 x 0.25, 0.5 pitch, columns 1.3 apart; pins 1-4 left top to bottom,
# 5-8 right bottom to top; no exposed pad. Body 2.0 x 1.5.
tps = []
for i in range(4):
    y = -0.75 + 0.5 * i
    tps.append(pad(i + 1, -0.65, y, 0.6, 0.25))
    tps.append(pad(8 - i, 0.65, y, 0.6, 0.25))
open(os.path.join(OUT, "TPS62840_DLC0008B_VSON-HR-8.kicad_mod"), "w", newline="\n").write(
    footprint("TPS62840_DLC0008B_VSON-HR-8", "TI TPS62840DLC VSON-HR-8, package DLC0008B, land pattern from SLVSEC6D",
              tps, 2.0, 1.5, (-1.35, -1.1)))
print("wrote", sorted(os.listdir(OUT)))
