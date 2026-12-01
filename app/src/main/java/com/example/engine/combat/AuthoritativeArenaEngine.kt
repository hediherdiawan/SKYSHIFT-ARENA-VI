package com.example.engine.combat

import com.example.engine.terrain.TerrainBundle
import com.example.engine.terrain.TerrainGenerator
import com.example.model.AircraftType
import com.example.model.ArenaType
import com.example.model.AutoControlConfig
import com.example.model.DifficultyTier
import com.example.model.DropItemType
import com.example.model.GameMode
import com.example.model.ItemCategory
import com.example.model.PerformanceQuality
import com.example.model.RoomBotConfig
import com.example.model.TeamColor
import com.example.model.TransformForm
import com.example.model.WeaponType
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

class AuthoritativeArenaEngine(
    val arenaType: ArenaType,
    val gameMode: GameMode,
    val botConfig: RoomBotConfig = RoomBotConfig(),
    val quality: PerformanceQuality = PerformanceQuality.HIGH,
    private val audioCallback: CombatAudioCallback? = null,
    headless: Boolean = false
) {
    companion object {
        const val MISSILE_COOLDOWN_MS = 4000L
        const val DIVINE_DURATION_MS = 3000L
        const val EVIL_DURATION_MS = 3000L
        const val MBG_BOSS_DURATION_MS = 4000L
        const val HEALTH_REGEN_DELAY_MS = 3200L
        const val ARMOR_REGEN_DELAY_MS = 2200L
        const val RESPAWN_DELAY_MS = 2400L
    }

    val terrain: TerrainBundle = if (headless) {
        TerrainGenerator.generateHeadless(arenaType, quality)
    } else {
        TerrainGenerator.getOrGenerate(arenaType, quality)
    }
    val worldWidth: Float = terrain.worldWidth
    val worldHeight: Float = terrain.worldHeight
    val particles = ParticlePool(quality.maxParticles)

    val units = linkedMapOf<String, CombatUnit>()
    val projectiles = mutableListOf<Projectile>()
    val drops = mutableListOf<ArenaDropItem>()
    val hazards = mutableListOf<HazardZone>()
    val alerts = mutableListOf<ArenaAlert>()

    var serverTimeMs: Long = 10_000L
        private set
    var effectiveDifficulty: DifficultyTier = DifficultyTier.NORMAL
        private set
    var waveNumber: Int = 1
        private set
    var localPlayerId: String = "human_local"
        private set
    var unlockedNewDifficulty: DifficultyTier? = null
        private set

    @Volatile var autoControl = AutoControlConfig()
    @Volatile var manualInput = ManualInputState()

    private val engineLock = Any()
    private val rng = Random(arenaType.seed + 77)
    private var idSeq = 0L
    private var lastDropSpawnAtMs = 0L
    private var lastMbgChimeAtMs = 0L
    private var lastSurvivalXpAtMs = 0L
    private var lastWaveAtMs = 0L
    private var lastWarningVoiceAtMs = 0L

    var activeEvilBossId: String? = null
        private set
    var activeMbgBossId: String? = null
        private set

    fun initializeMatch(
        humanPlayerId: String,
        callsign: String,
        aircraft: AircraftType,
        preferredTeam: TeamColor,
        personalDifficulty: DifficultyTier,
        nowMs: Long = 10_000L
    ) = synchronized(engineLock) {
        serverTimeMs = nowMs
        localPlayerId = humanPlayerId
        units.clear()
        projectiles.clear()
        drops.clear()
        hazards.clear()
        alerts.clear()
        activeEvilBossId = null
        activeMbgBossId = null
        unlockedNewDifficulty = null
        lastDropSpawnAtMs = nowMs
        lastSurvivalXpAtMs = nowMs
        lastWaveAtMs = nowMs

        joinHumanInternal(
            playerId = humanPlayerId,
            callsign = callsign,
            aircraft = aircraft,
            requestedTeam = preferredTeam,
            personalDifficulty = personalDifficulty,
            notifyJoin = false
        )
        reconcileBots()
        spawnInitialDrops()
    }

    fun joinHumanLate(
        playerId: String,
        callsign: String,
        aircraft: AircraftType,
        requestedTeam: TeamColor,
        personalDifficulty: DifficultyTier
    ): List<String> = synchronized(engineLock) {
        val unit = joinHumanInternal(
            playerId = playerId,
            callsign = callsign,
            aircraft = aircraft,
            requestedTeam = requestedTeam,
            personalDifficulty = personalDifficulty,
            notifyJoin = true
        )
        val removedBots = reconcileBots()
        pushAlert(
            title = "PLAYER JOINED",
            subtitle = "${unit.callsign} deployed to ${unit.team.displayName} (Safe Spawn)",
            accentColorHex = unit.team.colorHex,
            durationMs = 3200L
        )
        removedBots
    }

    fun leaveHuman(playerId: String) = synchronized(engineLock) {
        units.remove(playerId)
        if (activeEvilBossId == playerId) {
            activeEvilBossId = null
        }
        recalculateRoomDifficulty()
        reconcileBots()
    }

    private fun joinHumanInternal(
        playerId: String,
        callsign: String,
        aircraft: AircraftType,
        requestedTeam: TeamColor,
        personalDifficulty: DifficultyTier,
        notifyJoin: Boolean
    ): CombatUnit {
        units[playerId]?.let { return it }
        val team = assignTeam(requestedTeam)
        val (sx, sy) = findSafeSpawn()
        val unit = CombatUnit(
            id = playerId,
            callsign = callsign,
            isBot = false,
            aircraft = aircraft,
            team = team,
            x = sx,
            y = sy,
            angleDeg = -90f,
            hp = aircraft.baseMaxHp,
            maxHp = aircraft.baseMaxHp,
            armor = aircraft.baseMaxArmor,
            maxArmor = aircraft.baseMaxArmor,
            personalDifficulty = personalDifficulty,
            lastDamageAtMs = serverTimeMs - 5000L,
            lastMissileFiredAtMs = serverTimeMs - MISSILE_COOLDOWN_MS
        )
        units[playerId] = unit
        recalculateRoomDifficulty()
        if (notifyJoin) {
            audioCallback?.onPlayFx("ITEM_PICKUP")
        }
        return unit
    }

    fun assignTeam(requestedTeam: TeamColor): TeamColor {
        if (!gameMode.isTeamBased) return TeamColor.NONE
        val counts = TeamColor.selectableTeams.associateWith { t ->
            units.values.count { it.team == t }
        }
        if (requestedTeam in TeamColor.selectableTeams) {
            if (!botConfig.autoBalance) return requestedTeam
            val minCount = counts.values.minOrNull() ?: 0
            if ((counts[requestedTeam] ?: 0) <= minCount + 1) return requestedTeam
        }
        return counts.minByOrNull { it.value }?.key ?: TeamColor.BLUE
    }

    fun recalculateRoomDifficulty(): DifficultyTier {
        val humans = units.values.filter { !it.isBot }
        effectiveDifficulty = if (humans.isEmpty()) {
            DifficultyTier.NORMAL
        } else {
            DifficultyTier.normalizeLowest(humans.map { it.personalDifficulty })
        }
        return effectiveDifficulty
    }

    fun reconcileBots(): List<String> = synchronized(engineLock) {
        val humans = units.values.filter { !it.isBot }
        val bots = units.values.filter { it.isBot }.toMutableList()
        val desiredRaw = if (humans.isEmpty()) {
            botConfig.minBots
        } else if (botConfig.dynamicBotReduction) {
            val baseBots = max(botConfig.minBots, botConfig.botsPerPlayer)
            (baseBots - max(0, humans.size - 1)).coerceIn(botConfig.minBots, botConfig.maxBots)
        } else {
            (humans.size * botConfig.botsPerPlayer).coerceIn(botConfig.minBots, botConfig.maxBots)
        }

        val removed = mutableListOf<String>()
        while (bots.size > desiredRaw) {
            // NEVER remove a Bot currently transformed as MBG Boss!
            val removable = bots.filter { !it.isMbgBoss && it.id != activeMbgBossId }
            if (removable.isEmpty()) break
            val victim = removable[rng.nextInt(removable.size)]
            units.remove(victim.id)
            bots.remove(victim)
            removed.add(victim.id)
        }

        val aircraftPool = AircraftType.entries
        while (bots.size < desiredRaw) {
            idSeq++
            val botId = "bot_$idSeq"
            val (sx, sy) = findSafeSpawn()
            val craft = aircraftPool[(idSeq % aircraftPool.size).toInt()]
            val team = assignTeam(TeamColor.NONE)
            val bot = CombatUnit(
                id = botId,
                callsign = "ACE-BOT-$idSeq",
                isBot = true,
                aircraft = craft,
                team = team,
                x = sx,
                y = sy,
                angleDeg = rng.nextFloat() * 360f,
                hp = craft.baseMaxHp,
                maxHp = craft.baseMaxHp,
                armor = craft.baseMaxArmor,
                maxArmor = craft.baseMaxArmor,
                primaryWeapon = listOf(WeaponType.MACHINE_GUN, WeaponType.LASER, WeaponType.PLASMA_CANNON, WeaponType.GATLING)[(idSeq % 4).toInt()],
                selectedOrdnance = listOf(WeaponType.ROCKET, WeaponType.GUIDED_MISSILE, WeaponType.HOMING_MISSILE)[(idSeq % 3).toInt()],
                lastDamageAtMs = serverTimeMs - 5000L,
                lastMissileFiredAtMs = serverTimeMs - MISSILE_COOLDOWN_MS
            )
            units[botId] = bot
            bots.add(bot)
        }
        removed
    }

    fun findSafeSpawn(): Pair<Float, Float> {
        var bestX = worldWidth * 0.5f
        var bestY = worldHeight * 0.5f
        var bestDist = -1f
        for (i in 0 until 24) {
            val cx = 200f + rng.nextFloat() * (worldWidth - 400f)
            val cy = 200f + rng.nextFloat() * (worldHeight - 400f)
            if (terrain.obstacles.any { hypot(it.x - cx, it.y - cy) < it.radius + 55f }) continue
            var minDist = Float.MAX_VALUE
            for (u in units.values) {
                if (!u.isAlive) continue
                val d = hypot(u.x - cx, u.y - cy)
                if (d < minDist) minDist = d
            }
            if (minDist > bestDist) {
                bestDist = minDist
                bestX = cx
                bestY = cy
            }
        }
        return bestX to bestY
    }

    private fun spawnInitialDrops() {
        spawnDrop(DropItemType.HEALTH_REPAIR, worldWidth * 0.3f, worldHeight * 0.4f)
        spawnDrop(DropItemType.ARMOR_REPAIR, worldWidth * 0.7f, worldHeight * 0.6f)
        spawnDrop(DropItemType.MBG_TRAY_MAGNET, worldWidth * 0.5f, worldHeight * 0.35f)
    }

    fun spawnDrop(type: DropItemType, x: Float, y: Float): ArenaDropItem = synchronized(engineLock) {
        idSeq++
        val item = ArenaDropItem(
            id = "drop_$idSeq",
            type = type,
            x = x.coerceIn(120f, worldWidth - 120f),
            y = y.coerceIn(120f, worldHeight - 120f),
            spawnedAtMs = serverTimeMs
        )
        drops.add(item)
        item
    }

    fun spawnSpecialDropForTest(type: DropItemType, nearUnitId: String = localPlayerId): ArenaDropItem? = synchronized(engineLock) {
        val player = units[nearUnitId] ?: return@synchronized null
        val x = if (type == DropItemType.MBG_TRAY_MAGNET) {
            units.values.firstOrNull { it.isBot }?.x?.plus(120f) ?: (player.x + 180f)
        } else {
            player.x + 24f
        }
        val y = if (type == DropItemType.MBG_TRAY_MAGNET) {
            units.values.firstOrNull { it.isBot }?.y ?: player.y
        } else {
            player.y + 24f
        }
        spawnDrop(type, x, y)
    }

    fun getUnitSnapshot(unitId: String): CombatUnit? = synchronized(engineLock) {
        units[unitId]?.copy(damagedByMap = mutableMapOf())
    }

    fun cyclePrimaryWeapon(unitId: String): WeaponType? = synchronized(engineLock) {
        val u = units[unitId] ?: return@synchronized null
        val primaries = WeaponType.entries.filter { !it.isMissileOrOrdnance }
        val next = primaries[(primaries.indexOf(u.primaryWeapon) + 1) % primaries.size]
        u.primaryWeapon = next
        next
    }

    fun cycleOrdnance(unitId: String): WeaponType? = synchronized(engineLock) {
        val u = units[unitId] ?: return@synchronized null
        val ord = WeaponType.entries.filter { it.isMissileOrOrdnance }
        val next = ord[(ord.indexOf(u.selectedOrdnance) + 1) % ord.size]
        u.selectedOrdnance = next
        next
    }

    fun upgradeUnitStat(unitId: String, stat: UpgradeStat): Boolean = synchronized(engineLock) {
        val u = units[unitId] ?: return@synchronized false
        val up = u.upgrades
        if (up.availablePoints <= 0) return@synchronized false
        val updated = when (stat) {
            UpgradeStat.POWER -> if (up.powerLevel < up.maxLevel) up.copy(powerLevel = up.powerLevel + 1, availablePoints = up.availablePoints - 1) else return@synchronized false
            UpgradeStat.SPEED -> if (up.speedLevel < up.maxLevel) up.copy(speedLevel = up.speedLevel + 1, availablePoints = up.availablePoints - 1) else return@synchronized false
            UpgradeStat.ARMOR -> if (up.armorLevel < up.maxLevel) up.copy(armorLevel = up.armorLevel + 1, availablePoints = up.availablePoints - 1) else return@synchronized false
        }
        u.upgrades = updated
        if (stat == UpgradeStat.ARMOR) {
            val bonusArmor = 18f
            u.maxArmor += bonusArmor
            u.armor = min(u.maxArmor, u.armor + bonusArmor)
        }
        if (updated.isFullyUpgraded && !u.isBot) {
            val nextDiff = u.personalDifficulty.nextTierOrSelf()
            if (nextDiff != u.personalDifficulty) {
                u.personalDifficulty = nextDiff
                unlockedNewDifficulty = nextDiff
                recalculateRoomDifficulty()
                pushAlert(
                    title = "FULL UPGRADE ACHIEVED!",
                    subtitle = "Unlocked Difficulty: ${nextDiff.displayName}",
                    accentColorHex = 0xFFFFD54F,
                    durationMs = 4000L
                )
            }
        }
        audioCallback?.onPlayFx("ITEM_PICKUP")
        true
    }

    fun activateShield(unitId: String): Boolean = synchronized(engineLock) {
        val u = units[unitId] ?: return@synchronized false
        if (!u.isAlive || u.boostEnergy < 25f) return@synchronized false
        u.boostEnergy -= 25f
        u.shieldActiveUntilMs = serverTimeMs + 3500L
        audioCallback?.onPlayFx("SHIELD_UP")
        true
    }

    fun activateTransform(unitId: String): Boolean = synchronized(engineLock) {
        val u = units[unitId] ?: return@synchronized false
        if (!u.isAlive) return@synchronized false
        val nextForm = when (u.aircraft) {
            AircraftType.MBG_TRAY_SHIP -> TransformForm.MBG_TRAY
            AircraftType.BLACK_BOAT -> TransformForm.BOAT
            AircraftType.BORG_CUBE -> TransformForm.CHAOS_MODE
            else -> TransformForm.UFO
        }
        u.transformForm = if (u.transformForm == TransformForm.NONE) nextForm else TransformForm.NONE
        u.transformExpiresAtMs = if (u.transformForm == TransformForm.NONE) 0L else serverTimeMs + 8000L
        audioCallback?.onPlayFx("ITEM_PICKUP")
        true
    }

    fun activateSpecial(unitId: String): Boolean = synchronized(engineLock) {
        val u = units[unitId] ?: return@synchronized false
        if (!u.isAlive) return@synchronized false
        fireMissileOrOrdnance(unitId, WeaponType.ORBITAL_STRIKE)
    }

    fun firePrimary(unitId: String): Boolean = synchronized(engineLock) {
        val u = units[unitId] ?: return@synchronized false
        if (!u.isAlive) return@synchronized false
        if (!u.isBot && autoControl.autoEvadeEnabled && !u.isDivine) return@synchronized false

        val rapidScale = if (serverTimeMs < u.rapidFireUntilMs || u.isDivine) 0.55f else 1.0f
        val interval = (u.primaryWeapon.fireIntervalMs * rapidScale).toLong()
        if (serverTimeMs - u.lastPrimaryFireAtMs < interval) return@synchronized false
        u.lastPrimaryFireAtMs = serverTimeMs

        val dmgMult = (1f + u.upgrades.powerLevel * 0.16f) *
            (if (serverTimeMs < u.doubleDamageUntilMs) 2f else 1f) *
            (if (u.isDivine || u.isEvilBoss || u.isMbgBoss) 1.55f else 1f) *
            (if (u.isBot) effectiveDifficulty.damageMultiplier else 1f)

        val triple = serverTimeMs < u.tripleShotUntilMs || u.isDivine || u.isEvilBoss || u.isMbgBoss
        val offsets = if (triple) listOf(-10f, 0f, 10f) else listOf(0f)
        for (off in offsets) {
            spawnProjectile(u, u.primaryWeapon, u.angleDeg + off, u.primaryWeapon.baseDamage * dmgMult)
        }
        if (u.id == localPlayerId) {
            val fx = when (u.primaryWeapon) {
                WeaponType.LASER -> "LASER"
                WeaponType.PLASMA_CANNON -> "PLASMA"
                else -> "GUNFIRE"
            }
            audioCallback?.onPlayFx(fx)
        }
        true
    }

    fun fireMissileOrOrdnance(unitId: String, ordnanceOverride: WeaponType? = null): Boolean = synchronized(engineLock) {
        val u = units[unitId] ?: return@synchronized false
        if (!u.isAlive) return@synchronized false
        if (!u.isBot && autoControl.autoEvadeEnabled && !u.isDivine) return@synchronized false
        // STRICT 4.0s MISSILE COOLDOWN
        if (serverTimeMs - u.lastMissileFiredAtMs < MISSILE_COOLDOWN_MS) return@synchronized false

        val weapon = ordnanceOverride ?: u.selectedOrdnance
        if (!weapon.isMissileOrOrdnance) return@synchronized false
        u.lastMissileFiredAtMs = serverTimeMs

        val dmgMult = (1f + u.upgrades.powerLevel * 0.20f) *
            (if (serverTimeMs < u.doubleDamageUntilMs) 2f else 1f) *
            (if (u.isBot) effectiveDifficulty.damageMultiplier else 1f)

        when (weapon) {
            WeaponType.CLUSTER_MISSILE -> {
                for (off in listOf(-14f, 0f, 14f)) {
                    spawnProjectile(u, weapon, u.angleDeg + off, weapon.baseDamage * 0.55f * dmgMult)
                }
            }
            WeaponType.ORBITAL_STRIKE -> {
                val target = selectBestTarget(u)
                val hx = target?.x ?: (u.x + cos(Math.toRadians(u.angleDeg.toDouble())).toFloat() * 260f)
                val hy = target?.y ?: (u.y + sin(Math.toRadians(u.angleDeg.toDouble())).toFloat() * 260f)
                idSeq++
                hazards.add(
                    HazardZone(
                        id = "haz_$idSeq",
                        ownerId = u.id,
                        ownerIsMbgBoss = u.isMbgBoss,
                        ownerTeam = u.team,
                        kind = HazardKind.ORBITAL_STRIKE,
                        x = hx,
                        y = hy,
                        radius = 125f,
                        createdAtMs = serverTimeMs,
                        expiresAtMs = serverTimeMs + 1600L,
                        dps = 95f * dmgMult
                    )
                )
            }
            WeaponType.BLACK_HOLE -> {
                val rad = Math.toRadians(u.angleDeg.toDouble())
                idSeq++
                hazards.add(
                    HazardZone(
                        id = "haz_$idSeq",
                        ownerId = u.id,
                        ownerIsMbgBoss = u.isMbgBoss,
                        ownerTeam = u.team,
                        kind = HazardKind.BLACK_HOLE,
                        x = u.x + cos(rad).toFloat() * 240f,
                        y = u.y + sin(rad).toFloat() * 240f,
                        radius = 165f,
                        createdAtMs = serverTimeMs,
                        expiresAtMs = serverTimeMs + 2800L,
                        dps = 65f * dmgMult
                    )
                )
            }
            else -> {
                val target = selectBestTarget(u)
                spawnProjectile(u, weapon, u.angleDeg, weapon.baseDamage * dmgMult, target?.id)
            }
        }
        if (u.id == localPlayerId) {
            audioCallback?.onPlayFx("MISSILE_LAUNCH")
        }
        true
    }

    private fun spawnProjectile(
        owner: CombatUnit,
        weapon: WeaponType,
        angleDeg: Float,
        damage: Float,
        targetId: String? = null
    ) {
        idSeq++
        val rad = Math.toRadians(angleDeg.toDouble())
        val speed = max(220f, weapon.projectileSpeed)
        projectiles.add(
            Projectile(
                id = "proj_$idSeq",
                ownerId = owner.id,
                ownerIsBot = owner.isBot,
                ownerIsMbgBoss = owner.isMbgBoss,
                ownerTeam = owner.team,
                weapon = weapon,
                x = owner.x + cos(rad).toFloat() * 28f,
                y = owner.y + sin(rad).toFloat() * 28f,
                vx = cos(rad).toFloat() * speed,
                vy = sin(rad).toFloat() * speed,
                angleDeg = angleDeg,
                damage = damage,
                radius = if (weapon == WeaponType.NUCLEAR_MISSILE) 18f else if (weapon.isMissileOrOrdnance) 11f else 6f,
                createdAtMs = serverTimeMs,
                ttlMs = if (weapon.isMissileOrOrdnance) 3600L else 1700L,
                targetId = targetId
            )
        )
    }

    fun step(dtMs: Long) = synchronized(engineLock) {
        val clampedDt = dtMs.coerceIn(1L, 50L)
        val dtSec = clampedDt / 1000f
        serverTimeMs += clampedDt

        // Clean expired alerts & hazards
        alerts.removeAll { serverTimeMs >= it.expiresAtMs }
        hazards.removeAll { serverTimeMs >= it.expiresAtMs }

        // Expire special timed states cleanly
        expireSpecialEvents()

        // Periodic item & MBG Tray spawning + survival XP + continuous waves
        handlePeriodicWorldEvents()

        // Update magnetic MBG Tray drops
        updateDrops(dtSec)

        // Step all units (humans, bots, regen, respawns)
        val snapshotUnits = units.values.toList()
        for (u in snapshotUnits) {
            if (!u.isAlive) {
                if (serverTimeMs >= u.respawnAtMs) {
                    respawnUnit(u)
                }
                continue
            }
            u.damageFlashAlpha = max(0f, u.damageFlashAlpha - dtSec * 2.5f)
            updateRegeneration(u, dtSec)
            if (u.isBot) {
                stepBotAi(u, dtSec)
            } else {
                stepHumanControl(u, dtSec)
            }
            integrateUnitMotion(u, dtSec)
        }

        // Step projectiles & hazards
        stepProjectiles(dtSec)
        stepHazards(dtSec)

        // Particle pool & weather
        if (quality.enableWeatherParticles) {
            emitWeatherParticle()
        }
        particles.step(clampedDt.toFloat())
    }

    private fun expireSpecialEvents() {
        for (u in units.values) {
            if (u.transformForm != TransformForm.NONE && u.transformExpiresAtMs in 1..serverTimeMs) {
                if (!u.isDivine && !u.isEvilBoss && !u.isMbgBoss) {
                    u.transformForm = TransformForm.NONE
                }
            }
            if (u.isDivine && serverTimeMs >= u.divineExpiresAtMs) {
                u.isDivine = false
                u.transformForm = TransformForm.NONE
            }
            if (u.isEvilBoss && serverTimeMs >= u.evilExpiresAtMs) {
                u.isEvilBoss = false
                u.transformForm = TransformForm.NONE
                u.maxHp = u.aircraft.baseMaxHp
                u.hp = min(u.hp, u.maxHp)
                u.maxArmor = u.aircraft.baseMaxArmor + u.upgrades.armorLevel * 18f
                u.armor = min(u.armor, u.maxArmor)
                if (activeEvilBossId == u.id) activeEvilBossId = null
            }
            if (u.isMbgBoss && serverTimeMs >= u.mbgBossExpiresAtMs) {
                u.isMbgBoss = false
                u.transformForm = TransformForm.NONE
                u.maxHp = u.aircraft.baseMaxHp
                u.hp = min(u.hp, u.maxHp)
                u.maxArmor = u.aircraft.baseMaxArmor
                u.armor = min(u.armor, u.maxArmor)
                if (activeMbgBossId == u.id) activeMbgBossId = null
            }
        }
    }

    private fun handlePeriodicWorldEvents() {
        if (serverTimeMs - lastDropSpawnAtMs >= 5500L && drops.size < 10) {
            lastDropSpawnAtMs = serverTimeMs
            val roll = rng.nextFloat()
            val type = when {
                roll < 0.10f -> DropItemType.MBG_TRAY_MAGNET
                roll < 0.16f -> DropItemType.DIVINE_DROP
                roll < 0.22f -> DropItemType.EVIL_DROP
                roll < 0.45f -> DropItemType.entries.filter { it.category == ItemCategory.RARE }.random(rng)
                roll < 0.65f -> DropItemType.entries.filter { it.category == ItemCategory.ANOMALY }.random(rng)
                else -> DropItemType.entries.filter { it.category == ItemCategory.REGULAR }.random(rng)
            }
            val (dx, dy) = findSafeSpawn()
            spawnDrop(type, dx, dy)
        }
        if (serverTimeMs - lastSurvivalXpAtMs >= 3000L) {
            lastSurvivalXpAtMs = serverTimeMs
            for (u in units.values) {
                if (!u.isBot && u.isAlive) {
                    grantXp(u, 25)
                }
            }
        }
        if (gameMode.isContinuous && serverTimeMs - lastWaveAtMs >= 20_000L) {
            lastWaveAtMs = serverTimeMs
            waveNumber++
            pushAlert("WAVE $waveNumber", "Endless Enemy Reinforcements Inbound", 0xFF00E5FF, 2600L)
        }
    }

    private fun updateDrops(dtSec: Float) {
        val iterator = drops.iterator()
        while (iterator.hasNext()) {
            val drop = iterator.next()
            drop.pulsePhase += dtSec * 4.5f

            if (drop.type == DropItemType.MBG_TRAY_MAGNET) {
                // Magnetically chases nearest BOT only! Never chases human players!
                val nearestBot = units.values
                    .filter { it.isBot && it.isAlive }
                    .minByOrNull { hypot(it.x - drop.x, it.y - drop.y) }
                val dist = if (nearestBot != null) hypot(nearestBot.x - drop.x, nearestBot.y - drop.y) else Float.MAX_VALUE
                if (nearestBot != null && dist <= 1150f) {
                    drop.isChasingBot = true
                    val dx = nearestBot.x - drop.x
                    val dy = nearestBot.y - drop.y
                    val d = max(1f, dist)
                    drop.x += (dx / d) * 270f * dtSec
                    drop.y += (dy / d) * 270f * dtSec
                    if (d < 260f && serverTimeMs - lastMbgChimeAtMs >= 1600L) {
                        lastMbgChimeAtMs = serverTimeMs
                        audioCallback?.onPlayFx("MBG_MAGNET_CHIME")
                    }
                } else {
                    drop.isChasingBot = false
                }
            }

            // Check pickup collision
            var pickedUp = false
            for (u in units.values) {
                if (!u.isAlive) continue
                if (hypot(u.x - drop.x, u.y - drop.y) <= 40f) {
                    if (attemptPickupDrop(u, drop)) {
                        pickedUp = true
                        break
                    }
                }
            }
            if (pickedUp) {
                iterator.remove()
            }
        }
    }

    fun attemptPickupDrop(unit: CombatUnit, drop: ArenaDropItem): Boolean {
        val type = drop.type
        if (!unit.isBot && !type.humanCanPickup) return false
        if (unit.isBot && !type.botCanPickup) return false

        when (type) {
            DropItemType.HEALTH_REPAIR -> unit.hp = min(unit.maxHp, unit.hp + 45f)
            DropItemType.ARMOR_REPAIR -> unit.armor = min(unit.maxArmor, unit.armor + 45f)
            DropItemType.FULL_REPAIR -> {
                unit.hp = unit.maxHp
                unit.armor = unit.maxArmor
            }
            DropItemType.ENERGY_SHIELD -> unit.shieldActiveUntilMs = serverTimeMs + type.durationMs
            DropItemType.SPEED_BOOST -> unit.boostEnergy = 100f
            DropItemType.DOUBLE_DAMAGE -> unit.doubleDamageUntilMs = serverTimeMs + type.durationMs
            DropItemType.TRIPLE_SHOT -> unit.tripleShotUntilMs = serverTimeMs + type.durationMs
            DropItemType.RAPID_FIRE -> unit.rapidFireUntilMs = serverTimeMs + type.durationMs
            DropItemType.MISSILE_REFILL -> unit.lastMissileFiredAtMs = serverTimeMs - MISSILE_COOLDOWN_MS
            DropItemType.ARMOR_UPGRADE -> {
                unit.maxArmor += 20f
                unit.armor = min(unit.maxArmor, unit.armor + 25f)
            }
            DropItemType.DRONE_COMPANION -> unit.droneUntilMs = serverTimeMs + type.durationMs
            DropItemType.REGENERATION_BOOST -> unit.regenBoostUntilMs = serverTimeMs + type.durationMs
            DropItemType.NUCLEAR_MISSILE -> unit.selectedOrdnance = WeaponType.NUCLEAR_MISSILE
            DropItemType.MEGA_LASER -> unit.selectedOrdnance = WeaponType.MEGA_LASER
            DropItemType.BLACK_HOLE -> unit.selectedOrdnance = WeaponType.BLACK_HOLE
            DropItemType.LIGHTNING_STORM -> unit.selectedOrdnance = WeaponType.LIGHTNING
            DropItemType.TIME_FREEZE -> unit.timeFreezeUntilMs = serverTimeMs + type.durationMs
            DropItemType.METEOR_SHOWER, DropItemType.GRAVITY_BOMB, DropItemType.PHANTOM_CLONE -> {
                unit.shieldActiveUntilMs = serverTimeMs + 3000L
                unit.doubleDamageUntilMs = serverTimeMs + 4000L
            }
            DropItemType.MBG_TRANSFORMATION -> applyTransform(unit, TransformForm.MBG_TRAY, type.durationMs)
            DropItemType.BOAT_TRANSFORMATION -> applyTransform(unit, TransformForm.BOAT, type.durationMs)
            DropItemType.UFO_TRANSFORMATION -> applyTransform(unit, TransformForm.UFO, type.durationMs)
            DropItemType.FLYING_FISH -> applyTransform(unit, TransformForm.FLYING_FISH, type.durationMs)
            DropItemType.CAT_MODE -> applyTransform(unit, TransformForm.CAT_MODE, type.durationMs)
            DropItemType.GIANT_MODE -> applyTransform(unit, TransformForm.GIANT_MODE, type.durationMs)
            DropItemType.MINI_MODE -> applyTransform(unit, TransformForm.MINI_MODE, type.durationMs)
            DropItemType.RUBBER_PLANE -> applyTransform(unit, TransformForm.RUBBER_PLANE, type.durationMs)
            DropItemType.CHAOS_MODE -> applyTransform(unit, TransformForm.CHAOS_MODE, type.durationMs)

            DropItemType.DIVINE_DROP -> {
                unit.isDivine = true
                unit.divineExpiresAtMs = serverTimeMs + DIVINE_DURATION_MS
                unit.transformForm = TransformForm.DIVINE_AVATAR
                unit.shieldActiveUntilMs = serverTimeMs + DIVINE_DURATION_MS
                pushAlert("DIVINE POWER ACQUIRED!", "GOD MODE ACTIVATED - 3.0s", 0xFFFFD54F, DIVINE_DURATION_MS)
                audioCallback?.onPlayFx("DIVINE_POWER")
                audioCallback?.onSpeakEn("DIVINE POWER ACQUIRED! GOD MODE ACTIVATED!", urgent = true)
            }
            DropItemType.EVIL_DROP -> {
                unit.isEvilBoss = true
                unit.evilExpiresAtMs = serverTimeMs + EVIL_DURATION_MS
                unit.transformForm = TransformForm.EVIL_COSMIC_BOSS
                unit.maxHp = 280f
                unit.hp = 280f
                unit.maxArmor = 160f
                unit.armor = 160f
                activeEvilBossId = unit.id
                pushAlert("WARNING! COSMIC ENEMY DETECTED!", "MUSUH SEMESTA TELAH MUNCUL! ALL UNITS ATTACK!", 0xFFD50000, EVIL_DURATION_MS)
                audioCallback?.onPlayFx("EVIL_BOSS")
                audioCallback?.onSpeakId("Musuh semesta muncul! Semua unit, serang Boss!", urgent = true)
            }
            DropItemType.MBG_TRAY_MAGNET -> {
                unit.isMbgBoss = true
                unit.mbgBossExpiresAtMs = serverTimeMs + MBG_BOSS_DURATION_MS
                unit.transformForm = TransformForm.MBG_RANDOM_BOSS
                unit.mbgBossVariantSeed = rng.nextInt(1000)
                unit.maxHp = 340f
                unit.hp = 340f
                unit.maxArmor = 200f
                unit.armor = 200f
                activeMbgBossId = unit.id
                pushAlert("MBG ANOMALY DETECTED!", "BOT TELAH BERUBAH MENJADI BOSS! BOT WAR 4.0s!", 0xFFE040FB, MBG_BOSS_DURATION_MS)
                audioCallback?.onPlayFx("MBG_BOSS_ALERT")
                audioCallback?.onSpeakId("Nampan MBG terdeteksi! BOT berubah menjadi Boss!", urgent = true)
            }
        }
        if (!unit.isBot) {
            grantXp(unit, 35)
            if (type.category != ItemCategory.DIVINE && type.category != ItemCategory.EVIL) {
                audioCallback?.onPlayFx("ITEM_PICKUP")
            }
        }
        return true
    }

    private fun applyTransform(unit: CombatUnit, form: TransformForm, durationMs: Long) {
        unit.transformForm = form
        unit.transformExpiresAtMs = serverTimeMs + durationMs
    }

    private fun updateRegeneration(u: CombatUnit, dtSec: Float) {
        val elapsedSinceDamage = serverTimeMs - u.lastDamageAtMs
        val boostMult = if (serverTimeMs < u.regenBoostUntilMs) 1.75f else 1.0f

        if (elapsedSinceDamage >= HEALTH_REGEN_DELAY_MS && u.hp < u.maxHp) {
            u.isRegenHealthActive = true
            val rate = u.aircraft.baseHealthRegenPerSec * (1f + u.upgrades.armorLevel * 0.12f) * boostMult
            u.hp = min(u.maxHp, u.hp + rate * dtSec)
        } else {
            u.isRegenHealthActive = false
        }

        if (elapsedSinceDamage >= ARMOR_REGEN_DELAY_MS && u.armor < u.maxArmor) {
            u.isRegenArmorActive = true
            val rate = u.aircraft.baseArmorRegenPerSec * (1f + u.upgrades.armorLevel * 0.22f) * boostMult
            u.armor = min(unitMaxArmor(u), u.armor + rate * dtSec)
        } else {
            u.isRegenArmorActive = false
        }
    }

    private fun unitMaxArmor(u: CombatUnit): Float = u.maxArmor

    private fun stepHumanControl(u: CombatUnit, dtSec: Float) {
        val maxSpeed = computeMaxSpeed(u)
        // DIVINE DROP OVERRIDE (3.0s full AI overdrive)
        if (u.isDivine) {
            u.isEvadingNow = false
            val evadeVec = computeEvadeVector(u)
            val target = selectBestTarget(u)
            var dirX = evadeVec.first * 0.7f
            var dirY = evadeVec.second * 0.7f
            if (target != null) {
                val dx = target.x - u.x
                val dy = target.y - u.y
                val d = max(1f, hypot(dx, dy))
                val desiredAngle = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
                u.angleDeg = turnToward(u.angleDeg, desiredAngle, 540f * dtSec)
                if (d > 220f) {
                    dirX += dx / d
                    dirY += dy / d
                } else {
                    dirX += -dy / d
                    dirY += dx / d
                }
                firePrimary(u.id)
                fireMissileOrOrdnance(u.id)
            }
            val mag = max(1f, hypot(dirX, dirY))
            u.vx = (dirX / mag) * maxSpeed
            u.vy = (dirY / mag) * maxSpeed
            return
        }

        // PRIORITY 1: AUTO EVADE (disables all attacking while active!)
        if (autoControl.autoEvadeEnabled) {
            val evade = computeEvadeVector(u)
            val hasThreat = hypot(evade.first, evade.second) > 0.05f
            u.isEvadingNow = hasThreat || true
            val moveX = if (hasThreat) evade.first else manualInput.moveX
            val moveY = if (hasThreat) evade.second else manualInput.moveY
            val mag = hypot(moveX, moveY)
            if (mag > 0.05f) {
                val nx = moveX / max(1f, mag)
                val ny = moveY / max(1f, mag)
                u.vx = nx * maxSpeed
                u.vy = ny * maxSpeed
                val desiredAngle = Math.toDegrees(atan2(ny.toDouble(), nx.toDouble())).toFloat()
                u.angleDeg = turnToward(u.angleDeg, desiredAngle, 420f * dtSec)
            } else {
                u.vx *= 0.90f
                u.vy *= 0.90f
            }
            return
        }
        u.isEvadingNow = false

        // PRIORITY 2 & 3: AUTO AIM + AUTO SHOOT
        val target = if (autoControl.autoAimEnabled || autoControl.autoShootEnabled) selectBestTarget(u) else null
        if (autoControl.autoAimEnabled && target != null) {
            val dx = target.x - u.x
            val dy = target.y - u.y
            val desired = Math.toDegrees(atan2(dy.toDouble(), dx.toDouble())).toFloat()
            val turnSpeed = (180f + 420f * autoControl.autoAimStrength) * dtSec
            u.angleDeg = turnToward(u.angleDeg, desired, turnSpeed)
        } else if (manualInput.hasAimInput) {
            val desired = Math.toDegrees(atan2(manualInput.aimY.toDouble(), manualInput.aimX.toDouble())).toFloat()
            u.angleDeg = turnToward(u.angleDeg, desired, 520f * dtSec)
        } else if (hypot(manualInput.moveX, manualInput.moveY) > 0.15f) {
            val desired = Math.toDegrees(atan2(manualInput.moveY.toDouble(), manualInput.moveX.toDouble())).toFloat()
            u.angleDeg = turnToward(u.angleDeg, desired, 380f * dtSec)
        }

        // Movement from Manual Stick
        u.isBoosting = manualInput.boosting && u.boostEnergy > 4f
        if (u.isBoosting) {
            u.boostEnergy = max(0f, u.boostEnergy - 32f * dtSec)
        } else {
            u.boostEnergy = min(100f, u.boostEnergy + 14f * dtSec)
        }
        val moveMag = hypot(manualInput.moveX, manualInput.moveY)
        if (moveMag > 0.05f) {
            val nx = manualInput.moveX / max(1f, moveMag)
            val ny = manualInput.moveY / max(1f, moveMag)
            val speed = maxSpeed * min(1f, moveMag)
            u.vx += (nx * speed - u.vx) * min(1f, dtSec * 8f)
            u.vy += (ny * speed - u.vy) * min(1f, dtSec * 8f)
        } else {
            u.vx *= 0.92f
            u.vy *= 0.92f
        }

        if (manualInput.firingPrimary) {
            firePrimary(u.id)
        } else if (autoControl.autoShootEnabled && target != null && autoControl.autoShootRate > 0.02f) {
            val dist = hypot(target.x - u.x, target.y - u.y)
            if (dist < 1100f) {
                if (rng.nextFloat() <= autoControl.autoShootRate) {
                    firePrimary(u.id)
                }
                if (dist < 850f && autoControl.autoShootRate >= 0.45f) {
                    fireMissileOrOrdnance(u.id)
                }
            }
        }
    }

    private fun stepBotAi(bot: CombatUnit, dtSec: Float) {
        val target = selectBestTarget(bot)
        val evade = computeEvadeVector(bot)
        val maxSpeed = computeMaxSpeed(bot)
        var moveX = evade.first
        var moveY = evade.second

        if (target != null) {
            val dx = target.x - bot.x
            val dy = target.y - bot.y
            val dist = max(1f, hypot(dx, dy))
            // Lead prediction scales with DifficultyTier
            val leadSec = (dist / 850f) * effectiveDifficulty.aimLeadFactor
            val aimX = target.x + target.vx * leadSec - bot.x
            val aimY = target.y + target.vy * leadSec - bot.y
            val desiredAngle = Math.toDegrees(atan2(aimY.toDouble(), aimX.toDouble())).toFloat()
            bot.angleDeg = turnToward(bot.angleDeg, desiredAngle, (240f + effectiveDifficulty.aggression * 240f) * dtSec)

            val preferredRange = if (bot.isMbgBoss) 210f else 330f
            if (dist > preferredRange) {
                moveX += (dx / dist) * 0.9f
                moveY += (dy / dist) * 0.9f
            } else {
                // Strafe orbit
                moveX += (-dy / dist) * 0.85f
                moveY += (dx / dist) * 0.85f
            }

            if (dist < 950f) {
                if (rng.nextFloat() < 0.35f + effectiveDifficulty.aggression * 0.5f) {
                    firePrimary(bot.id)
                }
                if (dist < 760f && rng.nextFloat() < 0.08f + effectiveDifficulty.aggression * 0.14f) {
                    fireMissileOrOrdnance(bot.id)
                }
            }
        } else {
            // Seek regular item drop or patrol center
            val regDrop = drops.firstOrNull { it.type.botCanPickup }
            if (regDrop != null) {
                val dx = regDrop.x - bot.x
                val dy = regDrop.y - bot.y
                val d = max(1f, hypot(dx, dy))
                moveX += dx / d
                moveY += dy / d
            } else {
                val cx = worldWidth * 0.5f - bot.x
                val cy = worldHeight * 0.5f - bot.y
                val d = max(1f, hypot(cx, cy))
                moveX += cx / d
                moveY += cy / d
            }
            bot.angleDeg = turnToward(bot.angleDeg, Math.toDegrees(atan2(moveY.toDouble(), moveX.toDouble())).toFloat(), 180f * dtSec)
        }

        val mag = max(1f, hypot(moveX, moveY))
        bot.vx += ((moveX / mag) * maxSpeed - bot.vx) * min(1f, dtSec * 6f)
        bot.vy += ((moveY / mag) * maxSpeed - bot.vy) * min(1f, dtSec * 6f)
    }

    fun selectBestTarget(attacker: CombatUnit): CombatUnit? {
        // RULE: MBG BOT BOSS ONLY targets BOTS, NEVER humans!
        if (attacker.isMbgBoss) {
            return units.values
                .filter { it.id != attacker.id && it.isAlive && it.isBot }
                .minByOrNull { hypot(it.x - attacker.x, it.y - attacker.y) }
        }
        // RULE: When MBG BOT BOSS is active, ALL OTHER BOTS target MBG BOT BOSS as highest priority!
        if (attacker.isBot && activeMbgBossId != null) {
            val boss = units[activeMbgBossId]
            if (boss != null && boss.isAlive && boss.id != attacker.id) {
                return boss
            }
        }
        // RULE: When EVIL COSMIC BOSS is active, ALL OTHER HUMANS AND ALL BOTS target EVIL BOSS!
        if (activeEvilBossId != null && attacker.id != activeEvilBossId) {
            val evil = units[activeEvilBossId]
            if (evil != null && evil.isAlive) {
                return evil
            }
        }
        // Standard target selection: enemies only (never teammates!)
        return units.values
            .filter { canUnitTarget(attacker, it) }
            .minByOrNull { hypot(it.x - attacker.x, it.y - attacker.y) }
    }

    fun canUnitTarget(attacker: CombatUnit, target: CombatUnit): Boolean {
        if (!target.isAlive || attacker.id == target.id) return false
        if (attacker.isMbgBoss) {
            // MBG Boss attacks ALL bots, NEVER humans
            return target.isBot
        }
        if (target.isMbgBoss && attacker.isBot) {
            // All bots attack MBG Boss regardless of team
            return true
        }
        if (target.isMbgBoss && !attacker.isBot) {
            // Human stays outside MBG Bot Boss conflict unless FFA? Prompt: "Pemain manusia tetap berada di luar konflik BOT Boss"
            return false
        }
        if (activeEvilBossId != null && (target.id == activeEvilBossId || attacker.id == activeEvilBossId)) {
            return true
        }
        if (gameMode.isTeamBased && attacker.team != TeamColor.NONE && attacker.team == target.team && !botConfig.friendlyFire) {
            return false
        }
        return true
    }

    private fun computeEvadeVector(u: CombatUnit): Pair<Float, Float> {
        var ex = 0f
        var ey = 0f
        for (p in projectiles) {
            if (p.ownerId == u.id) continue
            if (p.ownerIsMbgBoss && !u.isBot) continue
            val dx = u.x - p.x
            val dy = u.y - p.y
            val dist = hypot(dx, dy)
            if (dist < 260f && dist > 1f) {
                val w = (260f - dist) / 260f
                // Perpendicular + away dodge
                ex += (dx / dist - p.vy * 0.002f) * w * 2.4f
                ey += (dy / dist + p.vx * 0.002f) * w * 2.4f
            }
        }
        for (obs in terrain.obstacles) {
            val dx = u.x - obs.x
            val dy = u.y - obs.y
            val dist = hypot(dx, dy)
            val safeDist = obs.radius + 95f
            if (dist < safeDist && dist > 1f) {
                val w = (safeDist - dist) / safeDist
                ex += (dx / dist) * w * 3.0f
                ey += (dy / dist) * w * 3.0f
            }
        }
        if (u.x < 160f) ex += 1.6f
        if (u.x > worldWidth - 160f) ex -= 1.6f
        if (u.y < 160f) ey += 1.6f
        if (u.y > worldHeight - 160f) ey -= 1.6f
        return ex to ey
    }

    private fun computeMaxSpeed(u: CombatUnit): Float {
        val upgradeBonus = 1f + u.upgrades.speedLevel * 0.11f
        val boostMult = if (u.isBoosting) 1.55f else 1.0f
        val diffMult = if (u.isBot) effectiveDifficulty.speedMultiplier else 1.0f
        val specialMult = when {
            u.isMbgBoss -> 1.85f
            u.isDivine -> 1.75f
            u.isEvilBoss -> 1.32f
            else -> u.transformForm.speedMultiplier
        }
        return u.aircraft.baseSpeed * upgradeBonus * boostMult * diffMult * specialMult
    }

    private fun integrateUnitMotion(u: CombatUnit, dtSec: Float) {
        u.x = (u.x + u.vx * dtSec).coerceIn(48f, worldWidth - 48f)
        u.y = (u.y + u.vy * dtSec).coerceIn(48f, worldHeight - 48f)

        // Obstacle pushback
        for (obs in terrain.obstacles) {
            val dx = u.x - obs.x
            val dy = u.y - obs.y
            val dist = hypot(dx, dy)
            val minD = obs.radius + 24f
            if (dist < minD && dist > 0.1f) {
                u.x = obs.x + (dx / dist) * minD
                u.y = obs.y + (dy / dist) * minD
            }
        }

        // Thruster exhaust particles
        if (hypot(u.vx, u.vy) > 60f && rng.nextFloat() < 0.45f) {
            val rad = Math.toRadians((u.angleDeg + 180f).toDouble())
            val color = when {
                u.isDivine -> 0xFFFFD54F
                u.isEvilBoss -> 0xFFFF1744
                u.isMbgBoss -> 0xFFE040FB
                u.isBoosting -> 0xFF00E5FF
                else -> u.aircraft.accentColorHex
            }
            particles.spawn(
                x = u.x + cos(rad).toFloat() * 22f,
                y = u.y + sin(rad).toFloat() * 22f,
                vx = cos(rad).toFloat() * 75f,
                vy = sin(rad).toFloat() * 75f,
                maxLifeMs = 260f,
                size = if (u.isBoosting) 7f else 4.5f,
                colorHex = color,
                kind = ParticleKind.THRUSTER
            )
        }
        if (u.hp < u.maxHp * 0.35f && rng.nextFloat() < 0.25f) {
            particles.spawn(
                x = u.x + (rng.nextFloat() - 0.5f) * 14f,
                y = u.y + (rng.nextFloat() - 0.5f) * 14f,
                vx = (rng.nextFloat() - 0.5f) * 20f,
                vy = -25f,
                maxLifeMs = 550f,
                size = 8f,
                colorHex = 0xFF475569,
                kind = ParticleKind.SMOKE
            )
        }
    }

    private fun stepProjectiles(dtSec: Float) {
        val iter = projectiles.iterator()
        while (iter.hasNext()) {
            val p = iter.next()
            if (serverTimeMs - p.createdAtMs >= p.ttlMs) {
                iter.remove()
                continue
            }
            // Homing / Guided tracking
            if ((p.weapon == WeaponType.HOMING_MISSILE || p.weapon == WeaponType.GUIDED_MISSILE) && p.targetId != null) {
                val target = units[p.targetId]
                if (target != null && target.isAlive) {
                    val desired = Math.toDegrees(atan2((target.y - p.y).toDouble(), (target.x - p.x).toDouble())).toFloat()
                    p.angleDeg = turnToward(p.angleDeg, desired, 220f * dtSec)
                    val spd = hypot(p.vx, p.vy)
                    val rad = Math.toRadians(p.angleDeg.toDouble())
                    p.vx = cos(rad).toFloat() * spd
                    p.vy = sin(rad).toFloat() * spd
                }
            }
            p.x += p.vx * dtSec
            p.y += p.vy * dtSec

            if (p.x < 0f || p.x > worldWidth || p.y < 0f || p.y > worldHeight) {
                iter.remove()
                continue
            }

            var hit = false
            for (target in units.values) {
                if (!target.isAlive || target.id == p.ownerId) continue
                // MBG Boss projectiles NEVER damage human players!
                if (p.ownerIsMbgBoss && !target.isBot) continue
                if (target.isMbgBoss && !p.ownerIsBot) continue
                if (!p.ownerIsMbgBoss && !(target.isMbgBoss && p.ownerIsBot) && activeEvilBossId == null) {
                    if (gameMode.isTeamBased && p.ownerTeam != TeamColor.NONE && p.ownerTeam == target.team && !botConfig.friendlyFire) {
                        continue
                    }
                }
                val hitRadius = 26f * target.transformForm.scaleMultiplier + p.radius
                if (hypot(target.x - p.x, target.y - p.y) <= hitRadius) {
                    applyDamage(target, p.ownerId, p.damage)
                    hit = true
                    break
                }
            }
            if (hit) {
                iter.remove()
            }
        }
    }

    private fun stepHazards(dtSec: Float) {
        for (h in hazards) {
            for (u in units.values) {
                if (!u.isAlive || u.id == h.ownerId) continue
                if (h.ownerIsMbgBoss && !u.isBot) continue
                if (u.isMbgBoss && h.ownerId != u.id && units[h.ownerId]?.isBot == false) continue
                val d = hypot(u.x - h.x, u.y - h.y)
                if (d <= h.radius) {
                    if (h.kind == HazardKind.BLACK_HOLE && d > 12f) {
                        val pull = 190f * dtSec
                        u.x += ((h.x - u.x) / d) * pull
                        u.y += ((h.y - u.y) / d) * pull
                    }
                    applyDamage(u, h.ownerId, h.dps * dtSec)
                }
            }
        }
    }

    fun applyDamage(target: CombatUnit, attackerId: String, rawDamage: Float) {
        if (!target.isAlive) return
        val attacker = units[attackerId]
        if (attacker != null && attacker.isMbgBoss && !target.isBot) return

        target.lastDamageAtMs = serverTimeMs
        target.isRegenHealthActive = false
        target.isRegenArmorActive = false
        target.damageFlashAlpha = 1.0f
        target.damagedByMap[attackerId] = serverTimeMs

        var effectiveDmg = rawDamage
        if (serverTimeMs < target.shieldActiveUntilMs) {
            effectiveDmg *= 0.35f
        }

        if (target.armor > 0f) {
            val absorbed = min(target.armor, effectiveDmg * 0.72f)
            target.armor -= absorbed
            effectiveDmg -= absorbed
        }
        target.hp = max(0f, target.hp - effectiveDmg)

        particles.spawn(target.x, target.y, (rng.nextFloat() - 0.5f) * 140f, (rng.nextFloat() - 0.5f) * 140f, 260f, 5f, 0xFFFFB300, ParticleKind.SPARK)

        if (target.id == localPlayerId && target.hp < target.maxHp * 0.30f && serverTimeMs - lastWarningVoiceAtMs > 5000L) {
            lastWarningVoiceAtMs = serverTimeMs
            audioCallback?.onSpeakEn("CRITICAL DAMAGE!")
        }

        if (target.hp <= 0f) {
            handleKill(target, attacker)
        }
    }

    private fun handleKill(victim: CombatUnit, killer: CombatUnit?) {
        victim.deaths++
        victim.killStreak = 0
        victim.respawnAtMs = serverTimeMs + RESPAWN_DELAY_MS
        if (victim.isMbgBoss) {
            victim.isMbgBoss = false
            victim.transformForm = TransformForm.NONE
            if (activeMbgBossId == victim.id) activeMbgBossId = null
        }
        if (victim.isEvilBoss) {
            victim.isEvilBoss = false
            victim.transformForm = TransformForm.NONE
            if (activeEvilBossId == victim.id) activeEvilBossId = null
        }

        for (i in 0 until 14) {
            val ang = rng.nextFloat() * 6.283f
            val spd = 60f + rng.nextFloat() * 190f
            particles.spawn(
                victim.x, victim.y,
                cos(ang) * spd, sin(ang) * spd,
                480f, 9f,
                if (i % 2 == 0) 0xFFFF5722 else 0xFFFFD54F,
                ParticleKind.FIRE
            )
        }
        audioCallback?.onPlayFx("EXPLOSION")

        if (killer != null && killer.id != victim.id) {
            killer.kills++
            killer.killStreak++
            killer.score += if (victim.isEvilBoss || victim.isMbgBoss) 400 else 150
            grantXp(killer, 95)

            if (killer.id == localPlayerId) {
                when (killer.killStreak) {
                    2 -> audioCallback?.onSpeakEn("DOUBLE KILL!")
                    3 -> audioCallback?.onSpeakEn("TRIPLE KILL!")
                    4 -> audioCallback?.onSpeakEn("MULTI KILL!")
                    5 -> audioCallback?.onSpeakEn("RAMPAGE!")
                    6 -> audioCallback?.onSpeakEn("DOMINATING!")
                    7 -> audioCallback?.onSpeakEn("UNSTOPPABLE!")
                    else -> if (killer.killStreak >= 8) audioCallback?.onSpeakEn("GODLIKE!")
                }
            }
        }
        // Grant assists
        for ((assisterId, hitTime) in victim.damagedByMap) {
            if (assisterId != killer?.id && serverTimeMs - hitTime <= 5000L) {
                val a = units[assisterId] ?: continue
                a.assists++
                a.score += 50
                grantXp(a, 45)
            }
        }
        victim.damagedByMap.clear()
    }

    private fun grantXp(u: CombatUnit, amount: Int) {
        var newXp = u.upgrades.xp + amount
        var pts = u.upgrades.availablePoints
        val threshold = u.upgrades.xpThresholdForNextPoint()
        if (newXp >= threshold) {
            newXp -= threshold
            pts++
        }
        u.upgrades = u.upgrades.copy(xp = newXp, availablePoints = pts)
    }

    private fun respawnUnit(u: CombatUnit) {
        val (sx, sy) = findSafeSpawn()
        u.x = sx
        u.y = sy
        u.vx = 0f
        u.vy = 0f
        u.maxHp = u.aircraft.baseMaxHp
        u.hp = u.maxHp
        u.maxArmor = u.aircraft.baseMaxArmor + u.upgrades.armorLevel * 18f
        u.armor = u.maxArmor
        u.lastDamageAtMs = serverTimeMs - 5000L
        u.transformForm = TransformForm.NONE
        u.shieldActiveUntilMs = serverTimeMs + 1500L
    }

    private fun emitWeatherParticle() {
        if (rng.nextFloat() > 0.40f) return
        val px = rng.nextFloat() * worldWidth
        val py = rng.nextFloat() * worldHeight
        when (arenaType.weatherKind) {
            com.example.model.WeatherKind.RAIN ->
                particles.spawn(px, py, -110f, 380f, 650f, 3f, 0xFF93C5FD, ParticleKind.WEATHER_RAIN)
            com.example.model.WeatherKind.BLIZZARD ->
                particles.spawn(px, py, -260f, 160f, 800f, 4.5f, 0xFFF8FAFC, ParticleKind.WEATHER_SNOW)
            com.example.model.WeatherKind.ASH_EMBERS ->
                particles.spawn(px, py, (rng.nextFloat() - 0.5f) * 55f, -75f, 950f, 4f, 0xFFFF6D00, ParticleKind.WEATHER_EMBER)
            com.example.model.WeatherKind.SANDSTORM ->
                particles.spawn(px, py, 240f, 35f, 700f, 5f, 0xFFE6BE8A, ParticleKind.SMOKE)
            else -> {}
        }
    }

    private fun pushAlert(title: String, subtitle: String, accentColorHex: Long, durationMs: Long) {
        idSeq++
        alerts.add(
            ArenaAlert(
                id = idSeq,
                title = title,
                subtitle = subtitle,
                accentColorHex = accentColorHex,
                createdAtMs = serverTimeMs,
                expiresAtMs = serverTimeMs + durationMs
            )
        )
    }

    fun buildHudSnapshot(): ArenaHudSnapshot = synchronized(engineLock) {
        val player = units[localPlayerId]
        val cooldownRem = if (player != null) {
            max(0L, MISSILE_COOLDOWN_MS - (serverTimeMs - player.lastMissileFiredAtMs))
        } else 0L
        val divineRem = if (player != null && player.isDivine) max(0L, player.divineExpiresAtMs - serverTimeMs) else 0L
        val evilRem = activeEvilBossId?.let { units[it]?.let { b -> max(0L, b.evilExpiresAtMs - serverTimeMs) } } ?: 0L
        val mbgRem = activeMbgBossId?.let { units[it]?.let { b -> max(0L, b.mbgBossExpiresAtMs - serverTimeMs) } } ?: 0L

        val teamScores = TeamColor.selectableTeams.associateWith { t ->
            units.values.filter { it.team == t }.sumOf { it.score }
        }
        val teamKills = TeamColor.selectableTeams.associateWith { t ->
            units.values.filter { it.team == t }.sumOf { it.kills }
        }
        val teamCounts = TeamColor.selectableTeams.associateWith { t ->
            units.values.count { it.team == t }
        }
        val lockedTarget = if (player != null && autoControl.autoAimEnabled) selectBestTarget(player)?.id else null

        ArenaHudSnapshot(
            serverTimeMs = serverTimeMs,
            arenaType = arenaType,
            gameMode = gameMode,
            effectiveDifficulty = effectiveDifficulty,
            personalDifficulty = player?.personalDifficulty ?: DifficultyTier.NORMAL,
            playerUnit = player?.copy(damagedByMap = mutableMapOf()),
            missileCooldownRemainingMs = cooldownRem,
            divineRemainingMs = divineRem,
            evilBossRemainingMs = evilRem,
            mbgBossRemainingMs = mbgRem,
            teamScores = teamScores,
            teamKills = teamKills,
            teamCounts = teamCounts,
            activeBotCount = units.values.count { it.isBot },
            activeHumanCount = units.values.count { !it.isBot },
            lockedTargetId = lockedTarget,
            activeAlerts = alerts.toList(),
            waveNumber = waveNumber,
            unlockedNewDifficulty = unlockedNewDifficulty
        )
    }

    fun buildRenderSnapshot(): RenderFrameSnapshot = synchronized(engineLock) {
        val copiedUnits = units.values.mapNotNull { u ->
            if (u.isAlive || u.id == localPlayerId) u.copy(damagedByMap = mutableMapOf()) else null
        }
        val playerCopy = copiedUnits.firstOrNull { it.id == localPlayerId } ?: copiedUnits.firstOrNull()
        val copiedDrops = drops.map { it.copy() }
        val copiedProjectiles = projectiles.map { it.copy() }
        val copiedHazards = hazards.toList()
        val copiedParticles = particles.items.mapNotNull { pt ->
            if (pt.active) pt.copy() else null
        }
        RenderFrameSnapshot(
            serverTimeMs = serverTimeMs,
            localPlayerId = localPlayerId,
            arenaType = arenaType,
            worldWidth = worldWidth,
            worldHeight = worldHeight,
            playerUnit = playerCopy,
            units = copiedUnits,
            drops = copiedDrops,
            projectiles = copiedProjectiles,
            hazards = copiedHazards,
            particles = copiedParticles
        )
    }

    private fun turnToward(currentDeg: Float, targetDeg: Float, maxDeltaDeg: Float): Float {
        var diff = (targetDeg - currentDeg) % 360f
        if (diff > 180f) diff -= 360f
        if (diff < -180f) diff += 360f
        return if (kotlin.math.abs(diff) <= maxDeltaDeg) {
            targetDeg
        } else {
            currentDeg + if (diff > 0f) maxDeltaDeg else -maxDeltaDeg
        }
    }
}

enum class UpgradeStat {
    POWER,
    SPEED,
    ARMOR
}
