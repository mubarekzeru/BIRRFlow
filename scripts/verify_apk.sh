#!/usr/bin/env bash
set -euo pipefail

# Strict verification for BirrFlow standalone APKs (used locally and in GitHub Actions).
# Verifies: file existence, byte-for-byte match with default Gradle output, genuine APK
# archive structure, zipalign, exact applicationId, incremented versionCode, and exact
# V2/V3 signing certificate SHA-256 fingerprint. Never bypasses failed checks.

EXPECTED_APP_ID="${EXPECTED_APP_ID:-com.aistudio.cbemoneytracker.kfxpzm}"
RAW_EXPECTED_SHA256="${EXPECTED_SHA256:-3fdcc85d8bebe9ce4af166337f7bbe01c98a7d84f8ff545f76df0da5b3fb4029}"
# Normalize fingerprint: lowercase and strip optional colons/whitespace
EXPECTED_SHA256="$(printf '%s' "$RAW_EXPECTED_SHA256" | tr -d '[:space:]:' | tr '[:upper:]' '[:lower:]')"
PREVIOUS_VERSION_CODE="${PREVIOUS_VERSION_CODE:-1}"
DEFAULT_APK="${DEFAULT_APK:-app/build/outputs/apk/debug/app-debug.apk}"
METADATA_FILE="${METADATA_FILE:-app/build/outputs/apk/debug/output-metadata.json}"

if [ -z "$EXPECTED_SHA256" ]; then
  echo "ERROR: EXPECTED_SHA256 is empty. Refusing to skip signing certificate verification." >&2
  exit 1
fi

if ! printf '%s' "$EXPECTED_SHA256" | grep -Eq '^[0-9a-f]{64}$'; then
  echo "ERROR: EXPECTED_SHA256 is not a valid 64-hex-character SHA-256 digest: '$RAW_EXPECTED_SHA256'" >&2
  exit 1
fi

if ! printf '%s' "$PREVIOUS_VERSION_CODE" | grep -Eq '^[0-9]+$'; then
  echo "ERROR: PREVIOUS_VERSION_CODE must be a non-negative integer, got '$PREVIOUS_VERSION_CODE'" >&2
  exit 1
fi

# Resolve Android SDK path cleanly on both local machines and GitHub Actions ubuntu-latest
# (GitHub Actions runners always set ANDROID_HOME; ANDROID_SDK_ROOT may be unset).
SDK_ROOT="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-}}"
if [ -z "$SDK_ROOT" ] && [ -d "/usr/local/lib/android/sdk" ]; then
  SDK_ROOT="/usr/local/lib/android/sdk"
fi
if [ -z "$SDK_ROOT" ] || [ ! -d "$SDK_ROOT/build-tools" ]; then
  echo "ERROR: Android SDK build-tools directory not found." >&2
  echo "  ANDROID_SDK_ROOT='${ANDROID_SDK_ROOT:-}'" >&2
  echo "  ANDROID_HOME='${ANDROID_HOME:-}'" >&2
  exit 1
fi

AAPT2="$(find "$SDK_ROOT/build-tools" -maxdepth 2 -type f -name aapt2 | sort -V | tail -n 1 || true)"
APKSIGNER="$(find "$SDK_ROOT/build-tools" -maxdepth 2 -type f -name apksigner | sort -V | tail -n 1 || true)"
ZIPALIGN="$(find "$SDK_ROOT/build-tools" -maxdepth 2 -type f -name zipalign | sort -V | tail -n 1 || true)"

if [ -z "$AAPT2" ] || [ ! -x "$AAPT2" ]; then
  echo "ERROR: aapt2 not found under '$SDK_ROOT/build-tools'." >&2
  exit 1
fi
if [ -z "$APKSIGNER" ] || [ ! -x "$APKSIGNER" ]; then
  echo "ERROR: apksigner not found under '$SDK_ROOT/build-tools'." >&2
  exit 1
fi

# Determine expected standalone APK path deterministically from output-metadata.json
if [ -n "${APK_PATH:-}" ]; then
  TARGET_APK="$APK_PATH"
elif [ -f "$METADATA_FILE" ]; then
  META_VERSION="$(python3 -c 'import json, sys; d=json.load(open(sys.argv[1])); print(d["elements"][0]["versionName"])' "$METADATA_FILE")"
  TARGET_APK="dist/BirrFlow-v${META_VERSION}.apk"
else
  TARGET_APK="$(ls -1t dist/BirrFlow-v*.apk 2>/dev/null | head -n 1 || true)"
fi

