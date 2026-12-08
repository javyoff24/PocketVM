# PocketVM

PocketVM is an open-source Android virtual machine manager. The long-term goal is to run guest operating systems locally on Android without requiring root access or a paid cloud service.

> **Early development:** Part 1 establishes the native Android application foundation. The QEMU engine is not included yet, so VM creation and guest OS booting are not functional in this initial version.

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
- QEMU (planned; not yet integrated)

## Requirements

- Android Studio
- JDK 17
- Android SDK Platform 36
- Gradle 8.13 or compatible wrapper

Open the project in Android Studio and allow Gradle sync to complete. Run the `:app` configuration on an Android device or emulator.

## Current status

| Component | Status |
|---|---|
| Android app foundation | In progress |
| Dashboard UI | Initial |
| VM lifecycle | Planned |
| QEMU engine | Build script and Android availability probe added; APK binary pending |
| Virtual disks / ISO manager | Planned |
| Guest display and input | Planned |
| Networking | Planned |

## Important limitations

Rootless operation does not guarantee hardware acceleration. QEMU TCG software emulation is the initial portability target and can be slow, especially when emulating a different CPU architecture. Windows and Android guest support will depend on the selected machine model, firmware, image, and device resources.

## License

PocketVM is distributed under the MIT License. See [LICENSE](LICENSE).
