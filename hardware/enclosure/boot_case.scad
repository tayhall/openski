// OpenSki production boot sensor: two-part case (base + lid) for the board in
// docs/superpowers/specs/2026-11-15-production-board-design.md.
// Draft geometry from the spec's dimensions. Not test-fitted to a real board or cell.
//
// Render one part:  openscad -D 'part="base"' -o base.stl boot_case.scad
//   part = "base" | "lid" | "assembly" (default)
// Axes: x is the long axis of the board and runs up the leg, y across the width, z away from the boot.

part = "assembly";

// ---- inputs (mm) ----
pcb_l = 42;  pcb_w = 28;  pcb_t = 1.6;
comp_h = 3.2;                 // tallest part above the PCB (USB-C receptacle)
cell_l = 40; cell_w = 25; cell_t = 5.0;   // 502540 pouch
clear_xy = 1.0;               // gap round the PCB
air_z = 0.4;                  // headroom above the tallest part
wall = 2.0;
floor_t = 1.6;
lid_t = 1.6;
lug = 4.0;                    // strap lug length beyond each end of the body
strap_w = 20; strap_slot = 3.2;
screw_d = 2.0; boss_d = 4.4;  // M2 brass screws, non-ferrous (the magnetometer is near)
gasket_w = 1.2; gasket_h = 0.8;
usb_w = 9.6; usb_h = 3.4;     // USB-C cut-out; the sealing plug is a separate part
led_d = 1.6;
btn_d = 3.6;

// ---- derived ----
in_l = pcb_l + 2 * clear_xy;
in_w = pcb_w + 2 * clear_xy;
in_h = cell_t + pcb_t + comp_h + air_z + 0.4;    // cell, PCB, parts, air; 0.4 mm between cell and PCB
out_l = in_l + 2 * wall;
out_w = in_w + 2 * wall;
total_h = floor_t + in_h + lid_t;
echo(str("outer ", out_l + 2 * lug, " x ", out_w, " x ", total_h, " mm (body ", out_l, " x ", out_w, ")"));

module rbox(l, w, h, r = 2.5) {
  hull() for (x = [r, l - r], y = [r, w - r]) translate([x, y, 0]) cylinder(r = r, h = h, $fn = 32);
}

// four screw posts, inside the cavity corners
module posts(h) {
  for (x = [boss_d / 2 + 0.2, in_l - boss_d / 2 - 0.2], y = [boss_d / 2 + 0.2, in_w - boss_d / 2 - 0.2])
    translate([wall + x, wall + y, 0]) children();
}

module body_outline(h) {
  // body plus the two strap lugs
  union() {
    rbox(out_l, out_w, h);
    for (s = [-1, 1]) translate([s < 0 ? -lug : out_l - 2, out_w / 2 - strap_w / 2 - 2, 0])
      rbox(lug + 2, strap_w + 4, h, 2);
  }
}

module base() {
  difference() {
    union() {
      difference() {
        translate([lug, 0, 0]) body_outline(floor_t + in_h);
        // cavity
        translate([lug + wall, wall, floor_t]) cube([in_l, in_w, in_h + 1]);
      }
      // screw posts, nearly up to the rim
      posts() translate([0, 0, floor_t - 0.01]) cylinder(d = boss_d, h = in_h - 0.2 + 0.01, $fn = 24);
    }
    // strap slots through the lugs, across y
    for (x = [lug / 2 - strap_slot / 2 + 0.2, lug + out_l + lug / 2 - strap_slot / 2 - 0.2 - lug])
      translate([x, out_w / 2 - strap_w / 2, -1]) cube([strap_slot, strap_w, floor_t + in_h + 2]);
    // USB-C opening in the short end at +x, at the connector height above the PCB
    translate([lug + out_l - wall - 1, out_w / 2 - usb_w / 2, floor_t + cell_t + 0.4 + pcb_t])
      cube([wall + 2, usb_w, usb_h]);
    // LED light-pipe hole and button hole in the -y side wall, over D2 and SW1 on the PCB
    // (board x 11.4 and 19.2; the PCB's y = 28 edge faces this wall, KiCad y runs downwards)
    translate([lug + wall + clear_xy + 11.4, -1, floor_t + cell_t + 0.4 + pcb_t + 0.5])
      rotate([-90, 0, 0]) cylinder(d = led_d, h = wall + 2, $fn = 24);
    translate([lug + wall + clear_xy + 19.2, -1, floor_t + cell_t + 0.4 + pcb_t + 1.5])
      rotate([-90, 0, 0]) cylinder(d = btn_d, h = wall + 2, $fn = 24);
    translate([lug + out_l * 0.6, out_w - wall - 1, floor_t + cell_t + 0.4 + pcb_t + 0.8])
      rotate([-90, 0, 0]) cylinder(d = btn_d, h = wall + 2, $fn = 24);
    // gasket groove in the rim
    translate([lug + wall / 2 - gasket_w / 2, wall / 2 - gasket_w / 2, floor_t + in_h - gasket_h])
      difference() {
        cube([out_l - wall + gasket_w, out_w - wall + gasket_w, gasket_h + 1]);
        translate([gasket_w, gasket_w, -1]) cube([out_l - wall - gasket_w, out_w - wall - gasket_w, gasket_h + 3]);
      }
    // screw holes down the posts (drilled after the posts are in place)
    posts() translate([0, 0, floor_t + in_h - 7]) cylinder(d = screw_d * 0.85, h = 8, $fn = 20);
  }
}

module lid() {
  difference() {
    translate([lug, 0, 0]) rbox(out_l, out_w, lid_t);
    posts() translate([0, 0, -1]) cylinder(d = screw_d + 0.4, h = lid_t + 2, $fn = 20);
    posts() translate([0, 0, lid_t - 0.8]) cylinder(d = screw_d * 2.0, h = 1, $fn = 20);
  }
  // gasket rib that presses into the base groove
  translate([lug + wall / 2 - gasket_w / 2 + 0.1, wall / 2 - gasket_w / 2 + 0.1, lid_t - 0.01])
    difference() {
      cube([out_l - wall + gasket_w - 0.2, out_w - wall + gasket_w - 0.2, 0.61]);
      translate([gasket_w, gasket_w, -1]) cube([out_l - wall - gasket_w - 0.2, out_w - wall - gasket_w - 0.2, 3]);
    }
}

if (part == "base") base();
else if (part == "lid") lid();
else {
  base();
  translate([0, 0, floor_t + in_h + 8]) mirror([0, 0, 1]) translate([0, 0, -lid_t]) lid();  // exploded, lid above
}