echo "=== Verifying BirrFlow APK ==="
echo "SDK_ROOT:   $SDK_ROOT"
echo "AAPT2:      $AAPT2"
echo "APKSIGNER:  $APKSIGNER"
echo "TARGET_APK: $TARGET_APK"

if [ -z "$TARGET_APK" ] || [ ! -f "$TARGET_APK" ]; then
  echo "ERROR: Standalone APK not found: '${TARGET_APK:-<empty>}'" >&2
  exit 1
fi

if [ ! -f "$DEFAULT_APK" ]; then
  echo "ERROR: Default Gradle APK missing: '$DEFAULT_APK'" >&2
  exit 1
fi

if [ -z "$ZIPALIGN" ] || [ ! -x "$ZIPALIGN" ]; then
  echo "ERROR: zipalign not found under '$SDK_ROOT/build-tools'." >&2
  exit 1
fi

# Verify genuine APK zip integrity & required Android entries (not a renamed generic ZIP)
unzip -tq "$TARGET_APK"
APK_ENTRIES="$(unzip -Z1 "$TARGET_APK")"
if ! grep -qx 'AndroidManifest.xml' <<< "$APK_ENTRIES"; then
  echo "ERROR: '$TARGET_APK' is missing AndroidManifest.xml (not a valid Android APK)." >&2
  exit 1
fi
if ! grep -qE '^classes[0-9]*\.dex$' <<< "$APK_ENTRIES"; then
  echo "ERROR: '$TARGET_APK' is missing DEX bytecode (not a valid Android APK)." >&2
  exit 1
fi

# Verify 4-byte alignment (mandatory) and 16 KB page alignment (Android 15+ when supported by zipalign)
"$ZIPALIGN" -c 4 "$TARGET_APK"
echo "Zipalign 4: OK (4-byte aligned)"
if "$ZIPALIGN" -c -P 16 4 "$TARGET_APK" >/tmp/zipalign16.log 2>&1; then
  echo "Zipalign 16K: OK (16 KB page aligned)"
elif grep -qiE 'unknown option|invalid option|unrecognized option' /tmp/zipalign16.log; then
  echo "Zipalign 16K: skipped (build-tools zipalign lacks -P option)"
else
  echo "ERROR: '$TARGET_APK' failed 16 KB page alignment check (required for Android 15+ compatibility)!" >&2
  cat /tmp/zipalign16.log >&2
  rm -f /tmp/zipalign16.log
  exit 1
fi
rm -f /tmp/zipalign16.log

# Verify package identity, version, and ensure android:testOnly is NOT set to true.
# Capture full aapt2 output first to prevent SIGPIPE (exit 141) under `set -o pipefail`.
BADGING_FULL="$("$AAPT2" dump badging "$TARGET_APK")"
BADGING="${BADGING_FULL%%$'\n'*}"
echo "Badging:    $BADGING"

MANIFEST_TREE="$("$AAPT2" dump xmltree "$TARGET_APK" --file AndroidManifest.xml)"
if grep -qE 'android:testOnly(\(0x[0-9a-f]+\))?=(true|-1|1|0x[fF]{8}|0x0*1)([[:space:]]|$)' <<< "$MANIFEST_TREE"; then
  echo "ERROR: android:testOnly is enabled in '$TARGET_APK'! Android will reject normal installation." >&2
  grep -nE 'android:testOnly' <<< "$MANIFEST_TREE" >&2 || true
  exit 1
fi
echo "testOnly:   OK (not set to true)"

ACTUAL_APP_ID="$(sed -n "s/^package: name='\([^']*\)'.*/\1/p" <<< "$BADGING")"
ACTUAL_VERSION_CODE="$(sed -n "s/.* versionCode='\([^']*\)'.*/\1/p" <<< "$BADGING")"
ACTUAL_VERSION_NAME="$(sed -n "s/.* versionName='\([^']*\)'.*/\1/p" <<< "$BADGING")"

if [ "$ACTUAL_APP_ID" != "$EXPECTED_APP_ID" ]; then
  echo "ERROR: Package ID mismatch!" >&2
  echo "  Expected: $EXPECTED_APP_ID" >&2
  echo "  Actual:   $ACTUAL_APP_ID" >&2
  exit 1
fi

if [ -z "$ACTUAL_VERSION_CODE" ] || ! grep -Eq '^[0-9]+$' <<< "$ACTUAL_VERSION_CODE"; then
  echo "ERROR: Could not parse numeric versionCode from APK badging: '$BADGING'" >&2
  exit 1
fi

