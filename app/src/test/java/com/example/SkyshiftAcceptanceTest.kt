package com.example

import com.example.audio.VoiceLocaleResolver
import com.example.engine.combat.AuthoritativeArenaEngine
import com.example.engine.combat.UpgradeStat
import com.example.engine.terrain.TerrainGenerator
import com.example.model.AircraftType
import com.example.model.ArenaType
import com.example.model.AutoControlConfig
import com.example.model.DifficultyTier
import com.example.model.DropItemType
import com.example.model.GameMode
import com.example.model.PerformanceQuality
import com.example.model.RoomBotConfig
import com.example.model.TeamColor
import com.example.model.WeaponType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Locale
import kotlin.math.hypot

class SkyshiftAcceptanceTest {

    @Test
    fun `1_and_2_ten_arenas_have_non_flat_procedural_terrain_and_distinct_identities`() {
        val uniqueMeans = mutableSetOf<Int>()
        for (arena in ArenaType.entries) {
            val bundle = TerrainGenerator.generateHeadless(arena, PerformanceQuality.LOW)
            val minElev = bundle.heightMap.minOrNull() ?: 0f
            val maxElev = bundle.heightMap.maxOrNull() ?: 0f
            assertTrue("Terrain for ${arena.name} must not be flat", maxElev - minElev > 0.25f)
            assertTrue("Terrain pixel grid must be generated", bundle.gridWidth > 0 && bundle.gridHeight > 0 && bundle.pixels.size == bundle.gridWidth * bundle.gridHeight)
            val centerIdx = (bundle.gridHeight / 2) * bundle.gridWidth + (bundle.gridWidth / 2)
            uniqueMeans.add(bundle.pixels[centerIdx])
        }
        assertEquals(10, ArenaType.entries.size)
        assertTrue("Arenas must have distinct visual palettes", uniqueMeans.size >= 6)
    }

    @Test
    fun `3_and_4_health_and_armor_regeneration_work_and_stop_on_damage`() {
        val engine = AuthoritativeArenaEngine(
            ArenaType.MOUNTAIN_WARFARE,
            GameMode.FREE_FOR_ALL,
            botConfig = RoomBotConfig(minBots = 0, maxBots = 0, botsPerPlayer = 0),
            quality = PerformanceQuality.LOW,
            headless = true
        )
        engine.initializeMatch("p1", "Ace", AircraftType.STARSHIP_ENTERPRISE, TeamColor.BLUE, DifficultyTier.NORMAL, nowMs = 10_000L)
        val player = engine.units["p1"]!!
        engine.applyDamage(player, "bot_1", 55f)
        val hpAfterHit = player.hp
        val armorAfterHit = player.armor
        assertTrue(hpAfterHit < player.maxHp)
        assertTrue(armorAfterHit < player.maxArmor)

        // Immediately after hit: no regen
        engine.step(40L)
        assertFalse(player.isRegenArmorActive)
        assertFalse(player.isRegenHealthActive)

        // Advance past armor regen delay (2.2s) and health regen delay (3.2s)
        repeat(90) { engine.step(45L) }
        assertTrue("Armor should regenerate after delay", player.armor > armorAfterHit)
        assertTrue("Health should regenerate after delay", player.hp > hpAfterHit)
        assertTrue(player.hp <= player.maxHp)
        assertTrue(player.armor <= player.maxArmor)

        // Receiving new damage interrupts regeneration again
        engine.applyDamage(player, "bot_1", 10f)
        assertFalse(player.isRegenArmorActive)
        assertFalse(player.isRegenHealthActive)
    }

    @Test
    fun `5_missile_cooldown_enforces_4000ms_even_with_auto_shoot`() {
        val engine = AuthoritativeArenaEngine(ArenaType.DESERT_CANYON, GameMode.TEAM_DEATHMATCH, quality = PerformanceQuality.LOW, headless = true)
        engine.initializeMatch("p1", "Ace", AircraftType.VALKYRIE, TeamColor.BLUE, DifficultyTier.NORMAL, nowMs = 20_000L)
        val player = engine.units["p1"]!!
        assertTrue(engine.fireMissileOrOrdnance("p1", WeaponType.HOMING_MISSILE))
        val firstShotAt = player.lastMissileFiredAtMs
        assertFalse("Second missile within 4s must be blocked", engine.fireMissileOrOrdnance("p1", WeaponType.HOMING_MISSILE))

        // Enable Auto Shoot and advance 3.9s -> Auto Shoot MUST NOT bypass 4000ms cooldown
        engine.autoControl = AutoControlConfig(autoAimEnabled = true, autoShootEnabled = true, autoShootRate = 1f)
        repeat(78) { engine.step(50L) } // 3900ms
        assertEquals("Auto shoot must not fire missile before 4000ms", firstShotAt, player.lastMissileFiredAtMs)
        assertFalse(engine.fireMissileOrOrdnance("p1", WeaponType.HOMING_MISSILE))

        // Advance past 4000ms -> allowed again (either auto-shoot fires on >=4000ms or manual fires)
        repeat(4) { engine.step(50L) }
        val firedViaAutoOrManual = (player.lastMissileFiredAtMs >= firstShotAt + 4000L) ||
            engine.fireMissileOrOrdnance("p1", WeaponType.HOMING_MISSILE)
        assertTrue("Missile must be allowed after 4000ms cooldown", firedViaAutoOrManual)
    }

