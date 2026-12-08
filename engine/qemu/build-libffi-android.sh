#!/usr/bin/env bash
set -euo pipefail

# Build libffi from an immutable upstream commit for Android arm64-v8a.
# The commit is the v3.4.8 release tag target, not a moving branch.
LIBFFI_COMMIT="6a99edb8082f75e523e0d6ebaba42218b80e10c8"
API="${ANDROID_API:-26}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK_DIR="${ROOT_DIR}/engine/qemu/work/android-deps"
PREFIX="${ROOT_DIR}/engine/qemu/out/android-arm64"
SOURCE_DIR="${WORK_DIR}/libffi-src"
BUILD_DIR="${WORK_DIR}/build-libffi-arm64"
NDK_ROOT="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"

if [[ -z "${NDK_ROOT}" && -n "${ANDROID_SDK_ROOT:-}" ]]; then
  NDK_ROOT="${ANDROID_SDK_ROOT}/ndk/27.2.12479018"
fi
if [[ -z "${NDK_ROOT}" && -n "${ANDROID_HOME:-}" ]]; then
  NDK_ROOT="${ANDROID_HOME}/ndk/27.2.12479018"
fi
TOOLCHAIN="${NDK_ROOT}/toolchains/llvm/prebuilt/linux-x86_64"
CC="${TOOLCHAIN}/bin/aarch64-linux-android${API}-clang"
if [[ ! -x "${CC}" ]]; then
  echo "Android NDK r27.2 for Linux x86_64 is required; set ANDROID_NDK_HOME." >&2
  exit 1
fi
for tool in git make autoconf automake libtoolize sed grep; do
  command -v "${tool}" >/dev/null 2>&1 || { echo "Missing build tool: ${tool}" >&2; exit 1; }
done

mkdir -p "${WORK_DIR}" "${PREFIX}"
if [[ ! -d "${SOURCE_DIR}/.git" ]]; then
  git clone https://github.com/libffi/libffi.git "${SOURCE_DIR}"
fi
git -C "${SOURCE_DIR}" fetch --depth 1 origin "${LIBFFI_COMMIT}"
git -C "${SOURCE_DIR}" checkout --detach "${LIBFFI_COMMIT}"
ACTUAL_COMMIT="$(git -C "${SOURCE_DIR}" rev-parse HEAD)"
[[ "${ACTUAL_COMMIT}" == "${LIBFFI_COMMIT}" ]] || {
  echo "libffi source revision mismatch." >&2
  exit 1
}

cd "${SOURCE_DIR}"
# LT_SYS_SYMBOL_USCORE is a legacy libtool macro no longer shipped by
# current libtool releases. Android arm64 uses ELF symbols without a leading
# underscore, so the old platform probe is unnecessary and can be replaced
# with the correct Android value before regenerating configure.
if grep -q '^LT_SYS_SYMBOL_USCORE$' configure.ac; then
  sed -i 's/^LT_SYS_SYMBOL_USCORE$/sys_symbol_underscore=no/' configure.ac
fi
./autogen.sh

rm -rf "${BUILD_DIR}"
mkdir -p "${BUILD_DIR}"
cd "${BUILD_DIR}"
env \
  CC="${CC}" \
  AR="${TOOLCHAIN}/bin/llvm-ar" \
  RANLIB="${TOOLCHAIN}/bin/llvm-ranlib" \
  STRIP="${TOOLCHAIN}/bin/llvm-strip" \
  CFLAGS="-O2 -fPIC" \
  "${SOURCE_DIR}/configure" \
    --host=aarch64-linux-android \
    --prefix="${PREFIX}" \
    --libdir="${PREFIX}/lib" \
    --disable-shared \
    --enable-static \
    --with-pic \
    --disable-docs
make -j"${JOBS:-2}"
make install

[[ -s "${PREFIX}/lib/libffi.a" ]] || {
  echo "libffi static archive was not produced." >&2
  exit 1
}
[[ -s "${PREFIX}/lib/pkgconfig/libffi.pc" ]] || {
  echo "libffi pkg-config metadata was not installed." >&2
  exit 1
}

echo "libffi v3.4.8 (${LIBFFI_COMMIT}) built for Android arm64-v8a, API ${API}."
echo "Static library: ${PREFIX}/lib/libffi.a"
