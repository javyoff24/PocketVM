# PocketVM QEMU engine

This directory contains the experimental QEMU build and Android integration work for PocketVM.

## Current status

PocketVM now builds and packages an Android ARM64 QEMU executable. The user has confirmed that QEMU's `--version` process starts successfully on a physical Android device. This verifies executable startup, not guest boot. The app now launches guest QEMU with a loopback-only VNC server; the in-app framebuffer client and guest input integration are still in progress.

The NDK smoke test proves that Clang can emit an Android ARM64 PIE; it does not mean upstream QEMU is currently a drop-in Android NDK target. QEMU's host-platform configuration and dependencies need an Android/Bionic port. In particular, Bionic-specific APIs and Linux host features need explicit compatibility work, and GLib/Pixman plus optional libraries must be built for the same ABI/API.

Do not point the existing Termux build output at the APK staging script. Termux packages use Termux runtime paths and libraries. The next native-engine milestone is a maintained Android/Bionic compatibility patch set and reproducible NDK builds for QEMU and its remaining dependencies, followed by device execution tests.

## Build on an ARM64 Android device

Install Termux from its official distribution, then run:

```sh
pkg update
pkg install git
git clone https://github.com/javyoff24/PocketVM.git
cd PocketVM
bash engine/qemu/build-termux.sh
```

The script uses Termux's native Clang toolchain and Android/Bionic environment. It builds QEMU for validation on the Termux host and places outputs in `engine/qemu/out/`.

**Important:** a successful Termux build is not an APK integration. Termux binaries may depend on Termux-specific shared libraries and linker paths. Do not copy them into the APK blindly.

## APK staging gate

Run `bash engine/qemu/package-android.sh [path-to-qemu-system-aarch64]` only with a standalone Android/Bionic AArch64 executable. The script checks ELF64, little-endian AArch64, PIE, the Android linker path, and allows only audited Android public system dependencies: `libc.so`, `libm.so`, `libdl.so`, `liblog.so`, `libandroid.so`, `libz.so`, and `libjnigraphics.so`. Any other `DT_NEEDED` library is rejected until its ABI, API-level, licensing, and packaging requirements are reviewed. On success it stages the executable as `app/src/main/jniLibs/arm64-v8a/libqemu-system-aarch64.so`. The generated binary is git-ignored; it is not shipped in this repository. Gradle uses legacy JNI packaging so Android extracts the executable for `ProcessBuilder`.

This gate does not prove runtime compatibility. A staged binary still requires a real-device smoke test, including `--version`, QEMU machine listing, shared-library resolution, and a minimal guest boot before the engine can be marked supported.

## Android NDK toolchain verification

Run `bash engine/qemu/verify-ndk.sh` on a Linux x86_64 build host with Android NDK r27.2 installed (or set `ANDROID_NDK_HOME`). The script compiles a tiny API-26 AArch64 PIE and verifies its ELF machine, executable type, and Android linker path. CI runs this smoke test.

Passing this check confirms only that the NDK toolchain can emit an Android ARM64 executable. It does **not** compile QEMU, build GLib/Pixman/libslirp, or prove that QEMU runs on a device. QEMU's third-party dependency build and a device-side smoke test remain required before enabling VM boot.

## Build targets

- `qemu-system-aarch64`
- `qemu-system-x86_64`
- `qemu-img`

The Termux script pins the upstream QEMU release and verifies its SHA-256 before extracting it.

## Licensing

QEMU is licensed under GPL-2.0. If PocketVM distributes a QEMU binary, it must also provide the corresponding source code, license notices, and any required build modifications. See the upstream QEMU project for full terms.

## Part 12: Pixman Android ARM64 build

Build Pixman 0.46.4 as a static Android ARM64 library:

```sh
bash engine/qemu/build-pixman-android.sh
```

Requirements: Linux x86_64 build host, Android NDK r27.2, Python 3, Meson 1.9.1, Ninja 1.13.0, curl, tar, and sha256sum. The script downloads the official Cairo release archive, verifies its pinned SHA-256, cross-compiles for Android API 26 / arm64-v8a, and installs into the ignored `engine/qemu/out/android-arm64` directory.

CI has successfully compiled and installed the Pixman static archive. This does not produce a runnable QEMU binary or enable VM boot.

## Part 13: GLib Android cross-build entry point

GLib 2.86.3 is a QEMU dependency. Its Android Meson host target is explicitly set to `android`; optional Linux-only integrations, introspection, docs, translations, and tests are disabled for the cross build.

