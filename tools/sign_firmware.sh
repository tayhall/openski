#!/usr/bin/env bash
# Signs a firmware image for Bluetooth update: ECDSA P-256 (DER) over SHA-256 of "<target>\0" + image, so an
# image built for other hardware does not verify. Usage: sign_firmware.sh <target> <image> <key.pem> <out.sig>
set -euo pipefail
[ $# -eq 4 ] || { echo "usage: $0 <target> <image> <key.pem> <out.sig>" >&2; exit 2; }
{ printf '%s\0' "$1"; cat "$2"; } | openssl dgst -sha256 -sign "$3" -out "$4"
