#!/usr/bin/env bash
set -euo pipefail

# Configure QEMU 11.1.4 for Android ARM64. This intentionally stops before
# compilation; it proves the NDK/Meson/dependency configuration is coherent.
QEMU_VERSION="11.1.4"
QEMU_SHA256="2ec793f6eb71425797906837e05f7539df2ba580810d5bcfcbb06f2dc9b07458"
API="${ANDROID_API:-26}"
# Build both the existing AArch64 guest and the Windows x86_64 guest.
QEMU_TARGETS="${QEMU_TARGETS:-aarch64-softmmu,x86_64-softmmu}"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
WORK_DIR="${ROOT_DIR}/engine/qemu/work/android-qemu"
PREFIX="${ROOT_DIR}/engine/qemu/out/android-arm64"
NDK_ROOT="${ANDROID_NDK_HOME:-${ANDROID_NDK_ROOT:-}}"

if [[ -z "${NDK_ROOT}" && -n "${ANDROID_SDK_ROOT:-}" ]]; then
  NDK_ROOT="${ANDROID_SDK_ROOT}/ndk/27.2.12479018"
fi
if [[ -z "${NDK_ROOT}" && -n "${ANDROID_HOME:-}" ]]; then
  NDK_ROOT="${ANDROID_HOME}/ndk/27.2.12479018"
fi

TOOLCHAIN="${NDK_ROOT}/toolchains/llvm/prebuilt/linux-x86_64"
CC_BIN="${TOOLCHAIN}/bin/aarch64-linux-android${API}-clang"
HOST_CC_BIN="$(command -v cc || true)"

if [[ ! -x "${CC_BIN}" ]]; then
  echo "Android NDK r27.2 ARM64 compiler not found: ${CC_BIN}" >&2
  exit 1
fi
if [[ -z "${HOST_CC_BIN}" ]]; then
  echo "A host C compiler (cc) is required for QEMU build-time tools." >&2
  exit 1
fi

for tool in curl sha256sum tar python3 meson ninja pkg-config git; do
  command -v "${tool}" >/dev/null 2>&1 || {
    echo "Missing required build tool: ${tool}" >&2
    exit 1
  }
done

PC_DIR="${PREFIX}/lib/pkgconfig"
for package in glib-2.0 gio-2.0 pixman-1 slirp; do
  if ! PKG_CONFIG_PATH="${PC_DIR}" PKG_CONFIG_LIBDIR="${PC_DIR}" pkg-config --exists "${package}"; then
    echo "Missing Android dependency '${package}' in ${PC_DIR}." >&2
    echo "Build Pixman, PCRE2, libffi, libiconv, GLib and libslirp first." >&2
    exit 1
  fi
done

mkdir -p "${WORK_DIR}"
cd "${WORK_DIR}"
ARCHIVE="qemu-${QEMU_VERSION}.tar.xz"
SOURCE_DIR="${WORK_DIR}/qemu-${QEMU_VERSION}"
BUILD_DIR="${WORK_DIR}/build-qemu-android"
URL="https://download.qemu.org/${ARCHIVE}"

if [[ ! -s "${ARCHIVE}" ]]; then
  curl --fail --location --retry 3 "${URL}" -o "${ARCHIVE}.tmp"
  mv "${ARCHIVE}.tmp" "${ARCHIVE}"
fi
echo "${QEMU_SHA256}  ${ARCHIVE}" | sha256sum --check -

rm -rf "${SOURCE_DIR}" "${BUILD_DIR}"
tar -xJf "${ARCHIVE}"

# QEMU's internal FDT implementation is the pinned dtc Meson subproject.
# --disable-download prevents Meson from fetching wraps, so populate it first.
DTC_DIR="${SOURCE_DIR}/subprojects/dtc"
DTC_REVISION="b6910bec11614980a21e46fbccc35934b671bd81"
if [[ ! -d "${DTC_DIR}/.git" ]]; then
  rm -rf "${DTC_DIR}"
  git init "${DTC_DIR}"
  git -C "${DTC_DIR}" remote add origin https://gitlab.com/qemu-project/dtc.git
fi
git -C "${DTC_DIR}" fetch --depth=1 origin "${DTC_REVISION}"
git -C "${DTC_DIR}" checkout --detach FETCH_HEAD
ACTUAL_DTC_REVISION="$(git -C "${DTC_DIR}" rev-parse HEAD)"
if [[ "${ACTUAL_DTC_REVISION}" != "${DTC_REVISION}" ]]; then
  echo "Unexpected dtc subproject revision: ${ACTUAL_DTC_REVISION}" >&2
  exit 1
fi

