package com.pocketvm.vm

import java.io.File

/**
 * Builds an argument vector for the Android-hosted QEMU system binary.
 *
 * This deliberately returns arguments rather than a shell command so paths
 * containing spaces or shell metacharacters remain single, safe arguments.
 * It does not start QEMU; a verified executable and display backend are still
 * required before the app can launch a guest.
 */
object QemuCommandBuilder {
    fun build(vm: VirtualMachine, disk: File, iso: File? = null, executable: File? = null): List<String> {
        require(vm.architecture == "aarch64" || vm.architecture == "x86_64") {
            "Unsupported guest architecture: ${vm.architecture}"
        }
        require(vm.ramMb in 256..(1024 * 1024)) { "Invalid guest RAM size." }
        require(vm.cpuCores in 1..256) { "Invalid guest CPU count." }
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
            addAll(listOf("-display", "none", "-serial", "stdio", "-monitor", "none"))
        }
    }
}
