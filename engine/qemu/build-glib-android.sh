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
INTL_VERSION="0.5"
INTL_SHA256="f7a1cbd7579baaf575c66f9d99fb6295e9b0684a28b095967cfda17857595303"
INTL_ARCHIVE="${WORK_DIR}/proxy-libintl-${INTL_VERSION}.tar.gz"
INTL_URL="https://github.com/frida/proxy-libintl/archive/refs/tags/${INTL_VERSION}.tar.gz"

if [[ ! -s "${ARCHIVE}" ]]; then
  curl --fail --location --retry 3 "${URL}" -o "${ARCHIVE}.tmp"
  mv "${ARCHIVE}.tmp" "${ARCHIVE}"
fi
echo "${SHA256}  ${ARCHIVE}" | sha256sum --check -

if [[ ! -d "${SOURCE_DIR}" ]]; then
  tar -xJf "${ARCHIVE}" -C "${WORK_DIR}"
fi

# GLib's intl fallback is a Meson wrap. Stage its exact upstream source locally
# so --wrap-mode=nodownload can remain enabled in offline/reproducible setup.
mkdir -p "${SOURCE_DIR}/subprojects"
if [[ ! -s "${INTL_ARCHIVE}" ]]; then
  curl --fail --location --retry 3 "${INTL_URL}" -o "${INTL_ARCHIVE}.tmp"
  mv "${INTL_ARCHIVE}.tmp" "${INTL_ARCHIVE}"
fi
echo "${INTL_SHA256}  ${INTL_ARCHIVE}" | sha256sum --check -
if [[ ! -f "${SOURCE_DIR}/subprojects/proxy-libintl-${INTL_VERSION}/meson.build" ]]; then
  rm -rf "${SOURCE_DIR}/subprojects/proxy-libintl-${INTL_VERSION}"
  tar -xzf "${INTL_ARCHIVE}" -C "${SOURCE_DIR}/subprojects"
fi
[[ -f "${SOURCE_DIR}/subprojects/proxy-libintl-${INTL_VERSION}/meson.build" ]] || {
  echo "Pinned proxy-libintl source did not contain meson.build." >&2
  exit 1
}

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