    @Test
    fun `6_divine_drop_human_only_and_lasts_exact_3000ms`() {
        val engine = AuthoritativeArenaEngine(ArenaType.TROPICAL_ISLAND, GameMode.TEAM_DEATHMATCH, quality = PerformanceQuality.LOW, headless = true)
        engine.initializeMatch("p1", "HumanAce", AircraftType.STARSHIP_ENTERPRISE, TeamColor.BLUE, DifficultyTier.NORMAL, nowMs = 10_000L)
        val bot = engine.units.values.first { it.isBot }
        val human = engine.units["p1"]!!

        val drop = engine.spawnDrop(DropItemType.DIVINE_DROP, 500f, 500f)
        assertFalse("Bot must NOT pick up Divine Drop", engine.attemptPickupDrop(bot, drop))
        assertTrue("Human MUST pick up Divine Drop", engine.attemptPickupDrop(human, drop))
        assertTrue(human.isDivine)

        repeat(59) { engine.step(50L) } // 2950ms
        assertTrue("Divine must remain active before 3000ms", human.isDivine)
        engine.step(50L) // 3000ms
        assertFalse("Divine must expire at 3000ms", human.isDivine)
    }

    @Test
    fun `7_evil_drop_human_only_lasts_3000ms_and_all_units_target_boss`() {
        val engine = AuthoritativeArenaEngine(ArenaType.VOLCANIC_HELL, GameMode.TEAM_DEATHMATCH, quality = PerformanceQuality.LOW, headless = true)
        engine.initializeMatch("p1", "HumanAce", AircraftType.BLACK_BOAT, TeamColor.BLUE, DifficultyTier.NORMAL, nowMs = 10_000L)
        val bot = engine.units.values.first { it.isBot }
        val human = engine.units["p1"]!!
        bot.team = TeamColor.BLUE // Even same-team bot must attack Evil Boss

        val drop = engine.spawnDrop(DropItemType.EVIL_DROP, 500f, 500f)
        assertFalse(engine.attemptPickupDrop(bot, drop))
        assertTrue(engine.attemptPickupDrop(human, drop))
        assertTrue(human.isEvilBoss)
        assertEquals(human.id, engine.selectBestTarget(bot)?.id)

        repeat(60) { engine.step(50L) } // 3000ms
        assertFalse(human.isEvilBoss)
        assertNull(engine.activeEvilBossId)
    }

