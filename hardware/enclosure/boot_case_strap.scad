// OpenSki production boot sensor: two-part case (base + lid) for the board in
// docs/superpowers/specs/2026-11-15-production-board-design.md.
// Revision 2 (19 Nov 2026): board is 56 x 28 x 1.0 mm (hardware/board/make_pcb.py) with the sealed Same Sky USB-C
// (UJ20-C-H-G-MSMT-P16-TR-67) in a notch in the +x edge; its sealing flange stands 1.5 mm past the board edge and
// seals against the inside of the +x end wall. The cell (40 x 25) sits under board x 10 to 50, which keeps it off the
// antenna end (board x 0 to 6.5) and out of the connector notch (board x > 50.7).
// Revision 3 (25 Nov 2026): styling only, the inside (cavity, ribs, USB-C and button openings) is unchanged. Rounded
// outer edges, label recess on the lid, and the four M2 screws now enter from the underside (against the boot, so they are
// not visible): the screw posts hang from the lid and the floor has counterbored holes. Intended finish: nylon (MJF),
// dyed black and bead-blasted. Screw: M2 x 6 pan head, non-ferrous (floor 1.0 + 0.2 gap + 4.8 engaged in the 6 mm pilot).
// Revision 4 (26 Nov 2026): PCBWay rejected the base for walls under 1 mm (gasket groove in a 2.15 wall left 0.48): wall is now
// 3.7 (groove 1.2 + 1.25 each side), the flange pocket leaves a 1.2 web and a 0.85 lip each side of the plug slot, and the wire pocket leaves 1.9. Taller header (5.5), a
// cell bay sized from the EEMB datasheet maxima, bigger LED hole. Outer 77.7 x 37.4 x 20.1.
// STRAP VERSION (28 Nov 2026), based on revision 4: the electronics cavity, walls, openings and gasket are identical, so every
// fit check made for rev 4 still holds. The two printed end lugs (thin, brittle in the cold) are gone. Instead two rails under the
// base make a channel across the back, and a 20 mm hook-and-loop or elastic strap runs through it, round the leg, like a heart-rate
// strap. The channel runs across y (the short axis, round the leg); x stays up the leg. Outer body 65.7 x 37.4, height 20.1 + rail.
// Assumptions: strap 20 mm wide and at most 2.0 mm thick; cuff surface treated as flat (a curved leg only touches the rail middles,
// the strap fills the rest). Not test-fitted to a boot or a strap: print one and check.
// Draft geometry from datasheet dimensions. Not test-fitted to a real board or cell: print one and check before ordering more.
//
// Render one part:  openscad -D 'part="base"' -o base.stl boot_case.scad
//   part = "base" | "lid" | "assembly" (default)
// Axes: x is the long axis of the board and runs up the leg, y across the width, z away from the boot.

part = "assembly";

// ---- inputs (mm) ----
pcb_l = 56;  pcb_w = 28;  pcb_t = 1.0;
comp_h = 5.5;                 // tallest part above the PCB: JST PH header S2B-PH-SM4-TB, 5.5 mm from the JST PH catalogue drawing (rev 4; rev 3 wrongly assumed 4.4). ESP32-S3-MINI-1 is 2.4, USB-C body 2.96, EVQ-PUJ02K 1.65.
usb_front = 1.3;              // cavity end past the board edge: the flange stands 1.39 out, so the sealing ring is squeezed about 0.1 mm
usb_axis = 0.89;              // connector axis above the board top face
usb_y = 14.4;                 // connector centre along the board edge (KiCad y; make_pcb.py MAIN["J1"])
cell_x0 = 10;                 // bay start, board x: free span between the antenna-end ribs and the USB-C ribs is board x 10 to 50
cell_l = 40; cell_w = 22; cell_t = 7.8;   // bay for the EEMB LP702030: datasheet maxima 7.3 x 20.5 x 31 (32 with tab) plus 0.5 swell on thickness, plus room for a protection board / plug at the tab end
clear_xy = 1.0;               // gap round the PCB
air_z = 1.2;                  // headroom above the tallest part (also keeps the lid gasket groove above the connector recess)
cell_gap = 0.8;               // cell top to board underside (connector body hangs 0.2 below the board)
wall = 3.7;                   // rev 4: gasket groove (1.2) plus 1.25 mm of material each side, PCBWay needs >= 1 mm everywhere (was 2.15, left 0.48)
floor_t = 2.2;                // 1.0 mm left under the screw-head counterbores
corner_r = 3.0;               // outer vertical corner radius
edge_r = 1.2;                 // outer edge fillet (bottom of base, outer face of lid)
lid_t = 1.6;
lug = 0;                      // no end lugs in the strap version (the variable is kept because every x position is offset by it)
strap_w = 25;                 // strap width, along x (25 mm / 1 inch strap, e.g. Voile)
strap_t = 2.0;                // thickest strap or hook-and-loop wrap that must fit
rail_h = strap_t + 0.4;       // channel depth under the base
rail_w = 4.5;                 // each rail, along x
chan_w = strap_w + 1.0;       // channel width between the rails
screw_d = 2.0; boss_d = 4.4;  // M2 brass screws, non-ferrous (the magnetometer is near)
gasket_w = 1.2; gasket_h = 0.8;
usb_w = 8.7; usb_h = 3.1;     // through-slot for the plug (receptacle tongue 8.34 x 2.56)
ring_w = 10.4; ring_h = 4.4; ring_d = wall - 1.2;  // counterbore on the inside for the sealing flange (9.93 wide, case drawing 4.34 tall)
led_d = 2.4;
btn_d = 3.6;

