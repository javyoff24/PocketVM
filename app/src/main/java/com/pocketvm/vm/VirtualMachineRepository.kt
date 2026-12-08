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
            File(directory, "vm.json").writeText(vm.toJson().toString(2))
        } catch (error: Throwable) {
            directory.deleteRecursively()
            throw error
        }
        vm
    }

    @Synchronized
    fun delete(id: String): Boolean {
        val directory = File(root, id)
        if (directory.canonicalFile.parentFile != root.canonicalFile) return false
        return directory.deleteRecursively()
    }
}
