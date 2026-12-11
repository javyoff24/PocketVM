package com.pocketvm.vm

import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

/**
 * Manages QEMU processes and their private loopback-only VNC endpoints.
 * Call start/stop from Dispatchers.IO.
 */
class QemuProcessManager(private val workingDirectory: File) {
    data class StartedVm(val logFile: File, val vncPort: Int)

    private data class ManagedProcess(val process: Process, val vncPort: Int)
    private val processes = ConcurrentHashMap<String, ManagedProcess>()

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
    ): Result<StartedVm> = runCatching {
        require(!isRunning(vm.id)) { "This virtual machine is already running." }
        require(executable.isFile && executable.canExecute()) {
            "QEMU executable is not installed or is not executable."
        }
        val display = allocateVncDisplay()
        val port = VNC_BASE_PORT + display
        val logFile = File(workingDirectory, "${vm.id}.log")
        val arguments = QemuCommandBuilder.build(vm, disk, iso, executable, display)
        val process = ProcessBuilder(arguments)
            .directory(workingDirectory)
            .redirectErrorStream(true)
            .redirectOutput(logFile)
            .start()
        processes[vm.id] = ManagedProcess(process, port)
        StartedVm(logFile, port)
    }

    fun vncPort(vmId: String): Int? = processes[vmId]?.vncPort

    private fun allocateVncDisplay(): Int {
        for (display in 0..99) {
            val port = VNC_BASE_PORT + display
            val alreadyAssigned = processes.values.any { it.vncPort == port && it.process.isAlive }
            if (alreadyAssigned) continue
            val available = runCatching {
                ServerSocket(port, 1, InetAddress.getByName("127.0.0.1")).use { true }
            }.getOrDefault(false)
            if (available) return display
        }
        error("No free local VNC display port is available (5900–5999).")
    }

    fun isRunning(vmId: String): Boolean {
        val managed = processes[vmId] ?: return false
        if (managed.process.isAlive) return true
        processes.remove(vmId, managed)
        return false
    }

    @Synchronized
    fun stop(vmId: String, timeoutSeconds: Long = 5): Result<Unit> = runCatching {
        require(timeoutSeconds in 1..60) { "Stop timeout must be between 1 and 60 seconds." }
        val managed = processes.remove(vmId) ?: return@runCatching
        val process = managed.process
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

    companion object {
        private const val VNC_BASE_PORT = 5900
    }
}
