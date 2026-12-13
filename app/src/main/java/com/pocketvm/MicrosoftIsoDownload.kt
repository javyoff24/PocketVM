package com.pocketvm

import android.content.Context
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.UUID

/** Resolves a short-lived ISO URL through Microsoft's public download endpoints. */
object MicrosoftIsoDownload {
    private const val USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/131.0 Safari/537.36"
    private const val PAGE = "https://www.microsoft.com/en-us/software-download/windows10ISO"
    private const val API = "https://www.microsoft.com/en-us/api/controls/contentinclude/html"

    fun downloadEnglishX64(context: Context, onProgress: (Long, Long) -> Unit): File {
        val session = UUID.randomUUID().toString()
        request("https://vlscppe.microsoft.com/fp/tags?org_id=y6jn8c31&session_id=$session", "GET").disconnect()

        val skuUrl = "$API?pageId=a8f8f489-4c7f-463a-9ca6-5cff94d8d041" +
            "&host=www.microsoft.com&segments=software-download,Windows10ISO" +
            "&query=&action=getskuinformationbyproductedition&sessionId=$session" +
            "&productEditionId=1626&sdVersion=2"
        val skuHtml = request(skuUrl, "GET").useText()
        val normalizedSkuHtml = skuHtml.replace("&quot;", "\"").replace("&amp;", "&")
        val skuId = Regex("""(?is)"id"\s*:\s*"?(\d+)"?.*?"language"\s*:\s*"English""")
            .find(normalizedSkuHtml)?.groupValues?.get(1)
            ?: throw IllegalStateException("Microsoft English language SKU was not returned.")

        val linksUrl = "$API?pageId=cfa9e580-a81e-4a4b-a846-7b21bf4e2e5b" +
            "&host=www.microsoft.com&segments=software-download,Windows10ISO" +
            "&query=&action=GetProductDownloadLinksBySku&sessionId=$session" +
            "&skuId=$skuId&language=English&sdVersion=2"
        val linksHtml = request(linksUrl, "POST", PAGE).useText()
        val decoded = linksHtml.replace("&amp;", "&").replace("&quot;", "\"")
        val isoPattern = Regex("""https://[^\s"'<>]+\.iso[^\s"'<>]*""", RegexOption.IGNORE_CASE)
        val isoUrl = isoPattern.findAll(decoded).map { it.value.trimEnd(',', ';', ')') }
            .firstOrNull { it.contains("software.download", ignoreCase = true) }
            ?: throw IllegalStateException(
                if (linksHtml.contains("Sentinel", true) || linksHtml.contains("rejected", true))
                    "Microsoft vaqtincha avtomatik so'rovni rad etdi. Keyinroq qayta urinib ko'ring."
                else "Microsoft ISO yuklash havolasini qaytarmadi."
            )

        val destination = File(context.filesDir, "images/windows10.iso")
        destination.parentFile?.mkdirs()
        val partial = File(destination.parentFile, "windows10.iso.part")
        val connection = URL(isoUrl).openConnection() as HttpURLConnection
        connection.connectTimeout = 30_000
        connection.readTimeout = 60_000
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "*/*")
        connection.connect()
        val code = connection.responseCode
        if (code !in 200..299) {
            connection.disconnect()
            throw IllegalStateException("Microsoft CDN HTTP $code javobini qaytardi.")
        }
        val total = connection.contentLengthLong
        try {
            connection.inputStream.use { input ->
                FileOutputStream(partial).use { output ->
                    val buffer = ByteArray(1024 * 1024)
                    var received = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        output.write(buffer, 0, count)
                        received += count
                        onProgress(received, total)
                    }
                    output.fd.sync()
                }
            }
            if (partial.length() < 1_000_000_000L) {
                throw IllegalStateException("Yuklangan fayl ISO hajmiga mos kelmaydi (" + partial.length() + " bayt).")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            partial.inputStream().buffered().use { input ->
                val hashBuffer = ByteArray(1024 * 1024)
                while (true) {
                    val count = input.read(hashBuffer)
                    if (count < 0) break
                    digest.update(hashBuffer, 0, count)
                }
            }
            val sha256 = digest.digest().joinToString("") { "%02X".format(it) }
            val officialSha256 = "A6F470CA6D331EB353B815C043E327A347F594F37FF525F17764738FE812852E"
            if (!sha256.equals(officialSha256, ignoreCase = true)) {
                partial.delete()
                throw IllegalStateException("ISO SHA-256 tekshiruvidan o'tmadi. Fayl xavfsizlik uchun o'chirildi.")
            }
            if (destination.exists()) destination.delete()
            if (!partial.renameTo(destination)) {
                partial.copyTo(destination, overwrite = true)
                partial.delete()
            }
            return destination
        } finally {
            connection.disconnect()
        }
    }

    private fun request(url: String, method: String, referer: String? = null): HttpURLConnection {
        val connection = URL(url).openConnection() as HttpURLConnection
        connection.requestMethod = method
        connection.connectTimeout = 20_000
        connection.readTimeout = 30_000
        connection.setRequestProperty("User-Agent", USER_AGENT)
        connection.setRequestProperty("Accept", "*/*")
        if (referer != null) {
            connection.setRequestProperty("Referer", referer)
            connection.doOutput = true
            connection.outputStream.use { }
        }
        val code = connection.responseCode
        if (code !in 200..299) {
            connection.disconnect()
            throw IllegalStateException("Microsoft download API HTTP " + code + ". Microsoft so'rovni blokladi.")
        }
        return connection
    }

    private fun HttpURLConnection.useText(): String = try {
        inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
    } finally {
        disconnect()
    }
}
