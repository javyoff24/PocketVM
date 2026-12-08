#!/usr/bin/env bash
set -euo pipefail

# Verify the PocketVM Android marker patch against the pinned upstream source.
QEMU_TAG="${QEMU_TAG:-v11.1.4}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK_DIR="${ROOT_DIR}/engine/qemu/work/android-patch-check"
PATCH_FILE="${ROOT_DIR}/engine/qemu/patches/0001-detect-android-bionic-host.patch"
BASE_URL="https://raw.githubusercontent.com/qemu/qemu/${QEMU_TAG}"

for tool in curl patch grep; do
  command -v "${tool}" >/dev/null 2>&1 || { echo "Missing required tool: ${tool}" >&2; exit 1; }
done
[[ -s "${PATCH_FILE}" ]] || { echo "Android QEMU patch is missing." >&2; exit 1; }

rm -rf "${WORK_DIR}"
mkdir -p "${WORK_DIR}/source"
curl --fail --location --silent --show-error "${BASE_URL}/meson.build" -o "${WORK_DIR}/source/meson.build"

if [[ "${QEMU_TAG}" == "v11.1.4" ]]; then
  ACTUAL="$(git hash-object "${WORK_DIR}/source/meson.build")"
  EXPECTED="38bb8b462c7fd6dc3b138e0b0fd58e934e79196c"
  [[ "${ACTUAL}" == "${EXPECTED}" ]] || {
    echo "Unexpected QEMU meson.build revision: ${ACTUAL}" >&2
    exit 1
  }
fi

cd "${WORK_DIR}/source"
patch --recount --batch --forward --dry-run -p1 < "${PATCH_FILE}"
patch --recount --batch --forward -p1 < "${PATCH_FILE}"

grep -Fq "android_host = cc.compiles(" meson.build
grep -Fq "config_host_data.set('CONFIG_ANDROID', android_host)" meson.build

echo "Android Bionic marker patch applies cleanly to QEMU ${QEMU_TAG}."
echo "This validates patch applicability only; it does not compile QEMU."