Build GNU libiconv 1.18 first with `bash engine/qemu/build-libiconv-android.sh`, then run `bash engine/qemu/build-glib-android.sh` after Android ARM64 builds of **libffi** and **PCRE2** have been installed into `engine/qemu/out/android-arm64`. GNU libiconv is required for API 26 because Android Bionic only provides its iconv API from API 28. The GLib cross file explicitly adds the Android prefix's include and library directories so Meson can detect the pinned static libiconv rather than accidentally using host libraries. Both source archives are SHA-256 verified; GLib also uses `--wrap-mode=nodownload` so GLib can use its bundled `proxy-libintl` fallback without downloading unpinned dependencies and verifies the GLib, GObject, and GIO static archives after installation.

CI builds libiconv after libffi and before GLib. GLib is not considered built until the complete cross-build succeeds.

## Part 14: libffi Android ARM64 build

Build the static PIC libffi v3.4.8 archive:

```sh
bash engine/qemu/build-libffi-android.sh
```

The script checks out immutable upstream commit `6a99edb8082f75e523e0d6ebaba42218b80e10c8`, verifies the checked-out commit, then builds for arm64-v8a / API 26 and installs `libffi.a` plus `libffi.pc` into the Android dependency prefix.

### libffi Autoconf compatibility fix

The first CI build failed because the pinned libffi `configure.ac` calls the legacy `LT_SYS_SYMBOL_USCORE` macro, which is no longer supplied by the current libtool release on the GitHub runner. The Android build script now replaces that obsolete probe with `sys_symbol_underscore=no` before running `autogen.sh`. The updated Android ARM64 libffi build has passed CI.

## Part 15: PCRE2 Android ARM64 build

Build the PCRE2 10.44 8-bit static library:

```sh
bash engine/qemu/build-pcre2-android.sh
```

The script checks out immutable upstream commit `6ae58beca071f13ccfed31d03b3f479ab520639b`, uses the official Android NDK CMake toolchain for arm64-v8a / API 26, and builds only the 8-bit static library with PIC. The 16-bit, 32-bit, JIT, pcre2grep, and test targets are disabled. It verifies `libpcre2-8.a` and `libpcre2-8.pc` in the Android prefix.

CI builds PCRE2 before libffi so its result is reported independently. The PCRE2 Android ARM64 build has passed CI.

## Part 18: libslirp Android ARM64 build

Build libslirp 4.9.7 as a static Android ARM64 library after GLib:

```sh
bash engine/qemu/build-libslirp-android.sh
```

The recipe verifies the upstream release archive against the pinned SHA-256, cross-compiles for arm64-v8a / Android API 26 using NDK r27.2 and Meson, and installs `libslirp.a` plus `slirp.pc` into `engine/qemu/out/android-arm64`. It restricts pkg-config to the Android prefix and refuses to proceed unless the Android GLib dependency is available. CI runs the build after GLib and checks the script syntax.

libslirp provides QEMU user-mode networking (`-netdev user` / SLIRP); it does not itself enable a network connection until QEMU is built and configured to use it. This dependency build does not produce a QEMU executable or enable guest boot.

## Next dependency milestone

Pixman, PCRE2, libffi, libiconv, and GLib have passed Android ARM64 CI builds. Part 18 adds the pinned libslirp build; it is not considered complete until the CI build passes. The QEMU Android/Bionic host-port patch set and remaining dependencies are still outstanding. No bootable QEMU binary is produced by these dependency recipes.

## Part 19: upstream QEMU Android host-port source audit

Run the source audit with:

```sh
bash engine/qemu/audit-android-port.sh
```

The audit fetches the exact upstream QEMU tag `v11.1.4` files and verifies their Git blob IDs. QEMU's `configure` detects the Android NDK compiler through `__linux__` and writes `host_os=linux` into the Meson cross file. Thus the configure-driven build follows QEMU's Linux host feature paths; adding `android` to Meson's supported-host list alone would not solve Bionic compatibility.

This is a source audit only. It does not prove that QEMU builds or runs on Android. Bionic-specific APIs and Linux host features still need explicit compatibility work and NDK build validation.

CI runs this audit against the pinned source revision.


## Part 20: Android Bionic host marker patch

PocketVM's verifier fetches the exact upstream QEMU v11.1.4 `meson.build`, checks its Git blob identity, then applies a deterministic exact-anchor source transformation in a temporary verification workspace. The transformation probes the target compiler for `__ANDROID__` and `android/api-level.h`, then adds a `CONFIG_ANDROID` marker while retaining QEMU's `CONFIG_LINUX` host classification.

