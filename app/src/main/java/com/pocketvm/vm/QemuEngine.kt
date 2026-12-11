package com.pocketvm.vm

import android.content.Context
import android.os.Build
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Locates and performs a bounded smoke test of the bundled Android QEMU executable.
 * A successful --version test confirms process startup only; it does not boot a guest.
 */
object QemuEngine {
    private const val AARCH64_BINARY = "libqemu-system-aarch64.so"

    data class Status(
        val hostAbi: String,
        val executablePath: String?,
        val available: Boolean,
        val message: String
    )

    fun inspect(context: Context): Status {
        val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
        if (abi != "arm64-v8a") {
            return Status(
                hostAbi = abi,
                executablePath = null,
                available = false,
                message = "The bundled QEMU engine currently targets ARM64 Android devices."
            )
        }

        val executable = File(context.applicationInfo.nativeLibraryDir, AARCH64_BINARY)
        val ready = executable.isFile && executable.canExecute()
        return Status(
            hostAbi = abi,
            executablePath = executable.takeIf { ready }?.absolutePath,
            available = ready,
            message = if (ready) {
                "QEMU executable is present. Run the startup test to verify Android can launch it."
            } else {
                "QEMU executable is missing or does not have execute permission."
            }
        )
    }

    /**
     * Runs QEMU --version with a strict timeout and captures stdout/stderr.
     * Must be called from a background thread (for example Dispatchers.IO).
     */
    fun runVersion(context: Context, timeoutSeconds: Long = 10): Result<String> = runCatching {
        require(timeoutSeconds in 1..30) { "QEMU test timeout must be between 1 and 30 seconds." }
        val status = inspect(context)
        check(status.available && status.executablePath != null) { status.message }

        val executable = File(status.executablePath)
        val outputFile = File.createTempFile("pocketvm-qemu-version-", ".log", context.cacheDir)
        var process: Process? = null
        try {
            val launchedProcess = ProcessBuilder(executable.absolutePath, "--version")
                .directory(context.filesDir)
                .redirectErrorStream(true)
                .redirectOutput(outputFile)
                .start()
            process = launchedProcess

            if (!launchedProcess.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                launchedProcess.destroyForcibly()
                launchedProcess.waitFor()
                throw IllegalStateException("QEMU --version timed out after $timeoutSeconds seconds.")
            }

            val output = outputFile.readText().trim()
            check(launchedProcess.exitValue() == 0) {
                buildString {
                    append("QEMU exited with code " + launchedProcess.exitValue() + ".")
                    if (output.isNotBlank()) append("\n").append(output)
                }
            }
            check(output.isNotBlank()) { "QEMU started but returned no version information." }
            output
        } finally {
            if (process?.isAlive == true) process.destroyForcibly()
            outputFile.delete()
        }
    }
}
