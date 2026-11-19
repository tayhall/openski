# Fabrication package (draft)

`export.py` builds `out/` (git-ignored) from `hardware/board/boot_board_routed.kicad_pcb`:

- `boot_board_pcbway.zip`: Gerbers and drill file for the bare PCB order.
- `boot_board_bom.csv`, `boot_board_cpl.csv`: for PCBWay assembly. The BOM has **no manufacturer part numbers**; fill the last column before ordering assembly.
- `drc.rpt`: DRC report. The script refuses to build on any non-silkscreen DRC item or unconnected pad.

Run: `"%LOCALAPPDATA%\Programs\KiCad\10.0\bin\python.exe" hardware/fab/export.py`

Review renders are not committed (regenerate: `kicad-cli pcb render` on the routed board, `openscad -D 'part="fit"'` for the case fit check).

Revision 2 (19 Nov 2026): 56 x 28 x 1.0 mm board (the sealed USB-C needs 1.0 mm and an edge notch), longer case with the cell under board x 10 to 50 so it is off the antenna end, corner reliefs for the case screws, 0.3 mm power tracks, decoupling at the module supply pin.

Order notes: 2 layers, **1.0 mm** thickness, **ENIG** (0.15 mm LGA/WSON pad gaps), 0.1 mm stencil if assembled, copper-to-edge down to 0.15 mm at the USB-C notch (vendor geometry; ask PCBWay to confirm), 0.5 mm plated slots for the connector shield tabs (confirm minimum slot width). The vendor connector footprint is git-ignored (SnapMagic licence): `hardware/board/footprints/SameSky.pretty/` must be re-downloaded on a fresh clone. Rebuild: `make_pcb.py` then `route_pcb.py` (Freerouting 2.5 and Java 25 needed, see its docstring; Freerouting is not fully repeatable, so the J1 y position (14.4) was found by trying a few values until DRC came out clean; after any change re-run `route_pcb.py` in full (not `--post-only`) and check DRC, since the footprint 3D transform lives in the routed file).

Open (from the independent review): NTC fallback footprint, VBUS TVS close to J1, capacitor voltage ratings (C1 25 V, C4 10 V 0603), L1 footprint (0806, Isat 1 A or more), fiducials, board name and revision marking, MPNs for passives, J2 pin order against the real cell harness, case never test-fitted (the strap lugs are now low, 4.5 mm, so the plug clears them; the test pads on the underside face the cell with 0.8 mm of air, put Kapton on the cell; print one first; USB-C slot, ring counterbore and cavity length come from the datasheet drawing).

Not yet done: real USB-C part (placeholder, not IP-rated), antenna keep-out distances, CPL rotation check against PCBWay's viewer (their rotation convention differs per package), RF/EMC compliance. Case: `hardware/enclosure/boot_case.scad`, never test-fitted.
