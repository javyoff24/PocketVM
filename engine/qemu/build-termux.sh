#!/data/data/com.termux/files/usr/bin/bash
set -euo pipefail

# Build QEMU natively in Termux on an ARM64 Android device.
# This is a source-build/validation step; APK packaging is intentionally separate.

QEMU_VERSION="11.1.4"
QEMU_SHA256="2ec793f6eb71425797906837e05f7539df2ba580810d5bcfcbb06f2dc9b07458"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK_DIR="${ROOT_DIR}/engine/qemu/work"
OUT_DIR="${ROOT_DIR}/engine/qemu/out"
ARCH="$(uname -m)"

if [[ "${ARCH}" != "aarch64" ]]; then
  echo "Error: this first build script requires an ARM64 (aarch64) Termux device. Detected: ${ARCH}" >&2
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
  glib pixman libslirp libfdt zlib zstd libbz2

mkdir -p "${WORK_DIR}" "${OUT_DIR}"
cd "${WORK_DIR}"

ARCHIVE="qemu-${QEMU_VERSION}.tar.xz"
URL="https://download.qemu.org/${ARCHIVE}"

if [[ ! -f "${ARCHIVE}" ]]; then
  wget -O "${ARCHIVE}.tmp" "${URL}"
  mv "${ARCHIVE}.tmp" "${ARCHIVE}"
fi

echo "${QEMU_SHA256}  ${ARCHIVE}" | sha256sum -c -

SOURCE_DIR="qemu-${QEMU_VERSION}"
if [[ ! -d "${SOURCE_DIR}" ]]; then
  tar -xJf "${ARCHIVE}"
fi

cd "${SOURCE_DIR}"
mkdir -p build
cd build

../configure \
  --prefix="${OUT_DIR}/prefix" \
  --target-list="aarch64-softmmu,x86_64-softmmu" \
  --disable-stack-protector \
  --disable-gtk \
  --disable-sdl \
  --disable-curses \
  --disable-spice \
  --disable-seccomp \
  --disable-xen \
  --disable-hvf \
  --disable-whpx \
  --disable-guest-agent \
  --disable-docs \
  --disable-werror \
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
echo "Note: these Termux binaries are not yet packaged for the standalone PocketVM APK."
