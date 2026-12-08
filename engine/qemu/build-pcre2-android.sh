#!/usr/bin/env bash
set -euo pipefail

# Build only PCRE2's 8-bit static library for Android arm64-v8a.
# Source is pinned to the immutable upstream pcre2-10.44 tag commit.
PCRE2_COMMIT="6ae58beca071f13ccfed31d03b3f479ab520639b"
API="${ANDROID_API:-26}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK_DIR="${ROOT_DIR}/engine/qemu/work/android-deps"
PREFIX="${ROOT_DIR}/engine/qemu/out/android-arm64"
SOURCE_DIR="${WORK_DIR}/pcre2-src"
BUILD_DIR="${WORK_DIR}/build-pcre2-arm64"
NDK_ROOT="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"

if [[ -z "${NDK_ROOT}" && -n "${ANDROID_SDK_ROOT:-}" ]]; then
  NDK_ROOT="${ANDROID_SDK_ROOT}/ndk/27.2.12479018"
fi
if [[ -z "${NDK_ROOT}" && -n "${ANDROID_HOME:-}" ]]; then
  NDK_ROOT="${ANDROID_HOME}/ndk/27.2.12479018"
fi
TOOLCHAIN_FILE="${NDK_ROOT}/build/cmake/android.toolchain.cmake"
if [[ ! -f "${TOOLCHAIN_FILE}" ]]; then
  echo "Android NDK r27.2 with its CMake toolchain is required; set ANDROID_NDK_HOME." >&2
  exit 1
fi
for tool in git cmake ninja; do
  command -v "${tool}" >/dev/null 2>&1 || { echo "Missing build tool: ${tool}" >&2; exit 1; }
done

mkdir -p "${WORK_DIR}" "${PREFIX}"
if [[ ! -d "${SOURCE_DIR}/.git" ]]; then
  git clone https://github.com/PCRE2Project/pcre2.git "${SOURCE_DIR}"
fi
git -C "${SOURCE_DIR}" fetch --depth 1 origin "${PCRE2_COMMIT}"
git -C "${SOURCE_DIR}" checkout --detach "${PCRE2_COMMIT}"
ACTUAL_COMMIT="$(git -C "${SOURCE_DIR}" rev-parse HEAD)"
[[ "${ACTUAL_COMMIT}" == "${PCRE2_COMMIT}" ]] || {
  echo "PCRE2 source revision mismatch." >&2
  exit 1
}

rm -rf "${BUILD_DIR}"
cmake -S "${SOURCE_DIR}" -B "${BUILD_DIR}" -G Ninja \
  -DCMAKE_TOOLCHAIN_FILE="${TOOLCHAIN_FILE}" \
  -DANDROID_ABI=arm64-v8a \
  -DANDROID_PLATFORM="android-${API}" \
  -DCMAKE_BUILD_TYPE=Release \
  -DCMAKE_INSTALL_PREFIX="${PREFIX}" \
  -DCMAKE_INSTALL_LIBDIR=lib \
  -DCMAKE_C_FLAGS="-O2 -fPIC" \
  -DBUILD_SHARED_LIBS=OFF \
  -DBUILD_STATIC_LIBS=ON \
  -DPCRE2_STATIC_PIC=ON \
  -DPCRE2_BUILD_PCRE2_8=ON \
  -DPCRE2_BUILD_PCRE2_16=OFF \
  -DPCRE2_BUILD_PCRE2_32=OFF \
  -DPCRE2_BUILD_PCRE2GREP=OFF \
  -DPCRE2_BUILD_TESTS=OFF \
  -DPCRE2_SUPPORT_JIT=OFF \
  -DPCRE2_SHOW_REPORT=OFF

cmake --build "${BUILD_DIR}" --parallel "${JOBS:-2}"
cmake --install "${BUILD_DIR}"

[[ -s "${PREFIX}/lib/libpcre2-8.a" ]] || {
  echo "PCRE2 8-bit static archive was not produced." >&2
  exit 1
}
[[ -s "${PREFIX}/lib/pkgconfig/libpcre2-8.pc" ]] || {
  echo "PCRE2 pkg-config metadata was not installed." >&2
  exit 1
}
echo "PCRE2 10.44 (${PCRE2_COMMIT}) built for Android arm64-v8a, API ${API}."
echo "Static library: ${PREFIX}/lib/libpcre2-8.a"
