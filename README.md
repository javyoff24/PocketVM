# PocketVM

PocketVM is an open-source Android virtual machine manager. The long-term goal is to run guest operating systems locally on Android without requiring root access or a paid cloud service.

> **Early development:** Local sparse RAW disks, ISO import, a QEMU argument builder, a process manager, and a foreground-service host are present. No verified QEMU executable is bundled in the APK, the dashboard Start action now requests the foreground service, and guest display/input are not implemented. Guest OS booting is not available yet.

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
- Android Storage Access Framework for ISO selection
- QEMU 11.1.4 source build path for ARM64 Termux (experimental; APK integration pending)\n- Kotlin QEMU argument builder, process manager, and Android special-use foreground-service host (engine binary/display integration pending)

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
| Virtual disks | Create sparse RAW disk image in app-private storage |
| ISO management | Select, copy into app-private VM storage, change, and detach an ISO document |
| QCOW2 | Pending QEMU `qemu-img` integration; not falsely labeled as supported |
| VM lifecycle | Dashboard Start action requests foreground service; actual launch is gated by missing QEMU binary and disk prerequisites |
| QEMU engine | Experimental Termux build script, Android binary probe, command builder, process manager, and foreground-service host; no verified APK binary yet |
| Guest display and input | Planned |
| Networking | Planned |

## Storage behavior

Each VM can have one PocketVM-managed `disk.raw` file sized to the configured capacity. The file is sparse where supported by the underlying filesystem; actual physical storage consumption can vary by device and filesystem. Deleting a VM removes its managed disk file.

ISO files are selected using Android's Storage Access Framework. PocketVM persists read permission and copies the selected ISO into the VM's app-private directory as `install.iso`, so a future QEMU process can open a normal filesystem path. The original document is not modified. Import checks available storage and keeps a 64 MB reserve; detaching an ISO removes the imported copy and releases the persisted read permission.

QCOW2 is not generated yet. A valid QCOW2 image requires QEMU's `qemu-img`; a RAW file must not be renamed and presented as QCOW2.

## Important limitations

Rootless operation does not guarantee hardware acceleration. QEMU TCG software emulation is the initial portability target and can be slow, especially when emulating a different CPU architecture. Windows and Android guest support will depend on the selected machine model, firmware, image, and device resources.

## License

PocketVM is distributed under the MIT License. See [LICENSE](LICENSE).
