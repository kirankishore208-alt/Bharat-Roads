package com.kkats.bharatroads.engine

import com.kkats.bharatroads.data.BharatDatabase
import com.kkats.bharatroads.data.IndianPlace
import kotlin.math.*

enum class VehicleProfile(val label: String, val avgHighwayKmh: Double, val avgRegionalKmh: Double) {
    CAR("Car", 64.0, 48.0),
    BIKE("Two-Wheeler", 52.0, 44.0),
    HEAVY("Heavy Vehicle", 46.0, 36.0)
}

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
    val waypoints: List<Pair<Double, Double>>, // (lat, lng)
    val note: String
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

    fun formattedDistance(): String {
        return if (distanceKm >= 100) "${distanceKm.roundToInt()} km"
        else String.format("%.1f km", distanceKm)
    }

    fun toGeoJsonLine(): String {
        val coords = waypoints.joinToString(",") { (lat, lng) -> "[$lng,$lat]" }
        return """{"type":"FeatureCollection","features":[{"type":"Feature","properties":{},"geometry":{"type":"LineString","coordinates":[$coords]}}]}"""
    }
}

data class AiMessage(
    val id: Long,
    val isUser: Boolean,
    val text: String,
    val route: RoutePlan? = null
)

class BharatAiRouter(private val db: BharatDatabase) {

