package com.example.model

enum class ArenaType(
    val id: String,
    val displayName: String,
    val subtitle: String,
    val seed: Int,
    val sunAzimuthDeg: Float,
    val sunElevationDeg: Float,
    val weatherKind: WeatherKind,
    val fogAlpha: Float,
    val waterLevel: Float
) {
    MOUNTAIN_WARFARE(
        id = "MOUNTAIN_WARFARE",
        displayName = "Mountain Warfare",
        subtitle = "Alpine ridges, cliffs & deep glacial valleys",
        seed = 104729,
        sunAzimuthDeg = 35f,
        sunElevationDeg = 38f,
        weatherKind = WeatherKind.MIST,
        fogAlpha = 0.16f,
        waterLevel = 0.15f
    ),
    TROPICAL_ISLAND(
        id = "TROPICAL_ISLAND",
        displayName = "Tropical Island",
        subtitle = "Coral reefs, turquoise lagoons & palm peaks",
        seed = 219311,
        sunAzimuthDeg = 55f,
        sunElevationDeg = 60f,
        weatherKind = WeatherKind.CLOUDS,
        fogAlpha = 0.08f,
        waterLevel = 0.45f
    ),
    DENSE_JUNGLE(
        id = "DENSE_JUNGLE",
        displayName = "Dense Jungle",
        subtitle = "Multi-layer canopy, winding rivers & humidity mist",
        seed = 334901,
        sunAzimuthDeg = 42f,
        sunElevationDeg = 52f,
        weatherKind = WeatherKind.RAIN,
        fogAlpha = 0.22f,
        waterLevel = 0.24f
    ),
    URBAN_COMBAT(
        id = "URBAN_COMBAT",
        displayName = "Urban Combat",
        subtitle = "Bombed city blocks, towers, smoke & blast craters",
        seed = 448723,
        sunAzimuthDeg = 28f,
        sunElevationDeg = 34f,
        weatherKind = WeatherKind.SMOKE,
        fogAlpha = 0.18f,
        waterLevel = 0.0f
    ),
    DESERT_CANYON(
        id = "DESERT_CANYON",
        displayName = "Desert Canyon",
        subtitle = "Stratified mesas, deep gorges & wind-carved dunes",
        seed = 552107,
        sunAzimuthDeg = 68f,
        sunElevationDeg = 46f,
        weatherKind = WeatherKind.SANDSTORM,
        fogAlpha = 0.20f,
        waterLevel = 0.0f
    ),
    VOLCANIC_HELL(
        id = "VOLCANIC_HELL",
        displayName = "Volcanic Hell",
        subtitle = "Basalt calderas, molten magma rivers & rising embers",
        seed = 668947,
        sunAzimuthDeg = 20f,
        sunElevationDeg = 30f,
        weatherKind = WeatherKind.ASH_EMBERS,
        fogAlpha = 0.24f,
        waterLevel = 0.28f
    ),
    ARCTIC_STORM(
        id = "ARCTIC_STORM",
        displayName = "Arctic Storm",
        subtitle = "Frozen crevasses, glacial ridges & heavy blizzard",
        seed = 774319,
        sunAzimuthDeg = 15f,
        sunElevationDeg = 24f,
        weatherKind = WeatherKind.BLIZZARD,
        fogAlpha = 0.26f,
        waterLevel = 0.20f
    ),
    INDUSTRIAL_RUINS(
        id = "INDUSTRIAL_RUINS",
        displayName = "Industrial Ruins",
        subtitle = "Refinery craters, rusted pipelines & oil slicks",
        seed = 889123,
        sunAzimuthDeg = 48f,
        sunElevationDeg = 36f,
        weatherKind = WeatherKind.SMOKE,
        fogAlpha = 0.21f,
        waterLevel = 0.12f
    ),
    COASTAL_BATTLEFIELD(
        id = "COASTAL_BATTLEFIELD",
        displayName = "Coastal Battlefield",
        subtitle = "Ocean surf, sea cliffs, bunkers & tidal shoals",
        seed = 991243,
        sunAzimuthDeg = 60f,
        sunElevationDeg = 48f,
        weatherKind = WeatherKind.RAIN,
        fogAlpha = 0.14f,
        waterLevel = 0.48f
    ),
    COSMIC_ANOMALY(
        id = "COSMIC_ANOMALY",
        displayName = "Cosmic Anomaly",
        subtitle = "Shattered obsidian asteroids, nebula rifts & crystals",
        seed = 1122337,
        sunAzimuthDeg = 75f,
        sunElevationDeg = 40f,
        weatherKind = WeatherKind.STARFIELD,
        fogAlpha = 0.15f,
        waterLevel = 0.0f
    );

    companion object {
        fun fromId(raw: String?): ArenaType =
            entries.firstOrNull { it.id == raw } ?: MOUNTAIN_WARFARE
    }
}

enum class WeatherKind {
    MIST,
    CLOUDS,
    RAIN,
    SMOKE,
    SANDSTORM,
    ASH_EMBERS,
    BLIZZARD,
    STARFIELD
}
