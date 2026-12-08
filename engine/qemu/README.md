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

**Important:** a successful Termux build is not yet an APK integration. Termux binaries may depend on Termux-specific shared libraries and linker paths. Do not copy them into the APK blindly. The next integration task is to package the executable and every required dependency for the Android app sandbox, then verify execution on-device.

## Build targets

- `qemu-system-aarch64`
- `qemu-system-x86_64`
- `qemu-img`

The script pins the upstream QEMU release and verifies its SHA-256 before extracting it.

## Licensing

QEMU is licensed under GPL-2.0. If PocketVM distributes a QEMU binary, it must also provide the corresponding source code, license notices, and any required build modifications. See the upstream QEMU project for full terms.
