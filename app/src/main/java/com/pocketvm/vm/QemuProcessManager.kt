package com.pocketvm.vm

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Minimal process lifecycle primitive for a verified Android-compatible QEMU binary.
 *
 * Call start/stop from Dispatchers.IO. This class intentionally does not claim
 * to provide a guest display, Android foreground-service lifetime, or ISO URI
 * conversion; those integrations must be completed before user-facing VM boot.
 */
class QemuProcessManager(private val workingDirectory: File) {
    private val processes = ConcurrentHashMap<String, Process>()

    init {
        check(workingDirectory.exists() || workingDirectory.mkdirs()) {
            "Could not create QEMU working directory."
        }
    }

    @Synchronized
    fun start(
        vm: VirtualMachine,
        executable: File,
        disk: File,
        iso: File? = null
    ): Result<File> = runCatching {
        require(!isRunning(vm.id)) { "This virtual machine is already running." }
        require(executable.isFile && executable.canExecute()) {
            "QEMU executable is not installed or is not executable."
        }
        val logFile = File(workingDirectory, "${vm.id}.log")
        val arguments = QemuCommandBuilder.build(vm, disk, iso, executable)
        val process = ProcessBuilder(arguments)
            .directory(workingDirectory)
            .redirectErrorStream(true)
            .redirectOutput(logFile)
            .start()
        processes[vm.id] = process
        logFile
    }

    fun isRunning(vmId: String): Boolean {
        val process = processes[vmId] ?: return false
        if (process.isAlive) return true
        processes.remove(vmId, process)
        return false
    }

    @Synchronized
    fun stop(vmId: String, timeoutSeconds: Long = 5): Result<Unit> = runCatching {
        require(timeoutSeconds in 1..60) { "Stop timeout must be between 1 and 60 seconds." }
        val process = processes.remove(vmId) ?: return@runCatching
        if (process.isAlive) {
            process.destroy()
            if (!process.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                process.waitFor()
            }
        }
    }

    @Synchronized
    fun stopAll() {
        processes.keys.toList().forEach { stop(it) }
    }
}
