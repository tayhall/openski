"""Checks boot_board.net against the footprints it names.

For every component: the footprint file must exist (stock KiCad library or hardware/board/footprints), and every pin
the net list uses must be a pad of that footprint. Also reports pads the net list never mentions (should be only
no-connect and mounting pads). Exit code 1 on any problem.
Run:  python hardware/board/check_footprints.py
"""
import os
import re
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
KICAD_FP = os.environ.get(
    "KICAD_FOOTPRINT_DIR",
    os.path.expandvars(r"%LOCALAPPDATA%\Programs\KiCad\10.0\share\kicad\footprints"),
)
LOCAL = {"OpenSki": os.path.join(HERE, "footprints", "OpenSki.pretty"),
         "Espressif": os.path.join(HERE, "footprints", "Espressif.pretty"),
         "SameSky": os.path.join(HERE, "footprints", "SameSky.pretty")}


def tokens(text):
    return re.findall(r'[()]|"[^"]*"|[^\s()"]+', text)


def parse(text):
    stack, cur = [], []
    for t in tokens(text):
        if t == "(":
            stack.append(cur)
            cur = []
        elif t == ")":
            done, cur = cur, stack.pop()
            cur.append(done)
        else:
            cur.append(t.strip('"'))
    return cur


def find(node, name):
    return [c for c in node if isinstance(c, list) and c and c[0] == name]


def main():
    tree = parse(open(os.path.join(HERE, "boot_board.net"), encoding="utf-8").read())[0]
    comps = find(find(tree, "components")[0], "comp")
    pins_used = {}
    for net in find(find(tree, "nets")[0], "net"):
        for node in find(net, "node"):
            ref = find(node, "ref")[0][1]
            pin = find(node, "pin")[0][1]
            pins_used.setdefault(ref, set()).add(pin)
    problems, notes = [], []
    for comp in comps:
        ref = find(comp, "ref")[0][1]
        fp = find(comp, "footprint")[0][1]
        lib, _, name = fp.partition(":")
        folder = LOCAL.get(lib, os.path.join(KICAD_FP, lib + ".pretty"))
        path = os.path.join(folder, name + ".kicad_mod")
        if not os.path.exists(path):
            problems.append(f"{ref}: footprint file missing: {fp}")
            continue
        pads = set(re.findall(r'\(pad "([^"]*)"', open(path, encoding="utf-8").read()))
        used = pins_used.get(ref, set())
        missing = sorted(used - pads)
        if missing:
            problems.append(f"{ref} ({fp}): pins with no pad: {missing}")
        unused = sorted(pads - used - {""})
        if unused:
            notes.append(f"{ref} ({fp}): pads not in the net list: {unused}")
    print(f"{len(comps)} components checked")
    seen = set()
    for n in notes:
        key = n.split(": ", 1)[1] + n.split(" (", 1)[1].split(")")[0]
        if key not in seen:
            seen.add(key)
            print("note:", n)
    for p in problems:
        print("PROBLEM:", p)
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
