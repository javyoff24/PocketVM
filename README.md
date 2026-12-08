# PocketVM

PocketVM is an open-source Android virtual machine manager. The long-term goal is to run guest operating systems locally on Android without requiring root access or a paid cloud service.

> **Early development:** Part 3 adds persistent VM configuration management. The QEMU executable is not bundled in the APK yet, so guest OS booting is not available in the app.

## Project goals

- Manage virtual machine configurations on-device
- Run supported guest operating systems through a locally bundled QEMU engine
- Support virtual disks and installation media
- Provide a touch-friendly display, keyboard, and console
- Keep VM files under user-controlled app storage
- Work without root; acceleration depends on device and kernel capabilities

## Technology

- Kotlin
- Jetpack Compose and Material 3
- Android Gradle Plugin
- QEMU 11.1.4 source build path for ARM64 Termux (experimental; APK integration pending)

## Requirements

- Android Studio
- JDK 17
- Android SDK Platform 36
- Gradle 8.13 or compatible wrapper

Open the project in Android Studio and allow Gradle sync to complete. Run the `:app` configuration on an Android device or emulator. A GitHub Actions workflow is included to assemble a debug APK on pushes and pull requests.

## Current status

| Component | Status |
|---|---|
| Android app foundation | Initial Compose app and dashboard |
| Dashboard UI | VM list and creation flow |
| VM configuration | Create, persist, list, and delete JSON configurations |
| VM lifecycle | Configuration management added; QEMU process start/stop pending |
| QEMU engine | Experimental Termux build script and Android binary probe; APK binary pending |
| Virtual disks / ISO manager | Planned for Part 4 |
| Guest display and input | Planned |
| Networking | Planned |

## VM configuration behavior

VM definitions are stored as JSON files in the app-private `files/virtual-machines/<id>/` directory. Creating a VM does not yet allocate a virtual disk or download an operating-system image. The Start action reports engine availability and does not simulate a successful boot.

## Important limitations

Rootless operation does not guarantee hardware acceleration. QEMU TCG software emulation is the initial portability target and can be slow, especially when emulating a different CPU architecture. Windows and Android guest support will depend on the selected machine model, firmware, image, and device resources.

## License

PocketVM is distributed under the MIT License. See [LICENSE](LICENSE).
