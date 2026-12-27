package com.kkats.bharatroads.map

enum class BharatMapMode(val label: String, val subtitle: String, val isOnlineRequired: Boolean = false) {
    STANDARD_DAY("Standard Day", "Crisp daylight streets, parks & 3D buildings"),
    TWILIGHT_NIGHT("Twilight Night", "Glare-free dark map for night highways"),
    SATELLITE_HYBRID("Satellite Hybrid", "Real aerial imagery with roads & local labels", true),
    HIGHWAY_FOCUS("Highway & Ghat", "Emphasizes NH/SH highways & major junctions")
}

object MapStyleBuilder {

    fun buildStyleJson(
        isDark: Boolean,
        highwayFocus: Boolean,
        offlinePmTilesPath: String?,
        mapMode: BharatMapMode? = null,
        bilingualEnabled: Boolean = false,
        localOsmKey: String = "name:ta"
    ): String {
        val effectiveMode = mapMode ?: when {
            highwayFocus -> BharatMapMode.HIGHWAY_FOCUS
            isDark -> BharatMapMode.TWILIGHT_NIGHT
            else -> BharatMapMode.STANDARD_DAY
        }

        val isSatellite = effectiveMode == BharatMapMode.SATELLITE_HYBRID
        val darkStyle = effectiveMode == BharatMapMode.TWILIGHT_NIGHT || (effectiveMode == BharatMapMode.HIGHWAY_FOCUS && isDark)
        val emphasizeHighways = effectiveMode == BharatMapMode.HIGHWAY_FOCUS

        val vectorSource = if (offlinePmTilesPath != null) {
            """
            "openmaptiles": {
              "type": "vector",
              "url": "pmtiles://file://$offlinePmTilesPath"
            }
            """.trimIndent()
        } else {
            """
            "openmaptiles": {
              "type": "vector",
              "url": "https://tiles.openfreemap.org/planet"
            }
            """.trimIndent()
        }

        val satelliteSource = if (isSatellite) {
            """
            ,
            "satellite": {
              "type": "raster",
              "tiles": ["https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}"],
              "tileSize": 256,
              "maxzoom": 19
            }
            """.trimIndent()
        } else ""

        val bg = if (isSatellite) "#0B1220" else if (darkStyle) "#081020" else "#EEF3F8"
        val water = if (darkStyle) "#0C1C3A" else "#AED4F7"
        val park = if (darkStyle) "#0E222A" else "#D5EAD3"
        val landuse = if (darkStyle) "#0D172B" else "#E6EDF5"
        val buildingColor = if (darkStyle) "#162442" else "#D5DEE9"
        val boundary = if (isSatellite) "#F8FAFC" else if (darkStyle) "#3B568C" else "#8FA3BF"
        val railColor = if (darkStyle) "#384B70" else "#64748B"

        val minorRoad = if (isSatellite) "#FFFFFF" else if (darkStyle) "#1E2F52" else "#FFFFFF"
        val minorCasing = if (isSatellite) "#0F172A" else if (darkStyle) "#0B1426" else "#CBD5E1"
        val secondaryRoad = if (isSatellite) "#FDE047" else if (darkStyle) "#2C4575" else "#FDE68A"
        val secondaryCasing = if (isSatellite) "#1E293B" else if (darkStyle) "#101B34" else "#D97706"
        val highwayColor = when {
            isSatellite -> "#FACC15"
            emphasizeHighways && darkStyle -> "#60A5FA"
            emphasizeHighways -> "#EA580C"
            darkStyle -> "#3B72CC"
            else -> "#F59E0B"
        }
        val highwayCasing = if (isSatellite) "#111827" else if (darkStyle) "#0B152C" else "#B45309"
        val labelColor = if (isSatellite || darkStyle) "#F8FAFC" else "#0F172A"
        val labelHalo = if (isSatellite) "#020617" else if (darkStyle) "#070E1F" else "#FFFFFF"
        val poiColor = if (isSatellite || darkStyle) "#E2E8F0" else "#334155"
        val minorOpacity = if (isSatellite) 0.85 else if (emphasizeHighways) 0.40 else 1.0

        val placeTextField = if (bilingualEnabled && localOsmKey != "name:en") {
            """["case", ["all", ["has", "$localOsmKey"], ["!=", ["get", "$localOsmKey"], ["coalesce", ["get", "name:en"], ["get", "name"]]]], ["concat", ["coalesce", ["get", "name:en"], ["get", "name"]], "\n", ["get", "$localOsmKey"]], ["coalesce", ["get", "name:en"], ["get", "name"]]]"""
        } else {
            """["coalesce", ["get", "name:en"], ["get", "name"]]"""
        }

        val baseLayers = if (isSatellite) {
            """
            {"id":"satellite-imagery","type":"raster","source":"satellite","paint":{"raster-opacity":1.0}},
            """
        } else {
            """
            {"id":"landuse-urban","type":"fill","source":"openmaptiles","source-layer":"landuse","paint":{"fill-color":"$landuse","fill-opacity":0.55}},
            {"id":"landcover-park","type":"fill","source":"openmaptiles","source-layer":"landcover","paint":{"fill-color":"$park","fill-opacity":0.72}},
            {"id":"water","type":"fill","source":"openmaptiles","source-layer":"water","paint":{"fill-color":"$water"}},
            {"id":"waterway","type":"line","source":"openmaptiles","source-layer":"waterway","paint":{"line-color":"$water","line-width":1.4}},
            {"id":"buildings-3d","type":"fill-extrusion","source":"openmaptiles","source-layer":"building","minzoom":14,"paint":{"fill-extrusion-color":"$buildingColor","fill-extrusion-height":["coalesce",["get","render_height"],9],"fill-extrusion-base":["coalesce",["get","render_min_height"],0],"fill-extrusion-opacity":0.75}},
            """
        }

        return """
        {
          "version": 8,
          "name": "BharatRoads",
          "sources": {
            $vectorSource
            $satelliteSource
          },
          "glyphs": "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
          "layers": [
            {"id":"background","type":"background","paint":{"background-color":"$bg"}},
            $baseLayers
            {"id":"boundary-admin","type":"line","source":"openmaptiles","source-layer":"boundary","paint":{"line-color":"$boundary","line-opacity":${if (isSatellite) 0.55 else 0.75},"line-width":["interpolate",["linear"],["zoom"],3,0.8,10,1.8],"line-dasharray":[3,2]}},
            {"id":"railway-track","type":"line","source":"openmaptiles","source-layer":"transportation","minzoom":10,"filter":["==","class","rail"],"paint":{"line-color":"$railColor","line-width":["interpolate",["linear"],["zoom"],10,1.0,15,2.2],"line-dasharray":[4,3]}},
            {"id":"roads-minor-casing","type":"line","source":"openmaptiles","source-layer":"transportation","minzoom":11,"filter":["in","class","minor","service","track","tertiary"],"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$minorCasing","line-opacity":$minorOpacity,"line-width":["interpolate",["linear"],["zoom"],11,1.6,14,4.8,16,8.2]}},
            {"id":"roads-minor","type":"line","source":"openmaptiles","source-layer":"transportation","minzoom":11,"filter":["in","class","minor","service","track","tertiary"],"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$minorRoad","line-opacity":$minorOpacity,"line-width":["interpolate",["linear"],["zoom"],11,0.8,14,3.2,16,6.2]}},
            {"id":"roads-secondary-casing","type":"line","source":"openmaptiles","source-layer":"transportation","minzoom":8,"filter":["in","class","secondary","primary"],"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$secondaryCasing","line-width":["interpolate",["linear"],["zoom"],8,2.2,13,6.0,16,10.2]}},
            {"id":"roads-secondary","type":"line","source":"openmaptiles","source-layer":"transportation","minzoom":8,"filter":["in","class","secondary","primary"],"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$secondaryRoad","line-width":["interpolate",["linear"],["zoom"],8,1.2,13,4.2,16,8.0]}},
            {"id":"roads-highway-casing","type":"line","source":"openmaptiles","source-layer":"transportation","minzoom":5,"filter":["in","class","motorway","trunk"],"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$highwayCasing","line-width":["interpolate",["linear"],["zoom"],5,2.6,10,6.0,15,11.8]}},
            {"id":"roads-highway","type":"line","source":"openmaptiles","source-layer":"transportation","minzoom":5,"filter":["in","class","motorway","trunk"],"layout":{"line-cap":"round","line-join":"round"},"paint":{"line-color":"$highwayColor","line-width":["interpolate",["linear"],["zoom"],5,1.5,10,3.8,15,8.2]}},
            {"id":"poi-labels","type":"symbol","source":"openmaptiles","source-layer":"poi","minzoom":13,"layout":{"text-field":$placeTextField,"text-font":["Noto Sans Regular"],"text-size":11,"text-max-width":9,"text-offset":[0,0.6]},"paint":{"text-color":"$poiColor","text-halo-color":"$labelHalo","text-halo-width":1.6}},
            {"id":"place-labels","type":"symbol","source":"openmaptiles","source-layer":"place","layout":{"text-field":$placeTextField,"text-font":["Noto Sans Regular"],"text-size":["interpolate",["linear"],["zoom"],4,11,10,14,14,16],"text-max-width":10},"paint":{"text-color":"$labelColor","text-halo-color":"$labelHalo","text-halo-width":${if (isSatellite) 2.2 else 1.7}}},
            {"id":"road-labels","type":"symbol","source":"openmaptiles","source-layer":"transportation_name","minzoom":11,"layout":{"symbol-placement":"line","text-field":["coalesce",["get","ref"],["get","name:en"],["get","name"]],"text-font":["Noto Sans Regular"],"text-size":11},"paint":{"text-color":"$labelColor","text-halo-color":"$labelHalo","text-halo-width":1.6}}
          ]
        }
        """.trimIndent()
    }
}