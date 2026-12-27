package com.kkats.bharatroads.map

object MapStyleBuilder {

    /**
     * Generates a clean MapLibre vector style for either:
     * 1. Local 100% offline PMTiles pack (`pmtiles://file://...`), OR
     * 2. Zero-key OpenFreeMap Planet vector tiles (while the user hasn't downloaded the TN pack yet).
     */
    fun buildStyleJson(
        isDark: Boolean,
        highwayFocus: Boolean,
        offlinePmTilesPath: String?
    ): String {
        val sourceBlock = if (offlinePmTilesPath != null) {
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

        val bg = if (isDark) "#091022" else "#EBF1F8"
        val water = if (isDark) "#0D1B38" else "#B8D8F8"
        val landuse = if (isDark) "#0E1930" else "#DCECD9"
        val boundary = if (isDark) "#3A548A" else "#94A3B8"
        val minorRoad = if (isDark) "#1D2C4D" else "#FFFFFF"
        val secondaryRoad = if (isDark) "#2B4270" else "#FDE68A"
        val highwayColor = if (isDark) {
            if (highwayFocus) "#60A5FA" else "#3B66B0"
        } else {
            if (highwayFocus) "#EA580C" else "#F59E0B"
        }
        val highwayCasing = if (isDark) "#0A1328" else "#D97706"
        val labelColor = if (isDark) "#E6EEFF" else "#0F172A"
        val labelHalo = if (isDark) "#081022" else "#FFFFFF"
        val minorOpacity = if (highwayFocus) 0.45 else 1.0

        return """
        {
          "version": 8,
          "name": "BharatRoads",
          "sources": {
            $sourceBlock
          },
          "glyphs": "https://tiles.openfreemap.org/fonts/{fontstack}/{range}.pbf",
          "layers": [
            {
              "id": "background",
              "type": "background",
              "paint": { "background-color": "$bg" }
            },
            {
              "id": "landcover-park",
              "type": "fill",
              "source": "openmaptiles",
              "source-layer": "landcover",
              "paint": { "fill-color": "$landuse", "fill-opacity": 0.65 }
            },
            {
              "id": "water",
              "type": "fill",
              "source": "openmaptiles",
              "source-layer": "water",
              "paint": { "fill-color": "$water" }
            },
            {
              "id": "waterway",
              "type": "line",
              "source": "openmaptiles",
              "source-layer": "waterway",
              "paint": { "line-color": "$water", "line-width": 1.2 }
            },
            {
              "id": "boundary-admin",
              "type": "line",
              "source": "openmaptiles",
              "source-layer": "boundary",
              "paint": {
                "line-color": "$boundary",
                "line-width": ["interpolate", ["linear"], ["zoom"], 3, 0.8, 10, 1.8],
                "line-dasharray": [3, 2]
              }
            },
            {
              "id": "roads-minor",
              "type": "line",
              "source": "openmaptiles",
              "source-layer": "transportation",
              "minzoom": 10,
              "filter": ["in", "class", "minor", "service", "track", "tertiary"],
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": {
                "line-color": "$minorRoad",
                "line-opacity": $minorOpacity,
                "line-width": ["interpolate", ["linear"], ["zoom"], 10, 0.7, 14, 3.2, 16, 6.0]
              }
            },
            {
              "id": "roads-secondary",
              "type": "line",
              "source": "openmaptiles",
              "source-layer": "transportation",
              "minzoom": 8,
              "filter": ["in", "class", "secondary", "primary"],
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": {
                "line-color": "$secondaryRoad",
                "line-width": ["interpolate", ["linear"], ["zoom"], 8, 1.2, 13, 4.2, 16, 8.0]
              }
            },
            {
              "id": "roads-highway-casing",
              "type": "line",
              "source": "openmaptiles",
              "source-layer": "transportation",
              "minzoom": 5,
              "filter": ["in", "class", "motorway", "trunk"],
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": {
                "line-color": "$highwayCasing",
                "line-width": ["interpolate", ["linear"], ["zoom"], 5, 2.2, 10, 5.2, 15, 11.0]
              }
            },
            {
              "id": "roads-highway",
              "type": "line",
              "source": "openmaptiles",
              "source-layer": "transportation",
              "minzoom": 5,
              "filter": ["in", "class", "motorway", "trunk"],
              "layout": { "line-cap": "round", "line-join": "round" },
              "paint": {
                "line-color": "$highwayColor",
                "line-width": ["interpolate", ["linear"], ["zoom"], 5, 1.4, 10, 3.4, 15, 7.6]
              }
            },
            {
              "id": "place-labels",
              "type": "symbol",
              "source": "openmaptiles",
              "source-layer": "place",
              "layout": {
                "text-field": ["coalesce", ["get", "name:en"], ["get", "name"]],
                "text-font": ["Noto Sans Regular"],
                "text-size": ["interpolate", ["linear"], ["zoom"], 4, 11, 10, 14, 14, 16]
              },
              "paint": {
                "text-color": "$labelColor",
                "text-halo-color": "$labelHalo",
                "text-halo-width": 1.6
              }
            },
            {
              "id": "road-labels",
              "type": "symbol",
              "source": "openmaptiles",
              "source-layer": "transportation_name",
              "minzoom": 12,
              "layout": {
                "symbol-placement": "line",
                "text-field": ["coalesce", ["get", "ref"], ["get", "name"]],
                "text-font": ["Noto Sans Regular"],
                "text-size": 11
              },
              "paint": {
                "text-color": "$labelColor",
                "text-halo-color": "$labelHalo",
                "text-halo-width": 1.4
              }
            }
          ]
        }
        """.trimIndent()
    }
}