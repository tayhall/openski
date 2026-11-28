// OpenSki snap pod, CONCEPT (28 Nov 2026): a heart-rate-strap style pod for a coin-cell nRF52 board that does not exist yet.
// It snaps onto an ordinary two-snap chest strap, so the user never threads anything. Nothing here has been printed or test-fitted.
// See docs/snap-pod-concept.md for the electronics, the power budget and the open questions.
//
// Axes: x runs along the strap (round the leg), y across it, z away from the boot. x = 0, y = 0 is the pod centre; z = 0 is the
// boot surface at the pod centre. The back follows a cylinder of radius cuff_r (axis along y), so the pod ends reach down
// to the boot instead of rocking on it. Set cuff_r = 0 for a flat back.
//
// ASSUMED, to be measured from a real strap and a real boot before anything is ordered:
//   snap_pitch (45 mm is the "universal" two-snap spacing quoted for generic Garmin / Polar / Wahoo replacement straps; the
//   Polar H10 is NOT the same), the socket size and depth, and the cuff radius.
//
// Render one part:  openscad -D 'part="shell"' -o pod_shell.stl snap_pod.scad
//   part = "shell" | "plate" | "fit" | "assembly" (default)

part = "assembly";

// ---- outer shape ----
pod_l = 65;  pod_w = 34;  corner_r = 6;
wall = 1.8;  top_t = 1.8;  plate_t = 2.4;   // plate_t is the plate thickness at the pod centre (thinnest point)
cham = 1.2;                                 // chamfer on the top edge
cuff_r = 60;                                // ASSUMED radius of the boot cuff where the pod sits; 0 = flat

// ---- electronics envelope (the coin-cell board is not designed yet: these are the limits it must meet) ----
pcb_l = 52;  pcb_w = 26;  pcb_t = 1.0;      // four 4.8 mm notches for the screw posts, see posts()
cell_d = 24.5;                              // CR2450
cell_h = 6.5;                               // cell 5.0 + holder 1.5 (ASSUMED)
comp_h = 2.5;                               // tallest part on the board (nRF52 module about 2 mm)
air = 0.8;
in_h = cell_h + pcb_t + comp_h + air;

// ---- fixings ----
snap_pitch = 45;  snap_d = 11;  snap_depth = 5;   // ASSUMED, measure a real strap
screw_d = 2.0;  boss_d = 4.4;
post_x = 18;  post_y = 12.8;                // clear of the 24.5 mm cell (edge at x = 12.25)

// ---- derived ----
out_h = plate_t + in_h + top_t;
function sag(x) = cuff_r > 0 ? cuff_r - sqrt(cuff_r * cuff_r - x * x) : 0;
max_sag = sag(pod_l / 2);
echo(str("pod ", pod_l, " x ", pod_w, " x ", out_h, " mm at the centre; the back drops ", max_sag, " mm at each end, so the ends are ", out_h + max_sag, " mm tall"));

module outline2d(d = 0) { offset(delta = d) offset(r = corner_r) square([pod_l - 2 * corner_r, pod_w - 2 * corner_r], center = true); }

module posts_at() { for (sx = [-1, 1], sy = [-1, 1]) translate([sx * post_x, sy * post_y, 0]) children(); }

module shell() {
  top = plate_t + in_h + top_t;
  difference() {
    hull() {
      translate([0, 0, plate_t]) linear_extrude(top - plate_t - cham) outline2d();
      translate([0, 0, top - 0.01]) linear_extrude(0.01) outline2d(-cham);
    }
    translate([0, 0, plate_t - 0.01]) linear_extrude(in_h + 0.01) outline2d(-wall);
  }
  // four screw posts hanging from the top wall down to the plate; the screw comes up through the plate
  posts_at() translate([0, 0, plate_t]) difference() {
    cylinder(d = boss_d, h = in_h + 0.01, $fn = 24);
    translate([0, 0, -0.01]) cylinder(d = screw_d * 0.85, h = 5.2, $fn = 20);
  }
}

module plate() {
  difference() {
    translate([0, 0, -max_sag - 0.5]) linear_extrude(plate_t + max_sag + 0.5) outline2d();
    // the boot surface: material only outside a cylinder of radius cuff_r, axis along y, touching z = 0 at the centre
    if (cuff_r > 0) translate([0, 0, -cuff_r]) rotate([90, 0, 0]) cylinder(r = cuff_r, h = pod_w + 2, center = true, $fn = 360);
    else translate([-pod_l, -pod_w, -max_sag - 2]) cube([2 * pod_l, 2 * pod_w, 2 + max_sag]);
    // the two snap sockets, from the underside
    for (sx = [-1, 1]) translate([sx * snap_pitch / 2, 0, -max_sag - 1]) cylinder(d = snap_d, h = max_sag + 1 + snap_depth - sag(snap_pitch / 2) + 0.01, $fn = 40);
    // screw holes with a head recess from the underside; 1.6 mm of floor under the head, then 0.8 mm gasket, then 4 mm into the post
    posts_at() {
      translate([0, 0, -max_sag - 1]) cylinder(d = screw_d + 0.4, h = max_sag + plate_t + 2, $fn = 20);
      translate([0, 0, -max_sag - 1]) cylinder(d = 4.4, h = max_sag + 1 + plate_t - 1.6, $fn = 24);
    }
  }
}

// board, cell and the strap's snap studs as ghosts, for the fit check
module ghosts() {
  %translate([0, 0, plate_t + cell_h / 2]) cylinder(d = cell_d, h = cell_h, center = true, $fn = 48);
  %translate([-pcb_l / 2, -pcb_w / 2, plate_t + cell_h]) cube([pcb_l, pcb_w, pcb_t]);
  %translate([-pcb_l / 2, -pcb_w / 2, plate_t + cell_h + pcb_t]) cube([12, 8, comp_h]);   // nRF52 module (ASSUMED 12 x 8)
}

if (part == "shell") shell();
else if (part == "plate") plate();
else if (part == "none") {}
else if (part == "fit") { shell(); plate(); ghosts(); }
else { shell(); translate([0, 0, -6]) plate(); }
