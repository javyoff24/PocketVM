#!/usr/bin/env bash
set -euo pipefail

# Stage a prebuilt Android/Bionic AArch64 QEMU executable for APK packaging.
# This script intentionally refuses Termux-linked or otherwise unknown builds.
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
SOURCE="${1:-${ROOT_DIR}/engine/qemu/out/prefix/bin/qemu-system-aarch64}"
DEST_DIR="${ROOT_DIR}/app/src/main/jniLibs/arm64-v8a"
DEST="${DEST_DIR}/libqemu-system-aarch64.so"
READELF="${READELF:-llvm-readelf}"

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

PROGRAM_HEADERS="$("${READELF}" -l "${SOURCE}")"
if grep -q 'Requesting program interpreter' <<<"${PROGRAM_HEADERS}"; then
  grep -q 'Requesting program interpreter: /system/bin/linker64' <<<"${PROGRAM_HEADERS}" || {
    echo "Refusing non-Android ELF interpreter. Expected /system/bin/linker64." >&2
    exit 1
  }
fi

DYNAMIC="$("${READELF}" -d "${SOURCE}" 2>/dev/null || true)"
if grep -q 'NEEDED' <<<"${DYNAMIC}"; then
  echo "Dynamic dependencies detected. APK staging is blocked until every dependency is audited and packaged:" >&2
  "${READELF}" -d "${SOURCE}" | grep 'NEEDED' >&2
  echo "Do not copy Termux libraries into the APK without a separate Android compatibility review." >&2
  exit 1
fi

mkdir -p "${DEST_DIR}"
install -m 0755 "${SOURCE}" "${DEST}"
echo "Staged standalone AArch64 QEMU executable:"
echo "${DEST}"
echo "Next: build the APK and verify ProcessBuilder execution on a real ARM64 Android device."
