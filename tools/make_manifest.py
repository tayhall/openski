"""Writes manifest.json for a release, in the shape the app's ReleaseClient reads.

Usage: make_manifest.py <dir> <build> <build-number> <target>...
<dir> holds app.apk and, for each target, <target>.bin and <target>.sig.
"""
import base64
import hashlib
import json
import pathlib
import sys


def main():
    folder, build, number, *targets = sys.argv[1:]
    folder = pathlib.Path(folder)
    digest = lambda data: hashlib.sha256(data).hexdigest()
    firmware = []
    for target in targets:
        image = (folder / f"{target}.bin").read_bytes()
        firmware.append({
            "target": target,
            "file": f"{target}.bin",
            "size": len(image),
            "sha256": digest(image),
            "build_number": int(number),
            "signature": base64.b64encode((folder / f"{target}.sig").read_bytes()).decode(),
        })
    manifest = {"build": build, "apk": {"file": "app.apk", "sha256": digest((folder / "app.apk").read_bytes())},
                "firmware": firmware}
    (folder / "manifest.json").write_text(json.dumps(manifest, indent=1))


if __name__ == "__main__":
    main()
