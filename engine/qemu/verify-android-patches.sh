#!/usr/bin/env bash
set -euo pipefail

# Apply and verify the Android/Bionic marker against the exact pinned QEMU source.
QEMU_TAG="${QEMU_TAG:-v11.1.4}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK_DIR="${ROOT_DIR}/engine/qemu/work/android-patch-check"
BASE_URL="https://raw.githubusercontent.com/qemu/qemu/${QEMU_TAG}"

for tool in curl git python3 grep; do
  command -v "${tool}" >/dev/null 2>&1 || { echo "Missing required tool: ${tool}" >&2; exit 1; }
done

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

python3 - "${WORK_DIR}/source/meson.build" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
source = path.read_text()

compiler_anchor = "cc = meson.get_compiler('c')\n"
config_anchor = "config_host_data.set('CONFIG_LINUX', host_os == 'linux')\n"

if source.count(compiler_anchor) != 1:
    raise SystemExit("Expected exactly one QEMU C compiler anchor")
if source.count(config_anchor) != 1:
    raise SystemExit("Expected exactly one QEMU CONFIG_LINUX anchor")
if "android_host = cc.compiles(" in source:
    raise SystemExit("Android marker is already present; refusing duplicate patch")

marker = """
# Android uses the Linux kernel ABI but the Bionic C library. Keep QEMU's
# existing Linux host feature selection, while exposing a separate marker
# for source files that need Bionic-specific compatibility code.
android_host = cc.compiles('''
#ifndef __ANDROID__
# error "not an Android compiler"
#endif
#include <android/api-level.h>
int main(void) { return __ANDROID_API__ < 1; }
''', name: 'Android Bionic host')
"""
source = source.replace(compiler_anchor, compiler_anchor + marker, 1)
source = source.replace(
    config_anchor,
    config_anchor + "config_host_data.set('CONFIG_ANDROID', android_host)\n",
    1,
)
path.write_text(source)
PY

grep -Fq "android_host = cc.compiles(" "${WORK_DIR}/source/meson.build"
grep -Fq "config_host_data.set('CONFIG_ANDROID', android_host)" "${WORK_DIR}/source/meson.build"

echo "Android Bionic marker applies to QEMU ${QEMU_TAG} using exact source anchors."
echo "This validates source transformation only; it does not compile QEMU."
