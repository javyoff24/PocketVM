# QEMU engine integration

This directory contains the reproducible QEMU source-build entry point and Android integration notes.

## Current strategy

- First target: Android host `arm64-v8a` (AArch64).
- Guest system targets: `aarch64-softmmu` and `x86_64-softmmu`.
- Initial accelerator: QEMU TCG (software emulation). No root or `/dev/kvm` access is assumed.
- Headless QEMU is the first milestone. The Android display/input bridge will be added separately.
- QEMU's `qemu-img` is built for later virtual-disk management.

QEMU documents TCG system emulation for both Arm/AArch64 and x86/x86_64 guests. Cross-architecture guests will be slower than same-architecture guests.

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

Run `bash engine/qemu/package-android.sh [path-to-qemu-system-aarch64]` only with a standalone Android/Bionic AArch64 executable. The script checks ELF64, little-endian AArch64, the Android linker path (when present), and refuses all dynamic dependencies until they have been audited. On success it stages the executable as `app/src/main/jniLibs/arm64-v8a/libqemu-system-aarch64.so`. The generated binary is intentionally git-ignored; it is not shipped in this repository. Gradle uses legacy JNI packaging so Android extracts the executable for `ProcessBuilder`.

This gate does not prove runtime compatibility. A staged binary still requires a real-device smoke test, including `--version`, QEMU machine listing, shared-library resolution, and a minimal guest boot before the engine can be marked supported.

## Build targets

- `qemu-system-aarch64`
- `qemu-system-x86_64`
- `qemu-img`

The script pins the upstream QEMU release and verifies its SHA-256 before extracting it.

## Licensing

QEMU is licensed under GPL-2.0. If PocketVM distributes a QEMU binary, it must also provide the corresponding source code, license notices, and any required build modifications. See the upstream QEMU project for full terms.


## Android NDK toolchain verification

Run `bash engine/qemu/verify-ndk.sh` on a Linux x86_64 build host with Android NDK r27.2 installed (or set `ANDROID_NDK_HOME`). The script compiles a tiny API-26 AArch64 PIE and verifies its ELF machine, executable type, and Android linker path. CI runs this smoke test.

Passing this check confirms only that the NDK toolchain can emit an Android ARM64 executable. It does **not** compile QEMU, build GLib/Pixman/libslirp, or prove that QEMU runs on a device. QEMU's third-party dependency build and a device-side smoke test remain required before enabling VM boot.


## Android NDK port status (important)

The NDK smoke test proves that Clang can emit an Android ARM64 PIE; it does not mean upstream QEMU is currently a drop-in Android NDK target. QEMU's host-platform configuration and dependencies need an Android/Bionic port. In particular, the upstream Meson host-OS allowlist must recognize the Android target (or a maintained Android-specific patch must provide the required platform adaptations), and GLib/Pixman plus any optional libraries must be built for the same ABI/API.

Do not point the existing Termux build output at the APK staging script. Termux packages use Termux runtime paths and libraries. The next native-engine milestone is a pinned Android/Bionic patch set and reproducible NDK builds for GLib, Pixman, and QEMU, followed by device execution tests.

The APK staging gate now accepts only the Android public system dependencies `libc.so`, `libm.so`, `libdl.so`, `liblog.so`, `libandroid.so`, `libz.so`, and `libjnigraphics.so`. Any other `DT_NEEDED` library is rejected until its own ABI, API-level, licensing, and packaging requirements are reviewed. The executable must be an AArch64 ELF64 PIE using `/system/bin/linker64`.


## Part 12: first Android NDK dependency build (Pixman)

Build Pixman 0.46.4 as a static Android ARM64 library:

```sh
bash engine/qemu/build-pixman-android.sh
```

Requirements: Linux x86_64 build host, Android NDK r27.2, Python 3, Meson 1.9.1, Ninja 1.13.0, curl, tar, and sha256sum. The script downloads the official Cairo release archive, verifies its pinned SHA-256, cross-compiles for Android API 26 / arm64-v8a, and installs into the ignored `engine/qemu/out/android-arm64` directory.

CI runs this dependency build and fails if the static archive or public header is missing. This is the first real third-party library build for the Android target. GLib (including its Android-compatible dependencies) and the QEMU Android host-port patches are still outstanding; this milestone alone does not produce a runnable QEMU binary or enable VM boot.


## Part 13: GLib Android cross-build entry point

GLib 2.86.3 is the next QEMU dependency. Its Android Meson host target is explicitly set to `android`; optional Linux-only integrations, introspection, docs, translations, and tests are disabled for the cross build.

Run `bash engine/qemu/build-glib-android.sh` after Android ARM64 builds of **libffi** and **PCRE2** have been installed into `engine/qemu/out/android-arm64`. The script refuses host/Termux dependency leakage by restricting pkg-config lookup to that Android prefix and using Meson's `--wrap-mode=nofallback`. It verifies the official GNOME archive SHA-256 and requires the GLib, GObject, and GIO static archives after installation.

**Dependency blocker:** GLib's GObject build requires libffi, and GLib's regex implementation requires PCRE2. The GLib build script intentionally does not silently fetch an unpinned fallback or use host libraries. The immutable Android libffi and PCRE2 build recipes must be added before this GLib script can complete. This stage adds and documents the controlled GLib build entry point; it does not claim GLib has already been compiled.


## Part 14: libffi Android ARM64 build

The GLib dependency chain now has a reproducible libffi build entry point:

```sh
bash engine/qemu/build-libffi-android.sh
```

The script checks out the immutable upstream libffi v3.4.8 tag target commit `6a99edb8082f75e523e0d6ebaba42218b80e10c8`, verifies the checked-out commit, then builds a static PIC archive with the Android NDK clang for arm64-v8a / API 26. It installs `libffi.a` and `libffi.pc` into the shared Android dependency prefix. CI installs the required Autotools and runs this build after Pixman.

**PCRE2 remains a separate prerequisite.** GLib's Meson wrap pins PCRE2 10.44 source hash `d34f02e113cf7193a1ebf2770d3ac527088d485d4e047ed10e5d217c6ef5de96`, but a verified Android cross-build recipe and the correct static-library options still need to be added. The GLib build intentionally remains gated until both Android libffi and Android PCRE2 are available. No GLib or QEMU executable is claimed as built by this part.


## Part 15: PCRE2 Android ARM64 build

Build the PCRE2 10.44 8-bit static library:

```sh
bash engine/qemu/build-pcre2-android.sh
```

The script checks out immutable upstream tag commit `6ae58beca071f13ccfed31d03b3f479ab520639b`, uses the official Android NDK CMake toolchain for arm64-v8a / API 26, and builds only the 8-bit static library with PIC. 16-bit, 32-bit, JIT, pcre2grep, and tests are disabled to keep the dependency focused. It verifies `libpcre2-8.a` and `libpcre2-8.pc` in the Android prefix. CI runs this after libffi.

With Pixman, libffi, and PCRE2 build recipes in place, the declared GLib prerequisites now have Android-target build entry points. The GLib build script can be attempted next, but must be validated by CI before it is treated as complete. The QEMU Android/Bionic host-port patch set and remaining dependencies are still outstanding; no bootable QEMU binary is produced by this part.


### CI correction — libffi build is not passing yet

The first full libffi CI attempt reached the libffi bootstrap step and failed during Autoconf with `possibly undefined macro: LT_SYS_SYMBOL_USCORE`. Pixman completed successfully in that same run. Therefore libffi must **not** be considered built yet. The bootstrap/toolchain issue needs a separate fix before GLib can run; PCRE2's build can be validated independently.
