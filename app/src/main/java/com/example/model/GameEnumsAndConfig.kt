package com.example.model

enum class TeamColor(val displayName: String, val colorHex: Long) {
    NONE("Free", 0xFF94A3B8),
    BLUE("TEAM BLUE", 0xFF2979FF),
    RED("TEAM RED", 0xFFFF1744),
    GREEN("TEAM GREEN", 0xFF00E676),
    GOLD("TEAM GOLD", 0xFFFFC400);

    companion object {
        val selectableTeams = listOf(BLUE, RED, GREEN, GOLD)
        fun fromName(raw: String?): TeamColor =
            entries.firstOrNull { it.name == raw } ?: BLUE
    }
}

enum class GameMode(val displayName: String, val isTeamBased: Boolean, val isContinuous: Boolean) {
    FREE_FOR_ALL("Free For All", false, false),
    TEAM_DEATHMATCH("Team Deathmatch", true, false),
    TEAM_SURVIVAL("Team Survival", true, false),
    TEAM_BOSS_BATTLE("Team Boss Battle", true, false),
    CONTINUOUS_PLAY("Continuous Play", false, true),
    RANKED_MATCH("Ranked Match", true, false);

    companion object {
        fun fromName(raw: String?): GameMode =
            entries.firstOrNull { it.name == raw } ?: TEAM_DEATHMATCH
    }
}

enum class DifficultyTier(
    val rank: Int,
    val displayName: String,
    val botAiTierName: String,
    val reactionMs: Long,
    val aimLeadFactor: Float,
    val speedMultiplier: Float,
    val damageMultiplier: Float,
    val aggression: Float
) {
    NORMAL(0, "NORMAL", "Beginner/Normal", 520L, 0.35f, 0.88f, 0.85f, 0.50f),
    HARD(1, "HARD", "Normal+", 360L, 0.58f, 1.00f, 1.00f, 0.68f),
    VERY_HARD(2, "VERY HARD", "Advanced", 240L, 0.76f, 1.10f, 1.12f, 0.80f),
    HELL(3, "HELL", "Elite", 150L, 0.90f, 1.20f, 1.24f, 0.92f),
    NIGHTMARE(4, "NIGHTMARE", "Nightmare", 85L, 0.99f, 1.30f, 1.36f, 1.00f);

    fun nextTierOrSelf(): DifficultyTier =
        entries.firstOrNull { it.rank == rank + 1 } ?: this

    companion object {
        fun fromName(raw: String?): DifficultyTier =
            entries.firstOrNull { it.name == raw } ?: NORMAL

        fun normalizeLowest(tiers: List<DifficultyTier>): DifficultyTier =
            tiers.minByOrNull { it.rank } ?: NORMAL
    }
}

enum class PerformanceQuality(
    val displayName: String,
    val terrainScale: Float,
    val maxParticles: Int,
    val enableWeatherParticles: Boolean,
    val enableShadowPass: Boolean
) {
    LOW("LOW", 0.25f, 60, false, false),
    MEDIUM("MEDIUM", 0.45f, 140, true, false),
    HIGH("HIGH", 0.70f, 260, true, true),
    ULTRA("ULTRA", 1.0f, 450, true, true)
}

data class MatchUpgradeState(
    val powerLevel: Int = 0,
    val speedLevel: Int = 0,
    val armorLevel: Int = 0,
    val maxLevel: Int = 5,
    val xp: Int = 0,
    val availablePoints: Int = 1
) {
    val isFullyUpgraded: Boolean
        get() = powerLevel >= maxLevel && speedLevel >= maxLevel && armorLevel >= maxLevel

    fun xpThresholdForNextPoint(): Int = 120 + (powerLevel + speedLevel + armorLevel) * 45
}

data class AutoControlConfig(
    val autoAimEnabled: Boolean = false,
    val autoAimStrength: Float = 0.75f,   // 0f..1f (0-100%)
    val autoEvadeEnabled: Boolean = false,
    val autoShootEnabled: Boolean = false,
    val autoShootRate: Float = 0.85f      // 0f..1f (0-100%)
    // NOTE: AUTO ROAM has been completely removed per specification.
)

data class RoomBotConfig(
    val minBots: Int = 2,
    val maxBots: Int = 12,
    val botsPerPlayer: Int = 4,
    val dynamicBotReduction: Boolean = true,
    val autoBalance: Boolean = true,
    val friendlyFire: Boolean = false
)
