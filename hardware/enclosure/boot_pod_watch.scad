// OpenSki compact strap pod ("watch case"), CASE FIRST, electronics retrofitted later (28 Nov 2026).
// One small printable two-part case with a 26 mm strap channel under the base. The cavity is sized to take EITHER
//   (A) a coin-cell nRF54L15 board stack: 34 x 30 mm board, CR2450 + holder 6.5 mm, module on top, or
//   (B) a XIAO ESP32-S3 (21 x 17.8 mm) stacked on a flat 5 x 20 x 30 mm LiPo, with an optional USB-C window in one end wall.
// The current rev 2.2 board (56 x 28 mm, 14 mm stack) does NOT fit: use boot_case_strap.scad for that one.
// Not printed or test-fitted. Cavity and heights come from datasheet and drawing figures only (see docs/coin-cell-options.md).
//
// Axes: x and y across the pod, z away from the boot. The strap channel runs across y (round the leg), the rails run along y,
// so the short axis follows the leg. Screws (M2 x 6, non-ferrous) enter from the underside, through the floor, into posts that
// hang from the lid, so no screw heads show on top. A flat 0.8 mm sheet gasket (cut from silicone sheet) sits on the rim.
//
// Render:  openscad -D 'part="base"' -o base.stl boot_pod_watch.scad
//   part = base | lid | fit_coin | fit_esp | check_coin | check_esp | assembly
//   usb = true cuts the USB-C window in the +x wall (variant B)

part = "assembly";
usb = false;

// ---- cavity (the retrofit envelope) ----
in_l = 44;  in_w = 34;  in_h = 11;
wall = 2.4;  floor_t = 2.0;  lid_t = 2.0;
corner_r = 5;  edge_r = 1.2;
gasket_t = 0.8;

// ---- strap ----
strap_w = 25;  strap_t = 2.0;            // 25 mm (1 inch) strap such as a Voile strap; thickness ASSUMED, up to 2.0 mm
chan_w = strap_w + 1;  rail_h = strap_t + 0.4;  rail_w = 4.0;

// ---- fixings ----
screw_d = 2.0;  boss_d = 4.4;
usb_w = 9.4;  usb_h = 3.6;

// ---- derived ----
out_l = in_l + 2 * wall;  out_w = in_w + 2 * wall;
rim_z = floor_t + in_h;
echo(str("outer ", out_l, " x ", out_w, " x ", floor_t + in_h + gasket_t + lid_t, " mm, plus ", rail_h, " mm rails; cavity ", in_l, " x ", in_w, " x ", in_h));

module rbox(l, w, h, r = corner_r, e = edge_r) {
  intersection() {
    hull() for (x = [r, l - r], y = [r, w - r]) translate([x, y, e]) {
      cylinder(r = r, h = max(h - e, 0.01), $fn = 48);
      rotate_extrude($fn = 48) translate([r - e, 0]) circle(r = e, $fn = 24);
    }
    cube([l, w, h]);
  }
}

// screw positions, in the cavity corners
module posts_at() { for (x = [wall + 2.2, wall + in_l - 2.2], y = [wall + 2.2, wall + in_w - 2.2]) translate([x, y, 0]) children(); }

module rails() {
  for (x0 = [out_l / 2 - chan_w / 2 - rail_w, out_l / 2 + chan_w / 2])
    translate([x0, 0, 0]) rotate([90, 0, 90]) linear_extrude(rail_w)
      polygon([[1.2, -rail_h], [out_w - 1.2, -rail_h], [out_w - 0.4, -rail_h + 0.8], [out_w, -rail_h + 1.2],
               [out_w, 0.01], [0, 0.01], [0, -rail_h + 1.2], [0.4, -rail_h + 0.8]]);
}

module base() {
  difference() {
    union() {
      rbox(out_l, out_w, rim_z);
      rails();
    }
    translate([wall, wall, floor_t]) cube([in_l, in_w, in_h + 1]);
    // screw holes up through the floor, head recess from the underside (1.0 mm of floor left over the head)
    posts_at() {
      translate([0, 0, -rail_h - 1]) cylinder(d = screw_d + 0.4, h = rail_h + floor_t + 2, $fn = 20);
      translate([0, 0, -1]) cylinder(d = 4.4, h = 2.0, $fn = 24);
    }
    // USB-C window in the +x wall for variant B, on the XIAO connector axis (z = floor + 7.6)
    if (usb) translate([out_l - wall - 0.01, out_w / 2 - usb_w / 2, floor_t + 7.6 - usb_h / 2]) cube([wall + 1, usb_w, usb_h]);
  }
}

module lid() {
  rbox(out_l, out_w, lid_t);
  // posts hang from the lid to 0.2 mm above the floor; the screw enters from the underside into a pilot hole in the tip
  posts_at() translate([0, 0, lid_t - 0.01]) difference() {
    cylinder(d = boss_d, h = in_h + gasket_t - 0.2 + 0.01, $fn = 24);
    translate([0, 0, in_h + gasket_t - 0.2 - 6]) cylinder(d = screw_d * 0.85, h = 7, $fn = 20);
  }
}

// ---- retrofit envelopes, in base coordinates (cavity origin at wall, wall, floor_t) ----
module org() { translate([wall, wall, floor_t]) children(); }

module env_coin() org() {
  // 34 x 30 board with 1.6 mm corner notches (to clear the screw posts), on top of a CR2450 in its holder (6.5 mm)
  translate([0, 0, 6.5]) linear_extrude(1.0) difference() {
    translate([(in_l - 34) / 2, (in_w - 30) / 2]) square([34, 30]);
    for (x = [-1, in_l - 4.6], y = [-1, in_w - 4.6]) translate([x, y]) square([5.6, 5.6]);   // clears the 4.4 mm posts by 0.2
  }
  translate([in_l / 2, in_w / 2, 0]) cylinder(d = 24.5, h = 6.5, $fn = 48);
  translate([in_l - 5 - 13.7, (in_w - 9.5) / 2, 7.5]) cube([13.7, 9.5, 2.0]);      // nRF54L15 module, Raytac size
}

module env_esp() org() {
  translate([(in_l - 30) / 2, (in_w - 20) / 2, 0.5]) cube([30, 20, 5]);            // 502030-size flat LiPo (ASSUMED)
  translate([in_l - 21, (in_w - 17.8) / 2, 6.0]) cube([21, 17.8, 3.5]);            // XIAO ESP32-S3, USB-C end at +x
}

if (part == "base") base();
else if (part == "lid") lid();
else if (part == "none") {}
else if (part == "fit_coin") { base(); %env_coin(); }
else if (part == "fit_esp") { base(); %env_esp(); }
// interference probes: must render EMPTY (no geometry) if the envelope clears the case
else if (part == "check_coin") intersection() { union() { base(); translate([0, 0, rim_z + gasket_t + lid_t]) mirror([0, 0, 1]) lid(); } env_coin(); }
else if (part == "check_esp") intersection() { union() { base(); translate([0, 0, rim_z + gasket_t + lid_t]) mirror([0, 0, 1]) lid(); } env_esp(); }
else { base(); translate([0, 0, rim_z + gasket_t + lid_t + 8]) mirror([0, 0, 1]) lid(); }
