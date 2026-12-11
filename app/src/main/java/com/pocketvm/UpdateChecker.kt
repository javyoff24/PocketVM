package com.pocketvm

import android.content.Context
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

data class AppUpdate(
    val versionName: String,
    val downloadUrl: String,
    val releaseNotes: String
)

object UpdateChecker {
    private const val RELEASE_URL = "https://api.github.com/repos/javyoff24/PocketVM/releases/latest"

    fun check(context: Context): AppUpdate? {
        val connection = (URL(RELEASE_URL).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 10_000
            readTimeout = 10_000
            setRequestProperty("Accept", "application/vnd.github+json")
            setRequestProperty("User-Agent", "PocketVM-Android")
        }

        try {
            val status = connection.responseCode
            if (status == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (status !in 200..299) {
                throw IOException("Update server returned HTTP $status.")
            }

            val payload = connection.inputStream.bufferedReader().use { it.readText() }
            val release = JSONObject(payload)
            val tag = release.optString("tag_name").trim()
            val latestVersion = tag.removePrefix("v").removePrefix("V")
            val currentVersion = context.packageManager
                .getPackageInfo(context.packageName, 0).versionName ?: "0.0.0"

            if (compareVersions(latestVersion, currentVersion) <= 0) return null

            val assets = release.optJSONArray("assets")
                ?: throw IOException("The latest release has no APK asset.")
            var apkUrl: String? = null
            for (index in 0 until assets.length()) {
                val asset = assets.optJSONObject(index) ?: continue
                val name = asset.optString("name")
                if (name.endsWith(".apk", ignoreCase = true)) {
                    apkUrl = asset.optString("browser_download_url").takeIf { it.startsWith("https://") }
                    if (apkUrl != null) break
                }
            }

            return AppUpdate(
                versionName = latestVersion,
                downloadUrl = apkUrl ?: throw IOException("The latest release does not contain a downloadable APK."),
                releaseNotes = release.optString("body")
            )
        } finally {
            connection.disconnect()
        }
    }

    private fun compareVersions(first: String, second: String): Int {
        val firstParts = first.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        val secondParts = second.substringBefore('-').split('.').map { it.toIntOrNull() ?: 0 }
        for (index in 0 until maxOf(firstParts.size, secondParts.size)) {
            val left = firstParts.getOrElse(index) { 0 }
            val right = secondParts.getOrElse(index) { 0 }
            if (left != right) return left.compareTo(right)
        }
        return 0
    }
}
