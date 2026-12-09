#!/usr/bin/env bash
set -euo pipefail

# Stage a prebuilt Android/Bionic AArch64 QEMU executable for APK packaging.
# This script intentionally refuses Termux-linked or otherwise unknown builds.
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SOURCE="${1:-${ROOT_DIR}/engine/qemu/out/android-arm64/qemu/bin/qemu-system-aarch64}"
DEST_DIR="${ROOT_DIR}/app/src/main/jniLibs/arm64-v8a"
DEST="${DEST_DIR}/libqemu-system-aarch64.so"
READELF="${READELF:-readelf}"

if [[ ! -f "${SOURCE}" ]]; then
  echo "QEMU executable not found: ${SOURCE}" >&2
  echo "Build an Android/Bionic AArch64 executable first; a generic Termux binary is not accepted." >&2
  exit 1
fi
if ! command -v "${READELF}" >/dev/null 2>&1; then
  echo "llvm-readelf/readelf is required for ELF validation." >&2
  exit 1
fi

HEADER="$("${READELF}" -h "${SOURCE}")"
grep -q 'Class:.*ELF64' <<<"${HEADER}" || { echo "Expected ELF64 executable." >&2; exit 1; }
grep -q 'Data:.*little endian' <<<"${HEADER}" || { echo "Expected little-endian ELF." >&2; exit 1; }
grep -q 'Machine:.*AArch64' <<<"${HEADER}" || { echo "Expected AArch64 machine code." >&2; exit 1; }
grep -q 'Type:.*DYN' <<<"${HEADER}" || { echo "Expected an Android PIE executable (ELF type DYN)." >&2; exit 1; }

PROGRAM_HEADERS="$("${READELF}" -l "${SOURCE}")"
grep -q 'Requesting program interpreter: /system/bin/linker64' <<<"${PROGRAM_HEADERS}" || {
  echo "Expected Android 64-bit interpreter /system/bin/linker64." >&2
  exit 1
}

# Android public system libraries are provided by the OS and must not be bundled.
# Any other dependency needs its own ABI/API/license audit and packaging step.
ALLOWED_SYSTEM_LIBS="libc.so libm.so libdl.so liblog.so libandroid.so libz.so libjnigraphics.so"
DYNAMIC="$("${READELF}" -d "${SOURCE}" 2>/dev/null || true)"
while IFS= read -r dependency; do
  [[ -z "${dependency}" ]] && continue
  if [[ " ${ALLOWED_SYSTEM_LIBS} " != *" ${dependency} "* ]]; then
    echo "Unapproved dynamic dependency: ${dependency}" >&2
    echo "Allowed Android public system libraries: ${ALLOWED_SYSTEM_LIBS}" >&2
    echo "Package and audit third-party libraries separately before staging QEMU." >&2
    exit 1
  fi
done < <(sed -n 's/.*Shared library: \[\([^]]*\)\].*/\1/p' <<<"${DYNAMIC}")

mkdir -p "${DEST_DIR}"
install -m 0755 "${SOURCE}" "${DEST}"
echo "Staged standalone AArch64 QEMU executable:"
echo "${DEST}"
echo "Next: build the APK and verify ProcessBuilder execution on a real ARM64 Android device."
