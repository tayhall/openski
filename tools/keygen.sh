#!/usr/bin/env bash
# Makes a firmware signing key pair and writes the public half to include/update_key.h. Keep the private key
# outside the repository and back it up: without it each boot needs a PC to accept a new one.
# Usage: keygen.sh <private-key.pem>
set -euo pipefail
[ $# -eq 1 ] || { echo "usage: $0 <private-key.pem>" >&2; exit 2; }
[ -e "$1" ] && { echo "$1 exists: not overwriting a signing key" >&2; exit 1; }
out="$(dirname "$0")/../include/update_key.h"
openssl ecparam -name prime256v1 -genkey -noout -out "$1"
{
  printf '#pragma once\n\n// Public half of the firmware signing key (tools/keygen.sh). Safe to publish.\n'
  printf 'namespace openski::update {\ninline constexpr char kPublicKeyPem[] = R"PEM('
  openssl ec -in "$1" -pubout 2>/dev/null
  printf ')PEM";\n}  // namespace openski::update\n'
} > "$out"