MESON_FILE="${SOURCE_DIR}/meson.build"
ACTUAL_MESON_BLOB="$(git hash-object "${MESON_FILE}")"
EXPECTED_MESON_BLOB="38bb8b462c7fd6dc3b138e0b0fd58e934e79196c"
if [[ "${ACTUAL_MESON_BLOB}" != "${EXPECTED_MESON_BLOB}" ]]; then
  echo "Unexpected QEMU meson.build source: ${ACTUAL_MESON_BLOB}" >&2
  exit 1
fi

# Apply the same narrowly-scoped Android/Bionic host marker that Part 20
# verifies. The upstream Linux host classification remains unchanged.
python3 - "${MESON_FILE}" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
source = path.read_text()
compiler_anchor = "cc = meson.get_compiler('c')\n"
config_anchor = "config_host_data.set('CONFIG_LINUX', host_os == 'linux')\n"
vhost_anchor = """have_vhost_user = get_option('vhost_user') \\\n  .disable_auto_if(host_os != 'linux') \\\n  .require(host_os != 'windows',"""

if source.count(compiler_anchor) != 1:
    raise SystemExit("Expected exactly one QEMU C compiler anchor")
if source.count(config_anchor) != 1:
    raise SystemExit("Expected exactly one QEMU CONFIG_LINUX anchor")
if source.count(vhost_anchor) != 1:
    raise SystemExit("Expected exactly one QEMU vhost-user feature block")
if "android_host = cc.compiles(" in source:
    raise SystemExit("Android Bionic marker unexpectedly already exists")

marker = """
# Android uses the Linux kernel ABI but the Bionic C library.
android_host = cc.compiles('''
#ifndef __ANDROID__
# error "not an Android compiler"
#endif
#include <android/api-level.h>
int main(void) { return __ANDROID_API__ < 1; }
''', name: 'Android Bionic host')
"""
source = source.replace(compiler_anchor, compiler_anchor + marker, 1)
source = source.replace(
    config_anchor,
    config_anchor + "config_host_data.set('CONFIG_ANDROID', android_host)\n",
    1,
)
# vhost-user's Linux-only helper library collides with Android NDK kernel
# virtio headers and calls memfd_create, which is not part of Android's NDK
# public API. PocketVM uses in-process TCG and does not need vhost-user.
source = source.replace(
    vhost_anchor,
    vhost_anchor.replace(
        ".disable_auto_if(host_os != 'linux')",
        ".disable_auto_if(android_host or host_os != 'linux')",
    ),
    1,
)
rt_anchor = "  if not have_shm_open\n    rt = cc.find_library('rt', required: true)\n  endif"
rt_replacement = """  if not have_shm_open and not android_host
    # Android Bionic has neither POSIX shm_open nor a separate librt.
    # Keep QEMU's optional rt dependency absent on Android.
    rt = cc.find_library('rt', required: true)
  endif"""
if source.count(rt_anchor) != 1:
    raise SystemExit("Expected exactly one QEMU librt fallback block")
source = source.replace(rt_anchor, rt_replacement, 1)
path.write_text(source)
PY

# Android Bionic does not expose POSIX shm_open/shm_unlink. QEMU still
# compiles qemu_shm_alloc(), so use GLib's private temporary-file helper on
# Android; unlink immediately and keep the fd for shared mmap/ftruncate.
python3 - "${SOURCE_DIR}/util/oslib-posix.c" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
source = path.read_text()
anchor = """int qemu_shm_alloc(size_t size, Error **errp)
{
    g_autoptr(GString) shm_name = g_string_new(NULL);
    int fd, oflag, cur_sequence;
    static int sequence;
    mode_t mode;

    cur_sequence = qatomic_fetch_inc(&sequence);"""
replacement = """int qemu_shm_alloc(size_t size, Error **errp)
{
    int fd;
#ifdef CONFIG_ANDROID
    g_autoptr(GError) tmp_error = NULL;
    g_autofree gchar *tmp_name = NULL;

    fd = g_file_open_tmp("qemu-XXXXXX", &tmp_name, &tmp_error);
    if (fd < 0) {
        error_setg(errp, "failed to create private shared-memory backing file: %s",
                   tmp_error ? tmp_error->message : "unknown GLib error");
        return -1;
    }
    if (unlink(tmp_name) < 0) {
        int saved_errno = errno;
        close(fd);
        error_setg_errno(errp, saved_errno,
                         "failed to unlink shared-memory backing file");
        return -1;
    }
#else
    g_autoptr(GString) shm_name = g_string_new(NULL);
    int oflag, cur_sequence;
    static int sequence;
    mode_t mode;

    cur_sequence = qatomic_fetch_inc(&sequence);"""
if source.count(anchor) != 1:
    raise SystemExit("Expected exactly one qemu_shm_alloc function anchor")
