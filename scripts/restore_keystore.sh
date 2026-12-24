#!/usr/bin/env bash
set -euo pipefail

# Restores and validates BirrFlow's persistent debug.keystore for CI builds.
# - Reads DEBUG_KEYSTORE_BASE64 from the environment (GitHub Actions secret).
# - Never prints secret contents or decoded key material to logs.
# - Never generates a new keystore or changes the signing identity.
# - Validates strict Base64, temp-file atomicity, keytool readability, and exact
#   certificate SHA-256 fingerprint before allowing Gradle signing to proceed.

KEYSTORE_OUT="${KEYSTORE_OUT:-debug.keystore}"
FALLBACK_BASE64_FILE="${FALLBACK_BASE64_FILE:-debug.keystore.base64}"
STORE_PASS="${DEBUG_KEYSTORE_PASSWORD:-android}"
KEY_ALIAS="${DEBUG_KEY_ALIAS:-androiddebugkey}"
RAW_EXPECTED_SHA256="${EXPECTED_SHA256:-3fdcc85d8bebe9ce4af166337f7bbe01c98a7d84f8ff545f76df0da5b3fb4029}"
EXPECTED_SHA256="$(printf '%s' "$RAW_EXPECTED_SHA256" | tr -d '[:space:]:' | tr '[:upper:]' '[:lower:]')"

if [ -z "$EXPECTED_SHA256" ] || ! printf '%s' "$EXPECTED_SHA256" | grep -Eq '^[0-9a-f]{64}$'; then
  echo "::error::EXPECTED_SHA256 is missing or not a valid 64-hex-character SHA-256 digest." >&2
  exit 1
fi

TMP_KEYSTORE="$(mktemp "${TMPDIR:-/tmp}/birrflow_keystore.XXXXXX")"
trap 'rm -f "$TMP_KEYSTORE"' EXIT

decode_base64_safely() {
  local mode="$1" # "env" or "file"
  local input_file="${2:-}"
  python3 - "$mode" "$TMP_KEYSTORE" "$input_file" << 'PY'
import base64
import binascii
import os
import sys

mode, out_path, in_path = sys.argv[1], sys.argv[2], sys.argv[3]

if mode == "env":
    raw = os.environ.get("DEBUG_KEYSTORE_BASE64", "")
    source_label = "DEBUG_KEYSTORE_BASE64 secret"
else:
    with open(in_path, "r", encoding="utf-8", errors="strict") as f:
        raw = f.read()
    source_label = in_path

notes = []
if raw.startswith("\ufeff"):
    raw = raw.lstrip("\ufeff")
    notes.append("stripped UTF-8 BOM")

trimmed = raw.strip()
if len(trimmed) >= 2 and trimmed[0] == trimmed[-1] and trimmed[0] in ("'", '"'):
    trimmed = trimmed[1:-1].strip()
    notes.append("stripped surrounding quotes")

cleaned = "".join(trimmed.split())
if len(cleaned) != len(trimmed):
    notes.append("stripped whitespace/newlines")

if not cleaned:
    print(f"::error::{source_label} is empty after stripping whitespace.", file=sys.stderr)
    sys.exit(2)

# Support URL-safe Base64 if present (without altering standard Base64).
if "-" in cleaned or "_" in cleaned:
    cleaned = cleaned.replace("-", "+").replace("_", "/")
    notes.append("normalized URL-safe Base64 characters")

# Restore missing trailing '=' padding if needed.
rem = len(cleaned) % 4
if rem == 1:
    print(
        f"::error::{source_label} is not valid Base64 (length mod 4 == 1; length={len(cleaned)}). "
        "Re-copy the complete value from debug.keystore.base64 without truncation.",
        file=sys.stderr,
    )
    sys.exit(3)
elif rem in (2, 3):
    cleaned += "=" * (4 - rem)
    notes.append("restored missing Base64 padding")

try:
    decoded = base64.b64decode(cleaned, validate=True)
except (binascii.Error, ValueError) as exc:
    print(
        f"::error::{source_label} failed strict Base64 decoding ({exc}; cleaned_length={len(cleaned)}). "
        "Ensure the secret contains only Base64 data from the original debug.keystore.",
        file=sys.stderr,
    )
    sys.exit(4)

if not decoded:
    print(f"::error::{source_label} decoded to 0 bytes.", file=sys.stderr)
    sys.exit(5)

# PKCS12 starts with ASN.1 sequence byte 0x30; JKS starts with magic 0xFEEDFEED.
is_pkcs12 = decoded[:1] == b"\x30"
is_jks = decoded[:4] == b"\xfe\xed\xfe\xed"
if not (is_pkcs12 or is_jks):
    print(
        f"::error::Decoded {source_label} ({len(decoded)} bytes) does not look like a PKCS12 or JKS keystore "
        f"(unexpected header 0x{decoded[:4].hex()}). Check that DEBUG_KEYSTORE_BASE64 was not double-encoded "
        "or copied from the wrong file.",
        file=sys.stderr,
    )
    sys.exit(6)

with open(out_path, "wb") as out:
    out.write(decoded)

fmt = "PKCS12" if is_pkcs12 else "JKS"
note_suffix = f" ({'; '.join(notes)})" if notes else ""
print(f"Decoded {source_label}: {len(decoded)} bytes, format={fmt}, cleaned_b64_length={len(cleaned)}{note_suffix}.")
PY
}