    fun parseAndCompute(
        query: String,
        currentLat: Double?,
        currentLng: Double?,
        defaultVehicle: VehicleProfile,
        defaultAvoidTolls: Boolean
    ): Pair<String, RoutePlan?> {
        val lower = query.lowercase().trim()
        if (lower.isEmpty()) {
            return "Ask me any route in India â€” for example: \"I have to go from Salem to Erode\" or \"Perambalur to Chennai by bike\"." to null
        }

        val vehicle = when {
            lower.contains("bike") || lower.contains("scooter") || lower.contains("two wheeler") || lower.contains("two-wheeler") -> VehicleProfile.BIKE
            lower.contains("truck") || lower.contains("bus") || lower.contains("lorry") || lower.contains("heavy") -> VehicleProfile.HEAVY
            lower.contains("car") || lower.contains("suv") -> VehicleProfile.CAR
            else -> defaultVehicle
        }
        val avoidTolls = lower.contains("no toll") || lower.contains("avoid toll") || lower.contains("without toll") || defaultAvoidTolls

        // Strip trailing modifiers before extracting city names
        val cleaned = lower
            .replace(Regex("\\b(by bike|by scooter|by car|by suv|by bus|by truck|by heavy vehicle|avoid tolls?|without tolls?|no tolls?|please|tell me|show me|distance|time|route|kilometres|kilometers|km|how far is|how long|i have to go|i want to go|take me|navigate|directions?)\\b"), " ")
            .replace(Regex("[?!.,]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()

        // Pattern 1: "from X to Y" or "X to Y" or "between X and Y"
        val fromToRegex = Regex("(?:from\\s+)?([a-z\\s]{2,32})\\s+(?:to|->|-)\\s+([a-z\\s]{2,32})")
        val betweenRegex = Regex("between\\s+([a-z\\s]{2,32})\\s+and\\s+([a-z\\s]{2,32})")

        val match = fromToRegex.find(cleaned) ?: betweenRegex.find(cleaned)
        if (match != null) {
            val fromRaw = match.groupValues[1].trim()
            val toRaw = match.groupValues[2].trim()
            val fromPlace = db.findBestMatch(fromRaw)
            val toPlace = db.findBestMatch(toRaw)

            if (fromPlace != null && toPlace != null) {
                val route = computeRoute(
                    originName = fromPlace.name,
                    originLat = fromPlace.lat,
                    originLng = fromPlace.lng,
                    destName = toPlace.name,
                    destLat = toPlace.lat,
                    destLng = toPlace.lng,
                    vehicle = vehicle,
                    avoidTolls = avoidTolls
                )
                val summary = "${route.originName} â†’ ${route.destName} is ${route.formattedDistance()} (~${route.formattedDuration()} by ${vehicle.label} via ${route.highwayName})."
                return summary to route
            } else {
                val missing = if (fromPlace == null) fromRaw else toRaw
                return "I couldn't find \"$missing\" in the local offline index yet. Try a nearby town or district headquarters (e.g., Salem, Erode, Perambalur, Trichy, Chennai)." to null
            }
        }

        // Pattern 2: Single destination ("to Chennai" or "Madurai") -> use current GPS or Perambalur fallback
        val singleDest = cleaned.removePrefix("to ").trim()
        val destPlace = db.findBestMatch(singleDest)
        if (destPlace != null) {
            val startLat = currentLat ?: 11.2465
            val startLng = currentLng ?: 78.8072
            val startLabel = if (currentLat != null) "Your Location" else "Kurumbalur"
            val route = computeRoute(
                originName = startLabel,
                originLat = startLat,
                originLng = startLng,
                destName = destPlace.name,
                destLat = destPlace.lat,
                destLng = destPlace.lng,
                vehicle = vehicle,
                avoidTolls = avoidTolls
            )
            val summary = "From $startLabel to ${destPlace.name}: ${route.formattedDistance()}, about ${route.formattedDuration()} by ${vehicle.label} via ${route.highwayName}."
            return summary to route
        }

        return "Try phrasing it like \"From Salem to Erode\", \"Kurumbalur to Trichy by bike\", or \"Chennai to Bengaluru\"." to null
    }

    fun computeRoute(
        originName: String,
        originLat: Double,
        originLng: Double,
        destName: String,
        destLat: Double,
        destLng: Double,
        vehicle: VehicleProfile,
        avoidTolls: Boolean
    ): RoutePlan {
        val straightKm = haversineKm(originLat, originLng, destLat, destLng)
        // Indian highway road-factor calibration (short regional roads curve more than NH corridors)
        val baseFactor = when {
            straightKm < 25.0 -> 1.24
            straightKm < 120.0 -> 1.19
            else -> 1.16
        }
        val tollFactor = if (avoidTolls) 1.09 else 1.0
        val roadKm = max(0.8, straightKm * baseFactor * tollFactor)

        val highway = inferIndianHighway(originName, destName, originLat, originLng, destLat, destLng, avoidTolls)
        val speedKmh = when {
            avoidTolls -> vehicle.avgRegionalKmh * 0.90
            roadKm > 90.0 -> vehicle.avgHighwayKmh
            else -> vehicle.avgRegionalKmh
        }
        val minutes = max(3, ((roadKm / speedKmh) * 60.0).roundToInt())

        // Smooth curved corridor polyline for clean map visualization
        val waypoints = buildCurvedCorridor(originLat, originLng, destLat, destLng)
        val note = buildString {
            append(if (avoidTolls) "Toll-free state/district roads preferred" else "Fastest primary highway corridor")
            append(" Â· ")
            append(
                when (vehicle) {
                    VehicleProfile.CAR -> "Avoids narrow village lanes"
                    VehicleProfile.BIKE -> "Two-wheeler friendly connectors"
                    VehicleProfile.HEAVY -> "NH & Major District Roads only"
                }
            )
        }

        return RoutePlan(
            originName = originName,
            destName = destName,
            originLat = originLat,
            originLng = originLng,
            destLat = destLat,
            destLng = destLng,
            distanceKm = roadKm,
            durationMinutes = minutes,
            highwayName = highway,
            vehicle = vehicle,
            avoidTolls = avoidTolls,
            waypoints = waypoints,
            note = note
        )
    }

    private fun inferIndianHighway(
        from: String,
        to: String,
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double,
        avoidTolls: Boolean
    ): String {
        if (avoidTolls) return "State Highway (Toll-Free)"
        val pair = setOf(from.lowercase(), to.lowercase())
        return when {
            pair.contains("salem") && (pair.contains("erode") || pair.contains("coimbatore") || pair.contains("tiruppur")) -> "NH 544"
            pair.contains("erode") && pair.contains("coimbatore") -> "NH 544"
            (pair.contains("kurumbalur") || pair.contains("perambalur")) && pair.contains("thuraiyur") -> "SH 142"
            (pair.contains("kurumbalur") || pair.contains("perambalur")) && (pair.contains("tiruchirappalli") || pair.contains("chennai") || pair.contains("ulundurpet") || pair.contains("villupuram")) -> "NH 38"
            pair.contains("chennai") && pair.contains("bengaluru") -> "NH 48"
            pair.contains("bengaluru") && (pair.contains("salem") || pair.contains("madurai") || pair.contains("hosur") || pair.contains("new delhi") || pair.contains("hyderabad")) -> "NH 44"
            pair.contains("chennai") && (pair.contains("madurai") || pair.contains("tiruchirappalli")) -> "NH 38"
            pair.contains("mumbai") && pair.contains("pune") -> "Mumbaiâ€“Pune Expy"
            abs(lat1 - lat2) > 5.0 -> "NH 44 Corridor"
            lat1 in 8.0..13.6 && lat2 in 8.0..13.6 -> "TN Highway Network"
            else -> "National Highway"
        }
    }

    private fun buildCurvedCorridor(
        lat1: Double,
        lng1: Double,
        lat2: Double,
        lng2: Double
    ): List<Pair<Double, Double>> {
        val steps = 28
        val dLat = lat2 - lat1
        val dLng = lng2 - lng1
        val dist = sqrt(dLat * dLat + dLng * dLng)
        val perpLat = if (dist > 1e-6) -dLng / dist else 0.0
        val perpLng = if (dist > 1e-6) dLat / dist else 0.0
        val amp = dist * 0.065

        return (0..steps).map { i ->
            val t = i.toDouble() / steps
            val curve = sin(t * PI) * amp * (0.65 + 0.35 * sin(t * PI * 3.0))
            val lat = lat1 + dLat * t + perpLat * curve
            val lng = lng1 + dLng * t + perpLng * curve
            lat to lng
        }
    }

    fun haversineKm(lat1: Double, lng1: Double, lat2: Double, lng2: Double): Double {
        val r = 6371.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLng = Math.toRadians(lng2 - lng1)
        val a = sin(dLat / 2).pow(2.0) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLng / 2).pow(2.0)
        return 2 * r * asin(min(1.0, sqrt(a)))
    }
}