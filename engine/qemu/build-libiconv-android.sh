#!/usr/bin/env bash
set -euo pipefail

# Build GNU libiconv for Android arm64-v8a / API 26.
# GLib needs this because Bionic's iconv API is only available from API 28.
VERSION="1.18"
SHA256="3b08f5f4f9b4eb82f151a7040bfd6fe6c6fb922efe4b1659c66ea933276965e8"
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
for tool in curl sha256sum tar make; do
  command -v "${tool}" >/dev/null 2>&1 || { echo "Missing build tool: ${tool}" >&2; exit 1; }
done

mkdir -p "${WORK_DIR}" "${PREFIX}"
ARCHIVE="${WORK_DIR}/libiconv-${VERSION}.tar.gz"
SOURCE_DIR="${WORK_DIR}/libiconv-${VERSION}"
URL="https://ftp.gnu.org/gnu/libiconv/libiconv-${VERSION}.tar.gz"

if [[ ! -s "${ARCHIVE}" ]]; then
  curl --fail --location --retry 3 "${URL}" -o "${ARCHIVE}.tmp"
  mv "${ARCHIVE}.tmp" "${ARCHIVE}"
fi
echo "${SHA256}  ${ARCHIVE}" | sha256sum --check -

if [[ ! -d "${SOURCE_DIR}" ]]; then
  tar -xzf "${ARCHIVE}" -C "${WORK_DIR}"
fi

cd "${SOURCE_DIR}"
make distclean >/dev/null 2>&1 || true
CC="${TOOLCHAIN}/bin/aarch64-linux-android${API}-clang" \
AR="${TOOLCHAIN}/bin/llvm-ar" \
RANLIB="${TOOLCHAIN}/bin/llvm-ranlib" \
NM="${TOOLCHAIN}/bin/llvm-nm" \
STRIP="${TOOLCHAIN}/bin/llvm-strip" \
CFLAGS="-O2 -fPIC" \
./configure \
  --host=aarch64-linux-android \
  --prefix="${PREFIX}" \
  --enable-static \
  --disable-shared \
  --disable-nls

make -j"${JOBS:-2}"
make install

[[ -s "${PREFIX}/include/iconv.h" ]] || { echo "libiconv iconv.h was not installed." >&2; exit 1; }
[[ -s "${PREFIX}/lib/libiconv.a" ]] || { echo "libiconv static archive was not installed." >&2; exit 1; }

echo "GNU libiconv ${VERSION} built for Android arm64-v8a (API ${API})."
echo "Install prefix: ${PREFIX}"