RESTORED_FROM=""
# Note: Treat any non-whitespace value of DEBUG_KEYSTORE_BASE64 as an explicit secret.
# If it is present in the environment but malformed/invalid, fail fast instead of silently falling back.
if [ -n "${DEBUG_KEYSTORE_BASE64+x}" ] && [ -n "$(printf '%s' "$DEBUG_KEYSTORE_BASE64" | tr -d '[:space:]')" ]; then
  decode_base64_safely "env"
  RESTORED_FROM="GitHub Secret (DEBUG_KEYSTORE_BASE64)"
elif [ -f "$KEYSTORE_OUT" ] && [ -s "$KEYSTORE_OUT" ]; then
  cp "$KEYSTORE_OUT" "$TMP_KEYSTORE"
  RESTORED_FROM="existing workspace $KEYSTORE_OUT"
  echo "DEBUG_KEYSTORE_BASE64 is empty; reusing existing workspace $KEYSTORE_OUT."
elif [ -f "$FALLBACK_BASE64_FILE" ] && [ -s "$FALLBACK_BASE64_FILE" ]; then
  decode_base64_safely "file" "$FALLBACK_BASE64_FILE"
  RESTORED_FROM="repository fallback file ($FALLBACK_BASE64_FILE)"
  echo "::warning::DEBUG_KEYSTORE_BASE64 is empty in this environment; restored from $FALLBACK_BASE64_FILE."
else
  echo "::error::No persistent signing keystore found! Refusing to generate a new keystore that breaks in-place Android updates." >&2
  echo "Expected repository secret DEBUG_KEYSTORE_BASE64 (or existing $KEYSTORE_OUT / $FALLBACK_BASE64_FILE)." >&2
  exit 1
fi

# Verify keystore readability with keytool and capture full output (prevents SIGPIPE under pipefail).
if ! KEYTOOL_OUT="$(LC_ALL=C keytool -list -v -keystore "$TMP_KEYSTORE" -storepass "$STORE_PASS" -alias "$KEY_ALIAS" 2>&1)"; then
  echo "::error::Failed to read keystore restored from $RESTORED_FROM using alias '$KEY_ALIAS' (check DEBUG_KEYSTORE_PASSWORD / DEBUG_KEY_ALIAS)." >&2
  echo "$KEYTOOL_OUT" >&2
  exit 1
fi

printf '%s\n' "$KEYTOOL_OUT" | grep -E "Alias name:|Owner:|Valid from:|SHA256:|SHA-256:" || true

ACTUAL_SHA256="$(printf '%s\n' "$KEYTOOL_OUT" \
  | awk -F': ' '/SHA-?256:/ {print $NF; exit}' \
  | tr -d '[:space:]:' \
  | tr '[:upper:]' '[:lower:]')"

if [ -z "$ACTUAL_SHA256" ] || ! printf '%s' "$ACTUAL_SHA256" | grep -Eq '^[0-9a-f]{64}$'; then
  echo "::error::Could not extract certificate SHA-256 fingerprint from restored keystore ($RESTORED_FROM)." >&2
  exit 1
fi

if [ "$ACTUAL_SHA256" != "$EXPECTED_SHA256" ]; then
  echo "::error::Restored keystore certificate SHA-256 mismatch!" >&2
  echo "  Source:   $RESTORED_FROM" >&2
  echo "  Expected: $EXPECTED_SHA256" >&2
  echo "  Actual:   $ACTUAL_SHA256" >&2
  echo "  Fix:      Verify DEBUG_KEYSTORE_BASE64 matches the original BirrFlow signing keystore." >&2
  exit 1
fi

mkdir -p "$(dirname "$KEYSTORE_OUT")"
chmod 600 "$TMP_KEYSTORE"
mv -f "$TMP_KEYSTORE" "$KEYSTORE_OUT"
trap - EXIT

echo "Verified persistent signing keystore from $RESTORED_FROM (SHA-256: $ACTUAL_SHA256)."
