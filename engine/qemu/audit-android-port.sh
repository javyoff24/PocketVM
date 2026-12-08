#!/usr/bin/env bash
set -euo pipefail

# Audit the exact upstream QEMU source revision before carrying Android patches.
# This is a source-contract check, not a QEMU build or runtime test.
QEMU_TAG="${QEMU_TAG:-v11.1.4}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK_DIR="${ROOT_DIR}/engine/qemu/work/source-audit"
BASE_URL="https://raw.githubusercontent.com/qemu/qemu/${QEMU_TAG}"

command -v curl >/dev/null 2>&1 || { echo "curl is required." >&2; exit 1; }
command -v git >/dev/null 2>&1 || { echo "git is required for Git blob verification." >&2; exit 1; }

mkdir -p "${WORK_DIR}"
curl --fail --location --silent --show-error "${BASE_URL}/configure" -o "${WORK_DIR}/configure"
curl --fail --location --silent --show-error "${BASE_URL}/meson.build" -o "${WORK_DIR}/meson.build"

# Git blob IDs pin the exact upstream files independently of line-ending changes.
CONFIGURE_BLOB="$(git hash-object "${WORK_DIR}/configure")"
MESON_BLOB="$(git hash-object "${WORK_DIR}/meson.build")"

if [[ "${QEMU_TAG}" == "v11.1.4" ]]; then
  [[ "${CONFIGURE_BLOB}" == "6ddfe4b5342805d9c6a7ae9480a084d4dc1e7d98" ]] || {
    echo "Unexpected QEMU configure source for ${QEMU_TAG}: ${CONFIGURE_BLOB}" >&2
    exit 1
  }
  [[ "${MESON_BLOB}" == "38bb8b462c7fd6dc3b138e0b0fd58e934e79196c" ]] || {
    echo "Unexpected QEMU meson.build source for ${QEMU_TAG}: ${MESON_BLOB}" >&2
    exit 1
  }
fi

grep -Fq 'if check_define __linux__ ; then' "${WORK_DIR}/configure"
grep -Fq 'host_os=linux' "${WORK_DIR}/configure"
grep -Fq 'if check_define __ANDROID__; then' "${WORK_DIR}/configure"
grep -Fq 'host_os = host_machine.system()' "${WORK_DIR}/meson.build"
grep -Fq 'echo "system = '\''$host_os'\''" >> $cross' "${WORK_DIR}/configure"
grep -Fq "supported_oses = ['windows', 'freebsd', 'netbsd', 'openbsd', 'darwin', 'sunos', 'linux', 'emscripten']" "${WORK_DIR}/meson.build"
grep -Fq 'if not supported_oses.contains(host_os)' "${WORK_DIR}/meson.build"

echo "QEMU source audit passed for ${QEMU_TAG}."
echo "configure classifies Android compiler targets through __linux__ and writes host_os=linux into the Meson cross file."
echo "QEMU therefore follows its Linux host feature paths; Bionic-specific compatibility still requires explicit handling."
echo "This audit does not claim that QEMU compiles or runs on Android."
