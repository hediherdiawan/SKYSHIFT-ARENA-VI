package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.engine.combat.CombatUnit
import com.example.engine.combat.RenderFrameSnapshot
import com.example.model.DropItemType
import com.example.model.TeamColor
import com.example.ui.theme.AmberAlert
import com.example.ui.theme.CrimsonDanger
import com.example.ui.theme.CyanElectric
import com.example.ui.theme.EmeraldShield
import com.example.ui.theme.PanelBorder
import com.example.ui.theme.PanelGlass
import com.example.ui.theme.TextSecondary
import kotlin.math.hypot

@Composable
fun VirtualJoystick(
    label: String,
    accentColor: Color,
    testTag: String,
    size: Dp = 112.dp,
    onVectorChanged: (Float, Float, Boolean) -> Unit
) {
    var knobOffset by remember { mutableStateOf(Offset.Zero) }
    var active by remember { mutableStateOf(false) }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(PanelGlass)
                .border(1.5.dp, accentColor.copy(alpha = 0.6f), CircleShape)
                .testTag(testTag)
                .pointerInput(Unit) {
                    val maxRadius = this.size.width * 0.36f
                    detectDragGestures(
                        onDragStart = {
                            active = true
                        },
                        onDragEnd = {
                            active = false
                            knobOffset = Offset.Zero
                            onVectorChanged(0f, 0f, false)
                        },
                        onDragCancel = {
                            active = false
                            knobOffset = Offset.Zero
                            onVectorChanged(0f, 0f, false)
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            val next = knobOffset + dragAmount
                            val mag = hypot(next.x, next.y)
                            knobOffset = if (mag > maxRadius && mag > 0f) {
                                Offset(next.x / mag * maxRadius, next.y / mag * maxRadius)
                            } else {
                                next
                            }
                            onVectorChanged(
                                (knobOffset.x / maxRadius).coerceIn(-1f, 1f),
                                (knobOffset.y / maxRadius).coerceIn(-1f, 1f),
                                true
                            )
                        }
                    )
                },
            contentAlignment = Alignment.Center
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = accentColor.copy(alpha = 0.25f),
                    radius = this.size.minDimension * 0.34f,
                    style = Stroke(width = 2f)
                )
                drawCircle(
                    color = if (active) accentColor else accentColor.copy(alpha = 0.7f),
                    radius = this.size.minDimension * 0.19f,
                    center = center + knobOffset
                )
            }
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = TextSecondary
        )
    }
}

@Composable
fun TacticalMinimap(
    frame: RenderFrameSnapshot,
    lockedTargetId: String?,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(116.dp, 80.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xCC060B14))
            .border(1.dp, PanelBorder, RoundedCornerShape(10.dp))
            .testTag("tactical_minimap")
    ) {
        Canvas(modifier = Modifier.fillMaxSize().padding(4.dp)) {
            val sx = size.width / frame.worldWidth
            val sy = size.height / frame.worldHeight

            // Drops
            for (d in frame.drops) {
                val col = when (d.type) {
                    DropItemType.MBG_TRAY_MAGNET -> Color(0xFFE040FB)
                    DropItemType.DIVINE_DROP -> Color(0xFFFFD54F)
                    DropItemType.EVIL_DROP -> Color(0xFFFF1744)
                    else -> Color(0xFF38BDF8)
                }
                drawCircle(col, radius = if (d.type == DropItemType.MBG_TRAY_MAGNET) 3.6f else 2.2f, center = Offset(d.x * sx, d.y * sy))
            }

            // Units
            for (u in frame.units) {
                if (!u.isAlive) continue
                val col = when {
                    u.id == frame.localPlayerId -> Color.White
                    u.isMbgBoss -> Color(0xFFE040FB)
                    u.isEvilBoss -> Color(0xFFFF1744)
                    u.team != TeamColor.NONE -> Color(u.team.colorHex)
                    else -> Color(0xFFFFB300)
                }
                val r = if (u.id == frame.localPlayerId || u.isMbgBoss || u.isEvilBoss) 4.2f else 2.8f
                drawCircle(col, radius = r, center = Offset(u.x * sx, u.y * sy))
                if (u.id == lockedTargetId) {
                    drawCircle(CrimsonDanger, radius = 6.5f, center = Offset(u.x * sx, u.y * sy), style = Stroke(1.5f))
                }
            }
        }
        Text(
            text = "RADAR",
            style = MaterialTheme.typography.labelSmall,
            color = CyanElectric,
            modifier = Modifier.align(Alignment.TopStart).padding(4.dp)
        )
    }
}

@Composable
fun HealthArmorPanel(
    player: CombatUnit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(PanelGlass)
            .border(1.dp, PanelBorder, RoundedCornerShape(12.dp))
            .padding(horizontal = 10.dp, vertical = 8.dp)
            .width(196.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "HP ${player.hp.toInt()}/${player.maxHp.toInt()}",
                style = MaterialTheme.typography.labelSmall,
                color = if (player.hp < player.maxHp * 0.3f) CrimsonDanger else EmeraldShield
            )
            if (player.isRegenHealthActive) {
                Text(
                    text = "+REGEN",
                    style = MaterialTheme.typography.labelSmall,
                    color = EmeraldShield,
                    modifier = Modifier.testTag("health_regen_indicator")
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        LinearProgressIndicator(
            progress = { (player.hp / player.maxHp).coerceIn(0f, 1f) },
            modifier = Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)),
            color = if (player.hp < player.maxHp * 0.3f) CrimsonDanger else EmeraldShield,
            trackColor = Color(0xFF1E293B),
            strokeCap = StrokeCap.Round
        )
        Spacer(Modifier.height(6.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "ARM ${player.armor.toInt()}/${player.maxArmor.toInt()}",
                style = MaterialTheme.typography.labelSmall,
                color = CyanElectric
            )
            if (player.isRegenArmorActive) {
                Text(
                    text = "+SHD",
                    style = MaterialTheme.typography.labelSmall,
                    color = CyanElectric,
                    modifier = Modifier.testTag("armor_regen_indicator")
                )
            }
        }
        Spacer(Modifier.height(3.dp))
        LinearProgressIndicator(
            progress = { if (player.maxArmor > 0f) (player.armor / player.maxArmor).coerceIn(0f, 1f) else 0f },
            modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(4.dp)),
            color = CyanElectric,
            trackColor = Color(0xFF1E293B),
            strokeCap = StrokeCap.Round
        )
        if (player.damageFlashAlpha > 0.1f) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "HULL IMPACT!",
                style = MaterialTheme.typography.labelSmall,
                color = AmberAlert
            )
        }
    }
}
