package com.pocketvm.vm

import android.content.Context
import android.net.Uri
import android.os.StatFs
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Copies a SAF-selected ISO into the VM's private directory so QEMU can open a
 * normal filesystem path. The persisted content URI is still retained for
 * future re-imports; the original document is never modified.
 */
class IsoRepository(private val context: Context) {
    fun importIso(vmId: String, uri: Uri, displayName: String): Result<File> = runCatching {
        require(displayName.endsWith(".iso", ignoreCase = true)) { "Selected file is not an ISO image." }
        val directory = vmDirectory(vmId)
        check(directory.isDirectory) { "VM directory not found." }

        val stat = StatFs(context.filesDir.absolutePath)
        val availableAtStart = stat.availableBytes
        val reserveBytes = 64L * 1024L * 1024L
        check(availableAtStart > reserveBytes) { "Not enough free storage to import this ISO." }

        val temporary = File(directory, "install.iso.tmp")
        val target = File(directory, "install.iso")
        temporary.delete()

        try {
            val input = context.contentResolver.openInputStream(uri)
                ?: error("Could not open the selected ISO document.")
            input.use { source ->
                BufferedInputStream(source).use { bufferedInput ->
                    BufferedOutputStream(FileOutputStream(temporary)).use { output ->
                        val buffer = ByteArray(DEFAULT_BUFFER_SIZE * 4)
                        var copied = 0L
                        while (true) {
                            val count = bufferedInput.read(buffer)
                            if (count < 0) break
                            copied += count
                            check(copied + reserveBytes <= availableAtStart) {
                                "ISO is larger than the available free storage."
                            }
                            output.write(buffer, 0, count)
                        }
                        output.flush()
                        check(copied > 0L) { "The selected ISO file is empty." }
                    }
                }
            }
            try {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: Exception) {
                Files.move(temporary.toPath(), target.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
            target
        } catch (error: Throwable) {
            temporary.delete()
            throw error
        }
    }

    fun deleteImported(vmId: String): Boolean = runCatching {
        val directory = vmDirectory(vmId)
        val target = File(directory, "install.iso")
        val temporary = File(directory, "install.iso.tmp")
        val targetDeleted = !target.exists() || target.delete()
        temporary.delete()
        targetDeleted
    }.getOrDefault(false)

    private fun vmDirectory(vmId: String): File {
        require(vmId.matches(Regex("[a-fA-F0-9-]{36}"))) { "Invalid VM identifier." }
        val root = File(context.filesDir, "virtual-machines")
        val directory = File(root, vmId)
        require(directory.canonicalFile.parentFile == root.canonicalFile) { "Invalid VM path." }
        return directory
    }
}
