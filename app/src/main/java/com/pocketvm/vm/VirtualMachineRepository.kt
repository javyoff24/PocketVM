package com.pocketvm.vm

import android.content.Context
import org.json.JSONObject
import java.io.File

/** Stores each VM definition as a JSON file in app-private storage. */
class VirtualMachineRepository(context: Context) {
    private val root = File(context.filesDir, "virtual-machines").apply { mkdirs() }

    @Synchronized
    fun list(): List<VirtualMachine> = root.listFiles()
        ?.asSequence()
        ?.filter { it.isDirectory }
        ?.mapNotNull { directory ->
            runCatching {
                val config = File(directory, "vm.json")
                if (!config.isFile) null else VirtualMachine.fromJson(JSONObject(config.readText()))
            }.getOrNull()
        }
        ?.sortedByDescending { it.createdAt }
        ?.toList()
        ?: emptyList()

    @Synchronized
    fun create(vm: VirtualMachine): Result<VirtualMachine> = runCatching {
        require(vm.name.isNotBlank()) { "VM name cannot be empty." }
        val directory = File(root, vm.id)
        check(directory.mkdirs()) { "Could not create the VM directory." }
        try {
            writeConfig(directory, vm)
        } catch (error: Throwable) {
            directory.deleteRecursively()
            throw error
        }
        vm
    }

    @Synchronized
    fun attachIso(id: String, uri: String, displayName: String, localPath: String): Result<VirtualMachine> = update(id) {
        it.copy(isoUri = uri, isoName = displayName, isoLocalPath = localPath)
    }

    @Synchronized
    fun detachIso(id: String): Result<VirtualMachine> = update(id) {
        it.copy(isoUri = null, isoName = null, isoLocalPath = null)
    }

    private fun update(id: String, transform: (VirtualMachine) -> VirtualMachine): Result<VirtualMachine> = runCatching {
        val directory = vmDirectory(id)
        val config = File(directory, "vm.json")
        check(config.isFile) { "VM configuration not found." }
        val updated = transform(VirtualMachine.fromJson(JSONObject(config.readText())))
        writeConfig(directory, updated)
        updated
    }

    private fun writeConfig(directory: File, vm: VirtualMachine) {
        val target = File(directory, "vm.json")
        val temporary = File(directory, "vm.json.tmp")
        temporary.writeText(vm.toJson().toString(2))
        if (!temporary.renameTo(target)) {
            target.writeText(temporary.readText())
            temporary.delete()
        }
    }

    private fun vmDirectory(id: String): File {
        require(id.matches(Regex("[a-fA-F0-9-]{36}"))) { "Invalid VM identifier." }
        val directory = File(root, id)
        require(directory.canonicalFile.parentFile == root.canonicalFile) { "Invalid VM path." }
        return directory
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val directory = runCatching { vmDirectory(id) }.getOrNull() ?: return false
        return directory.deleteRecursively()
    }
}
