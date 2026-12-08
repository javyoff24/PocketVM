#!/usr/bin/env bash
set -euo pipefail

# Validate that the official Android NDK can produce a 64-bit ARM Android PIE.
# This is a toolchain smoke test, not a QEMU build.
ANDROID_API="${ANDROID_API:-26}"
NDK_ROOT="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"
if [[ -z "${NDK_ROOT}" && -n "${ANDROID_SDK_ROOT:-}" ]]; then
  NDK_ROOT="${ANDROID_SDK_ROOT}/ndk/27.2.12479018"
fi
if [[ -z "${NDK_ROOT}" && -n "${ANDROID_HOME:-}" ]]; then
  NDK_ROOT="${ANDROID_HOME}/ndk/27.2.12479018"
fi
if [[ ! -d "${NDK_ROOT}/toolchains/llvm/prebuilt/linux-x86_64" ]]; then
  echo "Android NDK not found. Set ANDROID_NDK_HOME to an installed NDK (Linux x86_64 host)." >&2
  exit 1
fi
if ! [[ "${ANDROID_API}" =~ ^[0-9]+$ ]] || (( ANDROID_API < 26 )); then
  echo "ANDROID_API must be an integer >= 26 (PocketVM minSdk)." >&2
  exit 1
fi

TOOLCHAIN="${NDK_ROOT}/toolchains/llvm/prebuilt/linux-x86_64"
CLANG="${TOOLCHAIN}/bin/clang"
READELF="${TOOLCHAIN}/bin/llvm-readelf"
TMP_DIR="$(mktemp -d)"
trap 'rm -rf "${TMP_DIR}"' EXIT

cat > "${TMP_DIR}/probe.c" <<'EOF'
#include <android/log.h>
int main(void) { return __ANDROID_API__ < 26; }
EOF

"${CLANG}" --target="aarch64-linux-android${ANDROID_API}" \
  -fPIE -pie "${TMP_DIR}/probe.c" -o "${TMP_DIR}/pocketvm-ndk-probe"

HEADER="$("${READELF}" -h "${TMP_DIR}/pocketvm-ndk-probe")"
grep -q 'Class:.*ELF64' <<<"${HEADER}" || { echo "NDK output is not ELF64." >&2; exit 1; }
grep -q 'Machine:.*AArch64' <<<"${HEADER}" || { echo "NDK output is not AArch64." >&2; exit 1; }
grep -q 'Type:.*DYN' <<<"${HEADER}" || { echo "NDK output is not a PIE executable." >&2; exit 1; }

PROGRAM_HEADERS="$("${READELF}" -l "${TMP_DIR}/pocketvm-ndk-probe")"
grep -q 'Requesting program interpreter: /system/bin/linker64' <<<"${PROGRAM_HEADERS}" || {
  echo "NDK output does not use Android's 64-bit linker." >&2
  exit 1
}

echo "Android NDK toolchain OK: arm64-v8a, API ${ANDROID_API}, PIE, /system/bin/linker64."
echo "This does not build QEMU or validate QEMU's third-party dependencies."