source = source.replace(anchor, replacement, 1)
shm_block = """    fd = shm_open(shm_name->str, oflag, mode);
    if (fd < 0) {
        error_setg_errno(errp, errno,
                         "failed to create POSIX shared memory");
        return -1;
    }

    /*
     * We have the file descriptor, so we no longer need to expose the
     * POSIX shared memory object. However it will remain allocated as long as
     * there are file descriptors pointing to it.
     */
    shm_unlink(shm_name->str);
"""
if source.count(shm_block) != 1:
    raise SystemExit("Expected exactly one POSIX shm_open/shm_unlink block")
source = source.replace(shm_block, shm_block + "#endif /* CONFIG_ANDROID */\n", 1)
path.write_text(source)
PY

# Android NDK headers may define STATX_DIOALIGN from kernel UAPI headers
# without declaring the libc statx() wrapper. The probe lives in block/file-posix.c.
python3 - "${SOURCE_DIR}/block/file-posix.c" <<'PY'
from pathlib import Path
import sys

path = Path(sys.argv[1])
source = path.read_text()
anchor = "#if defined(__linux__) && defined(STATX_DIOALIGN)"
if source.count(anchor) != 1:
    raise SystemExit("Expected exactly one QEMU STATX_DIOALIGN guard in block/file-posix.c")
source = source.replace(
    anchor,
    "#if defined(__linux__) && !defined(__ANDROID__) && defined(STATX_DIOALIGN)",
    1,
)
path.write_text(source)
PY

# Bionic defines st_atime_nsec/st_mtime_nsec/st_ctime_nsec as macros for
# struct stat members. Those names collide with QEMU's own V9fsStatDotl
# protocol fields. Rename only the QEMU protocol fields and their references.
python3 - "${SOURCE_DIR}" <<'PY'
from pathlib import Path
import sys

root = Path(sys.argv[1])
files = {
    "fsdev/9p-marshal.h": {
        "st_atime_nsec": ("atime_nsec", 1),
        "st_mtime_nsec": ("mtime_nsec", 1),
        "st_ctime_nsec": ("ctime_nsec", 1),
    },
    "fsdev/9p-iov-marshal.c": {
        "st_atime_nsec": ("atime_nsec", 1),
        "st_mtime_nsec": ("mtime_nsec", 1),
        "st_ctime_nsec": ("ctime_nsec", 1),
    },
    "hw/9pfs/9p.c": {
        "st_atime_nsec": ("atime_nsec", 2),
        "st_mtime_nsec": ("mtime_nsec", 2),
        "st_ctime_nsec": ("ctime_nsec", 2),
    },
}
for relative, replacements in files.items():
    path = root / relative
    source = path.read_text()
    for old, (new, expected) in replacements.items():
        actual = source.count(old)
        if actual != expected:
            raise SystemExit(
                f"Expected {expected} occurrences of {old} in {relative}, found {actual}"
            )
        source = source.replace(old, new)
    path.write_text(source)
PY

export PKG_CONFIG_PATH="${PC_DIR}"

export PKG_CONFIG_LIBDIR="${PC_DIR}"
export PKG_CONFIG_ALLOW_CROSS=1
export CPPFLAGS="-I${PREFIX}/include ${CPPFLAGS:-}"
export CFLAGS="-O2 -fPIC -I${PREFIX}/include ${CFLAGS:-}"
export LDFLAGS="-L${PREFIX}/lib ${LDFLAGS:-}"

mkdir -p "${BUILD_DIR}"
cd "${BUILD_DIR}"

"${SOURCE_DIR}/configure" \
  --prefix="${PREFIX}/qemu" \
  --cross-prefix= \
  --cc="${CC_BIN}" \
  --host-cc="${HOST_CC_BIN}" \
  --target-list="${QEMU_TARGETS}" \
  --disable-download \
  --disable-kvm \
  --disable-hvf \
  --disable-whpx \
  --disable-xen \
  --disable-gtk \
  --disable-sdl \
  --disable-curses \
  --disable-spice \
  --disable-seccomp \
  --disable-guest-agent \
  --disable-docs \
  --disable-werror \
  --enable-coroutine-pool \
  --enable-trace-backends=nop \
  --enable-pixman \
  --enable-fdt=internal \
  --enable-slirp \
  --enable-vnc \
  --extra-cflags="-I${PREFIX}/include" \
  --extra-ldflags="-L${PREFIX}/lib"

CONFIG_HEADER="${BUILD_DIR}/config-host.h"
if [[ ! -s "${CONFIG_HEADER}" ]]; then
  echo "QEMU configure did not generate config-host.h." >&2
  exit 1
fi
grep -Fq "CONFIG_ANDROID" "${CONFIG_HEADER}" || {
  echo "QEMU config-host.h does not contain CONFIG_ANDROID." >&2
  exit 1
}

echo "QEMU ${QEMU_VERSION} Android ARM64 Meson configuration succeeded."
echo "Target: aarch64-softmmu; Android API: ${API}"
echo "Build directory: ${BUILD_DIR}"
echo "This is a configure-only milestone; QEMU has not been compiled."
