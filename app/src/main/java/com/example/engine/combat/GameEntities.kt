package com.example.engine.combat

import com.example.model.AircraftType
import com.example.model.ArenaType
import com.example.model.DifficultyTier
import com.example.model.DropItemType
import com.example.model.GameMode
import com.example.model.MatchUpgradeState
import com.example.model.TeamColor
import com.example.model.TransformForm
import com.example.model.WeaponType

data class CombatUnit(
    val id: String,
    val callsign: String,
    val isBot: Boolean,
    val aircraft: AircraftType,
    var team: TeamColor,
    var x: Float,
    var y: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var angleDeg: Float = 0f,
    var hp: Float,
    var maxHp: Float,
    var armor: Float,
    var maxArmor: Float,
    var primaryWeapon: WeaponType = WeaponType.MACHINE_GUN,
    var selectedOrdnance: WeaponType = WeaponType.HOMING_MISSILE,
    var transformForm: TransformForm = TransformForm.NONE,
    var transformExpiresAtMs: Long = 0L,
    var personalDifficulty: DifficultyTier = DifficultyTier.NORMAL,
    var upgrades: MatchUpgradeState = MatchUpgradeState(),
    var kills: Int = 0,
    var assists: Int = 0,
    var deaths: Int = 0,
    var score: Int = 0,
    var killStreak: Int = 0,
    var lastDamageAtMs: Long = 0L,
    var lastPrimaryFireAtMs: Long = 0L,
    var lastMissileFiredAtMs: Long = -4000L,
    var boostEnergy: Float = 100f,
    var isBoosting: Boolean = false,
    var shieldActiveUntilMs: Long = 0L,
    var doubleDamageUntilMs: Long = 0L,
    var tripleShotUntilMs: Long = 0L,
    var rapidFireUntilMs: Long = 0L,
    var regenBoostUntilMs: Long = 0L,
    var droneUntilMs: Long = 0L,
    var timeFreezeUntilMs: Long = 0L,
    var isDivine: Boolean = false,
    var divineExpiresAtMs: Long = 0L,
    var isEvilBoss: Boolean = false,
    var evilExpiresAtMs: Long = 0L,
    var isMbgBoss: Boolean = false,
    var mbgBossExpiresAtMs: Long = 0L,
    var mbgBossVariantSeed: Int = 0,
    var isRegenHealthActive: Boolean = false,
    var isRegenArmorActive: Boolean = false,
    var damageFlashAlpha: Float = 0f,
    var respawnAtMs: Long = 0L,
    var aiTargetId: String? = null,
    var aiDecisionAtMs: Long = 0L,
    var isEvadingNow: Boolean = false,
    val damagedByMap: MutableMap<String, Long> = mutableMapOf()
) {
    val isAlive: Boolean get() = hp > 0f
}

data class Projectile(
    val id: String,
    val ownerId: String,
    val ownerIsBot: Boolean,
    val ownerIsMbgBoss: Boolean,
    val ownerTeam: TeamColor,
    val weapon: WeaponType,
    var x: Float,
    var y: Float,
    var vx: Float,
    var vy: Float,
    var angleDeg: Float,
    val damage: Float,
    val radius: Float,
    val createdAtMs: Long,
    val ttlMs: Long,
    var targetId: String? = null
)

data class ArenaDropItem(
    val id: String,
    val type: DropItemType,
    var x: Float,
    var y: Float,
    var vx: Float = 0f,
    var vy: Float = 0f,
    val spawnedAtMs: Long,
    var isChasingBot: Boolean = false,
    var pulsePhase: Float = 0f
)

data class HazardZone(
    val id: String,
    val ownerId: String,
    val ownerIsMbgBoss: Boolean,
    val ownerTeam: TeamColor,
    val kind: HazardKind,
    val x: Float,
    val y: Float,
    val radius: Float,
    val createdAtMs: Long,
    val expiresAtMs: Long,
    val dps: Float
)

