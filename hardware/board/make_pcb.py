"""Builds boot_board.kicad_pcb from boot_board.net: outline, footprints placed, nets assigned. No routing.

Revision 2 (19 Nov 2026): 56 x 28 mm, 1.0 mm thick (the sealed Same Sky USB-C is a mid-mount part for a 1.0 mm board and sits in
a notch in the +x edge); the extra length keeps the cell (fitted under x 10 to 50) off the antenna end; corner reliefs
clear the case screw posts; module 3V3 decoupling sits at the module pin.

Run with KiCad's Python (it ships pcbnew):
  "%LOCALAPPDATA%\\Programs\\KiCad\\10.0\\bin\\python.exe" hardware/board/make_pcb.py

Board: 56 x 28 mm, long axis x (up the leg), module at the left with its antenna at the -x edge. Placement is a
starting point chosen from the design rules in docs/superpowers/specs/2026-11-15-production-board-design.md
(IMU near the centre, magnetometer far from the buck inductor and the charge input). It has not been reviewed
against the antenna keep-out, which still has to be taken from Espressif's Hardware Design Guidelines.
"""
import os
import sys

import pcbnew

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import check_footprints as cf  # noqa: E402

KICAD_FP = cf.KICAD_FP
LOCAL = cf.LOCAL
BOARD_W, BOARD_H = 56.0, 28.0
BOARD_T = 1.0
POST_C = 1.4      # case screw post centre from each board corner, mm (see boot_case.scad)
POST_R = 2.6      # post radius 2.2 plus 0.4 clearance
NOTCH_BACK = 5.3  # USB-C notch depth from the +x edge (vendor footprint). The signal pads are shortened 0.15 mm on the wall side so they sit 0.30 mm from the routed edge (PCBWay standard is 0.25)
ANTENNA_DEPTH = 5.4  # mm from the -x board edge, up to just short of the module's first pad row; placeholder, see the keep-out comment below
ORIGIN = (100.0, 100.0)  # board top-left on the KiCad sheet, mm


def mm(v):
    return pcbnew.FromMM(v)


def vec(x, y):
    return pcbnew.VECTOR2I(mm(ORIGIN[0] + x), mm(ORIGIN[1] + y))


# Desired positions (x, y, rotation degrees) for the main parts; passives follow their anchor.
MAIN = {
    "U1": (13.0, 14.0, 90),
    "U2": (28.0, 8.5, 0),
    "U3": (24.5, 3.2, 0),
    "U4": (45.2, 21.4, 0),
    "U5": (41.4, 25.0, 0),
    "L1": (45.6, 26.0, 0),
    "J1": (None, 14.4, 90),   # x chosen so the connector's PCB-edge line (footprint y = +2.45) sits on the board edge
    "D1": (41.0, 14.0, 0),
    "J2": (31.5, 19.5, 0),
    "SW1": (19.2, 25.5, 0),
    "D2": (11.4, 25.8, 0),
}
# Which main part each passive sits beside
ANCHOR = {
    "C1": "U4", "C2": "U4", "C3": "U4", "C4": "U5", "C5": "U5", "C6": "U1", "C7": "U1", "C8": "U1", "C9": "U1",
    "C10": "U2", "C11": "U2", "C12": "U3", "C13": "U3", "C14": "U3",
    "R1": "J1", "R2": "J1", "R3": "U4", "R4": "U4", "R5": "U5", "R6": "U1", "R7": "U1", "R8": "D2",
    "R9": "U1", "R10": "U1", "R11": "U2", "R12": "U2", "D3": "U4", "RT1": "J2",
}
# Spots just outside the module footprint for its passives, then a ring search around each anchor
HINT = {"RT1": (36.0, 19.0), "C6": (24.3, 11.0), "C7": (8.2, 24.0), "C8": (10.4, 24.0), "C9": (24.3, 17.0), "R6": (24.3, 9.0),
        "R7": (24.3, 19.0), "R9": (24.3, 21.0), "R10": (24.3, 7.0)}


FIDUCIALS = [(12.0, 2.0), (50.0, 2.0), (6.5, 27.2)]   # board x, y
MARKING = ["OPENSKI BOOT", "REV 2  2026-11"]
MARK_POS = (40.0, 11.0)   # underside silkscreen, between the test pads and the USB-C notch


