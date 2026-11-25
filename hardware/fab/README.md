# Fabrication package (draft)

`export.py` builds `out/` (git-ignored) from `hardware/board/boot_board_routed.kicad_pcb`:

- `boot_board_pcbway.zip`: Gerbers and drill file for the bare PCB order.
- `boot_board_bom.csv`, `boot_board_cpl.csv`: for PCBWay assembly. The BOM carries a part number and the requirement for each line (25 Nov 2026, chosen from memory of common catalogue parts, **not stock-checked**: PCBWay sourcing must confirm each one; the LED is left for them to pick). Fiducials and test pads are left out of both files.
- `drc.rpt`: DRC report. The script refuses to build on any non-silkscreen DRC item or unconnected pad.

Run: `"%LOCALAPPDATA%\Programs\KiCad\10.0\bin\python.exe" hardware/fab/export.py`

Review renders are not committed (regenerate: `kicad-cli pcb render` on the routed board, `openscad -D 'part="fit"'` for the case fit check).

Revision 2 (19 Nov 2026): 56 x 28 x 1.0 mm board (the sealed USB-C needs 1.0 mm and an edge notch), longer case with the cell under board x 10 to 50 so it is off the antenna end, corner reliefs for the case screws, 0.3 mm power tracks, decoupling at the module supply pin.

Order notes: 2 layers, **1.0 mm** thickness, **ENIG** (0.15 mm LGA/WSON pad gaps), 0.1 mm stencil if assembled, copper-to-edge 0.25 mm or more everywhere (PCBWay's published standard for CNC routing; the vendor connector pads were shortened by 0.15 mm on the notch side to get 0.30 mm from the wall, check the solder tails still land on them), four plated slots 0.5 mm wide (two 1.6 and two 1.0 mm long, length/width of 2 or more as PCBWay requires), outline tolerance +-0.2 mm, odd board shape so ask for panelization with break-away rails. Checked against pcbway.com/capabilities.html on 19 Nov 2026. The vendor connector footprint is git-ignored (SnapMagic licence): `hardware/board/footprints/SameSky.pretty/` must be re-downloaded on a fresh clone. Rebuild: `make_pcb.py` then `route_pcb.py` (Freerouting 2.5 and Java 25 needed, see its docstring; Freerouting is not fully repeatable, so the J1 y position (14.4) was found by trying a few values until DRC came out clean; after any change re-run `route_pcb.py` in full (not `--post-only`) and check DRC, since the footprint 3D transform lives in the routed file).

Revision 2.1 (25 Nov 2026): L1 is now the Murata DFE201610P footprint (2.0 x 1.6 mm, was a 1.6 x 0.8 mm placeholder that could not hold the real inductor), C4 specified as a 10 V part, a VBUS TVS (D3, SMF5.0A, SOD-123F) added next to J1, three top-side fiducials (1 mm dot, 2 mm mask, with a no-copper keep-out) and the name and revision on the underside silkscreen. Boards are 48 parts in the netlist.

Revision 2.2 (25 Nov 2026): battery connector changed from the JST SH 3-pin to a JST PH 2-pin side-entry header (S2B-PH-SM4-TB), the plug most off-the-shelf 1S LiPo packs use, and the 10 kohm NTC (Murata NCP15XH103F03RC, beta 3435) moved onto the board as RT1, 0.8 mm above the cell. **Plug polarity differs between sellers**: `PIN1_IS_POSITIVE` in `boot_board.py` is only a default; set it from the datasheet of the cell actually bought and check the plug with a meter before first connection. The connector is taller than before, so the case headroom (`comp_h` 4.4 mm) is an assumption from memory of the JST drawing, and the room for the plug and its lead beside J2 is unchecked. Fiducial FID3 moved to (6.5, 27.2). Boards are 49 parts in the netlist.

Open (from the independent review): capacitor voltage ratings still to confirm against the chosen parts, the battery: the case bay is now sized for an EEMB LP702030 (350 mAh, 7 x 20 x 30 mm, JST PH 2 mm; case 18.2 mm tall), but its protection circuit, plug polarity (check with a meter, then set `PIN1_IS_POSITIVE`) and test reports are unconfirmed and a real cell must be test-fitted, case never test-fitted (the strap lugs are now low, 4.5 mm, so the plug clears them; the test pads on the underside face the cell with 0.8 mm of air, put Kapton on the cell; print one first; USB-C slot, ring counterbore and cavity length come from the datasheet drawing).

Not yet done: real USB-C part (placeholder, not IP-rated), antenna keep-out distances, CPL rotation check against PCBWay's viewer (their rotation convention differs per package), RF/EMC compliance. Case: `hardware/enclosure/boot_case.scad`, never test-fitted.
