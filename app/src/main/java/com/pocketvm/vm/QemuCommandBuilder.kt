package com.pocketvm.vm

import java.io.File

/**
 * Builds an argument vector for the Android-hosted QEMU system binary.
 *
 * The VNC server is bound to IPv4 loopback only. PocketVM's in-app viewer will
 * connect locally; the guest display is never exposed to the device network.
 */
object QemuCommandBuilder {
    fun build(
        vm: VirtualMachine,
        disk: File,
        iso: File? = null,
        executable: File? = null,
        vncDisplay: Int = 0
    ): List<String> {
        require(vm.architecture == "aarch64" || vm.architecture == "x86_64") {
            "Unsupported guest architecture: ${vm.architecture}"
        }
        require(vm.ramMb in 256..(1024 * 1024)) { "Invalid guest RAM size." }
        require(vm.cpuCores in 1..256) { "Invalid guest CPU count." }
        require(vncDisplay in 0..99) { "VNC display number must be between 0 and 99." }
        require(disk.isFile && disk.canRead()) { "Virtual disk is missing or unreadable." }
        if (iso != null) require(iso.isFile && iso.canRead()) { "ISO is missing or unreadable." }

        val binaryName = when (vm.architecture) {
            "aarch64" -> "qemu-system-aarch64"
            else -> "qemu-system-x86_64"
        }
        if (executable != null) {
            require(executable.isFile && executable.canExecute()) {
                "QEMU executable is missing or not executable."
            }
        }
        val binary = executable?.absolutePath ?: binaryName

        return buildList {
            add(binary)
            if (vm.architecture == "aarch64") {
                addAll(listOf("-machine", "virt", "-cpu", "max"))
            } else {
                addAll(listOf("-machine", "q35", "-cpu", "qemu64"))
            }
            addAll(listOf("-accel", "tcg,thread=multi"))
            addAll(listOf("-m", vm.ramMb.toString()))
            addAll(listOf("-smp", vm.cpuCores.toString()))
            addAll(listOf("-drive", "file=${disk.absolutePath},format=raw,if=virtio"))
            if (iso != null) {
                addAll(listOf("-drive", "file=${iso.absolutePath},media=cdrom,format=raw,readonly=on"))
                addAll(listOf("-boot", "order=d"))
            }
            addAll(
                listOf(
                    "-display", "none",
                    "-vnc", "127.0.0.1:$vncDisplay",
                    "-serial", "stdio",
                    "-monitor", "none"
                )
            )
        }
    }
}
