#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

# Experimental native QEMU build for ARM64 Termux.
# Android-specific linker/setjmp workarounds follow the Termux QEMU package recipe.
# This validates the engine on-device; it does NOT yet produce an APK-ready bundle.

QEMU_VERSION="11.1.4"
QEMU_SHA256="2ec793f6eb71425797906837e05f7539df2ba580810d5bcfcbb06f2dc9b07458"
TERMUX_RECIPE_REV="be02eadd63ba95d7e3eb62ecbab0032861867758"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK_DIR="${ROOT_DIR}/engine/qemu/work"
OUT_DIR="${ROOT_DIR}/engine/qemu/out"
ARCH="$(uname -m)"
SETJMP_URL="https://raw.githubusercontent.com/termux/termux-packages/${TERMUX_RECIPE_REV}/packages/qemu-system-x86-64-headless/setjmp-aarch64"

if [[ "${ARCH}" != "aarch64" ]]; then
  echo "Error: this first build requires an ARM64 (aarch64) Termux device. Detected: ${ARCH}" >&2
  exit 1
fi

if [[ -z "${PREFIX:-}" || ! -d "${PREFIX}" ]]; then
  echo "Error: run this script inside Termux so PREFIX is set." >&2
  exit 1
fi

command -v pkg >/dev/null 2>&1 || {
  echo "Error: Termux package manager 'pkg' was not found." >&2
  exit 1
}

echo "Installing QEMU build dependencies..."
pkg update
pkg install -y clang make ninja meson pkg-config python wget tar xz-utils \
  glib pixman libslirp dtc zlib zstd libbz2 libpng libjpeg-turbo

mkdir -p "${WORK_DIR}" "${OUT_DIR}" "${WORK_DIR}/setjmp-src"
cd "${WORK_DIR}"

ARCHIVE="qemu-${QEMU_VERSION}.tar.xz"
if [[ ! -f "${ARCHIVE}" ]]; then
  wget -O "${ARCHIVE}.tmp" "https://download.qemu.org/${ARCHIVE}"
  mv "${ARCHIVE}.tmp" "${ARCHIVE}"
fi

echo "${QEMU_SHA256}  ${ARCHIVE}" | sha256sum -c -

SOURCE_DIR="qemu-${QEMU_VERSION}"
if [[ ! -d "${SOURCE_DIR}" ]]; then
  tar -xJf "${ARCHIVE}"
fi

# Termux's ARM64 QEMU recipe carries a Bionic-compatible setjmp shim.
SETJMP_SRC="${WORK_DIR}/setjmp-src"
for file in setjmp.S private-bionic_asm.h private-bionic_asm_arm64.h private-bionic_constants.h; do
  if [[ ! -s "${SETJMP_SRC}/${file}" ]]; then
    wget -q -O "${SETJMP_SRC}/${file}" "${SETJMP_URL}/${file}"
  fi
done

SETJMP_BUILD="${WORK_DIR}/setjmp-aarch64"
mkdir -p "${SETJMP_BUILD}/private" "${WORK_DIR}/_lib"
cp "${SETJMP_SRC}/setjmp.S" "${SETJMP_BUILD}/setjmp.S"
for header in "${SETJMP_SRC}"/private-*.h; do
  cp "${header}" "${SETJMP_BUILD}/private/${header##*/private-}"
done
(
  cd "${SETJMP_BUILD}"
  "${CC:-clang}" ${CFLAGS:-} ${CPPFLAGS:-} -I. setjmp.S -c -o setjmp.o
  "${AR:-llvm-ar}" rcs "${WORK_DIR}/_lib/libandroid-setjmp.a" setjmp.o
)

export LDFLAGS="${LDFLAGS:-} -L${WORK_DIR}/_lib -l:libandroid-setjmp.a -landroid-shmem -llog"
export CFLAGS="${CFLAGS:-} ${CPPFLAGS:-}"
export CXXFLAGS="${CXXFLAGS:-} ${CPPFLAGS:-}"

cd "${WORK_DIR}/${SOURCE_DIR}"
mkdir -p build
cd build

../configure \
  --prefix="${OUT_DIR}/prefix" \
  --cc="${CC:-clang}" \
  --cxx="${CXX:-clang++}" \
  --objcc="${CC:-clang}" \
  --host-cc="${CC:-clang}" \
  --target-list="aarch64-softmmu,x86_64-softmmu" \
  --disable-stack-protector \
  --enable-coroutine-pool \
  --enable-trace-backends=nop \
  --disable-guest-agent \
  --disable-gtk \
  --disable-sdl \
  --disable-sdl-image \
  --disable-curses \
  --disable-spice \
  --disable-seccomp \
  --disable-xen \
  --disable-kvm \
  --disable-hvf \
  --disable-whpx \
  --disable-werror \
  --disable-docs \
  --enable-slirp \
  --enable-vnc \
  --enable-fdt=system

ninja -j"$(nproc)"
ninja install

echo
echo "QEMU build completed."
echo "Output directory: ${OUT_DIR}/prefix"
"${OUT_DIR}/prefix/bin/qemu-system-aarch64" --version
"${OUT_DIR}/prefix/bin/qemu-system-x86_64" --version
"${OUT_DIR}/prefix/bin/qemu-img" --version
echo
echo "Important: these binaries are built for the Termux runtime. APK packaging still needs"
echo "a separate dependency/linker audit and on-device execution test inside PocketVM."