enum class HazardKind {
    BLACK_HOLE,
    ORBITAL_STRIKE,
    EMP_PULSE,
    METEOR_BLAST
}

data class ArenaParticle(
    var active: Boolean = false,
    var x: Float = 0f,
    var y: Float = 0f,
    var vx: Float = 0f,
    var vy: Float = 0f,
    var lifeMs: Float = 0f,
    var maxLifeMs: Float = 500f,
    var size: Float = 6f,
    var colorHex: Long = 0xFFFFB300,
    var kind: ParticleKind = ParticleKind.SPARK
)

enum class ParticleKind {
    SPARK,
    SMOKE,
    FIRE,
    THRUSTER,
    LIGHTNING,
    WEATHER_RAIN,
    WEATHER_SNOW,
    WEATHER_EMBER,
    SHOCKWAVE
}

class ParticlePool(val capacity: Int) {
    val items = Array(capacity) { ArenaParticle() }
    private var cursor = 0

    fun spawn(
        x: Float,
        y: Float,
        vx: Float,
        vy: Float,
        maxLifeMs: Float,
        size: Float,
        colorHex: Long,
        kind: ParticleKind
    ) {
        val p = items[cursor]
        cursor = (cursor + 1) % capacity
        p.active = true
        p.x = x
        p.y = y
        p.vx = vx
        p.vy = vy
        p.lifeMs = 0f
        p.maxLifeMs = maxLifeMs
        p.size = size
        p.colorHex = colorHex
        p.kind = kind
    }

    fun step(dtMs: Float) {
        for (p in items) {
            if (!p.active) continue
            p.lifeMs += dtMs
            if (p.lifeMs >= p.maxLifeMs) {
                p.active = false
            } else {
                p.x += p.vx * (dtMs / 1000f)
                p.y += p.vy * (dtMs / 1000f)
            }
        }
    }
}

data class ArenaAlert(
    val id: Long,
    val title: String,
    val subtitle: String,
    val accentColorHex: Long,
    val createdAtMs: Long,
    val expiresAtMs: Long
)

data class ManualInputState(
    val moveX: Float = 0f,
    val moveY: Float = 0f,
    val aimX: Float = 0f,
    val aimY: Float = 0f,
    val hasAimInput: Boolean = false,
    val firingPrimary: Boolean = false,
    val boosting: Boolean = false
)

data class ArenaHudSnapshot(
    val serverTimeMs: Long,
    val arenaType: ArenaType,
    val gameMode: GameMode,
    val effectiveDifficulty: DifficultyTier,
    val personalDifficulty: DifficultyTier,
    val playerUnit: CombatUnit?,
    val missileCooldownRemainingMs: Long,
    val divineRemainingMs: Long,
    val evilBossRemainingMs: Long,
    val mbgBossRemainingMs: Long,
    val teamScores: Map<TeamColor, Int>,
    val teamKills: Map<TeamColor, Int>,
    val teamCounts: Map<TeamColor, Int>,
    val activeBotCount: Int,
    val activeHumanCount: Int,
    val lockedTargetId: String?,
    val activeAlerts: List<ArenaAlert>,
    val waveNumber: Int,
    val unlockedNewDifficulty: DifficultyTier?
)

data class RenderFrameSnapshot(
    val serverTimeMs: Long,
    val localPlayerId: String,
    val arenaType: ArenaType,
    val worldWidth: Float,
    val worldHeight: Float,
    val playerUnit: CombatUnit?,
    val units: List<CombatUnit>,
    val drops: List<ArenaDropItem>,
    val projectiles: List<Projectile>,
    val hazards: List<HazardZone>,
    val particles: List<ArenaParticle>
)

interface CombatAudioCallback {
    fun onSpeakEn(phrase: String, urgent: Boolean = false)
    fun onSpeakId(phrase: String, urgent: Boolean = false)
    fun onPlayFx(fxName: String)
}
