package com.kkats.bharatroads.engine

import com.kkats.bharatroads.data.BharatDatabase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import kotlin.math.*

enum class VehicleProfile(
    val label: String,
    val avgHighwayKmh: Double,
    val avgRegionalKmh: Double,
    val valhallaCosting: String
) {
    CAR("Car", 64.0, 48.0, "auto"),
    BIKE("Two-Wheeler", 52.0, 44.0, "motorcycle"),
    HEAVY("Heavy Vehicle", 46.0, 36.0, "truck")
}

data class RouteStep(
    val instruction: String,
    val roadName: String,
    val distanceKm: Double,
    val durationSec: Int,
    val maneuverType: Int = 0
)

data class RoutePlan(
    val originName: String,
    val destName: String,
    val originLat: Double,
    val originLng: Double,
    val destLat: Double,
    val destLng: Double,
    val distanceKm: Double,
    val durationMinutes: Int,
    val highwayName: String,
    val vehicle: VehicleProfile,
    val avoidTolls: Boolean,
    val waypoints: List<Pair<Double, Double>>,
    val note: String,
    val steps: List<RouteStep> = emptyList(),
    val isRoadSnapped: Boolean = false,
    val engineSource: String = "Offline Estimate"
) {
    fun formattedDuration(): String {
        val hrs = durationMinutes / 60
        val mins = durationMinutes % 60
        return when {
            hrs == 0 -> "$mins min"
            mins == 0 -> "$hrs h"
            else -> "$hrs h $mins min"
        }
    }

    fun formattedDistance(): String =
        if (distanceKm >= 100.0) "${distanceKm.roundToInt()} km" else String.format("%.1f km", distanceKm)

    fun firstInstruction(): String =
        steps.firstOrNull()?.instruction ?: "Head toward $destName via $highwayName"

    fun toGeoJsonLine(): String {
        val sb = StringBuilder(waypoints.size * 24 + 128)
        sb.append("{\"type\":\"FeatureCollection\",\"features\":[{\"type\":\"Feature\",\"properties\":{},\"geometry\":{\"type\":\"LineString\",\"coordinates\":[")
        waypoints.forEachIndexed { idx, (lat, lng) ->
            if (idx > 0) sb.append(',')
            sb.append('[').append(lng).append(',').append(lat).append(']')
        }
        sb.append("]}}]}")
        return sb.toString()
    }
}

data class AiMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val route: RoutePlan? = null
)

class BharatAiRouter(private val db: BharatDatabase) {

    @Volatile
    var lastRoutingDiagnostic: String = ""

    suspend fun parseAndComputeRoad(
        query: String,
        currentLat: Double?,
        currentLng: Double?,
        defaultVehicle: VehicleProfile,
        defaultAvoidTolls: Boolean,
        valhallaTarPath: String? = null,
        cacheDir: File? = null
    ): Pair<String, RoutePlan?> = withContext(Dispatchers.IO) {
        val parsed = parseQueryIntent(query, currentLat, currentLng, defaultVehicle, defaultAvoidTolls)
            ?: return@withContext ("Try asking \"From Salem to Erode\", \"Kurumbalur to Visuvakudi Dam\", or \"Perambalur to Chennai by bike\".") to null

        if (parsed.errorMessage != null) return@withContext parsed.errorMessage to null

        val route = computeRoadRoute(
            parsed.originName, parsed.originLat, parsed.originLng,
            parsed.destName, parsed.destLat, parsed.destLng,
            parsed.vehicle, parsed.avoidTolls, valhallaTarPath, cacheDir
        )
        val tag = if (route.isRoadSnapped) route.engineSource else "Estimate only (${lastRoutingDiagnostic.ifBlank { "no road engine" }})"
        val summary = "${route.originName} \u2192 ${route.destName}: ${route.formattedDistance()} (${route.formattedDuration()} by ${route.vehicle.label} via ${route.highwayName}) \u2022 $tag."
        summary to route
    }

