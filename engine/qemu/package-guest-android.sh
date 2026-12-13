#!/usr/bin/env bash
set -euo pipefail

# Stage an Android/Bionic ARM64 QEMU host executable for a selected guest.
# The x86_64 guest emulator is still an AArch64 Android executable.
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
PREFIX="${ROOT_DIR}/engine/qemu/out/android-arm64/qemu/bin"
GUEST_TARGET="${1:-x86_64}"
case "${GUEST_TARGET}" in
  aarch64|x86_64) ;;
  *) echo "Supported guest targets: aarch64, x86_64" >&2; exit 2 ;;
esac
SOURCE="${2:-${PREFIX}/qemu-system-${GUEST_TARGET}}"
DEST_DIR="${ROOT_DIR}/app/src/main/jniLibs/arm64-v8a"
DEST="${DEST_DIR}/libqemu-system-${GUEST_TARGET}.so"
READELF="${READELF:-readelf}"

if [[ ! -f "${SOURCE}" ]]; then
  echo "QEMU executable not found: ${SOURCE}" >&2
  echo "Build an Android/Bionic AArch64 executable first." >&2
  exit 1
fi
command -v "${READELF}" >/dev/null 2>&1 || {
  echo "llvm-readelf/readelf is required for ELF validation." >&2
  exit 1
}

HEADER="$("${READELF}" -h "${SOURCE}")"
grep -q 'Class:.*ELF64' <<<"${HEADER}" || { echo "Expected ELF64 executable." >&2; exit 1; }
grep -q 'Data:.*little endian' <<<"${HEADER}" || { echo "Expected little-endian ELF." >&2; exit 1; }
grep -q 'Machine:.*AArch64' <<<"${HEADER}" || { echo "Expected AArch64 Android host machine code." >&2; exit 1; }
grep -q 'Type:.*DYN' <<<"${HEADER}" || { echo "Expected an Android PIE executable (ELF type DYN)." >&2; exit 1; }

PROGRAM_HEADERS="$("${READELF}" -l "${SOURCE}")"
grep -q 'Requesting program interpreter: /system/bin/linker64' <<<"${PROGRAM_HEADERS}" || {
  echo "Expected Android 64-bit interpreter /system/bin/linker64." >&2
  exit 1
}

ALLOWED_SYSTEM_LIBS="libc.so libm.so libdl.so liblog.so libandroid.so libz.so libjnigraphics.so"
DYNAMIC="$("${READELF}" -d "${SOURCE}" 2>/dev/null || true)"
while IFS= read -r dependency; do
  [[ -z "${dependency}" ]] && continue
  if [[ " ${ALLOWED_SYSTEM_LIBS} " != *" ${dependency} "* ]]; then
    echo "Unapproved dynamic dependency: ${dependency}" >&2
    echo "Allowed Android public system libraries: ${ALLOWED_SYSTEM_LIBS}" >&2
    exit 1
  fi
done < <(sed -n 's/.*Shared library: \[\([^]]*\)\].*/\1/p' <<<"${DYNAMIC}")

mkdir -p "${DEST_DIR}"
install -m 0755 "${SOURCE}" "${DEST}"
echo "Staged QEMU ${GUEST_TARGET} guest emulator for Android ARM64:"
echo "${DEST}"
echo "APK packaging does not prove runtime library resolution or guest boot."
