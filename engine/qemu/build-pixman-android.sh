#!/usr/bin/env bash
set -euo pipefail

# Build a pinned static Pixman for Android arm64-v8a using the official NDK.
# This is one QEMU dependency, not a complete QEMU Android port.
VERSION="0.46.4"
SHA256="a098c33924754ad43f981b740f6d576c70f9ed1006e12221b1845431ebce1239"
API="${ANDROID_API:-26}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK_DIR="${ROOT_DIR}/engine/qemu/work/android-deps"
PREFIX="${ROOT_DIR}/engine/qemu/out/android-arm64"
NDK_ROOT="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"

if [[ -z "${NDK_ROOT}" && -n "${ANDROID_SDK_ROOT:-}" ]]; then
  NDK_ROOT="${ANDROID_SDK_ROOT}/ndk/27.2.12479018"
fi
if [[ -z "${NDK_ROOT}" && -n "${ANDROID_HOME:-}" ]]; then
  NDK_ROOT="${ANDROID_HOME}/ndk/27.2.12479018"
fi
TOOLCHAIN="${NDK_ROOT}/toolchains/llvm/prebuilt/linux-x86_64"
if [[ ! -x "${TOOLCHAIN}/bin/aarch64-linux-android${API}-clang" ]]; then
  echo "Android NDK r27.2 for Linux x86_64 is required; set ANDROID_NDK_HOME." >&2
  exit 1
fi
for tool in meson ninja curl sha256sum; do
  command -v "${tool}" >/dev/null 2>&1 || { echo "Missing build tool: ${tool}" >&2; exit 1; }
done

mkdir -p "${WORK_DIR}" "${PREFIX}"
ARCHIVE="${WORK_DIR}/pixman-${VERSION}.tar.xz"
SOURCE_DIR="${WORK_DIR}/pixman-${VERSION}"
BUILD_DIR="${WORK_DIR}/build-pixman-arm64"
URL="https://www.cairographics.org/releases/pixman-${VERSION}.tar.xz"

if [[ ! -s "${ARCHIVE}" ]]; then
  curl --fail --location --retry 3 "${URL}" -o "${ARCHIVE}.tmp"
  mv "${ARCHIVE}.tmp" "${ARCHIVE}"
fi
echo "${SHA256}  ${ARCHIVE}" | sha256sum --check -

if [[ ! -d "${SOURCE_DIR}" ]]; then
  tar -xJf "${ARCHIVE}" -C "${WORK_DIR}"
fi

cat > "${WORK_DIR}/android-arm64.ini" <<EOF
[binaries]
c = '${TOOLCHAIN}/bin/aarch64-linux-android${API}-clang'
ar = '${TOOLCHAIN}/bin/llvm-ar'
strip = '${TOOLCHAIN}/bin/llvm-strip'
pkg-config = '/usr/bin/pkg-config'

[host_machine]
system = 'android'
cpu_family = 'aarch64'
cpu = 'aarch64'
endian = 'little'

[properties]
needs_exe_wrapper = true
EOF

rm -rf "${BUILD_DIR}"
meson setup "${BUILD_DIR}" "${SOURCE_DIR}" \
  --cross-file "${WORK_DIR}/android-arm64.ini" \
  --prefix "${PREFIX}" \
  --libdir lib \
  --buildtype release \
  --default-library static \
  -Dtests=disabled \
  -Ddemos=disabled
meson compile -C "${BUILD_DIR}" --jobs "${JOBS:-2}"
meson install -C "${BUILD_DIR}"

LIBRARY="${PREFIX}/lib/libpixman-1.a"
HEADER="${PREFIX}/include/pixman-1/pixman.h"
[[ -s "${LIBRARY}" ]] || { echo "Pixman static library was not produced." >&2; exit 1; }
[[ -s "${HEADER}" ]] || { echo "Pixman public header was not installed." >&2; exit 1; }

echo "Pixman ${VERSION} built for Android arm64-v8a (API ${API})."
echo "Static library: ${LIBRARY}"
echo "Install prefix: ${PREFIX}"
echo "This does not yet build GLib or QEMU."