    @Test
    fun `8_to_13_mbg_tray_magnet_bot_only_chases_bot_4000ms_bot_war_never_attacks_human`() {
        val engine = AuthoritativeArenaEngine(
            ArenaType.URBAN_COMBAT,
            GameMode.TEAM_DEATHMATCH,
            botConfig = RoomBotConfig(minBots = 4, maxBots = 6, botsPerPlayer = 4),
            quality = PerformanceQuality.LOW,
            headless = true
        )
        engine.initializeMatch("p1", "HumanAce", AircraftType.MBG_TRAY_SHIP, TeamColor.BLUE, DifficultyTier.NORMAL, nowMs = 10_000L)
        engine.drops.clear() // Remove initial world drops so only the test magnet exists
        val human = engine.units["p1"]!!
        val bots = engine.units.values.filter { it.isBot }
        val botA = bots[0]
        val botB = bots[1]
        botB.team = botA.team

        // Human cannot pick up MBG Tray Magnet
        val drop = engine.spawnDrop(DropItemType.MBG_TRAY_MAGNET, botA.x + 140f, botA.y)
        assertFalse("Human cannot pick up MBG Tray", engine.attemptPickupDrop(human, drop))

        val initialDist = hypot(botA.x - drop.x, botA.y - drop.y)
        // Place human even closer than botA to confirm magnet ignores human and chases bot
        human.x = drop.x + 15f
        human.y = drop.y
        engine.step(50L)
        assertFalse("Human must remain outside MBG pickup", human.isMbgBoss)
        val afterDist = hypot(botA.x - drop.x, botA.y - drop.y)
        assertTrue("MBG Tray must chase nearest Bot", afterDist < initialDist || botA.isMbgBoss)

        // Force pickup by botA and ensure no other MBG drops interfere during the 4000ms timer
        engine.drops.clear()
        assertTrue(engine.attemptPickupDrop(botA, drop))
        assertTrue(botA.isMbgBoss)
        assertEquals(botA.id, engine.activeMbgBossId)

        // All other bots target MBG Boss, MBG Boss targets bots, NEVER human!
        assertEquals(botA.id, engine.selectBestTarget(botB)?.id)
        val bossTarget = engine.selectBestTarget(botA)
        assertNotNull(bossTarget)
        assertTrue("MBG Boss target must be a Bot", bossTarget!!.isBot)
        assertFalse("MBG Boss must NEVER target human", engine.canUnitTarget(botA, human))

        // MBG Boss cannot damage human
        val hpBefore = human.hp
        engine.applyDamage(human, botA.id, 100f)
        assertEquals(hpBefore, human.hp, 0.01f)

        // Clear any periodic spawns during the 4s window and verify exact 4000ms expiry
        repeat(80) {
            engine.drops.removeAll { it.type == DropItemType.MBG_TRAY_MAGNET }
            engine.step(50L)
        }
        assertFalse(botA.isMbgBoss)
        assertNull(engine.activeMbgBossId)
    }

    @Test
    fun `14_to_17_auto_evade_disables_attacks_and_no_auto_roam_exists`() {
        // Verify AutoControlConfig has no autoRoam property
        val fields = AutoControlConfig::class.java.declaredFields.map { it.name.lowercase(Locale.ROOT) }
        assertFalse("Auto Roam must be completely removed", fields.any { it.contains("roam") })

        val engine = AuthoritativeArenaEngine(ArenaType.ARCTIC_STORM, GameMode.FREE_FOR_ALL, quality = PerformanceQuality.LOW, headless = true)
        engine.initializeMatch("p1", "Ace", AircraftType.BORG_CUBE, TeamColor.NONE, DifficultyTier.NORMAL, nowMs = 10_000L)
        engine.autoControl = AutoControlConfig(autoEvadeEnabled = true, autoAimEnabled = true, autoShootEnabled = true)
        assertFalse("Auto Evade must disable primary fire", engine.firePrimary("p1"))
        assertFalse("Auto Evade must disable missile fire", engine.fireMissileOrOrdnance("p1"))

        // Turn off Auto Evade -> Auto Aim & Auto Shoot work
        engine.autoControl = AutoControlConfig(autoEvadeEnabled = false, autoAimEnabled = true, autoShootEnabled = true, autoShootRate = 1.0f)
        assertTrue(engine.firePrimary("p1"))
    }

    @Test
    fun `18_to_25_upgrades_difficulty_unlock_normalization_team_late_join_bot_reduction_no_friendly_fire`() {
        val engine = AuthoritativeArenaEngine(
            ArenaType.INDUSTRIAL_RUINS,
            GameMode.TEAM_DEATHMATCH,
            botConfig = RoomBotConfig(minBots = 2, maxBots = 10, botsPerPlayer = 4, dynamicBotReduction = true, autoBalance = true, friendlyFire = false),
            quality = PerformanceQuality.LOW,
            headless = true
        )
        engine.initializeMatch("p1", "NightmareAce", AircraftType.PHANTOM_STEALTH, TeamColor.BLUE, DifficultyTier.NIGHTMARE, nowMs = 10_000L)
        assertEquals(DifficultyTier.NIGHTMARE, engine.effectiveDifficulty)

        // Friendly fire OFF check
        val teammate = engine.units.values.first { it.isBot }
        teammate.team = TeamColor.BLUE
        assertFalse("No friendly fire by default", engine.canUnitTarget(engine.units["p1"]!!, teammate))

        // Full upgrade unlocks next difficulty from NORMAL -> HARD
        val p1 = engine.units["p1"]!!
        p1.personalDifficulty = DifficultyTier.NORMAL
        p1.upgrades = p1.upgrades.copy(availablePoints = 15)
        repeat(5) { assertTrue(engine.upgradeUnitStat("p1", UpgradeStat.POWER)) }
        repeat(5) { assertTrue(engine.upgradeUnitStat("p1", UpgradeStat.SPEED)) }
        repeat(5) { assertTrue(engine.upgradeUnitStat("p1", UpgradeStat.ARMOR)) }
        assertTrue(p1.upgrades.isFullyUpgraded)
        assertEquals(DifficultyTier.HARD, p1.personalDifficulty)

        // Late joiner with NORMAL normalizes room from NIGHTMARE/HARD down to NORMAL & reduces bots
        val botsBefore = engine.units.values.count { it.isBot }
        engine.joinHumanLate("p2", "Rookie", AircraftType.RAPTOR, TeamColor.RED, DifficultyTier.NORMAL)
        assertEquals(DifficultyTier.NORMAL, engine.effectiveDifficulty)
        val botsAfter = engine.units.values.count { it.isBot }
        assertTrue("Random bot reduction should shrink bots or keep within minBots", botsAfter <= botsBefore)

        // Returning to Solo preserves personal unlocked difficulty
        p1.personalDifficulty = DifficultyTier.NIGHTMARE
        engine.leaveHuman("p2")
        assertEquals(DifficultyTier.NIGHTMARE, engine.effectiveDifficulty)
    }

