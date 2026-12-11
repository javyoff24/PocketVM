#!/usr/bin/env bash
set -euo pipefail

# Cross-compile libslirp for Android arm64-v8a.
# Requires the Android ARM64 GLib static libraries from build-glib-android.sh.
VERSION="4.9.7"
SHA256="d2567fa06a6357c7755d61c67293b2c0bf069b3f2173bde6b76cf768529a1938"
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
if ! PKG_CONFIG_PATH="${PC_DIR}" PKG_CONFIG_LIBDIR="${PC_DIR}" pkg-config --exists glib-2.0; then
  echo "Missing Android ARM64 GLib in ${PC_DIR}." >&2
  echo "Build libffi, PCRE2, libiconv, and GLib before libslirp." >&2
  exit 1
fi

mkdir -p "${WORK_DIR}" "${PREFIX}"
ARCHIVE="${WORK_DIR}/libslirp-v${VERSION}.tar.gz"
SOURCE_DIR="${WORK_DIR}/libslirp-v${VERSION}"
BUILD_DIR="${WORK_DIR}/build-libslirp-arm64"
# The freedesktop.org host can intermittently return HTTP 500.
# Try the QEMU-maintained GitLab mirror as a fallback, but accept an archive
# only when it matches the pinned upstream SHA-256.
URLS=(
  "https://gitlab.freedesktop.org/slirp/libslirp/-/archive/v${VERSION}/libslirp-v${VERSION}.tar.gz"
  "https://gitlab.com/qemu-project/libslirp/-/archive/v${VERSION}/libslirp-v${VERSION}.tar.gz"
)

if [[ ! -s "${ARCHIVE}" ]]; then
  downloaded=false
  for url in "${URLS[@]}"; do
    echo "Downloading libslirp ${VERSION} from ${url}"
    rm -f "${ARCHIVE}.tmp"
    if curl --fail --location --retry 3 --retry-all-errors --connect-timeout 20 --max-time 180 "${url}" -o "${ARCHIVE}.tmp"; then
      if echo "${SHA256}  ${ARCHIVE}.tmp" | sha256sum --check --status; then
        mv "${ARCHIVE}.tmp" "${ARCHIVE}"
        downloaded=true
        break
      fi
      echo "Checksum mismatch from ${url}; rejecting this archive." >&2
    else
      echo "Download failed from ${url}; trying the next mirror." >&2
    fi
    rm -f "${ARCHIVE}.tmp"
  done
  if [[ "${downloaded}" != true ]]; then
    echo "Could not download a verified libslirp ${VERSION} archive from any mirror." >&2
    exit 1
  fi
fi
echo "${SHA256}  ${ARCHIVE}" | sha256sum --check -

if [[ ! -d "${SOURCE_DIR}" ]]; then
  tar -xzf "${ARCHIVE}" -C "${WORK_DIR}"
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
  --default-library static

PKG_CONFIG_PATH="${PC_DIR}" \
PKG_CONFIG_LIBDIR="${PC_DIR}" \
PKG_CONFIG_ALLOW_CROSS=1 \
meson compile -C "${BUILD_DIR}" --jobs "${JOBS:-2}"
meson install -C "${BUILD_DIR}"

[[ -s "${PREFIX}/lib/libslirp.a" ]] || {
  echo "Expected libslirp static archive was not produced." >&2
  exit 1
}
[[ -s "${PC_DIR}/slirp.pc" ]] || {
  echo "Expected slirp.pc was not installed." >&2
  exit 1
}
PKG_CONFIG_PATH="${PC_DIR}" PKG_CONFIG_LIBDIR="${PC_DIR}" pkg-config --exists slirp

echo "libslirp ${VERSION} built for Android arm64-v8a (API ${API})."
echo "Install prefix: ${PREFIX}"
