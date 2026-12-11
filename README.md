<p align="center">
  <img src="assets/pocketvm-logo.svg" alt="PocketVM" width="620">
</p>

<p align="center">
  <strong>Virtual machines in your pocket.</strong><br>
  Open source · No root · No cloud
</p>

<p align="center">
  <a href="https://github.com/javyoff24/PocketVM/actions/workflows/android-build.yml"><img src="https://github.com/javyoff24/PocketVM/actions/workflows/android-build.yml/badge.svg?branch=main" alt="Android build"></a>
  <img src="https://img.shields.io/badge/platform-Android-2DD4BF?labelColor=0B1220" alt="Android">
  <img src="https://img.shields.io/badge/license-MIT-2DD4BF?labelColor=0B1220" alt="MIT">
  <img src="https://img.shields.io/badge/engine-QEMU%2011.1.4-2DD4BF?labelColor=0B1220" alt="QEMU 11.1.4">
</p>

<p align="center">
  <img src="assets/pocketvm-banner.svg" alt="PocketVM — Virtual machines in your pocket" width="100%">
</p>

PocketVM is an open-source Android virtual machine manager. Its goal is to run guest operating systems locally on Android without root access or a paid cloud service.

> **Development status:** The Android ARM64 QEMU executable is compiled in CI, packaged into the APK, and its `--version` startup test has been manually confirmed on an ARM64 Android device. Interactive guest display, input, networking, and booting a complete guest OS are still under development.

## Project goals
- Manage virtual machine configurations on-device.
- Run guest operating systems through a locally bundled QEMU engine.
- Support virtual disks and installation media.
- Provide a touch-friendly display, keyboard, and console.
- Keep VM files under user-controlled app storage.
- Work without root; acceleration depends on device and kernel capabilities.

## Technology
- Kotlin and Jetpack Compose / Material 3
- Android Storage Access Framework
- QEMU 11.1.4, Android NDK ARM64, and QEMU TCG
- Native dependencies built from pinned upstream sources in GitHub Actions

## Current status
| Component | Status |
|---|---|
| Android app foundation and branded UI | Implemented |
| VM configuration create/list/delete | Implemented |
| Local sparse RAW virtual disks | Implemented |
| ISO selection and app-private import | Implemented |
| QEMU ARM64 source build | CI verified |
| QEMU executable in debug APK | CI verified |
| QEMU process startup on ARM64 Android | Manually verified on device (`--version`) |
| Loopback VNC server configuration | Implemented; interactive screen client pending |
| Display inside PocketVM | In progress |
| Keyboard and touch input | Planned |
| Guest networking | Native dependency built; guest networking pending |
| Complete guest OS boot | Not yet verified |
| QCOW2 | Pending `qemu-img` integration |

## Build and test
Requirements:
- Android Studio
- JDK 17
- Android SDK Platform 36
- Android NDK 27.2.12479018
- Gradle 8.13 or compatible wrapper

Open the project in Android Studio and allow Gradle sync to complete. The GitHub Actions workflow builds QEMU for Android ARM64, packages the executable, assembles a debug APK, verifies the expected native library entry, and uploads the APK as `pocketvm-debug-apk`.

[Latest Android build](https://github.com/javyoff24/PocketVM/actions/workflows/android-build.yml)

## Storage behavior
Each VM can have one PocketVM-managed `disk.raw` file sized to its configured capacity. The file is sparse where supported by the underlying filesystem; actual physical storage use varies by device and filesystem.

ISO files are selected through Android Storage Access Framework. PocketVM persists read permission and copies the selected ISO into the VM app-private directory as `install.iso`. The original document is not modified. Import checks available storage and keeps a 64 MB reserve.

QCOW2 is not generated yet. A valid QCOW2 image requires QEMU `qemu-img`; a RAW file must not be renamed and presented as QCOW2.

## Runtime and performance notes
Rootless operation does not guarantee hardware acceleration. QEMU TCG software emulation is the initial portability target and can be slow, especially when emulating a different CPU architecture. KVM acceleration is only possible on devices whose kernel exposes a usable `/dev/kvm`. Windows and Android guest support depends on the selected machine model, firmware, image, and device resources.

## Licensing
PocketVM application code is distributed under the MIT License; see [LICENSE](LICENSE).

QEMU is GPL-2.0-licensed software. The PocketVM MIT license does not replace QEMU license or corresponding-source obligations when distributing an APK containing QEMU. Include the applicable QEMU license notices and corresponding modified source with distributed builds.

## Contributing
Issues and pull requests are welcome. Please include device model, Android version, guest architecture, and relevant log output when reporting runtime issues.

---

<p align="center">Built for local computing. <strong>Powered by QEMU.</strong></p>