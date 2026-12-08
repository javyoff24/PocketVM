package com.pocketvm.vm

import org.json.JSONObject
import java.util.UUID

data class VirtualMachine(
    val id: String,
    val name: String,
    val guestOs: String,
    val architecture: String,
    val ramMb: Int,
    val cpuCores: Int,
    val diskGb: Int,
    val createdAt: Long,
    val isoUri: String? = null,
    val isoName: String? = null,
    val isoLocalPath: String? = null
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name).put("guestOs", guestOs)
        .put("architecture", architecture).put("ramMb", ramMb)
        .put("cpuCores", cpuCores).put("diskGb", diskGb)
        .put("createdAt", createdAt).put("isoUri", isoUri).put("isoName", isoName).put("isoLocalPath", isoLocalPath)

    companion object {
        fun new(name: String, guestOs: String, architecture: String, ramMb: Int, cpuCores: Int, diskGb: Int) =
            VirtualMachine(UUID.randomUUID().toString(), name, guestOs, architecture, ramMb, cpuCores, diskGb, System.currentTimeMillis())

        fun fromJson(json: JSONObject) = VirtualMachine(
            id = json.getString("id"), name = json.getString("name"),
            guestOs = json.getString("guestOs"), architecture = json.getString("architecture"),
            ramMb = json.getInt("ramMb"), cpuCores = json.getInt("cpuCores"),
            diskGb = json.getInt("diskGb"), createdAt = json.optLong("createdAt", 0L),
            isoUri = json.optString("isoUri").takeIf { it.isNotBlank() && it != "null" },
            isoName = json.optString("isoName").takeIf { it.isNotBlank() && it != "null" },
            isoLocalPath = json.optString("isoLocalPath").takeIf { it.isNotBlank() && it != "null" }
        )
    }
}