if [ "$ACTUAL_VERSION_CODE" -le "$PREVIOUS_VERSION_CODE" ]; then
  echo "ERROR: versionCode must be greater than previous release ($PREVIOUS_VERSION_CODE)!" >&2
  echo "  Actual versionCode: $ACTUAL_VERSION_CODE" >&2
  exit 1
fi

if [ -z "$ACTUAL_VERSION_NAME" ]; then
  echo "ERROR: versionName is empty in APK badging." >&2
  exit 1
fi

# Confirm exported APK matches default Gradle build's package identity & version
DEFAULT_BADGING_FULL="$("$AAPT2" dump badging "$DEFAULT_APK")"
DEFAULT_BADGING="${DEFAULT_BADGING_FULL%%$'\n'*}"
if [ "$BADGING" != "$DEFAULT_BADGING" ]; then
  echo "ERROR: Exported APK '$TARGET_APK' metadata does not match default Gradle output '$DEFAULT_APK'." >&2
  echo "  Default:  $DEFAULT_BADGING" >&2
  echo "  Exported: $BADGING" >&2
  exit 1
fi

# Verify APK signature with apksigner --verbose on the final dist/BirrFlow-v*.apk
CERT_OUT="$("$APKSIGNER" verify --verbose --print-certs "$TARGET_APK")"
grep -E "Verifies|Verified using|Number of signers:|certificate DN:|certificate SHA-256 digest:|certificate SHA-1 digest:" <<< "$CERT_OUT"

if ! grep -qx 'Verifies' <<< "$CERT_OUT"; then
  echo "ERROR: apksigner did not report 'Verifies' for '$TARGET_APK'." >&2
  exit 1
fi

if ! grep -qx 'Verified using v2 scheme (APK Signature Scheme v2): true' <<< "$CERT_OUT"; then
  echo "ERROR: '$TARGET_APK' is NOT signed with APK Signature Scheme v2!" >&2
  exit 1
fi

if ! grep -qx 'Verified using v3 scheme (APK Signature Scheme v3): true' <<< "$CERT_OUT"; then
  echo "ERROR: '$TARGET_APK' is NOT signed with APK Signature Scheme v3!" >&2
  exit 1
fi

SIGNER_COUNT="$(awk -F': ' '/^Number of signers:/ {print $2; exit}' <<< "$CERT_OUT" | tr -d '[:space:]')"
if [ "$SIGNER_COUNT" != "1" ]; then
  echo "ERROR: Expected exactly 1 signer, got '${SIGNER_COUNT:-unknown}'." >&2
  exit 1
fi

ACTUAL_SHA256="$(awk -F': ' '/certificate SHA-256 digest:/ {print $NF; exit}' <<< "$CERT_OUT" \
  | tr -d '[:space:]:' \
  | tr '[:upper:]' '[:lower:]')"

if [ -z "$ACTUAL_SHA256" ]; then
  echo "ERROR: Could not extract signing certificate SHA-256 digest from apksigner output." >&2
  exit 1
fi

if [ "$ACTUAL_SHA256" != "$EXPECTED_SHA256" ]; then
  echo "ERROR: Signing certificate SHA-256 mismatch!" >&2
  echo "  Expected: $EXPECTED_SHA256" >&2
  echo "  Actual:   $ACTUAL_SHA256" >&2
  echo "  Cause:    The build runner likely signed with a different or newly generated keystore." >&2
  echo "  Fix:      Configure the DEBUG_KEYSTORE_BASE64 secret in GitHub Settings -> Secrets -> Actions" >&2
  echo "            using the exact base64-encoded keystore that signed your installed BirrFlow APK." >&2
  exit 1
fi

echo "=== ALL APK CHECKS PASSED ==="
echo "  File:        $TARGET_APK ($(wc -c < "$TARGET_APK") bytes)"
echo "  Package ID:  $ACTUAL_APP_ID"
echo "  Version:     $ACTUAL_VERSION_NAME (versionCode $ACTUAL_VERSION_CODE > $PREVIOUS_VERSION_CODE)"
echo "  Schemes:     v2=true, v3=true (signers=1)"
echo "  Cert SHA256: $ACTUAL_SHA256"

if [ -n "${GITHUB_OUTPUT:-}" ]; then
  {
    echo "apk_path=$TARGET_APK"
    echo "apk_name=$(basename "$TARGET_APK")"
    echo "app_id=$ACTUAL_APP_ID"
    echo "version_name=$ACTUAL_VERSION_NAME"
    echo "version_code=$ACTUAL_VERSION_CODE"
    echo "cert_sha256=$ACTUAL_SHA256"
  } >> "$GITHUB_OUTPUT"
fi
