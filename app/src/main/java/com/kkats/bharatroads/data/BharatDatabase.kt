package com.kkats.bharatroads.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.io.File
import kotlin.math.*

data class IndianPlace(
    val id: Long = 0,
    val name: String,
    val aliases: String,
    val district: String,
    val state: String,
    val category: String,
    val lat: Double,
    val lng: Double,
    val localName: String = ""
) {
    val subtitle: String
        get() = if (district.equals(name, ignoreCase = true) || district.isBlank()) state else "$district, $state"
}

data class SavedSpot(
    val slot: String,
    val label: String,
    val subtitle: String,
    val lat: Double,
    val lng: Double
)

class BharatDatabase(private val appContext: Context) : SQLiteOpenHelper(appContext, "bharat_roads.db", null, 3) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS places (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                aliases TEXT NOT NULL,
                district TEXT NOT NULL,
                state TEXT NOT NULL,
                category TEXT NOT NULL,
                lat REAL NOT NULL,
                lng REAL NOT NULL
            )
            """.trimIndent()
        )
        runCatching {
            db.execSQL(
                """
                CREATE VIRTUAL TABLE IF NOT EXISTS places_fts USING fts4(
                    place_id, name, aliases, district, state
                )
                """.trimIndent()
            )
        }
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_spots (
                slot TEXT PRIMARY KEY,
                label TEXT NOT NULL,
                subtitle TEXT NOT NULL,
                lat REAL NOT NULL,
                lng REAL NOT NULL
            )
            """.trimIndent()
        )
        seedDefaultIndianPlaces(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        runCatching { db.execSQL("DROP TABLE IF EXISTS places_fts") }
        db.execSQL("DROP TABLE IF EXISTS places")
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_spots (
                slot TEXT PRIMARY KEY,
                label TEXT NOT NULL,
                subtitle TEXT NOT NULL,
                lat REAL NOT NULL,
                lng REAL NOT NULL
            )
            """.trimIndent()
        )
        onCreate(db)
    }

    private fun seedDefaultIndianPlaces(db: SQLiteDatabase) {
        val seeds = listOf(
            // Perambalur & Local Tamil Nadu landmarks
            IndianPlace(0, "Kurumbalur", "kurumbalur, gac kurumbalur", "Perambalur", "Tamil Nadu", "Town", 11.2465, 78.8072),
            IndianPlace(0, "Perambalur", "perambalur, pblr", "Perambalur", "Tamil Nadu", "District HQ", 11.2342, 78.8807),
            IndianPlace(0, "Visuvakudi Dam", "visuvakudi, visuvakudi dam, visvakudi dam, reservoir", "Perambalur", "Tamil Nadu", "Dam", 11.3396, 78.6852),
            IndianPlace(0, "Ladapuram", "ladapuram", "Perambalur", "Tamil Nadu", "Village", 11.2580, 78.7654),
            IndianPlace(0, "Esanai", "esanai", "Perambalur", "Tamil Nadu", "Village", 11.2812, 78.8142),
            IndianPlace(0, "Aranarai", "aranarai", "Perambalur", "Tamil Nadu", "Village", 11.2248, 78.8672),
            IndianPlace(0, "Koneripalayam", "koneripalayam", "Perambalur", "Tamil Nadu", "Village", 11.2371, 78.8548),
            IndianPlace(0, "Thuraiyur", "thuraiyur", "Tiruchirappalli", "Tamil Nadu", "Town", 11.1489, 78.5955),
            IndianPlace(0, "Ariyalur", "ariyalur", "Ariyalur", "Tamil Nadu", "District HQ", 11.1401, 79.0786),
            IndianPlace(0, "Veppanthattai", "veppanthattai", "Perambalur", "Tamil Nadu", "Town", 11.3375, 78.8130),
            IndianPlace(0, "Padalur", "padalur, nh38", "Perambalur", "Tamil Nadu", "Town", 11.1008, 78.8286),
            IndianPlace(0, "Kolli Hills", "kolli malai, kolli hills, semmedu", "Namakkal", "Tamil Nadu", "Hill Station", 11.2485, 78.3387),
            IndianPlace(0, "Ranjankudi Fort", "ranjankudi, ranjankudi fort", "Perambalur", "Tamil Nadu", "Landmark", 11.3832, 78.9380),
            IndianPlace(0, "Siruvachur Temple", "siruvachur, madura kaliamman temple", "Perambalur", "Tamil Nadu", "Temple", 11.1795, 78.8562),

            // Major Tamil Nadu Cities & Hubs
            IndianPlace(0, "Salem", "salem, selam", "Salem", "Tamil Nadu", "City", 11.6643, 78.1460),
            IndianPlace(0, "Erode", "erode, erod", "Erode", "Tamil Nadu", "City", 11.3410, 77.7172),
            IndianPlace(0, "Tiruchirappalli", "trichy, tiruchy, tiruchirappalli", "Tiruchirappalli", "Tamil Nadu", "City", 10.7905, 78.7047),
            IndianPlace(0, "Chennai", "chennai, madras", "Chennai", "Tamil Nadu", "Metro", 13.0827, 80.2707),
            IndianPlace(0, "Coimbatore", "coimbatore, kovai, cbe", "Coimbatore", "Tamil Nadu", "City", 11.0168, 76.9558),
            IndianPlace(0, "Madurai", "madurai, mdu", "Madurai", "Tamil Nadu", "City", 9.9252, 78.1198),
            IndianPlace(0, "Namakkal", "namakkal", "Namakkal", "Tamil Nadu", "City", 11.2189, 78.1674),
            IndianPlace(0, "Karur", "karur", "Karur", "Tamil Nadu", "City", 10.9601, 78.0766),
            IndianPlace(0, "Attur", "attur, athur", "Salem", "Tamil Nadu", "Town", 11.5946, 78.6006),
            IndianPlace(0, "Ulundurpet", "ulundurpet, ulundurpettai", "Kallakurichi", "Tamil Nadu", "Town", 11.6908, 79.2917),
            IndianPlace(0, "Kallakurichi", "kallakurichi", "Kallakurichi", "Tamil Nadu", "District HQ", 11.7384, 78.9639),
            IndianPlace(0, "Villupuram", "villupuram, viluppuram", "Villupuram", "Tamil Nadu", "City", 11.9401, 79.4861),
            IndianPlace(0, "Tindivanam", "tindivanam", "Villupuram", "Tamil Nadu", "Town", 12.2300, 79.6531),
            IndianPlace(0, "Chengalpattu", "chengalpattu, chengalpet", "Chengalpattu", "Tamil Nadu", "City", 12.6921, 79.9760),
            IndianPlace(0, "Thanjavur", "thanjavur, tanjore", "Thanjavur", "Tamil Nadu", "City", 10.7870, 79.1378),
            IndianPlace(0, "Kumbakonam", "kumbakonam", "Thanjavur", "Tamil Nadu", "Town", 10.9617, 79.3881),
            IndianPlace(0, "Dindigul", "dindigul", "Dindigul", "Tamil Nadu", "City", 10.3673, 77.9803),
            IndianPlace(0, "Tiruppur", "tiruppur, tirupur", "Tiruppur", "Tamil Nadu", "City", 11.1085, 77.3411),
            IndianPlace(0, "Vellore", "vellore", "Vellore", "Tamil Nadu", "City", 12.9165, 79.1325),
            IndianPlace(0, "Hosur", "hosur", "Krishnagiri", "Tamil Nadu", "City", 12.7409, 77.8253),
            IndianPlace(0, "Krishnagiri", "krishnagiri", "Krishnagiri", "Tamil Nadu", "City", 12.5186, 78.2137),
            IndianPlace(0, "Dharmapuri", "dharmapuri", "Dharmapuri", "Tamil Nadu", "City", 12.1211, 78.1582),
            IndianPlace(0, "Tirunelveli", "tirunelveli, nellai", "Tirunelveli", "Tamil Nadu", "City", 8.7139, 77.7567),
            IndianPlace(0, "Thoothukudi", "thoothukudi, tuticorin", "Thoothukudi", "Tamil Nadu", "City", 8.7642, 78.1348),
            IndianPlace(0, "Kanyakumari", "kanyakumari, cape comorin", "Kanyakumari", "Tamil Nadu", "Town", 8.0883, 77.5385),
            IndianPlace(0, "Ooty", "ooty, udhagamandalam", "Nilgiris", "Tamil Nadu", "Hill Station", 11.4102, 76.6950),
            IndianPlace(0, "Kodaikanal", "kodaikanal, kodai", "Dindigul", "Tamil Nadu", "Hill Station", 10.2381, 77.4892),
            IndianPlace(0, "Yercaud", "yercaud", "Salem", "Tamil Nadu", "Hill Station", 11.7753, 78.2093),
            IndianPlace(0, "Puducherry", "puducherry, pondicherry, pondy", "Puducherry", "Puducherry", "City", 11.9416, 79.8083),
            IndianPlace(0, "Cuddalore", "cuddalore", "Cuddalore", "Tamil Nadu", "City", 11.7480, 79.7714),
            IndianPlace(0, "Kanchipuram", "kanchipuram, kanchi", "Kanchipuram", "Tamil Nadu", "City", 12.8342, 79.7036),
            IndianPlace(0, "Rameswaram", "rameswaram, rameshwaram", "Ramanathapuram", "Tamil Nadu", "Town", 9.2876, 79.3129),
            IndianPlace(0, "Mettur Dam", "mettur, mettur dam", "Salem", "Tamil Nadu", "Dam", 11.7863, 77.8007),

            // Major All-India Cities
            IndianPlace(0, "Bengaluru", "bengaluru, bangalore, blr", "Bengaluru", "Karnataka", "Metro", 12.9716, 77.5946),
            IndianPlace(0, "Mysuru", "mysuru, mysore", "Mysuru", "Karnataka", "City", 12.2958, 76.6394),
            IndianPlace(0, "Mangaluru", "mangaluru, mangalore", "Dakshina Kannada", "Karnataka", "City", 12.9141, 74.8560),
            IndianPlace(0, "Kochi", "kochi, cochin, ernakulam", "Ernakulam", "Kerala", "City", 9.9312, 76.2673),
            IndianPlace(0, "Thiruvananthapuram", "thiruvananthapuram, trivandrum, tvm", "Thiruvananthapuram", "Kerala", "City", 8.5241, 76.9366),
            IndianPlace(0, "Kozhikode", "kozhikode, calicut", "Kozhikode", "Kerala", "City", 11.2588, 75.7804),
            IndianPlace(0, "Hyderabad", "hyderabad, hyd, secunderabad", "Hyderabad", "Telangana", "Metro", 17.3850, 78.4867),
            IndianPlace(0, "Vijayawada", "vijayawada, bezawada", "NTR", "Andhra Pradesh", "City", 16.5062, 80.6480),
            IndianPlace(0, "Tirupati", "tirupati, tirumala", "Tirupati", "Andhra Pradesh", "City", 13.6288, 79.4192),
            IndianPlace(0, "Visakhapatnam", "visakhapatnam, vizag", "Visakhapatnam", "Andhra Pradesh", "City", 17.6868, 83.2185),
            IndianPlace(0, "Mumbai", "mumbai, bombay", "Mumbai", "Maharashtra", "Metro", 19.0760, 72.8777),
            IndianPlace(0, "Pune", "pune, poona", "Pune", "Maharashtra", "Metro", 18.5204, 73.8567),
            IndianPlace(0, "Nagpur", "nagpur", "Nagpur", "Maharashtra", "City", 21.1458, 79.0882),
            IndianPlace(0, "Goa", "goa, panaji, panjim", "North Goa", "Goa", "City", 15.4909, 73.8278),
            IndianPlace(0, "Ahmedabad", "ahmedabad, amdavad", "Ahmedabad", "Gujarat", "Metro", 23.0225, 72.5714),
            IndianPlace(0, "Surat", "surat", "Surat", "Gujarat", "City", 21.1702, 72.8311),
            IndianPlace(0, "Jaipur", "jaipur, pink city", "Jaipur", "Rajasthan", "City", 26.9124, 75.7873),
            IndianPlace(0, "New Delhi", "new delhi, delhi, ncr", "New Delhi", "Delhi", "Capital", 28.6139, 77.2090),
            IndianPlace(0, "Agra", "agra, taj mahal", "Agra", "Uttar Pradesh", "City", 27.1767, 78.0081),
            IndianPlace(0, "Lucknow", "lucknow", "Lucknow", "Uttar Pradesh", "City", 26.8467, 80.9462),
            IndianPlace(0, "Varanasi", "varanasi, banaras, kashi", "Varanasi", "Uttar Pradesh", "City", 25.3176, 82.9739),
            IndianPlace(0, "Kolkata", "kolkata, calcutta", "Kolkata", "West Bengal", "Metro", 22.5726, 88.3639),
            IndianPlace(0, "Bhopal", "bhopal", "Bhopal", "Madhya Pradesh", "City", 23.2599, 77.4126),
            IndianPlace(0, "Indore", "indore", "Indore", "Madhya Pradesh", "City", 22.7196, 75.8577),
            IndianPlace(0, "Chandigarh", "chandigarh", "Chandigarh", "Chandigarh", "City", 30.7333, 76.7794),
            IndianPlace(0, "Guwahati", "guwahati", "Kamrup", "Assam", "City", 26.1445, 91.7362),
            IndianPlace(0, "Bhubaneswar", "bhubaneswar", "Khordha", "Odisha", "City", 20.2961, 85.8245),
            IndianPlace(0, "Patna", "patna", "Patna", "Bihar", "City", 25.5941, 85.1376),
            IndianPlace(0, "Srinagar", "srinagar, kashmir", "Srinagar", "Jammu & Kashmir", "City", 34.0837, 74.7973)
        )

        db.beginTransaction()
        try {
            seeds.forEach { p ->
                val cv = ContentValues().apply {
                    put("name", p.name)
                    put("aliases", p.aliases)
                    put("district", p.district)
                    put("state", p.state)
                    put("category", p.category)
                    put("lat", p.lat)
                    put("lng", p.lng)
                }
                val rowId = db.insert("places", null, cv)
                runCatching {
                    db.execSQL(
                        "INSERT INTO places_fts(place_id, name, aliases, district, state) VALUES (?, ?, ?, ?, ?)",
                        arrayOf(rowId, p.name, p.aliases, p.district, p.state)
                    )
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun externalPlacesDbFile(): File {
        val dir = File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "packs")
        return File(dir, "tamil-nadu-places.db")
    }

    fun searchPlaces(rawQuery: String, limit: Int = 10): List<IndianPlace> {
        val cleaned = rawQuery.trim().replace(Regex("[^a-zA-Z0-9\\s]"), " ").trim()
        if (cleaned.isEmpty()) return emptyList()

        val merged = mutableListOf<IndianPlace>()
        val seenKeys = mutableSetOf<String>()

        fun addUnique(p: IndianPlace) {
            val k = "${p.name.lowercase()}_${(p.lat * 100).roundToInt()}_${(p.lng * 100).roundToInt()}"
            if (seenKeys.add(k)) merged.add(p)
        }

        // 1. Search built-in All-India & Perambalur index first
        querySingleDb(readableDatabase, cleaned, limit, hasLocalNameCol = false).forEach(::addUnique)

        // 2. Search full downloaded Tamil Nadu OSM POI database (villages, dams, temples, colleges, petrol)
        val extFile = externalPlacesDbFile()
        if (extFile.exists() && extFile.length() > 16 * 1024) {
            runCatching {
                SQLiteDatabase.openDatabase(extFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { extDb ->
                    querySingleDb(extDb, cleaned, limit, hasLocalNameCol = true).forEach(::addUnique)
                }
            }
        }

        return merged.take(limit)
    }

    private fun querySingleDb(
        db: SQLiteDatabase,
        cleaned: String,
        limit: Int,
        hasLocalNameCol: Boolean
    ): List<IndianPlace> {
        val tokens = cleaned.split(Regex("\\s+")).filter { it.isNotBlank() }
        val ftsExpr = tokens.joinToString(" ") { "$it*" }
        val results = mutableListOf<IndianPlace>()
        val localSelect = if (hasLocalNameCol) ", p.local_name" else ", ''"

        try {
            db.rawQuery(
                """
                SELECT p.id, p.name, p.aliases, p.district, p.state, p.category, p.lat, p.lng $localSelect
                FROM places p
                JOIN places_fts f ON p.id = f.place_id
                WHERE places_fts MATCH ?
                LIMIT ?
                """.trimIndent(),
                arrayOf(ftsExpr, limit.toString())
            ).use { c ->
                while (c.moveToNext()) {
                    results.add(
                        IndianPlace(
                            id = c.getLong(0),
                            name = c.getString(1),
                            aliases = c.getString(2),
                            district = c.getString(3),
                            state = c.getString(4),
                            category = c.getString(5),
                            lat = c.getDouble(6),
                            lng = c.getDouble(7),
                            localName = c.getString(8) ?: ""
                        )
                    )
                }
            }
        } catch (_: Exception) {
            // Fallback to LIKE
        }

        if (results.isEmpty()) {
            val like = "%${cleaned.lowercase()}%"
            val plainLocal = if (hasLocalNameCol) ", local_name" else ", ''"
            runCatching {
                db.rawQuery(
                    """
                    SELECT id, name, aliases, district, state, category, lat, lng $plainLocal
                    FROM places
                    WHERE LOWER(name) LIKE ? OR LOWER(aliases) LIKE ? OR LOWER(district) LIKE ?
                    LIMIT ?
                    """.trimIndent(),
                    arrayOf(like, like, like, limit.toString())
                ).use { c ->
                    while (c.moveToNext()) {
                        results.add(
                            IndianPlace(
                                id = c.getLong(0),
                                name = c.getString(1),
                                aliases = c.getString(2),
                                district = c.getString(3),
                                state = c.getString(4),
                                category = c.getString(5),
                                lat = c.getDouble(6),
                                lng = c.getDouble(7),
                                localName = c.getString(8) ?: ""
                            )
                        )
                    }
                }
            }
        }
        return results
    }

    fun searchNearbyByCategory(
        categoryKeyword: String,
        centerLat: Double,
        centerLng: Double,
        radiusKm: Double = 35.0,
        limit: Int = 12
    ): List<IndianPlace> {
        val extFile = externalPlacesDbFile()
        val found = mutableListOf<IndianPlace>()
        val degDelta = radiusKm / 111.0
        val minLat = centerLat - degDelta
        val maxLat = centerLat + degDelta
        val minLng = centerLng - degDelta
        val maxLng = centerLng + degDelta
        val catLike = "%${categoryKeyword.lowercase()}%"

        if (extFile.exists() && extFile.length() > 16 * 1024) {
            runCatching {
                SQLiteDatabase.openDatabase(extFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY).use { extDb ->
                    extDb.rawQuery(
                        """
                        SELECT id, name, aliases, district, state, category, lat, lng, local_name
                        FROM places
                        WHERE LOWER(category) LIKE ?
                          AND lat BETWEEN ? AND ?
                          AND lng BETWEEN ? AND ?
                        LIMIT 80
                        """.trimIndent(),
                        arrayOf(catLike, minLat.toString(), maxLat.toString(), minLng.toString(), maxLng.toString())
                    ).use { c ->
                        while (c.moveToNext()) {
                            found.add(
                                IndianPlace(
                                    c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                                    c.getString(4), c.getString(5), c.getDouble(6), c.getDouble(7),
                                    c.getString(8) ?: ""
                                )
                            )
                        }
                    }
                }
            }
        }

        if (found.isEmpty()) {
            // Fallback search inside built-in seeds
            readableDatabase.rawQuery(
                "SELECT id, name, aliases, district, state, category, lat, lng FROM places WHERE LOWER(category) LIKE ? OR LOWER(name) LIKE ? LIMIT 25",
                arrayOf(catLike, catLike)
            ).use { c ->
                while (c.moveToNext()) {
                    found.add(
                        IndianPlace(
                            c.getLong(0), c.getString(1), c.getString(2), c.getString(3),
                            c.getString(4), c.getString(5), c.getDouble(6), c.getDouble(7)
                        )
                    )
                }
            }
        }

        return found.sortedBy { p ->
            val dLat = p.lat - centerLat
            val dLng = p.lng - centerLng
            dLat * dLat + dLng * dLng
        }.take(limit)
    }

    fun findBestMatch(name: String): IndianPlace? {
        val exact = name.trim().lowercase()
        if (exact.isEmpty()) return null
        val candidates = searchPlaces(exact, 8)
        return candidates.firstOrNull {
            it.name.equals(exact, ignoreCase = true) ||
                it.aliases.split(",").any { a -> a.trim().equals(exact, ignoreCase = true) }
        } ?: candidates.firstOrNull()
    }

    fun saveSpot(spot: SavedSpot) {
        val cv = ContentValues().apply {
            put("slot", spot.slot)
            put("label", spot.label)
            put("subtitle", spot.subtitle)
            put("lat", spot.lat)
            put("lng", spot.lng)
        }
        writableDatabase.insertWithOnConflict("saved_spots", null, cv, SQLiteDatabase.CONFLICT_REPLACE)
    }

    fun getSpot(slot: String): SavedSpot? {
        readableDatabase.rawQuery(
            "SELECT slot, label, subtitle, lat, lng FROM saved_spots WHERE slot = ?",
            arrayOf(slot)
        ).use { c ->
            if (c.moveToFirst()) {
                return SavedSpot(c.getString(0), c.getString(1), c.getString(2), c.getDouble(3), c.getDouble(4))
            }
        }
        return null
    }

    fun getAllSavedSpots(): List<SavedSpot> {
        val list = mutableListOf<SavedSpot>()
        readableDatabase.rawQuery("SELECT slot, label, subtitle, lat, lng FROM saved_spots ORDER BY slot ASC", null).use { c ->
            while (c.moveToNext()) {
                list.add(SavedSpot(c.getString(0), c.getString(1), c.getString(2), c.getDouble(3), c.getDouble(4)))
            }
        }
        return list
    }

    fun deleteSpot(slot: String) {
        writableDatabase.delete("saved_spots", "slot = ?", arrayOf(slot))
    }
}