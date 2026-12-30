#!/usr/bin/env bash
# Signs a firmware image for Bluetooth update: ECDSA P-256 (DER) over SHA-256 of "<target>\0" + the build number
# (u32, little endian) + image. An image for other hardware does not verify, and the boot can refuse an older
# build without trusting the sender about which build it is.
# Usage: sign_firmware.sh <target> <build-number> <image> <key.pem> <out.sig>
set -euo pipefail
[ $# -eq 5 ] || { echo "usage: $0 <target> <build-number> <image> <key.pem> <out.sig>" >&2; exit 2; }
v=$2
le() { printf "\\$(printf '%03o' $(( (v >> $1) & 255 )))"; }
{ printf '%s\0' "$1"; le 0; le 8; le 16; le 24; cat "$3"; } | openssl dgst -sha256 -sign "$4" -out "$5"