def load_footprint(fp_id):
    lib, _, name = fp_id.partition(":")
    folder = LOCAL.get(lib, os.path.join(KICAD_FP, lib + ".pretty"))
    return pcbnew.FootprintLoad(folder, name)


def bbox_mm(fp):
    b = fp.GetBoundingBox(False)
    return b


def overlaps(box, placed, margin):
    probe = pcbnew.BOX2I(box.GetPosition(), box.GetSize())
    probe.Inflate(mm(margin))
    return any(probe.Intersects(p) for p in placed)


def main():
    tree = cf.parse(open(os.path.join(HERE, "boot_board.net"), encoding="utf-8").read())[0]
    comps = cf.find(cf.find(tree, "components")[0], "comp")
    info = {}
    for c in comps:
        ref = cf.find(c, "ref")[0][1]
        info[ref] = {"fp": cf.find(c, "footprint")[0][1], "value": cf.find(c, "value")[0][1]}
    nets = {}
    for net in cf.find(cf.find(tree, "nets")[0], "net"):
        name = cf.find(net, "name")[0][1]
        nets[name] = [(cf.find(n, "ref")[0][1], cf.find(n, "pin")[0][1]) for n in cf.find(net, "node")]

    board = pcbnew.BOARD()
    # 0.15 mm default clearance: the LGA sensors and the USB-C connector have 0.5 mm pitch pads
    board.GetDesignSettings().m_NetSettings.GetDefaultNetclass().SetClearance(mm(0.15))
    board.GetDesignSettings().m_NetSettings.GetDefaultNetclass().SetTrackWidth(mm(0.15))
    board.GetDesignSettings().m_MinClearance = mm(0.15)
    board.GetDesignSettings().SetBoardThickness(mm(BOARD_T))
    board.GetDesignSettings().m_CopperEdgeClearance = mm(0.25)  # PCBWay standard copper-to-edge for CNC routing (0.20 advanced)
    # Power net class (0.3 mm tracks for VBUS, VBAT, SYS, 3V3) lives in boot_board.kicad_pro, which KiCad reads on load
    net_items = {}
    for name in nets:
        item = pcbnew.NETINFO_ITEM(board, name)
        board.Add(item)
        net_items[name] = item

    fps, order = {}, []
    for ref, d in info.items():
        fp = load_footprint(d["fp"])
        if fp is None:
            sys.exit(f"cannot load footprint {d['fp']} for {ref}")
        fp.SetReference(ref)
        fp.SetValue(d["value"])
        board.Add(fp)
        fps[ref] = fp
    for name, pins in nets.items():
        for ref, pin in pins:
            for pad in fps[ref].Pads():
                if pad.GetNumber() == pin:
                    pad.SetNet(net_items[name])

    for pad in fps["J1"].Pads():          # vendor 0.102 mm mask margin bridges the 0.5 mm-pitch pads; 0.025 leaves a 0.15 mm web
        if pad.GetAttribute() == pcbnew.PAD_ATTRIB_SMD:
            pad.SetLocalSolderMaskMargin(mm(0.025))

    placed_boxes = []

    def put(ref, x, y, rot=0):
        fp = fps[ref]
        fp.SetOrientationDegrees(rot)
        fp.SetPosition(vec(x, y))
        placed_boxes.append(fp.GetBoundingBox(False))

    for ref in ("U1", "J1", "U4", "U5", "U2", "U3", "J2", "D1", "L1", "SW1", "D2"):
        x, y, rot = MAIN[ref]
        if ref == "J1":
            # footprint +y (towards its PCB edge) must point to board +x; pick the rotation that does
            fp = fps[ref]
            for rot in (90, 270):
                fp.SetOrientationDegrees(rot)
                fp.SetPosition(vec(30.0, y))
                pad = [p for p in fp.Pads() if p.GetNumber() == "A5"][0]
                if pad.GetPosition().x < fp.GetPosition().x:   # signal pads sit on the inboard side
                    break
            x = BOARD_W - 2.45
            MAIN[ref] = (x, y, rot)  # passives of the connector anchor on its final position
        put(ref, x, y, rot)

    inside = pcbnew.BOX2I(vec(0.4, 0.4), pcbnew.VECTOR2I(mm(BOARD_W - 0.8), mm(BOARD_H - 0.8)))
    unplaced = []
    for ref in info:
        if ref in MAIN or ref.startswith("TP"):
            continue
        ax, ay, _ = MAIN[ANCHOR[ref]]
        tx, ty = HINT.get(ref, (ax, ay))
        fp = fps[ref]
        fp.SetOrientationDegrees(0)
        done = False
        for ring in range(0, 40):
            r = 0.4 * ring
            for k in range(0, 24 if ring else 1):
                import math
                a = 2 * math.pi * k / 24
                x, y = tx + r * math.cos(a), ty + r * math.sin(a)
                fp.SetPosition(vec(x, y))
                box = fp.GetBoundingBox(False)
                if not inside.Contains(box.GetPosition()) or not inside.Contains(box.GetEnd()):
                    continue
                if overlaps(box, placed_boxes, 0.25):
                    continue
                placed_boxes.append(box)
                done = True
                break
            if done:
                break
        if not done:
            unplaced.append(ref)

    # Production test pads on the underside (the cell is fitted after the jig test), two rows of five
    tps = sorted((r for r in info if r.startswith("TP")), key=lambda r: int(r[2:]))
    for i, ref in enumerate(tps):
        fp = fps[ref]
        fp.SetPosition(vec(22.5 + 2.4 * (i % 5), 4.8 + 2.6 * (i // 5)))
        fp.Flip(fp.GetPosition(), pcbnew.FLIP_DIRECTION_LEFT_RIGHT)

    # Board outline: rectangle with four corner reliefs round the case screw posts and the USB-C notch in the +x edge
    import math

    def seg(p, q):
        e = pcbnew.PCB_SHAPE(board)
        e.SetShape(pcbnew.SHAPE_T_SEGMENT)
        e.SetLayer(pcbnew.Edge_Cuts)
        e.SetStart(vec(*p))
        e.SetEnd(vec(*q))
        e.SetWidth(mm(0.1))
        board.Add(e)

    def arc(p, m, q):
        e = pcbnew.PCB_SHAPE(board)
        e.SetShape(pcbnew.SHAPE_T_ARC)
        e.SetLayer(pcbnew.Edge_Cuts)
        e.SetArcGeometry(vec(*p), vec(*m), vec(*q))
        e.SetWidth(mm(0.1))
        board.Add(e)

    t = math.sqrt(POST_R ** 2 - POST_C ** 2)      # where the relief circle meets the board edge
    d = POST_C + POST_R / math.sqrt(2)             # arc midpoint, along the diagonal
    W, H, yc = BOARD_W, BOARD_H, MAIN["J1"][1]
    nb = W - NOTCH_BACK                            # notch back wall x
    hw, fw = 4.725, 5.725                          # notch half width, mouth half width (last 0.5 mm)
    # top edge (y = 0), left to right
    corners = {  # (corner x, corner y, sx, sy): relief arc from the x-edge point to the y-edge point
        "tl": (0, 0, 1, 1), "tr": (W, 0, -1, 1), "br": (W, H, -1, -1), "bl": (0, H, 1, -1)}
    def cpt(c, ex, ey):
        cx, cy, sx, sy = corners[c]
        return (cx + sx * ex, cy + sy * ey)
    for c in corners:
        arc(cpt(c, t + POST_C, 0), cpt(c, d, d), cpt(c, 0, t + POST_C))
    seg(cpt("tl", t + POST_C, 0), cpt("tr", t + POST_C, 0))
    seg(cpt("tr", 0, t + POST_C), (W, yc - fw))
    seg((W, yc - fw), (W - 0.5, yc - fw)); seg((W - 0.5, yc - fw), (W - 0.5, yc - hw))
    seg((W - 0.5, yc - hw), (nb, yc - hw)); seg((nb, yc - hw), (nb, yc + hw))
    seg((nb, yc + hw), (W - 0.5, yc + hw)); seg((W - 0.5, yc + hw), (W - 0.5, yc + fw))
    seg((W - 0.5, yc + fw), (W, yc + fw)); seg((W, yc + fw), cpt("br", 0, t + POST_C))
    seg(cpt("br", t + POST_C, 0), cpt("bl", t + POST_C, 0))
    seg(cpt("bl", 0, t + POST_C), cpt("tl", 0, t + POST_C))

    # Antenna keep-out: no copper, vias, pours or parts over the module's antenna end, out to the board edge.
    # The depth is a placeholder (the antenna area of the land pattern plus margin); Espressif's Hardware Design
    # Guidelines have to confirm it, and they say test points, USB and UART traces must be far from the antenna.
    zone = pcbnew.ZONE(board)
    zone.SetIsRuleArea(True)
    zone.SetLayerSet(pcbnew.LSET.AllCuMask())
    zone.SetDoNotAllowTracks(True)
    zone.SetDoNotAllowVias(True)
    zone.SetDoNotAllowZoneFills(True)
    zone.SetDoNotAllowPads(True)
    zone.SetDoNotAllowFootprints(False)  # the module itself overlaps its own antenna end; other parts are caught by the pad rule
    zone.SetZoneName("antenna_keepout")
    for cx, cy in ((0.0, 0.0), (ANTENNA_DEPTH, 0.0), (ANTENNA_DEPTH, BOARD_H), (0.0, BOARD_H)):
        zone.AppendCorner(vec(cx, cy), -1)
    board.Add(zone)

    # Three fiducials on the top side for the placement machine (1 mm copper dot, 2 mm mask opening), clear of parts and the keep-out
    for i, (fx, fy) in enumerate(FIDUCIALS, 1):
        fid = load_footprint("Fiducial:Fiducial_1mm_Mask2mm")
        fid.SetReference(f"FID{i}")
        fid.SetValue("Fiducial")
        fid.SetPosition(vec(fx, fy))
        if overlaps(fid.GetBoundingBox(False), placed_boxes, 0.3):
            sys.exit(f"fiducial FID{i} at ({fx}, {fy}) overlaps a part: pick another spot in FIDUCIALS")
        board.Add(fid)
        ko = pcbnew.ZONE(board)                      # no tracks, vias or pour inside the 2 mm mask opening (plus margin)
        ko.SetIsRuleArea(True)
        ko_layers = pcbnew.LSET()
        ko_layers.AddLayer(pcbnew.F_Cu)
        ko.SetLayerSet(ko_layers)
        ko.SetDoNotAllowTracks(True)
        ko.SetDoNotAllowVias(True)
        ko.SetDoNotAllowZoneFills(True)
        ko.SetDoNotAllowPads(False)
        ko.SetDoNotAllowFootprints(False)
        ko.SetZoneName(f"fiducial_keepout_{i}")
        for dx, dy in ((-1.3, -1.3), (1.3, -1.3), (1.3, 1.3), (-1.3, 1.3)):
            ko.AppendCorner(vec(fx + dx, fy + dy), -1)
        board.Add(ko)

    # Board name and revision on the underside silkscreen (mirrored so it reads from the back)
    for k, line in enumerate(MARKING):
        txt = pcbnew.PCB_TEXT(board)
        txt.SetText(line)
        txt.SetLayer(pcbnew.B_SilkS)
        txt.SetMirrored(True)
        txt.SetTextSize(pcbnew.VECTOR2I(mm(1.0), mm(1.0)))
        txt.SetTextThickness(mm(0.15))
        txt.SetPosition(vec(MARK_POS[0], MARK_POS[1] + 1.4 * k))
        board.Add(txt)

    out = os.path.join(HERE, "boot_board.kicad_pcb")
    pcbnew.SaveBoard(out, board)
    j1 = fps["J1"]
    pads = [pcbnew.ToMM(p.GetPosition().x) for p in j1.Pads() if p.GetNumber() != "SH" and p.GetNumber() != ""]
    body = j1.GetBoundingBox(False)
    print(f"J1 signal pads x centre {sum(pads) / len(pads) - ORIGIN[0]:.1f}, body x {pcbnew.ToMM(body.GetX()) - ORIGIN[0]:.1f} to {pcbnew.ToMM(body.GetEnd().x) - ORIGIN[0]:.1f} (board edge {BOARD_W})")
    print(f"wrote {out}: {len(fps)} footprints, {len(nets)} nets; unplaced: {unplaced or 'none'}")


if __name__ == "__main__":
    main()