// ---- derived ----
in_l = pcb_l + clear_xy + usb_front;
in_w = pcb_w + 2 * clear_xy;
in_h = cell_t + pcb_t + comp_h + air_z + cell_gap;    // cell, PCB, parts, air, gap between cell and PCB
out_l = in_l + 2 * wall;
out_w = in_w + 2 * wall;
total_h = floor_t + in_h + lid_t;
echo(str("outer ", out_l, " x ", out_w, " x ", total_h + rail_h, " mm incl. rails (case ", total_h, "), strap channel ", chan_w, " wide x ", rail_h, " deep"));

// box with rounded vertical corners and a fillet round the z = 0 edge (needs r >= 2 * e); top is flat
module rbox(l, w, h, r = corner_r, e = edge_r) {
  intersection() {
    hull() for (x = [r, l - r], y = [r, w - r]) translate([x, y, e]) {
      cylinder(r = r, h = max(h - e, 0.01), $fn = 48);
      rotate_extrude($fn = 48) translate([r - e, 0]) circle(r = e, $fn = 24);
    }
    translate([0, 0, 0]) cube([l, w, h]);
  }
}

// four screw posts, inside the cavity corners
// (centred on the board's corner reliefs: 1.4 mm in from each board corner)
module posts(h) {
  for (px = [1.4, pcb_l - 1.4], py = [1.4, pcb_w - 1.4])
    translate([lug + wall + clear_xy + px, wall + clear_xy + py, 0]) children();
}

module body_outline(h) {
  rbox(out_l, out_w, h);
}

// ribs that carry the board where the cell is not (x < cell_x0 and past the cell), clear of the connector notch
module ribs() {
  bx = lug + wall + clear_xy; by = wall + clear_xy; bz = floor_t + cell_t + cell_gap;
  translate([bx + 3.5, by + 3.5, floor_t - 0.01]) cube([5, pcb_w - 7, bz - floor_t + 0.01]);             // under the antenna end of the board
  // board y 3 to 8 and 21 to 26 (the notch flare spans board y 8.7 to 20.1); case y is mirrored from board y
  for (y0 = [3, 21]) translate([bx + 51, by + pcb_w - (y0 + 5), floor_t - 0.01]) cube([2.5, 5, bz - floor_t + 0.01]);
}

// two rails under the base, running across y, forming the strap channel. Chamfered at both ends so nothing catches on clothing.
module rails() {
  for (x0 = [out_l / 2 - chan_w / 2 - rail_w, out_l / 2 + chan_w / 2])
    translate([lug + x0, 0, 0]) rotate([90, 0, 90]) linear_extrude(rail_w)
      polygon([[1.2, -rail_h], [out_w - 1.2, -rail_h], [out_w - 0.4, -rail_h + 0.8], [out_w, -rail_h + 1.2],
               [out_w, 0.01], [0, 0.01], [0, -rail_h + 1.2], [0.4, -rail_h + 0.8]]);
}

