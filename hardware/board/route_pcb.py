"""Routes boot_board.kicad_pcb with Freerouting and writes boot_board_routed.kicad_pcb (with GND pours).

Run with KiCad's Python (it ships pcbnew):
  "%LOCALAPPDATA%\\Programs\\KiCad\\10.0\\bin\\python.exe" hardware/board/route_pcb.py

Needs two things that are not in the repo:
  FREEROUTING_JAR  path to freerouting-2.5.0.jar (https://github.com/freerouting/freerouting/releases)
  JAVA25           path to a Java 25 java executable (Freerouting 2.5 needs class file version 69)
Steps: export a Specctra DSN, run the router headless, import the SES result, add a GND pour on both copper
layers, fill the zones, save. The result is an autorouted draft: review it before ordering anything.
"""
import os
import subprocess
import sys
import tempfile

import pcbnew

HERE = os.path.dirname(os.path.abspath(__file__))
SRC = os.path.join(HERE, "boot_board.kicad_pcb")
OUT = os.path.join(HERE, "boot_board_routed.kicad_pcb")
ORIGIN = (100.0, 100.0)
BOARD_W, BOARD_H = 42.0, 28.0


def mm(v):
    return pcbnew.FromMM(v)


MIN_TRACK = 0.15


def tidy(board):
    """Widen any track the router left under the fab minimum, and tie GND pads to the pour solid (a thermal relief
    on a pad with one escape track leaves a single spoke)."""
    widened = 0
    for t in board.GetTracks():
        if t.GetClass() == "PCB_TRACK" and t.GetWidth() < mm(MIN_TRACK):
            t.SetWidth(mm(MIN_TRACK))
            widened += 1
    for fp in board.GetFootprints():
        for pad in fp.Pads():
            if pad.GetNetname() == "GND":
                pad.SetLocalZoneConnection(pcbnew.ZONE_CONNECTION_FULL)
    return widened


def main():
    if "--post-only" in sys.argv:
        board = pcbnew.LoadBoard(OUT)
        print("widened", tidy(board), "tracks")
        pcbnew.ZONE_FILLER(board).Fill(board.Zones())
        pcbnew.SaveBoard(OUT, board)
        return
    jar = os.environ.get("FREEROUTING_JAR")
    java = os.environ.get("JAVA25")
    if not jar or not java:
        sys.exit("set FREEROUTING_JAR and JAVA25 (see the module docstring)")
    work = tempfile.mkdtemp(prefix="openski_route_")
    dsn, ses = os.path.join(work, "board.dsn"), os.path.join(work, "board.ses")

    board = pcbnew.LoadBoard(SRC)
    if not pcbnew.ExportSpecctraDSN(board, dsn):
        sys.exit("DSN export failed")
    subprocess.run([java, "-jar", jar, "-de", dsn, "-do", ses, "-mp", "40", "--gui.enabled=false"],
                   check=True, cwd=work, timeout=600)
    if not pcbnew.ImportSpecctraSES(board, ses):
        sys.exit("SES import failed")

    # GND pours on both layers, inset from the edge; the antenna rule area keeps copper off the module's antenna end
    gnd = board.FindNet("GND")
    for layer in (pcbnew.F_Cu, pcbnew.B_Cu):
        z = pcbnew.ZONE(board)
        z.SetLayer(layer)
        z.SetNet(gnd)
        z.SetPadConnection(pcbnew.ZONE_CONNECTION_THERMAL)
        z.SetMinThickness(mm(0.15))
        x0, y0, x1, y1 = 0.3, 0.3, BOARD_W - 0.3, BOARD_H - 0.3
        for cx, cy in ((x0, y0), (x1, y0), (x1, y1), (x0, y1)):
            z.AppendCorner(pcbnew.VECTOR2I(mm(ORIGIN[0] + cx), mm(ORIGIN[1] + cy)), -1)
        board.Add(z)
    tidy(board)
    pcbnew.ZONE_FILLER(board).Fill(board.Zones())

    pcbnew.SaveBoard(OUT, board)
    tracks = sum(1 for t in board.GetTracks() if t.GetClass() == "PCB_TRACK")
    vias = sum(1 for t in board.GetTracks() if t.GetClass() == "PCB_VIA")
    print(f"wrote {OUT}: {tracks} track segments, {vias} vias")


if __name__ == "__main__":
    main()
