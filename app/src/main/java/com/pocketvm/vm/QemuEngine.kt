package com.pocketvm.vm

import android.content.Context
import android.os.Build
import java.io.File

/**
 * Inspects the app-private native-library directory for the bundled QEMU executable.
 *
 * The actual QEMU binary is deliberately not included in this foundation commit.
 * Termux build outputs must not be copied into the APK until their Android linker
 * dependencies have been packaged and verified.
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
                message = "The first PocketVM engine build targets ARM64 Android devices."
            )
        }

        val executable = File(context.applicationInfo.nativeLibraryDir, AARCH64_BINARY)
        val ready = executable.isFile && executable.canExecute()

        return Status(
            hostAbi = abi,
            executablePath = executable.takeIf { ready }?.absolutePath,
            available = ready,
            message = if (ready) {
                "QEMU AArch64 executable is bundled."
            } else {
                "QEMU binary is not packaged in this APK yet."
            }
        )
    }
}