Run the verifier with:

```sh
bash engine/qemu/verify-android-patches.sh
```

CI confirms the pinned source anchors and transformation are valid. This is a source-transformation check only: it does not yet compile QEMU, modify a checked-in upstream patch file, change runtime behavior, or prove that QEMU runs on Android. Subsequent work must implement and compile the actual Bionic compatibility changes; do not treat `CONFIG_ANDROID` detection alone as Android port completion.

## Part 21: QEMU Android ARM64 configure stage

Run the configure stage with:

```sh
bash engine/qemu/configure-android.sh
```

The script downloads the official QEMU 11.1.4 release archive and verifies its pinned SHA-256, checks the exact upstream `meson.build` Git blob, applies the Part 20 Android/Bionic compiler probe in the extracted source tree, and configures only the `aarch64-softmmu` target with the Android NDK r27.2 ARM64 compiler. It restricts pkg-config discovery to the Android dependency prefix and requires Android GLib, Pixman, and libslirp packages before configuration.

Because the configure command disables automatic downloads, the script pre-fetches QEMU's exact pinned `dtc` subproject revision (`b6910bec11614980a21e46fbccc35934b671bd81`) into `subprojects/dtc` before Meson runs. This supplies the internal libfdt implementation required by the AArch64 `virt` target without enabling unpinned wrap downloads.

The Android source transformation also skips QEMU's `librt` fallback when `shm_open` is unavailable: Android Bionic provides neither POSIX `shm_open` nor a separate `librt`. This avoids asking the NDK linker for a library that does not exist; it does not add POSIX shared-memory support. Any QEMU code that needs that facility still requires separate Android compatibility work.

The script deliberately stops after Meson generates `config-host.h`; CI verifies that the generated header includes `CONFIG_ANDROID`. This is a real QEMU configure-stage check, not a QEMU compile, APK integration, executable launch, or guest boot. Those remain separate milestones.

## Android-specific build exclusions

The Android configure transformation disables QEMU's optional vhost-user
backend. Its Linux-only helper library conflicts with the Android NDK's
kernel virtio headers and uses `memfd_create`, which is not exposed by the
Android NDK public API. PocketVM's initial local TCG execution path does not
require vhost-user. This does not disable ordinary virtio devices used by
guest machines.

QEMU's `qemu_shm_alloc()` also needs an Android-specific backing file:
Bionic does not declare POSIX `shm_open()`/`shm_unlink()`. The configure
script uses GLib's `g_file_open_tmp()` on Android, unlinks the temporary
pathname immediately, and keeps the file descriptor for QEMU's shared
mapping and resize operations. This is private-file-backed shared memory,
not POSIX named shared memory; runtime testing must still confirm the app's
temporary directory is writable on-device.

QEMU's Linux `statx(STATX_DIOALIGN)` direct-I/O alignment probe is also
excluded on Android: NDK headers can expose the kernel UAPI constant without
declaring Bionic's `statx()` wrapper. QEMU then uses its existing ioctl and
conservative alignment-probing fallbacks.

## Part 22: QEMU Android ARM64 compilation attempt

Run the compiler stage after the Part 21 configure step:

```sh
bash engine/qemu/build-qemu-android.sh
```

The script builds the `qemu-system-aarch64` Ninja target with the configured Android NDK cross toolchain, validates that the output is an ELF64 AArch64 executable, and installs it under the ignored `engine/qemu/out/android-arm64/qemu/bin` directory. CI runs this after the pinned dependency builds and QEMU configuration.

A successful compile is not yet APK integration or proof of runtime compatibility. The binary must still pass the stricter Android ELF/dependency packaging gate, be exercised on a physical ARM64 Android device, and boot a test guest before PocketVM can claim guest-OS support.


## Part 25: loopback VNC display backend

The AArch64 guest command now starts QEMU with `-display none` and a VNC server bound only to `127.0.0.1`. The process manager allocates a free display from 0–99 (TCP ports 5900–5999) and records the selected local port for each running VM. This prevents exposing an unauthenticated VNC server to the local Wi-Fi/LAN.

The foreground notification reports the selected local VNC port. This milestone prepares QEMU's display transport; it does **not** yet render the framebuffer in PocketVM. The next display milestone implements the RFB/VNC client and Android rendering surface, followed by touch and keyboard input. QEMU startup with a guest and VNC server must still be verified on a physical device.
