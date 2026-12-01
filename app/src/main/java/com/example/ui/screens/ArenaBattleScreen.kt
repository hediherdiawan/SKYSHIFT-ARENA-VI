package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RocketLaunch
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Upgrade
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.engine.combat.ManualInputState
import com.example.engine.combat.UpgradeStat
import com.example.model.DifficultyTier
import com.example.model.DropItemType
import com.example.model.TeamColor
import com.example.ui.components.HealthArmorPanel
import com.example.ui.components.TacticalMinimap
import com.example.ui.components.VirtualJoystick
import com.example.ui.render.BattlefieldCanvas
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.DeepSpaceNavy
import com.example.ui.theme.DivineGold
import com.example.ui.theme.EmeraldShield
import com.example.ui.theme.MbgMagenta
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelGlass
import com.example.ui.theme.TacticalSlate
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.viewmodel.SkyshiftViewModel
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArenaBattleScreen(
    viewModel: SkyshiftViewModel,
    onExitBattle: () -> Unit
) {
    val engine = viewModel.activeEngine
    val hud by viewModel.hudSnapshot.collectAsStateWithLifecycle()
    val renderFrame by viewModel.renderFrame.collectAsStateWithLifecycle()
    val autoControl by viewModel.autoControl.collectAsStateWithLifecycle()

    var showUpgradeSheet by remember { mutableStateOf(false) }
    var showTacticalMenu by remember { mutableStateOf(false) }
    var currentInput by remember { mutableStateOf(ManualInputState()) }

    BackHandler {
        viewModel.exitMatchAndRecordStats()
        onExitBattle()
    }

    val frame = renderFrame
    if (engine == null || frame == null) {
        Box(modifier = Modifier.fillMaxSize().background(DeepSpaceNavy), contentAlignment = Alignment.Center) {
            Text("Initializing Arena...", style = MaterialTheme.typography.titleMedium, color = CyanElectric)
        }
        return
    }

    val player = hud?.playerUnit
    val missileRemMs = hud?.missileCooldownRemainingMs ?: 0L

    Box(modifier = Modifier.fillMaxSize().background(DeepSpaceNavy)) {
        // 1. Live 60 FPS Realistic Top-Down Battlefield Canvas
        BattlefieldCanvas(
            terrain = engine.terrain,
            frame = frame,
            lockedTargetId = hud?.lockedTargetId,
            modifier = Modifier.fillMaxSize()
        )

        // 2. Top Tactical HUD Row
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            if (player != null) {
                HealthArmorPanel(player = player)
            }

            // Center Match Status + Event Timers
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(PanelGlass)
                        .border(1.dp, PanelBorder, RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    val kills = player?.kills ?: 0
                    val score = player?.score ?: 0
                    val diffLabel = hud?.effectiveDifficulty?.displayName ?: "NORMAL"
                    Text(
                        text = "K:$kills  S:$score  [$diffLabel]  BOTS:${hud?.activeBotCount ?: 0}",
                        style = MaterialTheme.typography.labelSmall,
                        color = TextPrimary
                    )
                }

                // Active Event Countdowns (Divine 3s, Evil 3s, MBG Bot Boss 4s)
                val divineMs = hud?.divineRemainingMs ?: 0L
                if (divineMs > 0L) {
                    EventTimerPill("DIVINE GOD MODE", divineMs, DivineGold, "divine_timer_pill")
                }
                val evilMs = hud?.evilBossRemainingMs ?: 0L
                if (evilMs > 0L) {
                    EventTimerPill("COSMIC BOSS", evilMs, CrimsonDanger, "evil_timer_pill")
                }
                val mbgMs = hud?.mbgBossRemainingMs ?: 0L
                if (mbgMs > 0L) {
                    EventTimerPill("MBG BOT BOSS WAR", mbgMs, MbgMagenta, "mbg_timer_pill")
                }

                // Latest Alert Banner (Join notifications, Boss alerts)
                hud?.activeAlerts?.lastOrNull()?.let { alert ->
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xDD0B1320))
                            .border(1.dp, Color(alert.accentColorHex), RoundedCornerShape(8.dp))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("${alert.title}: ${alert.subtitle}", style = MaterialTheme.typography.labelSmall, color = Color(alert.accentColorHex))
                    }
                }
            }

            // Right Radar + Upgrade + Pause Buttons
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Top) {
                TacticalMinimap(frame = frame, lockedTargetId = hud?.lockedTargetId)
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(
                        onClick = { showUpgradeSheet = true },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(if ((player?.upgrades?.availablePoints ?: 0) > 0) AmberAlert else PanelGlass)
                            .testTag("upgrade_button")
                    ) {
                        Icon(
                            Icons.Default.Upgrade,
                            contentDescription = "Aircraft Upgrades",
                            tint = if ((player?.upgrades?.availablePoints ?: 0) > 0) DeepSpaceNavy else CyanElectric
                        )
                    }
                    IconButton(
                        onClick = { showTacticalMenu = true },
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(PanelGlass)
                            .testTag("battle_menu_button")
                    ) {
                        Icon(Icons.Default.Pause, contentDescription = "Battle Menu", tint = TextPrimary)
                    }
                }
            }
        }

        // 3. Bottom Combat Controls (Joysticks, Auto Control without Auto Roam, Weapons & 4s Missile Cooldown)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Bottom
        ) {
            // Left: Movement Stick + Auto Control Strip (AUTO AIM, AUTO EVADE, AUTO SHOOT — NO AUTO ROAM!)
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VirtualJoystick(
                    label = "MOVE",
                    accentColor = CyanElectric,
                    testTag = "move_joystick"
                ) { mx, my, _ ->
                    currentInput = currentInput.copy(moveX = mx, moveY = my)
                    viewModel.updateManualInput(currentInput)
                }

                Column(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .background(PanelGlass)
                        .border(1.dp, PanelBorder, RoundedCornerShape(10.dp))
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        AutoToggleChip(
                            label = "AIM ${(autoControl.autoAimStrength * 100).toInt()}%",
                            active = autoControl.autoAimEnabled,
                            activeColor = CyanElectric,
                            testTag = "auto_aim_toggle"
                        ) {
                            viewModel.updateAutoControl { it.copy(autoAimEnabled = !it.autoAimEnabled) }
                        }
                        AutoToggleChip(
                            label = "EVADE",
                            active = autoControl.autoEvadeEnabled,
                            activeColor = AmberAlert,
                            testTag = "auto_evade_toggle"
                        ) {
                            viewModel.updateAutoControl { it.copy(autoEvadeEnabled = !it.autoEvadeEnabled) }
                        }
                        AutoToggleChip(
                            label = "SHOOT ${(autoControl.autoShootRate * 100).toInt()}%",
                            active = autoControl.autoShootEnabled,
                            activeColor = EmeraldShield,
                            testTag = "auto_shoot_toggle"
                        ) {
                            viewModel.updateAutoControl { it.copy(autoShootEnabled = !it.autoShootEnabled) }
                        }
                    }
                    if (autoControl.autoEvadeEnabled) {
                        Text(
                            "EVADE ACTIVE (WEAPONS LOCKED)",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberAlert
                        )
                    }
                }
            }

            // Right: Secondary Abilities + Primary Fire + Missile (4s Cooldown) + Aim Stick
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        CombatActionButton(
                            label = "BOOST",
                            color = CyanElectric,
                            testTag = "boost_button",
                            onClick = {
                                currentInput = currentInput.copy(boosting = !currentInput.boosting)
                                viewModel.updateManualInput(currentInput)
                            }
                        )
                        CombatActionButton(
                            label = "SHIELD",
                            color = EmeraldShield,
                            testTag = "shield_button",
                            onClick = { viewModel.activateShield() }
                        )
                        CombatActionButton(
                            label = "SPECIAL",
                            color = AmberAlert,
                            testTag = "special_button",
                            onClick = { viewModel.activateSpecial() }
                        )
                        CombatActionButton(
                            label = "TRNSFRM",
                            color = MbgMagenta,
                            testTag = "transform_button",
                            onClick = { viewModel.activateTransform() }
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        // Missile Launch Button with live 4.0s countdown
                        val ready = missileRemMs <= 0L
                        Box(
                            modifier = Modifier
                                .size(width = 96.dp, height = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(if (ready) Color(0xFF7F1D1D) else Color(0xFF1E293B))
                                .border(1.5.dp, if (ready) CrimsonDanger else TextSecondary, RoundedCornerShape(14.dp))
                                .clickable(enabled = ready) { viewModel.fireMissile() }
                                .testTag("missile_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.RocketLaunch, contentDescription = "Launch Missile", tint = if (ready) AmberAlert else TextSecondary, modifier = Modifier.size(18.dp))
                                Text(
                                    text = if (ready) "MISSILE" else String.format(Locale.US, "%.1fs", missileRemMs / 1000f),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (ready) TextPrimary else AmberAlert,
                                    modifier = Modifier.testTag("missile_cooldown_text")
                                )
                            }
                        }

                        // Primary Fire Button (Tap or Hold)
                        Box(
                            modifier = Modifier
                                .size(width = 86.dp, height = 52.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(CyanElectric.copy(alpha = 0.28f))
                                .border(2.dp, CyanElectric, RoundedCornerShape(14.dp))
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onPress = {
                                            currentInput = currentInput.copy(firingPrimary = true)
                                            viewModel.updateManualInput(currentInput)
                                            viewModel.firePrimary()
                                            tryAwaitRelease()
                                            currentInput = currentInput.copy(firingPrimary = false)
                                            viewModel.updateManualInput(currentInput)
                                        }
                                    )
                                }
                                .testTag("fire_button"),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("FIRE", style = MaterialTheme.typography.titleMedium, color = TextPrimary)
                        }
                    }
                }

                VirtualJoystick(
                    label = "AIM",
                    accentColor = AmberAlert,
                    testTag = "aim_joystick",
                    size = 98.dp
                ) { ax, ay, active ->
                    currentInput = currentInput.copy(aimX = ax, aimY = ay, hasAimInput = active)
                    viewModel.updateManualInput(currentInput)
                }
            }
        }
    }

    if (showUpgradeSheet && player != null) {
        ModalBottomSheet(onDismissRequest = { showUpgradeSheet = false }, containerColor = TacticalSlate) {
            val up = player.upgrades
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text(
                    "AIRCRAFT UPGRADES (Points: ${up.availablePoints})",
                    style = MaterialTheme.typography.titleMedium,
                    color = AmberAlert
                )
                Text("XP: ${up.xp}/${up.xpThresholdForNextPoint()} • Full Upgrade unlocks next difficulty!", style = MaterialTheme.typography.labelMedium)

                UpgradeRow("POWER (Weapon & Special Damage)", up.powerLevel, up.maxLevel, up.availablePoints > 0, "upgrade_power_button") {
                    viewModel.upgradeStat(UpgradeStat.POWER)
                }
                UpgradeRow("SPEED (Max Speed & Evasion)", up.speedLevel, up.maxLevel, up.availablePoints > 0, "upgrade_speed_button") {
                    viewModel.upgradeStat(UpgradeStat.SPEED)
                }
                UpgradeRow("ARMOR (Capacity & Regen Rate)", up.armorLevel, up.maxLevel, up.availablePoints > 0, "upgrade_armor_button") {
                    viewModel.upgradeStat(UpgradeStat.ARMOR)
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.cyclePrimaryWeapon() }) {
                        Text("Primary: ${player.primaryWeapon.displayName}")
                    }
                    OutlinedButton(onClick = { viewModel.cycleOrdnance() }) {
                        Text("Ordnance: ${player.selectedOrdnance.displayName}")
                    }
                }
            }
        }
    }

    if (showTacticalMenu) {
        ModalBottomSheet(onDismissRequest = { showTacticalMenu = false }, containerColor = TacticalSlate) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(18.dp).navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("TACTICAL CONTROLS & EVENTS", style = MaterialTheme.typography.titleMedium, color = CyanElectric)

                Text("Auto Aim Strength: ${(autoControl.autoAimStrength * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = autoControl.autoAimStrength,
                    onValueChange = { v -> viewModel.updateAutoControl { it.copy(autoAimStrength = v) } }
                )
                Text("Auto Shoot Rate: ${(autoControl.autoShootRate * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = autoControl.autoShootRate,
                    onValueChange = { v -> viewModel.updateAutoControl { it.copy(autoShootRate = v) } }
                )

                Text("SPAWN ANOMALY / EVENT DROPS", style = MaterialTheme.typography.labelMedium, color = TextSecondary)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { viewModel.triggerSpecialDropTest(DropItemType.DIVINE_DROP); showTacticalMenu = false }) {
                        Text("Divine (3s)")
                    }
                    OutlinedButton(onClick = { viewModel.triggerSpecialDropTest(DropItemType.EVIL_DROP); showTacticalMenu = false }) {
                        Text("Evil Boss (3s)")
                    }
                    OutlinedButton(onClick = { viewModel.triggerSpecialDropTest(DropItemType.MBG_TRAY_MAGNET); showTacticalMenu = false }) {
                        Text("MBG Tray (4s)")
                    }
                }
                OutlinedButton(
                    onClick = { viewModel.addSimulatedPeer(DifficultyTier.NORMAL, TeamColor.GOLD); showTacticalMenu = false },
                    modifier = Modifier.testTag("late_join_sim_button")
                ) {
                    Text("Simulate Late Join Player (+Normalize & Bot Reduction)")
                }

                Button(
                    onClick = {
                        showTacticalMenu = false
                        viewModel.exitMatchAndRecordStats()
                        onExitBattle()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = CrimsonDanger),
                    modifier = Modifier.fillMaxWidth().testTag("exit_battle_button")
                ) {
                    Icon(Icons.Default.Close, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("END SORTIE & SAVE STATS")
                }
            }
        }
    }
}