    fun parseAndCompute(
        query: String,
        currentLat: Double?,
        currentLng: Double?,
        defaultVehicle: VehicleProfile,
        defaultAvoidTolls: Boolean
    ): Pair<String, RoutePlan?> {
        val parsed = parseQueryIntent(query, currentLat, currentLng, defaultVehicle, defaultAvoidTolls)
            ?: return ("Try asking \"From Salem to Erode\" or \"Kurumbalur to Visuvakudi Dam\".") to null
        if (parsed.errorMessage != null) return parsed.errorMessage to null

        val route = computeRoute(
            parsed.originName, parsed.originLat, parsed.originLng,
            parsed.destName, parsed.destLat, parsed.destLng,
            parsed.vehicle, parsed.avoidTolls
        )
        val summary = "${route.originName} \u2192 ${route.destName}: ${route.formattedDistance()} (${route.formattedDuration()} by ${route.vehicle.label} via ${route.highwayName})."
        return summary to route
    }

    suspend fun computeRoadRoute(
        originName: String,
        originLat: Double,
        originLng: Double,
        destName: String,
        destLat: Double,
        destLng: Double,
        vehicle: VehicleProfile,
        avoidTolls: Boolean,
        valhallaTarPath: String? = null,
        cacheDir: File? = null
    ): RoutePlan = withContext(Dispatchers.IO) {
        val errors = mutableListOf<String>()

        if (!valhallaTarPath.isNullOrBlank() && File(valhallaTarPath).exists()) {
            val (plan, err) = tryOfflineValhalla(
                originName, originLat, originLng, destName, destLat, destLng,
                vehicle, avoidTolls, valhallaTarPath, cacheDir
            )
            if (plan != null) {
                lastRoutingDiagnostic = "Offline Valhalla"
                return@withContext plan
            }
            if (!err.isNullOrBlank()) errors.add("OfflineValhalla: $err")
        }

        val (valhallaPlan, vErr) = tryOnlineValhalla(
            originName, originLat, originLng, destName, destLat, destLng, vehicle, avoidTolls
        )
        if (valhallaPlan != null) {
            lastRoutingDiagnostic = "Valhalla Road-Snapped"
            return@withContext valhallaPlan
        }
        if (!vErr.isNullOrBlank()) errors.add("Valhalla: $vErr")

        val (osrmPlan, oErr) = tryOnlineOsrm(
            originName, originLat, originLng, destName, destLat, destLng, vehicle, avoidTolls
        )
        if (osrmPlan != null) {
            lastRoutingDiagnostic = "OSRM Road-Snapped"
            return@withContext osrmPlan
        }
        if (!oErr.isNullOrBlank()) errors.add("OSRM: $oErr")

        lastRoutingDiagnostic = errors.joinToString("; ").ifBlank { "No internet or offline routing graph" }
        computeRoute(originName, originLat, originLng, destName, destLat, destLng, vehicle, avoidTolls)
    }

    private fun buildValhallaRequestJson(
        originLat: Double, originLng: Double, destLat: Double, destLng: Double,
        vehicle: VehicleProfile, avoidTolls: Boolean
    ): String {
        val req = JSONObject().apply {
            put("locations", JSONArray().apply {
                put(JSONObject().put("lat", originLat).put("lon", originLng))
                put(JSONObject().put("lat", destLat).put("lon", destLng))
            })
            put("costing", vehicle.valhallaCosting)
            if (avoidTolls) {
                put("costing_options", JSONObject().put(vehicle.valhallaCosting, JSONObject().put("use_tolls", 0.0)))
            }
            put("directions_options", JSONObject().put("units", "kilometers").put("language", "en-US"))
        }
        return req.toString()
    }

    private fun tryOfflineValhalla(
        originName: String, originLat: Double, originLng: Double,
        destName: String, destLat: Double, destLng: Double,
        vehicle: VehicleProfile, avoidTolls: Boolean,
        tarPath: String, cacheDir: File?
    ): Pair<RoutePlan?, String?> {
        return try {
            val reqJson = buildValhallaRequestJson(originLat, originLng, destLat, destLng, vehicle, avoidTolls)
            val configFile = File(cacheDir ?: File(tarPath).parentFile, "valhalla_offline_config.json")
            configFile.writeText(
                """{"mjolnir":{"tile_extract":"$tarPath","logging":{"type":""}},"loki":{"actions":["route"],"service_defaults":{"radius":50,"minimum_reachability":20}},"thor":{"source_to_target_algorithm":"select_optimal"},"service_limits":{"auto":{"max_distance":3000000.0},"motorcycle":{"max_distance":3000000.0},"truck":{"max_distance":3000000.0}}}"""
            )
            val (raw, err) = invokeValhallaNative(configFile.absolutePath, reqJson)
            if (raw.isNullOrBlank()) return null to (err ?: "empty native output")
            val plan = parseValhallaTripJson(raw, originName, originLat, originLng, destName, destLat, destLng, vehicle, avoidTolls, "Offline Valhalla")
            plan to if (plan == null) "invalid trip JSON" else null
        } catch (e: Exception) {
            null to (e.message ?: e.javaClass.simpleName)
        }
    }

