#!/usr/bin/env bash
set -euo pipefail
# Part 22: compile the configured QEMU AArch64 system emulator for Android.
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
BUILD_DIR="${ROOT_DIR}/engine/qemu/work/android-qemu/build-qemu-android"
PREFIX="${ROOT_DIR}/engine/qemu/out/android-arm64/qemu"
JOBS="${JOBS:-2}"
NINJA="${NINJA:-ninja}"
READELF="${READELF:-llvm-readelf}"

for tool in "${NINJA}" "${READELF}"; do
  command -v "${tool}" >/dev/null 2>&1 || { echo "Missing required tool: ${tool}" >&2; exit 1; }
done
if [[ ! -f "${BUILD_DIR}/build.ninja" ]]; then
  echo "QEMU build directory is not configured: ${BUILD_DIR}" >&2
  echo "Run engine/qemu/configure-android.sh first." >&2
  exit 1
fi
case "${JOBS}" in
  ''|*[!0-9]*|0) echo "JOBS must be a positive integer." >&2; exit 1 ;;
esac

echo "Compiling qemu-system-aarch64 with ${JOBS} parallel job(s)..."
"${NINJA}" -C "${BUILD_DIR}" -j "${JOBS}" qemu-system-aarch64

BUILT_BINARY="${BUILD_DIR}/qemu-system-aarch64"
if [[ ! -s "${BUILT_BINARY}" || ! -x "${BUILT_BINARY}" ]]; then
  echo "QEMU executable was not produced: ${BUILT_BINARY}" >&2
  exit 1
fi
HEADER="$("${READELF}" -h "${BUILT_BINARY}")"
grep -q 'Class:.*ELF64' <<<"${HEADER}" || { echo "QEMU output is not ELF64." >&2; exit 1; }
grep -q 'Machine:.*AArch64' <<<"${HEADER}" || { echo "QEMU output is not AArch64." >&2; exit 1; }

mkdir -p "${PREFIX}/bin"
install -m 0755 "${BUILT_BINARY}" "${PREFIX}/bin/qemu-system-aarch64"
echo "QEMU Android ARM64 compilation succeeded."
echo "Output: ${PREFIX}/bin/qemu-system-aarch64"
echo "APK packaging, runtime library resolution, and guest boot are not verified."
