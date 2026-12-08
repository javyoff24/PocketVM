# PocketVM QEMU engine

This directory contains the experimental QEMU build and Android integration work for PocketVM.

## Current status

PocketVM currently has the VM configuration, virtual disk, ISO import, QEMU command construction, process manager, and foreground-service foundations. A runnable Android QEMU executable is **not yet included** in the APK, and guest boot/display/input have not been verified on a physical device.

The NDK smoke test proves that Clang can emit an Android ARM64 PIE; it does not mean upstream QEMU is currently a drop-in Android NDK target. QEMU's host-platform configuration and dependencies need an Android/Bionic port. In particular, the upstream Meson host-OS allowlist must recognize the Android target (or a maintained Android-specific patch must provide the required platform adaptations), and GLib/Pixman plus any optional libraries must be built for the same ABI/API.

Do not point the existing Termux build output at the APK staging script. Termux packages use Termux runtime paths and libraries. The next native-engine milestone is a pinned Android/Bionic patch set and reproducible NDK builds for GLib, Pixman, libslirp, and QEMU, followed by device execution tests.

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

PocketVM now carries a narrowly scoped patch at `patches/0001-detect-android-bionic-host.patch`. It detects the NDK's `__ANDROID__` macro and `android/api-level.h` from the target compiler and exports `CONFIG_ANDROID` in QEMU's generated `config-host.h`. QEMU retains its Linux host classification for kernel-facing feature checks, while later source patches can use `CONFIG_ANDROID` to select Bionic-specific implementations.

Verify that the patch applies cleanly to the pinned upstream source:

```sh
bash engine/qemu/verify-android-patches.sh
```

This step checks exact upstream source identity and patch applicability. It does not yet change QEMU runtime behavior or build the QEMU executable. The patch is the foundation for subsequent Bionic compatibility fixes; do not treat `CONFIG_ANDROID` detection alone as Android port completion.
