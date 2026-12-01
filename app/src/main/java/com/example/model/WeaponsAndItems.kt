package com.example.model

enum class WeaponType(
    val displayName: String,
    val isMissileOrOrdnance: Boolean,
    val baseDamage: Float,
    val fireIntervalMs: Long,
    val projectileSpeed: Float
) {
    MACHINE_GUN("Machine Gun", false, 9f, 110L, 880f),
    LASER("Laser", false, 14f, 160L, 1250f),
    PLASMA_CANNON("Plasma Cannon", false, 22f, 260L, 760f),
    GATLING("Gatling", false, 7f, 65L, 920f),
    ROCKET("Rocket", true, 38f, 4000L, 680f),
    GUIDED_MISSILE("Guided Missile", true, 46f, 4000L, 640f),
    HOMING_MISSILE("Homing Missile", true, 48f, 4000L, 620f),
    CLUSTER_MISSILE("Cluster Missile", true, 54f, 4000L, 580f),
    EMP("EMP", true, 30f, 4000L, 720f),
    NUCLEAR_MISSILE("Nuclear Missile", true, 95f, 4000L, 500f),
    MEGA_LASER("Mega Laser", true, 68f, 4000L, 1400f),
    ORBITAL_STRIKE("Orbital Strike", true, 80f, 4000L, 0f),
    BLACK_HOLE("Black Hole", true, 55f, 4000L, 320f),
    LIGHTNING("Lightning", true, 44f, 4000L, 1100f)
}

enum class ItemCategory {
    REGULAR,
    RARE,
    ANOMALY,
    DIVINE,
    EVIL,
    MBG_BOT_CHAOS
}

enum class DropItemType(
    val displayName: String,
    val category: ItemCategory,
    val durationMs: Long,
    val humanCanPickup: Boolean,
    val botCanPickup: Boolean
) {
    // Regular (12)
    HEALTH_REPAIR("Health Repair", ItemCategory.REGULAR, 0L, true, true),
    ARMOR_REPAIR("Armor Repair", ItemCategory.REGULAR, 0L, true, true),
    FULL_REPAIR("Full Repair", ItemCategory.REGULAR, 0L, true, true),
    ENERGY_SHIELD("Energy Shield", ItemCategory.REGULAR, 6000L, true, true),
    SPEED_BOOST("Speed Boost", ItemCategory.REGULAR, 5000L, true, true),
    DOUBLE_DAMAGE("Double Damage", ItemCategory.REGULAR, 6000L, true, true),
    TRIPLE_SHOT("Triple Shot", ItemCategory.REGULAR, 6500L, true, true),
    RAPID_FIRE("Rapid Fire", ItemCategory.REGULAR, 5500L, true, true),
    MISSILE_REFILL("Missile Refill", ItemCategory.REGULAR, 0L, true, true),
    ARMOR_UPGRADE("Armor Upgrade", ItemCategory.REGULAR, 0L, true, true),
    DRONE_COMPANION("Drone Companion", ItemCategory.REGULAR, 10000L, true, true),
    REGENERATION_BOOST("Regeneration Boost", ItemCategory.REGULAR, 8000L, true, true),

    // Rare (8)
    NUCLEAR_MISSILE("Nuclear Missile", ItemCategory.RARE, 0L, true, true),
    MEGA_LASER("Mega Laser", ItemCategory.RARE, 4000L, true, true),
    BLACK_HOLE("Black Hole", ItemCategory.RARE, 0L, true, true),
    TIME_FREEZE("Time Freeze", ItemCategory.RARE, 3500L, true, true),
    LIGHTNING_STORM("Lightning Storm", ItemCategory.RARE, 4500L, true, true),
    METEOR_SHOWER("Meteor Shower", ItemCategory.RARE, 4500L, true, true),
    PHANTOM_CLONE("Phantom Clone", ItemCategory.RARE, 7000L, true, true),
    GRAVITY_BOMB("Gravity Bomb", ItemCategory.RARE, 0L, true, true),

    // Anomaly (9)
    MBG_TRANSFORMATION("MBG Transformation", ItemCategory.ANOMALY, 7000L, true, true),
    BOAT_TRANSFORMATION("Boat Transformation", ItemCategory.ANOMALY, 7000L, true, true),
    UFO_TRANSFORMATION("UFO Transformation", ItemCategory.ANOMALY, 7000L, true, true),
    FLYING_FISH("Flying Fish", ItemCategory.ANOMALY, 6500L, true, true),
    CAT_MODE("Cat Mode", ItemCategory.ANOMALY, 6500L, true, true),
    GIANT_MODE("Giant Mode", ItemCategory.ANOMALY, 6000L, true, true),
    MINI_MODE("Mini Mode", ItemCategory.ANOMALY, 6000L, true, true),
    RUBBER_PLANE("Rubber Plane", ItemCategory.ANOMALY, 6500L, true, true),
    CHAOS_MODE("Chaos Mode", ItemCategory.ANOMALY, 6000L, true, true),

    // Special Event Drops
    DIVINE_DROP("DIVINE DROP - DEWA", ItemCategory.DIVINE, 3000L, humanCanPickup = true, botCanPickup = false),
    EVIL_DROP("EVIL DROP - COSMIC BOSS", ItemCategory.EVIL, 3000L, humanCanPickup = true, botCanPickup = false),
    MBG_TRAY_MAGNET("MBG TRAY - BOT CHAOS MAGNET", ItemCategory.MBG_BOT_CHAOS, 4000L, humanCanPickup = false, botCanPickup = true)
}
