#!/usr/bin/env bash
set -euo pipefail
# Compile Android ARM64 QEMU host binaries for the selected guest targets.
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
BUILD_DIR="${ROOT_DIR}/engine/qemu/work/android-qemu/build-qemu-android"
PREFIX="${ROOT_DIR}/engine/qemu/out/android-arm64/qemu"
JOBS="${JOBS:-2}"
NINJA="${NINJA:-ninja}"
READELF="${READELF:-readelf}"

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

TARGETS=(qemu-system-aarch64 qemu-system-x86_64)
echo "Compiling Android ARM64 QEMU host binaries for: ${TARGETS[*]}"
"${NINJA}" -C "${BUILD_DIR}" -j "${JOBS}" "${TARGETS[@]}"

mkdir -p "${PREFIX}/bin"
for target in "${TARGETS[@]}"; do
  BUILT_BINARY="${BUILD_DIR}/${target}"
  if [[ ! -s "${BUILT_BINARY}" || ! -x "${BUILT_BINARY}" ]]; then
    echo "QEMU executable was not produced: ${BUILT_BINARY}" >&2
    exit 1
  fi
  HEADER="$("${READELF}" -h "${BUILT_BINARY}")"
  grep -q 'Class:.*ELF64' <<<"${HEADER}" || { echo "${target} output is not ELF64." >&2; exit 1; }
  grep -q 'Machine:.*AArch64' <<<"${HEADER}" || { echo "${target} host executable is not AArch64." >&2; exit 1; }
  install -m 0755 "${BUILT_BINARY}" "${PREFIX}/bin/${target}"
done

echo "QEMU Android ARM64 compilation succeeded for both guest targets."
echo "AArch64 guest binary: ${PREFIX}/bin/qemu-system-aarch64"
echo "Windows x86_64 guest binary: ${PREFIX}/bin/qemu-system-x86_64"
echo "APK packaging, runtime library resolution, and guest boot are not verified."
