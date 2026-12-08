package com.pocketvm.vm

import android.content.Context
import java.io.File
import java.io.RandomAccessFile

/** Creates app-private sparse RAW disk images. QCOW2 requires qemu-img and is not fabricated here. */
class VirtualDiskRepository(context: Context) {
    private val root = File(context.filesDir, "virtual-machines").apply { mkdirs() }

    fun hasDisk(vmId: String): Boolean = runCatching { diskFile(vmId).isFile }.getOrDefault(false)

    @Synchronized
    fun createRawDisk(vm: VirtualMachine): Result<File> = runCatching {
        require(vm.diskGb in 1..512) { "Disk size must be between 1 and 512 GB." }
        val directory = vmDirectory(vm.id)
        check(directory.isDirectory) { "VM configuration directory not found." }
        val target = diskFile(vm.id)
        check(!target.exists()) { "A virtual disk already exists for this VM." }
        val bytes = Math.multiplyExact(vm.diskGb.toLong(), 1024L * 1024L * 1024L)
        try {
            RandomAccessFile(target, "rw").use { file -> file.setLength(bytes) }
            check(target.length() == bytes) { "The disk image size could not be set." }
            target
        } catch (error: Throwable) {
            target.delete()
            throw error
        }
    }

    @Synchronized
    fun deleteDisk(vmId: String): Boolean {
        val file = runCatching { diskFile(vmId) }.getOrNull() ?: return false
        return !file.exists() || file.delete()
    }

    private fun diskFile(vmId: String): File = File(vmDirectory(vmId), "disk.raw")

    private fun vmDirectory(vmId: String): File {
        require(vmId.matches(Regex("[a-fA-F0-9-]{36}"))) { "Invalid VM identifier." }
        val directory = File(root, vmId)
        require(directory.canonicalFile.parentFile == root.canonicalFile) { "Invalid VM path." }
        return directory
    }
}