@Composable
private fun EventTimerPill(label: String, remMs: Long, color: Color, tag: String) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(color.copy(alpha = 0.22f))
            .border(1.dp, color, RoundedCornerShape(8.dp))
            .padding(horizontal = 10.dp, vertical = 3.dp)
            .testTag(tag)
    ) {
        Text(
            text = String.format(Locale.US, "%s %.1fs", label, remMs / 1000f),
            style = MaterialTheme.typography.labelSmall,
            color = color,
            fontWeight = FontWeight.Bold
        )
    }
}

@Composable
private fun AutoToggleChip(
    label: String,
    active: Boolean,
    activeColor: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (active) activeColor.copy(alpha = 0.25f) else Color(0xFF0F172A))
            .border(1.dp, if (active) activeColor else PanelBorder, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp)
            .testTag(testTag)
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = if (active) activeColor else TextSecondary)
    }
}

@Composable
private fun CombatActionButton(
    label: String,
    color: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(width = 62.dp, height = 48.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(PanelGlass)
            .border(1.dp, color, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(testTag),
        contentAlignment = Alignment.Center
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = color)
    }
}

@Composable
private fun UpgradeRow(
    title: String,
    level: Int,
    maxLevel: Int,
    canUpgrade: Boolean,
    testTag: String,
    onUpgrade: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text("Level $level / $maxLevel", style = MaterialTheme.typography.labelSmall, color = CyanElectric)
        }
        Button(
            onClick = onUpgrade,
            enabled = canUpgrade && level < maxLevel,
            modifier = Modifier.testTag(testTag)
        ) {
            Text(if (level >= maxLevel) "MAX" else "+ UPGRADE")
        }
    }
}