    private fun invokeValhallaNative(configPath: String, requestJson: String): Pair<String?, String?> {
        var lastErr = "native class not matched"
        for (clsName in listOf("com.valhalla.valhalla.ValhallaKotlin", "com.valhalla.valhalla.Valhalla")) {
            try {
                val cls = Class.forName(clsName)
                val ctor = cls.constructors.firstOrNull { it.parameterTypes.size == 1 && it.parameterTypes[0] == String::class.java }
                val inst = ctor?.newInstance(configPath) ?: cls.getDeclaredConstructor().newInstance()
                val m1 = cls.methods.firstOrNull {
                    (it.name == "route" || it.name == "routeRaw" || it.name == "rawRoute") &&
                        it.parameterTypes.size == 1 && it.parameterTypes[0] == String::class.java && it.returnType == String::class.java
                }
                val m2 = cls.methods.firstOrNull {
                    (it.name == "route" || it.name == "routeRaw") &&
                        it.parameterTypes.size == 2 && it.parameterTypes[0] == String::class.java &&
                        it.parameterTypes[1] == String::class.java && it.returnType == String::class.java
                }
                val out = when {
                    m1 != null -> m1.invoke(inst, requestJson) as? String
                    m2 != null -> m2.invoke(inst, requestJson, configPath) as? String
                    else -> null
                }
                if (!out.isNullOrBlank() && out.contains("\"trip\"")) return out to null
                lastErr = "method returned no trip"
            } catch (e: Exception) {
                lastErr = e.javaClass.simpleName
            }
        }
        return null to lastErr
    }

