# PocketVM QEMU engine

This directory builds the QEMU **Android ARM64 host** executables used to emulate guest operating systems. Windows 10 x64 requires the `x86_64-softmmu` guest target; the executable itself must still be AArch64 so Android can run it on an ARM64 phone.

## Verification status

The repository contains pinned Android dependency recipes, an experimental QEMU/Bionic compatibility transformation, a dual-target QEMU build script, APK staging checks, and an automated Windows x64 engine workflow.

The Android application now contains:
- A foreground service that launches the x86_64 QEMU guest with TCG.
- Q35/AHCI storage, a Windows installer CD-ROM path, and a disk-only boot mode after installation.
- SLIRP user-mode networking with an emulated E1000 adapter.
- A loopback-only VNC server and a small RFB client for the in-app desktop.
- Touch mouse controls and on-screen text/key input.

**Verified in GitHub Actions:** both QEMU guest targets compiled for the Android ARM64 host, the Android ELF packaging gate passed, PC BIOS assets were bundled, and the full Windows x64 APK was assembled with the x86_64 guest executable inside it. This verifies the CI build and package contents only. QEMU startup on the Honor phone, Windows installation, and guest boot still require a physical-device test.

## Build host requirements

- Linux x86_64 build host.
- Android NDK r27.2.12479018.
- Android API 26 minimum target for the native engine.
- JDK 17 and Android SDK 36 for the APK.
- Python 3, Meson 1.9.1, Ninja 1.13.0, CMake, Autoconf, Automake, Libtool, Git, curl, pkg-config, and standard build tools.

Set `ANDROID_NDK_HOME` to the installed NDK directory. The scripts also detect `ANDROID_SDK_ROOT` or `ANDROID_HOME` when the pinned NDK is installed under the SDK.

## Reproducible dependency and QEMU build

Run the scripts in this order from the repository root:

```sh
JOBS=2 bash engine/qemu/build-pcre2-android.sh
JOBS=2 bash engine/qemu/build-libffi-android.sh
JOBS=2 bash engine/qemu/build-libiconv-android.sh
JOBS=2 bash engine/qemu/build-pixman-android.sh
JOBS=2 bash engine/qemu/build-glib-android.sh
JOBS=2 bash engine/qemu/build-libslirp-android.sh

QEMU_TARGETS=aarch64-softmmu,x86_64-softmmu \
  bash engine/qemu/configure-android.sh
JOBS=2 bash engine/qemu/build-qemu-android.sh

bash engine/qemu/package-guest-android.sh x86_64
bash engine/qemu/package-guest-android.sh aarch64

mkdir -p app/src/main/assets/qemu
cp -a engine/qemu/work/android-qemu/qemu-11.1.4/pc-bios/. app/src/main/assets/qemu/
gradle --no-daemon :app:assembleDebug
```

The build recipes pin and verify upstream source revisions or archive SHA-256 checksums. The dependency order matters: GLib requires Android ARM64 PCRE2, libffi, and libiconv; libslirp requires the Android GLib build; QEMU requires GLib, Pixman, and libslirp.

The configure script defaults to both `aarch64-softmmu` and `x86_64-softmmu`. The build script compiles `qemu-system-aarch64` and `qemu-system-x86_64`; both are Android ARM64 host binaries. The second binary emulates an x86_64 guest; it is not an x86 Android executable.

## GitHub Actions

Run **PocketVM Windows x64 Engine** from the repository's Actions tab. It installs the pinned NDK/toolchain, builds dependencies, configures and compiles both QEMU guest targets, validates/stages the executables, includes QEMU PC BIOS assets, builds the APK, and checks that the x86_64 guest emulator is present in the APK.

The ordinary **PocketVM Android Build** workflow only compiles the Android app source. It does not build or include QEMU.

## Android packaging gate

`package-guest-android.sh x86_64` stages the Android ARM64 executable as:

`app/src/main/jniLibs/arm64-v8a/libqemu-system-x86_64.so`

The `aarch64` argument stages the other guest emulator. The gate checks ELF64, little-endian AArch64 host machine code, PIE type, Android's `/system/bin/linker64` interpreter, and an allowlist of Android public system libraries. Unknown dynamic dependencies are rejected instead of silently shipping a binary that may fail to load.

Gradle uses legacy JNI packaging so Android extracts the executable into the app's native library directory for `ProcessBuilder`. QEMU PC BIOS files are bundled as app assets and copied to app-private storage before the VM starts.

## Android/Bionic compatibility caveat

QEMU is not a drop-in Android NDK target. Android shares the Linux kernel ABI but uses Bionic rather than glibc. The configure script verifies a pinned upstream QEMU source revision and applies narrowly anchored transformations for Android host detection, private temporary-file-backed shared memory, the optional `librt` fallback, vhost-user exclusion, `statx` probing, and Bionic stat-field macro collisions.

These transformations are experimental. A configure success is not a compile success; a compile success is not proof of dynamic library resolution or runtime compatibility. Every new QEMU source revision must be re-audited before changing the pinned version.

## Termux build

`build-termux.sh` is useful for source/build validation inside Termux:

```sh
pkg update
pkg install git
git clone https://github.com/javyoff24/PocketVM.git
cd PocketVM
bash engine/qemu/build-termux.sh
```

Termux binaries are linked against the Termux runtime and **must not** be copied into the APK. Use the Android NDK build and packaging workflow for APK binaries.

## Runtime configuration

PocketVM starts QEMU with TCG software emulation, Q35, AHCI storage, standard VGA, E1000 networking, and a VNC server bound to `127.0.0.1`. The VNC server is not exposed to the local Wi-Fi network. The Windows installer boot attaches the ISO; after Windows is installed, the app can boot from the virtual disk without attaching the ISO.

The Android app keeps the VM in a foreground service and acquires a partial wake lock while QEMU runs. Users can stop the VM from the in-app desktop. The RFB client currently requests raw 32-bit framebuffer updates; real-device testing is still required for display performance, input compatibility, process lifecycle, storage, and networking.

## Performance and licensing

x86_64 Windows on an ARM64 phone uses software CPU emulation and may be very slow. There is no GPU passthrough or assumed KVM access. Some Windows drivers and applications may not work.

QEMU is GPL-2.0. GLib, Pixman, libslirp, PCRE2, libffi, libiconv, and other dependencies have their own licenses. If PocketVM distributes native binaries, it must provide the corresponding source code, build modifications, and all required license notices.
