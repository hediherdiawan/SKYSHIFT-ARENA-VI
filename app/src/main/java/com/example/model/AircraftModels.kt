package com.example.model

enum class AircraftType(
    val id: String,
    val displayName: String,
    val category: AircraftCategory,
    val baseMaxHp: Float,
    val baseMaxArmor: Float,
    val baseSpeed: Float,
    val baseHealthRegenPerSec: Float,
    val baseArmorRegenPerSec: Float,
    val primaryColorHex: Long,
    val accentColorHex: Long,
    val description: String
) {
    VALKYRIE(
        id = "VALKYRIE",
        displayName = "Valkyrie Interceptor",
        category = AircraftCategory.CLASSIC,
        baseMaxHp = 100f,
        baseMaxArmor = 60f,
        baseSpeed = 380f,
        baseHealthRegenPerSec = 7.5f,
        baseArmorRegenPerSec = 10f,
        primaryColorHex = 0xFFCBD5E1,
        accentColorHex = 0xFF00E5FF,
        description = "Agile swept-wing air superiority interceptor"
    ),
    RAPTOR(
        id = "RAPTOR",
        displayName = "Raptor Striker",
        category = AircraftCategory.CLASSIC,
        baseMaxHp = 115f,
        baseMaxArmor = 70f,
        baseSpeed = 355f,
        baseHealthRegenPerSec = 8.0f,
        baseArmorRegenPerSec = 11f,
        primaryColorHex = 0xFF64748B,
        accentColorHex = 0xFF38BDF8,
        description = "Stealth twin-engine tactical strike fighter"
    ),
    TITAN_GUNSHIP(
        id = "TITAN_GUNSHIP",
        displayName = "Titan Gunship",
        category = AircraftCategory.CLASSIC,
        baseMaxHp = 145f,
        baseMaxArmor = 100f,
        baseSpeed = 295f,
        baseHealthRegenPerSec = 9.0f,
        baseArmorRegenPerSec = 14f,
        primaryColorHex = 0xFF475569,
        accentColorHex = 0xFFFFB300,
        description = "Heavy armored assault platform with high armor regen"
    ),
    PHANTOM_STEALTH(
        id = "PHANTOM_STEALTH",
        displayName = "Phantom Delta",
        category = AircraftCategory.CLASSIC,
        baseMaxHp = 95f,
        baseMaxArmor = 55f,
        baseSpeed = 415f,
        baseHealthRegenPerSec = 7.0f,
        baseArmorRegenPerSec = 9.5f,
        primaryColorHex = 0xFF1E293B,
        accentColorHex = 0xFFA855F7,
        description = "High-velocity delta stealth craft"
    ),
    MBG_TRAY_SHIP(
        id = "MBG_TRAY_SHIP",
        displayName = "Kapal Nampan MBG",
        category = AircraftCategory.ANOMALY,
        baseMaxHp = 130f,
        baseMaxArmor = 85f,
        baseSpeed = 345f,
        baseHealthRegenPerSec = 10.0f,
        baseArmorRegenPerSec = 13f,
        primaryColorHex = 0xFFE2E8F0,
        accentColorHex = 0xFFE040FB,
        description = "Anomali Nampan MBG bersayap sendok-garpu dengan pendorong nutrisi"
    ),
    STARSHIP_ENTERPRISE(
        id = "STARSHIP_ENTERPRISE",
        displayName = "Kapal Starship",
        category = AircraftCategory.ANOMALY,
        baseMaxHp = 135f,
        baseMaxArmor = 95f,
        baseSpeed = 365f,
        baseHealthRegenPerSec = 9.5f,
        baseArmorRegenPerSec = 14.5f,
        primaryColorHex = 0xFFDDE6F0,
        accentColorHex = 0xFF00E5FF,
        description = "Starship Federation-style dengan saucer hull & twin warp nacelles"
    ),
    BORG_CUBE(
        id = "BORG_CUBE",
        displayName = "Kapal BORG",
        category = AircraftCategory.ANOMALY,
        baseMaxHp = 165f,
        baseMaxArmor = 120f,
        baseSpeed = 285f,
        baseHealthRegenPerSec = 11.5f,
        baseArmorRegenPerSec = 16f,
        primaryColorHex = 0xFF1F2937,
        accentColorHex = 0xFF00E676,
        description = "Kubus BORG berlapis konduit hijau dengan regenerasi adaptif"
    ),
    BLACK_BOAT(
        id = "BLACK_BOAT",
        displayName = "Perahu Hitam",
        category = AircraftCategory.ANOMALY,
        baseMaxHp = 120f,
        baseMaxArmor = 75f,
        baseSpeed = 375f,
        baseHealthRegenPerSec = 8.5f,
        baseArmorRegenPerSec = 11.5f,
        primaryColorHex = 0xFF0F172A,
        accentColorHex = 0xFFFF3D57,
        description = "Perahu tempur hitam terbang berkecepatan tinggi dengan jet kembar"
    );

    companion object {
        fun fromId(raw: String?): AircraftType =
            entries.firstOrNull { it.id == raw } ?: STARSHIP_ENTERPRISE
    }
}

enum class AircraftCategory {
    CLASSIC,
    ANOMALY
}

enum class TransformForm(val displayName: String, val scaleMultiplier: Float, val speedMultiplier: Float) {
    NONE("Normal", 1.0f, 1.0f),
    MBG_TRAY("MBG Mode", 1.22f, 1.15f),
    BOAT("Boat Mode", 1.18f, 1.12f),
    UFO("UFO Mode", 1.15f, 1.25f),
    FLYING_FISH("Flying Fish", 1.05f, 1.32f),
    CAT_MODE("Cat Mode", 1.10f, 1.28f),
    GIANT_MODE("Giant Mode", 1.65f, 0.88f),
    MINI_MODE("Mini Mode", 0.65f, 1.35f),
    RUBBER_PLANE("Rubber Plane", 1.12f, 1.18f),
    CHAOS_MODE("Chaos Mode", 1.25f, 1.40f),
    DIVINE_AVATAR("DIVINE GOD", 1.35f, 1.75f),
    EVIL_COSMIC_BOSS("EVIL COSMIC BOSS", 1.78f, 1.32f),
    MBG_RANDOM_BOSS("MBG BOT BOSS", 1.82f, 1.85f)
}
