package com.kkats.bharatroads.data

import android.content.Context
import com.kkats.bharatroads.service.PackDownloadService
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
    val isAvailableNow: Boolean,
    val placesDbFileName: String? = null,
    val placesDbUrl: String? = null,
    val routingTarFileName: String? = null,
    val routingTarUrl: String? = null,
    val fallbackMapUrl: String? = null
)

class PackManager(private val context: Context) {

    val packsDir: File
        get() = File(context.getExternalFilesDir(null) ?: context.filesDir, "packs").apply { mkdirs() }

    val catalog = listOf(
        MapPackInfo(
            id = "tn",
            title = "Tamil Nadu (Complete Offline Bundle)",
            regionNote = "Offline vector map, full villages/dams/POIs search, and road-snapped offline routing",
            fileName = "tamil-nadu.pmtiles",
            downloadUrl = "https://github.com/kirankishore208-alt/Bharat-Roads/releases/download/packs-tn-v2/tamil-nadu.pmtiles",
            isAvailableNow = true,
            placesDbFileName = "tamil-nadu-places.db",
            placesDbUrl = "https://github.com/kirankishore208-alt/Bharat-Roads/releases/download/packs-tn-v2/tamil-nadu-places.db",
            routingTarFileName = "tamil-nadu-valhalla.tar",
            routingTarUrl = "https://github.com/kirankishore208-alt/Bharat-Roads/releases/download/packs-tn-v2/tamil-nadu-valhalla.tar",
            fallbackMapUrl = "https://github.com/kirankishore208-alt/Bharat-Roads/releases/download/packs-tn-v1/tamil-nadu.pmtiles"
        ),
        MapPackInfo(
            id = "ka",
            title = "Karnataka",
            regionNote = "Bengaluru, Mysuru, Mangaluru & NH 48/44 corridors \u2014 Coming next",
            fileName = "karnataka.pmtiles",
            downloadUrl = "",
            isAvailableNow = false
        ),
        MapPackInfo(
            id = "kl",
            title = "Kerala",
            regionNote = "Kochi, Thiruvananthapuram, Kozhikode & Western Ghats \u2014 Coming next",
            fileName = "kerala.pmtiles",
            downloadUrl = "",
            isAvailableNow = false
        ),
        MapPackInfo(
            id = "all_in",
            title = "All-India Highway Zones",
            regionNote = "North, West, East & Central state packs \u2014 Expanding state-by-state",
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

    fun isFullPlacesDbReady(): Boolean {
        val f = getLocalPackFile("tamil-nadu-places.db")
        return f.exists() && f.length() > 16L * 1024L
    }

    fun isFullOfflineRoutingReady(): Boolean {
        val f = getLocalPackFile("tamil-nadu-valhalla.tar")
        return f.exists() && f.length() > 1024L * 100L
    }

    fun getInstalledSizeMb(fileName: String): String {
        var totalBytes = 0L
        val main = getLocalPackFile(fileName)
        if (main.exists()) totalBytes += main.length()
        if (fileName == "tamil-nadu.pmtiles") {
            val db = getLocalPackFile("tamil-nadu-places.db")
            val tar = getLocalPackFile("tamil-nadu-valhalla.tar")
            if (db.exists()) totalBytes += db.length()
            if (tar.exists()) totalBytes += tar.length()
        }
        if (totalBytes <= 0L) return ""
        return String.format("%.1f MB", totalBytes / (1024.0 * 1024.0))
    }

    fun activeOfflinePmTilesPath(): String? {
        val tn = getLocalPackFile("tamil-nadu.pmtiles")
        return if (tn.exists() && tn.length() > 1024L * 100L) tn.absolutePath else null
    }

    fun activeOfflinePlacesDbPath(): String? {
        val db = getLocalPackFile("tamil-nadu-places.db")
        return if (db.exists() && db.length() > 16L * 1024L) db.absolutePath else null
    }

    fun activeOfflineValhallaTarPath(): String? {
        val tar = getLocalPackFile("tamil-nadu-valhalla.tar")
        return if (tar.exists() && tar.length() > 1024L * 100L) tar.absolutePath else null
    }

    fun deletePack(fileName: String) {
        getLocalPackFile(fileName).takeIf { it.exists() }?.delete()
        if (fileName == "tamil-nadu.pmtiles") {
            getLocalPackFile("tamil-nadu-places.db").takeIf { it.exists() }?.delete()
            getLocalPackFile("tamil-nadu-valhalla.tar").takeIf { it.exists() }?.delete()
        }
    }

    suspend fun downloadPack(
        pack: MapPackInfo,
        onProgress: (Int) -> Unit
    ): Result<File> = withContext(Dispatchers.IO) {
        try {
            PackDownloadService.reportProgress(context, pack.title, "Downloading offline vector map", 2)
            onProgress(2)

            // 1. Download primary vector map (.pmtiles) - 0% to 55%
            val mapTarget = getLocalPackFile(pack.fileName)
            val mapResult = downloadSingleFile(pack.downloadUrl, mapTarget) { p ->
                val scaled = (p * 0.55).toInt().coerceIn(2, 55)
                onProgress(scaled)
                PackDownloadService.reportProgress(context, pack.title, "Vector Map", scaled)
            }
            if (mapResult.isFailure && !pack.fallbackMapUrl.isNullOrBlank()) {
                val fb = downloadSingleFile(pack.fallbackMapUrl, mapTarget) { p ->
                    val scaled = (p * 0.80).toInt().coerceIn(2, 80)
                    onProgress(scaled)
                    PackDownloadService.reportProgress(context, pack.title, "Vector Map (v1)", scaled)
                }
                if (fb.isFailure) {
                    PackDownloadService.cancel(context)
                    return@withContext fb
                }
            } else if (mapResult.isFailure) {
                PackDownloadService.cancel(context)
                return@withContext mapResult
            }

            // 2. Download full local POI database (.db) - 55% to 72%
            if (!pack.placesDbFileName.isNullOrBlank() && !pack.placesDbUrl.isNullOrBlank()) {
                PackDownloadService.reportProgress(context, pack.title, "Downloading villages, dams & POIs", 58)
                downloadSingleFile(pack.placesDbUrl, getLocalPackFile(pack.placesDbFileName)) { p ->
                    val scaled = 55 + (p * 0.17).toInt()
                    onProgress(scaled.coerceIn(55, 72))
                    PackDownloadService.reportProgress(context, pack.title, "Places & POIs Index", scaled)
                }
            }

            // 3. Download offline Valhalla road routing graph (.tar) - 72% to 100%
            if (!pack.routingTarFileName.isNullOrBlank() && !pack.routingTarUrl.isNullOrBlank()) {
                PackDownloadService.reportProgress(context, pack.title, "Downloading offline road routing graph", 74)
                downloadSingleFile(pack.routingTarUrl, getLocalPackFile(pack.routingTarFileName)) { p ->
                    val scaled = 72 + (p * 0.28).toInt()
                    onProgress(scaled.coerceIn(72, 99))
                    PackDownloadService.reportProgress(context, pack.title, "Offline Road Graph", scaled)
                }
            }

            onProgress(100)
            PackDownloadService.reportComplete(context, "${pack.title} Ready", "100% offline map and local search installed.")
            Result.success(mapTarget)
        } catch (e: Exception) {
            PackDownloadService.cancel(context)
            Result.failure(e)
        }
    }

    private fun downloadSingleFile(
        urlStr: String,
        targetFile: File,
        onProgress: (Int) -> Unit
    ): Result<File> {
        val tempFile = File(packsDir, "${targetFile.name}.part")
        return try {
            var currentUrl = urlStr
            var conn: HttpURLConnection
            var redirects = 0
            while (true) {
                conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                    instanceFollowRedirects = false
                    connectTimeout = 20000
                    readTimeout = 35000
                    setRequestProperty("User-Agent", "BharatRoads-Android/0.2.0")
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
                throw IllegalStateException("File unavailable (HTTP $code)")
            }

            val total = conn.contentLengthLong
            var downloaded = 0L
            var lastReported = -1
            conn.inputStream.use { input ->
                FileOutputStream(tempFile).use { output ->
                    val buf = ByteArray(32 * 1024)
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        if (total > 0) {
                            val pct = ((downloaded * 100) / total).toInt().coerceIn(0, 100)
                            if (pct != lastReported && (pct % 2 == 0 || pct == 100)) {
                                lastReported = pct
                                onProgress(pct)
                            }
                        }
                    }
                }
            }
            conn.disconnect()

            if (targetFile.exists()) targetFile.delete()
            if (!tempFile.renameTo(targetFile)) {
                throw IllegalStateException("Could not save ${targetFile.name}")
            }
            onProgress(100)
            Result.success(targetFile)
        } catch (e: Exception) {
            if (tempFile.exists()) tempFile.delete()
            Result.failure(e)
        }
    }
}