# PocketVM — Windows 10 Edition

PocketVM is a rootless Android virtual-machine app targeting **real Windows 10 x64** on ARM64 Android phones.

## Current verification status

- Android app source and Compose UI compile successfully in GitHub Actions.
- The app includes ISO import, RAM selection, sparse RAW disk creation, a foreground QEMU service, an in-app VNC/RFB display client, touch mouse input, and an on-screen text keyboard.
- GitHub Actions successfully compiled both QEMU guest targets for the Android ARM64 host, passed the Android ELF packaging gate, bundled PC BIOS firmware, and produced a Windows x64 APK containing `libqemu-system-x86_64.so`.
- The latest engine workflow also caches its debug signing key so future CI APK builds can update the same test installation.
- **Windows installation and real-device boot have not yet been confirmed.** CI verifies the build and APK contents, not a successful Windows boot on the phone.

## Architecture

- **Host:** Android ARM64 / arm64-v8a, no root.
- **Guest:** Windows 10 x64 / x86_64.
- **Emulator:** QEMU system emulation using TCG software CPU emulation.
- **Machine:** Q35, AHCI virtual disk/CD-ROM, standard VGA.
- **Network:** QEMU user-mode networking (SLIRP) with an emulated Intel E1000 adapter.
- **Display:** QEMU VNC bound to `127.0.0.1`, rendered inside PocketVM.
- **Input:** touch-to-mouse, long-press right click, and on-screen text/key controls.
- **Storage:** Windows ISO and sparse RAW disk in app-private storage.
- **Lifecycle:** Android foreground service and partial wake lock while the VM runs.

## Build the full Windows-enabled APK

Use the **PocketVM Windows x64 Engine** workflow in GitHub Actions. It builds the pinned Android ARM64 dependencies, configures and compiles QEMU for both guest targets, validates/stages the Android executable, packages QEMU PC BIOS firmware, and assembles the APK.

The ordinary **PocketVM Android Build** workflow checks the Android app code only. Its APK does not contain the QEMU engine unless the engine workflow has built and staged it.

## Windows installation

1. Obtain a Windows 10 x64 ISO from Microsoft and use a valid Windows license.
2. Open PocketVM and import the ISO.
3. Create the virtual disk.
4. Start the VM to boot the installer.
5. Complete Windows Setup inside the VNC desktop.
6. After Windows is installed, enable **Windows o'rnatilgan** to boot from the virtual disk without attaching the installer ISO.

The VM disk is sparse: its configured capacity is not necessarily allocated immediately, but host storage usage grows as Windows writes data.

## Device expectations and limitations

Windows x64 on an ARM64 phone requires CPU emulation. It is substantially slower than native Windows or hardware-accelerated virtualization, and some Windows programs, drivers, or games may not work. Performance depends on CPU, cooling, available memory, and storage. Keep Android background apps closed and leave enough free storage. The app does not provide GPU passthrough or KVM acceleration.

A successful CI build still needs real-device validation: executable startup, firmware lookup, VNC connection, Windows installer boot, network access, disk persistence, and reboot-to-disk.

## Build the Android UI separately

Requirements: Android SDK 36 and JDK 17.

```sh
gradle --no-daemon :app:assembleDebug
```

## QEMU engine details

See [engine/qemu/README.md](engine/qemu/README.md) for pinned dependencies, Android/Bionic compatibility work, build commands, and licensing obligations.

## License

PocketVM application code is MIT. QEMU and its dependencies retain their respective upstream licenses. Any distributed QEMU binary must be accompanied by the corresponding source code and required notices.