    private fun tryOnlineValhalla(
        originName: String, originLat: Double, originLng: Double,
        destName: String, destLat: Double, destLng: Double,
        vehicle: VehicleProfile, avoidTolls: Boolean
    ): Pair<RoutePlan?, String?> {
        var conn: HttpURLConnection? = null
        return try {
            val reqJson = buildValhallaRequestJson(originLat, originLng, destLat, destLng, vehicle, avoidTolls)
            conn = (URL("https://valhalla1.openstreetmap.de/route").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                doOutput = true
                connectTimeout = 10000
                readTimeout = 12000
                setRequestProperty("Content-Type", "application/json; charset=UTF-8")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "BharatRoads-Android/0.3.0")
            }
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { it.write(reqJson) }
            val code = conn.responseCode
            if (code !in 200..299) return null to "HTTP $code"
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val plan = parseValhallaTripJson(body, originName, originLat, originLng, destName, destLat, destLng, vehicle, avoidTolls, "Valhalla Road")
            plan to if (plan == null) "no trip" else null
        } catch (e: Exception) {
            null to (e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    private fun parseValhallaTripJson(
        rawJson: String, originName: String, originLat: Double, originLng: Double,
        destName: String, destLat: Double, destLng: Double,
        vehicle: VehicleProfile, avoidTolls: Boolean, engineSource: String
    ): RoutePlan? {
        val trip = JSONObject(rawJson).optJSONObject("trip") ?: return null
        val summary = trip.optJSONObject("summary") ?: return null
        val legs = trip.optJSONArray("legs") ?: return null
        if (legs.length() == 0) return null

        val leg = legs.getJSONObject(0)
        val points = decodePolyline6(leg.optString("shape", ""))
        if (points.size < 2) return null

        val distanceKm = max(0.1, summary.optDouble("length", 0.0))
        val minutes = max(2, ((summary.optDouble("time", 0.0) / 60.0) * if (vehicle == VehicleProfile.HEAVY) 1.18 else 1.06).roundToInt())

        val steps = mutableListOf<RouteStep>()
        var mainHighway: String? = null
        val maneuvers = leg.optJSONArray("maneuvers")
        if (maneuvers != null) {
            for (i in 0 until maneuvers.length()) {
                val m = maneuvers.getJSONObject(i)
                val instr = m.optString("instruction", "").trim()
                val names = m.optJSONArray("street_names")
                val road = if (names != null && names.length() > 0) names.optString(0, "") else ""
                if (mainHighway == null && (road.startsWith("NH", true) || road.startsWith("SH", true))) mainHighway = road
                if (instr.isNotBlank()) {
                    steps.add(RouteStep(instr, road, m.optDouble("length", 0.0), m.optInt("time", 0), m.optInt("type", 0)))
                }
            }
        }

        val highwayLabel = mainHighway ?: steps.firstOrNull { it.roadName.isNotBlank() }?.roadName
            ?: inferIndianHighway(originName, destName, originLat, originLng, destLat, destLng, avoidTolls)
        val note = if (avoidTolls) "$engineSource \u2022 Toll-Free" else "$engineSource \u2022 ${vehicle.label}"

        return RoutePlan(
            originName, destName, originLat, originLng, destLat, destLng,
            distanceKm, minutes, highwayLabel, vehicle, avoidTolls, points, note, steps, true, engineSource
        )
    }

    private fun tryOnlineOsrm(
        originName: String, originLat: Double, originLng: Double,
        destName: String, destLat: Double, destLng: Double,
        vehicle: VehicleProfile, avoidTolls: Boolean
    ): Pair<RoutePlan?, String?> {
        var conn: HttpURLConnection? = null
        return try {
            // Note: router.project-osrm.org public demo rejects exclude=toll (HTTP 400).
            val url = "https://router.project-osrm.org/route/v1/driving/$originLng,$originLat;$destLng,$destLat?overview=full&geometries=polyline6&steps=true"
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10000
                readTimeout = 12000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("User-Agent", "BharatRoads-Android/0.3.0")
            }
            val code = conn.responseCode
            if (code !in 200..299) return null to "HTTP $code"
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = JSONObject(body)
            if (root.optString("code") != "Ok") return null to root.optString("code", "bad response")
            val routes = root.optJSONArray("routes") ?: return null to "no routes"
            if (routes.length() == 0) return null to "empty routes"
            val r0 = routes.getJSONObject(0)
            val points = decodePolyline6(r0.optString("geometry", ""))
            if (points.size < 2) return null to "bad geometry"

            val distKm = max(0.1, r0.optDouble("distance", 0.0) / 1000.0)
            val factor = when (vehicle) { VehicleProfile.CAR -> 1.12; VehicleProfile.BIKE -> 1.05; VehicleProfile.HEAVY -> 1.32 }
            val minutes = max(2, ((r0.optDouble("duration", 0.0) / 60.0) * factor).roundToInt())

            val steps = mutableListOf<RouteStep>()
            var mainHighway: String? = null
            val legs = r0.optJSONArray("legs")
            if (legs != null && legs.length() > 0) {
                val legSteps = legs.getJSONObject(0).optJSONArray("steps")
                if (legSteps != null) {
                    for (i in 0 until legSteps.length()) {
                        val s = legSteps.getJSONObject(i)
                        val road = s.optString("ref", "").ifBlank { s.optString("name", "") }
                        if (mainHighway == null && (road.startsWith("NH", true) || road.startsWith("SH", true))) mainHighway = road
                        val man = s.optJSONObject("maneuver")
                        val instr = buildOsrmInstruction(man?.optString("type", "continue") ?: "continue", man?.optString("modifier", "") ?: "", road)
                        steps.add(RouteStep(instr, road, s.optDouble("distance", 0.0) / 1000.0, s.optDouble("duration", 0.0).roundToInt()))
                    }
                }
            }

            val highwayLabel = mainHighway ?: steps.firstOrNull { it.roadName.isNotBlank() }?.roadName
                ?: inferIndianHighway(originName, destName, originLat, originLng, destLat, destLng, avoidTolls)
            val note = if (avoidTolls) "OSRM Road \u2022 ${vehicle.label} (toll filter n/a)" else "OSRM Road \u2022 ${vehicle.label}"

            RoutePlan(
                originName, destName, originLat, originLng, destLat, destLng,
                distKm, minutes, highwayLabel, vehicle, avoidTolls, points, note, steps, true, "OSRM Road"
            ) to null
        } catch (e: Exception) {
            null to (e.javaClass.simpleName)
        } finally {
            conn?.disconnect()
        }
    }

    private fun buildOsrmInstruction(type: String, modifier: String, road: String): String {
        val onto = if (road.isNotBlank()) " onto $road" else ""
        return when (type) {
            "depart" -> if (road.isNotBlank()) "Start on $road" else "Start driving"
            "arrive" -> "Arrive at destination"
            "roundabout", "rotary" -> "Enter roundabout$onto"
            "merge" -> "Merge${if (modifier.isNotBlank()) " $modifier" else ""}$onto"
            "turn", "end of road", "fork", "on ramp", "off ramp" -> {
                val dir = modifier.replaceFirstChar { it.uppercase() }.ifBlank { "Turn" }
                "Turn $dir$onto".replace("Turn Turn", "Turn")
            }
            else -> if (road.isNotBlank()) "Continue on $road" else "Continue straight"
        }
    }

    private fun decodePolyline6(encoded: String): List<Pair<Double, Double>> {
        val result = ArrayList<Pair<Double, Double>>(encoded.length / 3)
        var index = 0
        val len = encoded.length
        var lat = 0
        var lng = 0
        while (index < len) {
            var b: Int
            var shift = 0
            var res = 0
            do {
                b = encoded[index++].code - 63
                res = res or ((b and 0x1f) shl shift)
                shift += 5
            } while (b >= 0x20 && index < len)
            lat += if ((res and 1) != 0) (res shr 1).inv() else (res shr 1)

            shift = 0
            res = 0
            if (index < len) {
                do {
                    b = encoded[index++].code - 63
                    res = res or ((b and 0x1f) shl shift)
                    shift += 5
                } while (b >= 0x20 && index < len)
                lng += if ((res and 1) != 0) (res shr 1).inv() else (res shr 1)
                result.add((lat / 1e6) to (lng / 1e6))
            }
        }
        return result
    }

    private data class ParsedIntent(
        val originName: String = "", val originLat: Double = 0.0, val originLng: Double = 0.0,
        val destName: String = "", val destLat: Double = 0.0, val destLng: Double = 0.0,
        val vehicle: VehicleProfile = VehicleProfile.CAR, val avoidTolls: Boolean = false,
        val errorMessage: String? = null
    )

    private fun parseQueryIntent(
        query: String, currentLat: Double?, currentLng: Double?,
        defaultVehicle: VehicleProfile, defaultAvoidTolls: Boolean
    ): ParsedIntent? {
        val lower = query.lowercase().trim()
        if (lower.isEmpty()) return null

        val vehicle = when {
            lower.contains("bike") || lower.contains("scooter") || lower.contains("two wheeler") || lower.contains("two-wheeler") -> VehicleProfile.BIKE
            lower.contains("truck") || lower.contains("bus") || lower.contains("lorry") || lower.contains("heavy") -> VehicleProfile.HEAVY
            lower.contains("car") || lower.contains("suv") -> VehicleProfile.CAR
            else -> defaultVehicle
        }
        val avoidTolls = lower.contains("no toll") || lower.contains("avoid toll") || lower.contains("without toll") || defaultAvoidTolls

        val cleaned = lower
            .replace(Regex("\\b(by bike|by scooter|by car|by suv|by bus|by truck|by heavy vehicle|avoid tolls?|without tolls?|no tolls?|please|tell me|show me|distance|time|route|kilometres|kilometers|km|how far is|how long|i have to go|i want to go|take me|navigate|directions?)\\b"), " ")
            .replace(Regex("[?!.,]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val fromToRegex = Regex("(?:from\\s+)?([a-z0-9\\s]{2,40})\\s+(?:to|->|-)\\s+([a-z0-9\\s]{2,40})")
        val betweenRegex = Regex("between\\s+([a-z0-9\\s]{2,40})\\s+and\\s+([a-z0-9\\s]{2,40})")
        val match = fromToRegex.find(cleaned) ?: betweenRegex.find(cleaned)

        if (match != null) {
            val fromRaw = match.groupValues[1].trim()
            val toRaw = match.groupValues[2].trim()
            val fromPlace = db.findBestMatch(fromRaw)
            val toPlace = db.findBestMatch(toRaw)
            return if (fromPlace != null && toPlace != null) {
                ParsedIntent(fromPlace.name, fromPlace.lat, fromPlace.lng, toPlace.name, toPlace.lat, toPlace.lng, vehicle, avoidTolls)
            } else {
                val missing = if (fromPlace == null) fromRaw else toRaw
                ParsedIntent(errorMessage = "Could not find \"$missing\" in the offline places index yet.")
            }
        }

        val singleDest = cleaned.removePrefix("to ").trim()
        val destPlace = db.findBestMatch(singleDest) ?: return null
        if (currentLat == null || currentLng == null) {
            return ParsedIntent(errorMessage = "GPS location unavailable. Turn on GPS or ask like \"From Perambalur to ${destPlace.name}\".")
        }
        return ParsedIntent("Your Location", currentLat, currentLng, destPlace.name, destPlace.lat, destPlace.lng, vehicle, avoidTolls)
    }

    fun computeRoute(
        originName: String, originLat: Double, originLng: Double,
        destName: String, destLat: Double, destLng: Double,
        vehicle: VehicleProfile, avoidTolls: Boolean
    ): RoutePlan {
        val straightKm = haversineKm(originLat, originLng, destLat, destLng)
        val baseFactor = when { straightKm < 25.0 -> 1.24; straightKm < 120.0 -> 1.19; else -> 1.16 }
        val roadKm = max(0.8, straightKm * baseFactor * if (avoidTolls) 1.09 else 1.0)
        val highway = inferIndianHighway(originName, destName, originLat, originLng, destLat, destLng, avoidTolls)
        val speedKmh = when { avoidTolls -> vehicle.avgRegionalKmh * 0.90; roadKm > 90.0 -> vehicle.avgHighwayKmh; else -> vehicle.avgRegionalKmh }
        val minutes = max(3, ((roadKm / speedKmh) * 60.0).roundToInt())
        val waypoints = buildCurvedCorridor(originLat, originLng, destLat, destLng)
        val note = "Offline Estimate \u2022 Straight corridor (no road graph)"

        return RoutePlan(
            originName, destName, originLat, originLng, destLat, destLng,
            roadKm, minutes, highway, vehicle, avoidTolls, waypoints, note,
            listOf(RouteStep("Head toward $destName via $highway", highway, roadKm, minutes * 60)),
            false, "Offline Estimate"
        )
    }

    private fun inferIndianHighway(
        from: String, to: String, lat1: Double, lng1: Double, lat2: Double, lng2: Double, avoidTolls: Boolean
    ): String {
        if (avoidTolls) return "State Highway"
        val pair = setOf(from.lowercase(), to.lowercase())
        return when {
            pair.contains("salem") && (pair.contains("erode") || pair.contains("coimbatore") || pair.contains("tiruppur")) -> "NH 544"
            pair.contains("erode") && pair.contains("coimbatore") -> "NH 544"
            (pair.contains("kurumbalur") || pair.contains("perambalur")) && pair.contains("thuraiyur") -> "SH 142"
            (pair.contains("kurumbalur") || pair.contains("perambalur")) && (pair.contains("tiruchirappalli") || pair.contains("chennai") || pair.contains("ulundurpet") || pair.contains("villupuram")) -> "NH 38"
            pair.contains("chennai") && pair.contains("bengaluru") -> "NH 48"
            pair.contains("bengaluru") && (pair.contains("salem") || pair.contains("madurai") || pair.contains("hosur") || pair.contains("new delhi") || pair.contains("hyderabad")) -> "NH 44"
            pair.contains("chennai") && (pair.contains("madurai") || pair.contains("tiruchirappalli")) -> "NH 38"
            pair.contains("mumbai") && pair.contains("pune") -> "Mumbai-Pune Expy"
            abs(lat1 - lat2) > 5.0 -> "NH 44"
            lat1 in 8.0..13.6 && lat2 in 8.0..13.6 -> "Tamil Nadu Highway"
            else -> "National Highway"
        }
    }

    private fun buildCurvedCorridor(lat1: Double, lng1: Double, lat2: Double, lng2: Double): List<Pair<Double, Double>> {
        val steps = 20
        val dLat = lat2 - lat1
        val dLng = lng2 - lng1
        return (0..steps).map { i ->
            val t = i.toDouble() / steps
            (lat1 + dLat * t) to (lng1 + dLng * t)
        }
    }

    fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2.0) + cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2.0)
        return 2 * r * asin(min(1.0, sqrt(a)))
    }
}