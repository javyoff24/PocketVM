# PocketVM — Windows 10 Edition

PocketVM is a rootless Android virtual-machine manager. The development target is **Windows 10 x64** running under QEMU TCG on Android ARM64.

## Current status — work in progress

The Android app now has a Windows VM setup screen, ISO import into app-private storage, configurable RAM, and sparse RAW virtual-disk creation. The QEMU Android/Bionic port is experimental. Existing CI work validates selected dependency and configure stages, but does **not** prove a complete x86_64 guest-capable QEMU executable or a successful Windows boot.

The Start button intentionally reports the missing engine instead of pretending Windows has booted.

## Target architecture

- Android host: ARM64 / arm64-v8a, rootless.
- Guest: Windows 10 x64 (x86_64).
- Emulator: QEMU system emulation with TCG. Do not assume KVM or GPU passthrough.
- Storage: app-private ISO and sparse RAW virtual disk.
- Networking: QEMU user-mode networking (SLIRP), after the Android QEMU build includes and passes runtime tests.
- Display/input: in-app framebuffer/VNC and touch-to-mouse/keyboard integration remain to be implemented and tested.

## Device expectations

x86_64 Windows on an ARM64 phone uses CPU emulation and can be very slow. Performance depends on the phone's CPU, cooling, available RAM, storage, and QEMU build. A sparse disk has a virtual capacity; actual host storage grows as data is written. Keep sufficient free storage. Obtain installation media from Microsoft and use a valid Windows license.

## Build Android app

Requirements: Android SDK 36 and JDK 17.

```sh
gradle --no-daemon :app:assembleDebug
```

## QEMU engine

See [engine/qemu/README.md](engine/qemu/README.md). A QEMU binary must be compiled for Android/Bionic (ARM64 host) with the **x86_64-softmmu guest target** enabled. An AArch64 guest target alone cannot boot the x64 Windows installer.

## License

PocketVM application code is MIT. QEMU and its dependencies retain their respective upstream licenses. Any distributed QEMU binary must be accompanied by the corresponding source and required notices.
