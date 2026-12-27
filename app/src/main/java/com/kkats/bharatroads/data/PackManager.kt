package com.kkats.bharatroads.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

data class MapPackInfo(
    val id: String,
    val title: String,
    val regionNote: String,
    val fileName: String,
    val downloadUrl: String,
    val isAvailableNow: Boolean
)

class PackManager(private val context: Context) {

    val packsDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "packs").apply { mkdirs() }

    val catalog = listOf(
        MapPackInfo(
            id = "tn",
            title = "Tamil Nadu (Full Offline)",
            regionNote = "Streets, NH/SH highways, Perambalur, Salem, Erode, Chennai, Coimbatore, Madurai",
            fileName = "tamil-nadu.pmtiles",
            downloadUrl = "https://github.com/kirankishore208-alt/Bharat-Roads/releases/download/packs-tn-v1/tamil-nadu.pmtiles",
            isAvailableNow = true
        ),
        MapPackInfo(
            id = "ka",
            title = "Karnataka",
            regionNote = "Bengaluru, Mysuru, Mangaluru & NH 48/44 corridors â€” Coming next",
            fileName = "karnataka.pmtiles",
            downloadUrl = "",
            isAvailableNow = false
        ),
        MapPackInfo(
            id = "kl",
            title = "Kerala",
            regionNote = "Kochi, Thiruvananthapuram, Kozhikode & Western Ghats â€” Coming next",
            fileName = "kerala.pmtiles",
            downloadUrl = "",
            isAvailableNow = false
        ),
        MapPackInfo(
            id = "all_in",
            title = "All-India Highway Zones",
            regionNote = "North, West, East & Central state packs â€” Expanding state-by-state",
            fileName = "india-zones.pmtiles",
            downloadUrl = "",
            isAvailableNow = false
        )
    )

    fun getLocalPackFile(fileName: String): File = File(packsDir, fileName)

    fun isInstalled(fileName: String): Boolean {
        val f = getLocalPackFile(fileName)
        return f.exists() && f.length() > 1024L * 100L
    }

    fun getInstalledSizeMb(fileName: String): String {
        val f = getLocalPackFile(fileName)
        if (!f.exists()) return ""
        return String.format("%.1f MB", f.length() / (1024.0 * 1024.0))
    }

    fun activeOfflinePmTilesPath(): String? {
        val tn = getLocalPackFile("tamil-nadu.pmtiles")
        return if (tn.exists() && tn.length() > 1024L * 100L) tn.absolutePath else null
    }

    fun deletePack(fileName: String) {
        val f = getLocalPackFile(fileName)
        if (f.exists()) f.delete()
    }

    suspend fun downloadPack(
        pack: MapPackInfo,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        val tempFile = File(packsDir, "${pack.fileName}.part")
        val targetFile = getLocalPackFile(pack.fileName)
        try {
            var currentUrl = pack.downloadUrl
            var conn: HttpURLConnection
            var redirects = 0
            while (true) {
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20000
                    readTimeout = 30000
                    setRequestProperty("User-Agent", "BharatRoads-Android/0.1.0")
                }
                val code = conn.responseCode
                if (code in 300..399 && redirects < 6) {
                    val loc = conn.getHeaderField("Location")
                    conn.disconnect()
                    if (loc.isNullOrBlank()) throw IllegalStateException("Redirect missing location")
                    currentUrl = loc
                    redirects++
                } else {
                    break
                }
            }

            if (conn.responseCode !in 200..299) {
                val code = conn.responseCode
                conn.disconnect()
                throw IllegalStateException("Pack not published yet (HTTP $code). Run the 'Build Tamil Nadu Offline Pack' GitHub Action first.")
            }

            val total = conn.contentLengthLong
            var downloaded = 0L
            conn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        if (total > 0) {
                            onProgress(((downloaded * 100) / total).toInt().coerceIn(0, 100))
                        }
                    }
                }
            }
            conn.disconnect()

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                throw IllegalStateException("Could not save pack file")
            }
            onProgress(100)
            Result.success(targetFile)
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            Result.failure(e)
        }
    }
}