    @Test
    fun `26_and_27_continuous_play_and_bilingual_voice_locale_pronunciation`() {
        val engine = AuthoritativeArenaEngine(ArenaType.COSMIC_ANOMALY, GameMode.CONTINUOUS_PLAY, quality = PerformanceQuality.LOW, headless = true)
        engine.initializeMatch("p1", "Ace", AircraftType.STARSHIP_ENTERPRISE, TeamColor.NONE, DifficultyTier.NORMAL, nowMs = 10_000L)
        assertTrue(engine.gameMode.isContinuous)
        repeat(450) { engine.step(50L) } // > 20s -> wave 2 triggers continuously
        assertTrue("Continuous Play increments endless waves", engine.waveNumber >= 2)

        assertEquals(Locale.US, VoiceLocaleResolver.resolveLocaleForPhrase("DIVINE POWER ACQUIRED!"))
        assertEquals(Locale.forLanguageTag("id-ID"), VoiceLocaleResolver.resolveLocaleForPhrase("Nampan MBG terdeteksi!"))
        assertEquals(Locale.forLanguageTag("id-ID"), VoiceLocaleResolver.resolveLocaleForPhrase("Saya akan lawan!"))
    }

    @Test
    fun `anomaly_aircraft_and_all_weapons_present`() {
        val names = AircraftType.entries.map { it.displayName }
        assertTrue(names.contains("Kapal Nampan MBG"))
        assertTrue(names.contains("Kapal Starship"))
        assertTrue(names.contains("Kapal BORG"))
        assertTrue(names.contains("Perahu Hitam"))
        assertEquals(14, WeaponType.entries.size)
        assertNotEquals(WeaponType.MACHINE_GUN.isMissileOrOrdnance, WeaponType.HOMING_MISSILE.isMissileOrOrdnance)
    }

    @Test
    fun `concurrent_step_and_render_snapshot_are_thread_safe`() {
        val engine = AuthoritativeArenaEngine(
            ArenaType.MOUNTAIN_WARFARE,
            GameMode.TEAM_DEATHMATCH,
            quality = PerformanceQuality.LOW,
            headless = true
        )
        engine.initializeMatch("p1", "Ace", AircraftType.STARSHIP_ENTERPRISE, TeamColor.BLUE, DifficultyTier.NORMAL, nowMs = 10_000L)
        val errors = java.util.concurrent.CopyOnWriteArrayList<Throwable>()
        val running = java.util.concurrent.atomic.AtomicBoolean(true)

        val simThread = Thread {
            try {
                repeat(200) {
                    engine.step(16L)
                    engine.firePrimary("p1")
                    engine.fireMissileOrOrdnance("p1")
                }
            } catch (t: Throwable) {
                errors.add(t)
            } finally {
                running.set(false)
            }
        }
        val renderThread = Thread {
            try {
                while (running.get()) {
                    val frame = engine.buildRenderSnapshot()
                    val hud = engine.buildHudSnapshot()
                    for (p in frame.projectiles) { p.x + p.y }
                    for (u in frame.units) { u.x + u.y }
                    for (d in frame.drops) { d.x + d.y }
                    for (h in frame.hazards) { h.x + h.y }
                    for (pt in frame.particles) { pt.x + pt.y }
                    hud.playerUnit?.hp
                }
            } catch (t: Throwable) {
                errors.add(t)
            }
        }
        simThread.start()
        renderThread.start()
        simThread.join(5000L)
        renderThread.join(5000L)
        assertTrue("Expected zero concurrency exceptions, got: $errors", errors.isEmpty())
    }
}
