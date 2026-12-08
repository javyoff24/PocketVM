#!/usr/bin/env bash
set -euo pipefail

# Cross-compile GLib for Android arm64-v8a.
# Requires Android-built libffi and PCRE2 to be staged in the shared prefix.
# No host or Termux libraries are allowed in this build.
VERSION="2.86.3"
SHA256="b3211d8d34b9df5dca05787ef0ad5d7ca75dec998b970e1aab0001d229977c65"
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
for tool in meson ninja curl sha256sum pkg-config; do
  command -v "${tool}" >/dev/null 2>&1 || { echo "Missing build tool: ${tool}" >&2; exit 1; }
done

PC_DIR="${PREFIX}/lib/pkgconfig"
for package in libffi libpcre2-8; do
  if ! PKG_CONFIG_PATH="${PC_DIR}" PKG_CONFIG_LIBDIR="${PC_DIR}" pkg-config --exists "${package}"; then
    echo "Missing Android dependency '${package}' in ${PC_DIR}." >&2
    echo "Build and stage Android ARM64 libffi and PCRE2 before GLib." >&2
    exit 1
  fi
done

mkdir -p "${WORK_DIR}" "${PREFIX}"
ARCHIVE="${WORK_DIR}/glib-${VERSION}.tar.xz"
SOURCE_DIR="${WORK_DIR}/glib-${VERSION}"
BUILD_DIR="${WORK_DIR}/build-glib-arm64"
URL="https://download.gnome.org/sources/glib/2.86/glib-${VERSION}.tar.xz"
INTL_COMMIT="33934de09af6a6627eb44e310a8079df009abdbb"
INTL_REPOSITORY="https://github.com/frida/proxy-libintl.git"
INTL_SOURCE_DIR="${SOURCE_DIR}/subprojects/proxy-libintl"

if [[ ! -s "${ARCHIVE}" ]]; then
  curl --fail --location --retry 3 "${URL}" -o "${ARCHIVE}.tmp"
  mv "${ARCHIVE}.tmp" "${ARCHIVE}"
fi
echo "${SHA256}  ${ARCHIVE}" | sha256sum --check -

if [[ ! -d "${SOURCE_DIR}" ]]; then
  tar -xJf "${ARCHIVE}" -C "${WORK_DIR}"
fi

# GLib 2.86.3 declares proxy-libintl as a pinned wrap-git subproject.
# Pre-populate the exact directory and revision so --wrap-mode=nodownload
# can use it without invoking Meson's network downloader.
rm -rf "${INTL_SOURCE_DIR}"
git clone --no-checkout "${INTL_REPOSITORY}" "${INTL_SOURCE_DIR}"
git -C "${INTL_SOURCE_DIR}" fetch --depth 1 origin "${INTL_COMMIT}"
git -C "${INTL_SOURCE_DIR}" checkout --detach FETCH_HEAD
ACTUAL_INTL_COMMIT="$(git -C "${INTL_SOURCE_DIR}" rev-parse HEAD)"
if [[ "${ACTUAL_INTL_COMMIT}" != "${INTL_COMMIT}" ]]; then
  echo "proxy-libintl revision mismatch: expected ${INTL_COMMIT}, got ${ACTUAL_INTL_COMMIT}" >&2
  exit 1
fi
[[ -f "${INTL_SOURCE_DIR}/meson.build" ]] || {
  echo "Pinned proxy-libintl source did not contain meson.build." >&2
  exit 1
}

# GLib's optional -latomic probe can incorrectly discover the CI runner's
# x86_64 GCC libatomic.so while cross-compiling for Android ARM64. AArch64
# provides the required lock-free atomics in the target compiler/runtime, so
# do not add a separate libatomic dependency to Android's static GLib.
python3 - "${SOURCE_DIR}/meson.build" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
source = path.read_text()
anchor = """if cc.links(libatomic_test_code, args : '-latomic', name : 'check for -latomic')
  atomic_dep = cc.find_library('atomic')
endif"""
replacement = """if host_machine.system() != 'android' and cc.links(
    libatomic_test_code, args : '-latomic', name : 'check for -latomic')
  atomic_dep = cc.find_library('atomic')
endif"""
if source.count(anchor) != 1:
    raise SystemExit("Expected exactly one GLib optional libatomic probe")
path.write_text(source.replace(anchor, replacement, 1))
PY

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

[built-in options]
c_args = ['-I${PREFIX}/include']
c_link_args = ['-L${PREFIX}/lib']
EOF

rm -rf "${BUILD_DIR}"
PKG_CONFIG_PATH="${PC_DIR}" \
PKG_CONFIG_LIBDIR="${PC_DIR}" \
PKG_CONFIG_ALLOW_CROSS=1 \
meson setup "${BUILD_DIR}" "${SOURCE_DIR}" \
  --cross-file "${WORK_DIR}/android-arm64.ini" \
  --prefix "${PREFIX}" \
  --libdir lib \
  --buildtype release \
  --default-library static \
  --wrap-mode nodownload \
  -Dtests=false \
  -Dinstalled_tests=false \
  -Dintrospection=disabled \
  -Ddocumentation=false \
  -Dman-pages=disabled \
  -Dnls=disabled \
  -Dselinux=disabled \
  -Dlibmount=disabled \
  -Dsysprof=disabled \
  -Dlibelf=disabled \
  -Dxattr=false \
  -Dglib_debug=disabled

PKG_CONFIG_PATH="${PC_DIR}" \
PKG_CONFIG_LIBDIR="${PC_DIR}" \
PKG_CONFIG_ALLOW_CROSS=1 \
meson compile -C "${BUILD_DIR}" --jobs "${JOBS:-2}"
meson install -C "${BUILD_DIR}"

for library in libglib-2.0.a libgobject-2.0.a libgio-2.0.a; do
  [[ -s "${PREFIX}/lib/${library}" ]] || {
    echo "Expected GLib static library was not produced: ${library}" >&2
    exit 1
  }
done

echo "GLib ${VERSION} built for Android arm64-v8a (API ${API})."
echo "Install prefix: ${PREFIX}"