module base() {
  difference() {
    union() {
      ribs();
      rails();
      difference() {
        translate([lug, 0, 0]) body_outline(floor_t + in_h);
        // cavity
        translate([lug + wall, wall, floor_t]) cube([in_l, in_w, in_h + 1]);
      }
    }
    // USB-C opening in the +x end wall (and through the strap lug beyond it), on the connector axis.
    // Case y is mirrored from KiCad y (board y = 0 faces the +y wall).
    translate([0, wall + clear_xy + (pcb_w - usb_y), floor_t + cell_t + cell_gap + pcb_t + usb_axis]) {
      translate([lug + out_l - wall - 0.01, -usb_w / 2, -usb_h / 2]) cube([wall + 1, usb_w, usb_h]);              // plug through-slot
      translate([lug + out_l - wall - 0.01, -ring_w / 2, -ring_h / 2]) cube([ring_d + 0.01, ring_w, ring_h]);   // recess for the sealing flange, in the wall
    }
    // LED light-pipe hole and button hole in the -y side wall, over D2 and SW1 on the PCB
    // (board x 11.4 and 19.2; the PCB's y = 28 edge faces this wall, KiCad y runs downwards)
    translate([lug + wall + clear_xy + 11.4, -1, floor_t + cell_t + cell_gap + pcb_t + 0.5])
      rotate([-90, 0, 0]) cylinder(d = led_d, h = wall + 2, $fn = 24);
    translate([lug + wall + clear_xy + 19.2, -1, floor_t + cell_t + cell_gap + pcb_t + 1.5])
      rotate([-90, 0, 0]) cylinder(d = btn_d, h = wall + 2, $fn = 24);
    // wire pocket: the JST PH plug mates towards the -y wall (opening at board y about 24.5) and its two wires turn down past the
    // board edge to the cell, so the 1.0 mm edge gap is widened to 2.8 mm over board x 25.5 to 37.5. Stops 1.6 mm below the rim so
    // it never meets the gasket groove, and leaves 1.9 mm of wall.
    translate([lug + wall + clear_xy + 25.5, wall - 1.8, floor_t])
      cube([12, 1.8 + 0.01, in_h - air_z - 0.4]);
    // gasket groove in the rim
    translate([lug + wall / 2 - gasket_w / 2, wall / 2 - gasket_w / 2, floor_t + in_h - gasket_h])
      difference() {
        cube([out_l - wall + gasket_w, out_w - wall + gasket_w, gasket_h + 1]);
        translate([gasket_w, gasket_w, -1]) cube([out_l - wall - gasket_w, out_w - wall - gasket_w, gasket_h + 3]);
      }
    // screw holes through the floor, with a counterbore on the underside for the head (M2 pan head, 3.8 mm)
    posts() {
      translate([0, 0, -1]) cylinder(d = screw_d + 0.4, h = floor_t + 2, $fn = 20);
      translate([0, 0, -1]) cylinder(d = 4.4, h = 2.2, $fn = 24);
    }
  }
}

module lid() {
  difference() {
    translate([lug, 0, 0]) rbox(out_l, out_w, lid_t);
    // shallow recess on the outer face for a label or engraved logo
    translate([lug + out_l / 2 - 15, out_w / 2 - 6, -0.01]) cube([30, 12, 0.45]);
  }
  // screw posts hang from the lid down to 0.2 mm above the floor; the screw enters from the underside into a pilot hole in the tip
  posts() translate([0, 0, lid_t - 0.01]) difference() {
    cylinder(d = boss_d, h = in_h - 0.2 + 0.01, $fn = 24);
    translate([0, 0, in_h - 0.2 - 6]) cylinder(d = screw_d * 0.85, h = 7, $fn = 20);
  }
  // gasket rib that presses into the base groove
  translate([lug + wall / 2 - gasket_w / 2 + 0.1, wall / 2 - gasket_w / 2 + 0.1, lid_t - 0.01])
    difference() {
      cube([out_l - wall + gasket_w - 0.2, out_w - wall + gasket_w - 0.2, 0.61]);
      translate([gasket_w, gasket_w, -1]) cube([out_l - wall - gasket_w - 0.2, out_w - wall - gasket_w - 0.2, 3]);
    }
}

// fit check: the board and cell as ghosts inside the base (part = "fit")
module ghosts() {
  bx = lug + wall + clear_xy; by = wall + clear_xy; bz = floor_t + cell_t + cell_gap;
  %translate([bx + cell_x0, by + (pcb_w - cell_w) / 2, floor_t]) cube([cell_l, cell_w, cell_t]);
  %translate([bx, by, bz]) cube([pcb_l, pcb_w, pcb_t]);
  // J2 header (7.9 wide, 9.6 deep from the JST catalogue, 5.5 tall) centred at board (31.5, 19.5); opening towards board y = 28
  %translate([bx + 31.5 - 3.95, by + (pcb_w - 19.5) - 4.5, bz + pcb_t]) cube([7.9, 9.6, 5.5]);
  // connector body: 4.14 tall, axis usb_axis above the board top, front usb_front past the edge, 7.6 long
  %translate([bx + pcb_l + usb_front - 7.6, by + (pcb_w - 14.7) - 4.4, bz + pcb_t + usb_axis - 2.07]) cube([7.6, 8.8, 4.14]);
}

if (part == "base") base();
else if (part == "lid") lid();
else if (part == "none") {}   // nothing: for include-based probes
else if (part == "fit") { base(); ghosts(); }
else {
  base();
  translate([0, 0, floor_t + in_h + 8]) mirror([0, 0, 1]) translate([0, 0, -lid_t]) lid();  // exploded, lid above
}
