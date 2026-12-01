package com.example.ui.render

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import com.example.engine.combat.ArenaDropItem
import com.example.engine.combat.CombatUnit
import com.example.model.AircraftType
import com.example.model.DropItemType
import com.example.model.ItemCategory
import com.example.model.TeamColor
import com.example.model.TransformForm
import kotlin.math.cos
import kotlin.math.sin

object AircraftRenderer {

    fun DrawScope.drawCombatUnit(
        unit: CombatUnit,
        screenX: Float,
        screenY: Float,
        serverTimeMs: Long,
        isLockedTarget: Boolean
    ) {
        val formScale = unit.transformForm.scaleMultiplier
        val pulse = 0.85f + 0.15f * sin(serverTimeMs * 0.01f)

        // Drop shadow offset beneath aircraft
        rotate(degrees = unit.angleDeg + 90f, pivot = Offset(screenX + 12f, screenY + 14f)) {
            scale(formScale, formScale, pivot = Offset(screenX + 12f, screenY + 14f)) {
                drawCircle(
                    color = Color.Black.copy(alpha = 0.34f),
                    radius = 24f,
                    center = Offset(screenX + 12f, screenY + 14f)
                )
            }
        }

        // Divine Golden Aura + Energy Wings + Lightning (3.0s)
        if (unit.isDivine) {
            drawCircle(
                color = Color(0xFFFFD54F).copy(alpha = 0.25f * pulse),
                radius = 52f * formScale,
                center = Offset(screenX, screenY)
            )
            drawCircle(
                color = Color(0xFFFFF59D),
                radius = 40f * formScale,
                center = Offset(screenX, screenY),
                style = Stroke(width = 3.5f)
            )
            rotate(degrees = unit.angleDeg + 90f, pivot = Offset(screenX, screenY)) {
                val wingPath = Path().apply {
                    moveTo(screenX - 8f, screenY)
                    lineTo(screenX - 54f, screenY + 16f)
                    lineTo(screenX - 28f, screenY + 34f)
                    close()
                    moveTo(screenX + 8f, screenY)
                    lineTo(screenX + 54f, screenY + 16f)
                    lineTo(screenX + 28f, screenY + 34f)
                    close()
                }
                drawPath(wingPath, color = Color(0xFFFFD54F).copy(alpha = 0.65f))
            }
        }

        // Evil Cosmic Boss Black-Red Aura + Glowing Eyes (3.0s)
        if (unit.isEvilBoss) {
            drawCircle(
                color = Color(0xFF0A0000).copy(alpha = 0.72f),
                radius = 56f * formScale,
                center = Offset(screenX, screenY)
            )
            drawCircle(
                color = Color(0xFFFF1744).copy(alpha = 0.78f * pulse),
                radius = 48f * formScale,
                center = Offset(screenX, screenY),
                style = Stroke(width = 4.5f)
            )
            // Red lightning arcs
            for (i in 0..3) {
                val a = (serverTimeMs * 0.015f + i * 1.57f)
                drawLine(
                    color = Color(0xFFFF5252),
                    start = Offset(screenX + cos(a) * 26f, screenY + sin(a) * 26f),
                    end = Offset(screenX + cos(a + 0.4f) * 56f, screenY + sin(a + 0.4f) * 56f),
                    strokeWidth = 2.6f
                )
            }
        }

        // MBG Random Bot Boss Aura (4.0s)
        if (unit.isMbgBoss) {
            drawCircle(
                color = Color(0xFFE040FB).copy(alpha = 0.28f * pulse),
                radius = 58f * formScale,
                center = Offset(screenX, screenY)
            )
            drawCircle(
                color = Color(0xFFFFC400),
                radius = 48f * formScale,
                center = Offset(screenX, screenY),
                style = Stroke(width = 4f)
            )
        }

        // Energy Shield Bubble
        if (serverTimeMs < unit.shieldActiveUntilMs && !unit.isDivine) {
            drawCircle(
                color = Color(0xFF00E676).copy(alpha = 0.20f),
                radius = 38f * formScale,
                center = Offset(screenX, screenY)
            )
            drawCircle(
                color = Color(0xFF00E676),
                radius = 38f * formScale,
                center = Offset(screenX, screenY),
                style = Stroke(width = 2.5f)
            )
        }

        // Team ring indicator
        if (unit.team != TeamColor.NONE) {
            drawCircle(
                color = Color(unit.team.colorHex).copy(alpha = 0.65f),
                radius = 30f * formScale,
                center = Offset(screenX, screenY),
                style = Stroke(width = 2f)
            )
        }

        // Actual 360-degree top-down craft body
        rotate(degrees = unit.angleDeg + 90f, pivot = Offset(screenX, screenY)) {
            scale(formScale, formScale, pivot = Offset(screenX, screenY)) {
                drawShipGeometry(unit, screenX, screenY, serverTimeMs)
            }
        }

        // Evil Boss glowing red eyes overlay
        if (unit.isEvilBoss) {
            rotate(degrees = unit.angleDeg + 90f, pivot = Offset(screenX, screenY)) {
                drawCircle(Color(0xFFFF1744), radius = 4.2f, center = Offset(screenX - 7f, screenY - 12f))
                drawCircle(Color(0xFFFF1744), radius = 4.2f, center = Offset(screenX + 7f, screenY - 12f))
            }
        }

        // Damage flash tint
        if (unit.damageFlashAlpha > 0.05f) {
            drawCircle(
                color = Color(0xFFFF3D57).copy(alpha = unit.damageFlashAlpha * 0.45f),
                radius = 28f * formScale,
                center = Offset(screenX, screenY)
            )
        }

        // Target lock reticle
        if (isLockedTarget) {
            drawCircle(
                color = Color(0xFFFF3D57),
                radius = 36f * formScale,
                center = Offset(screenX, screenY),
                style = Stroke(width = 2.5f)
            )
            drawLine(Color(0xFFFF3D57), Offset(screenX - 44f, screenY), Offset(screenX - 28f, screenY), 2.5f)
            drawLine(Color(0xFFFF3D57), Offset(screenX + 28f, screenY), Offset(screenX + 44f, screenY), 2.5f)
            drawLine(Color(0xFFFF3D57), Offset(screenX, screenY - 44f), Offset(screenX, screenY - 28f), 2.5f)
            drawLine(Color(0xFFFF3D57), Offset(screenX, screenY + 28f), Offset(screenX, screenY + 44f), 2.5f)
        }

        // Mini overhead HP & Armor bar for bots/enemies
        val barW = 46f
        val barY = screenY - 38f * formScale
        drawRect(Color.Black.copy(alpha = 0.65f), Offset(screenX - barW / 2f, barY), Size(barW, 9f))
        val hpFrac = (unit.hp / unit.maxHp).coerceIn(0f, 1f)
        val armFrac = if (unit.maxArmor > 0f) (unit.armor / unit.maxArmor).coerceIn(0f, 1f) else 0f
        drawRect(Color(0xFF00E676), Offset(screenX - barW / 2f, barY), Size(barW * hpFrac, 4.5f))
        drawRect(Color(0xFF38BDF8), Offset(screenX - barW / 2f, barY + 4.5f), Size(barW * armFrac, 4.5f))
    }

    private fun DrawScope.drawShipGeometry(
        unit: CombatUnit,
        cx: Float,
        cy: Float,
        serverTimeMs: Long
    ) {
        val hullColor = Color(unit.aircraft.primaryColorHex)
        val accent = Color(unit.aircraft.accentColorHex)

        if (unit.transformForm == TransformForm.UFO) {
            drawCircle(Color(0xFF94A3B8), radius = 22f, center = Offset(cx, cy))
            drawCircle(Color(0xFF00E5FF), radius = 10f, center = Offset(cx, cy))
            drawCircle(Color(0xFF00E676), radius = 22f, center = Offset(cx, cy), style = Stroke(2.5f))
            return
        }
        if (unit.transformForm == TransformForm.MBG_TRAY || unit.transformForm == TransformForm.MBG_RANDOM_BOSS || unit.aircraft == AircraftType.MBG_TRAY_SHIP) {
            // Top-down Stainless Steel MBG Food Tray Ship!
            drawRoundRect(
                color = Color(0xFFCBD5E1),
                topLeft = Offset(cx - 22f, cy - 17f),
                size = Size(44f, 34f),
                cornerRadius = CornerRadius(6f, 6f)
            )
            drawRoundRect(
                color = Color(0xFF475569),
                topLeft = Offset(cx - 22f, cy - 17f),
                size = Size(44f, 34f),
                cornerRadius = CornerRadius(6f, 6f),
                style = Stroke(2f)
            )
            // Fork & Spoon Wings
            drawRect(Color(0xFF94A3B8), Offset(cx - 30f, cy - 4f), Size(8f, 12f))
            drawRect(Color(0xFF94A3B8), Offset(cx + 22f, cy - 4f), Size(8f, 12f))
            // Food compartments: Rice (white), Lauk (amber/orange), Veggies (green), Sauce/Fruit (crimson)
            drawRoundRect(Color(0xFFF8FAFC), Offset(cx - 18f, cy - 13f), Size(16f, 12f), CornerRadius(3f, 3f))
            drawRoundRect(Color(0xFFF59E0B), Offset(cx + 2f, cy - 13f), Size(16f, 12f), CornerRadius(3f, 3f))
            drawRoundRect(Color(0xFF22C55E), Offset(cx - 18f, cy + 2f), Size(16f, 11f), CornerRadius(3f, 3f))
            drawRoundRect(Color(0xFFEF4444), Offset(cx + 2f, cy + 2f), Size(16f, 11f), CornerRadius(3f, 3f))
            // Thruster flames
            drawCircle(Color(0xFFE040FB), radius = 4.5f, center = Offset(cx - 10f, cy + 20f))
            drawCircle(Color(0xFFE040FB), radius = 4.5f, center = Offset(cx + 10f, cy + 20f))
            return
        }

        when (unit.aircraft) {
            AircraftType.STARSHIP_ENTERPRISE -> {
                // Iconic top-down Starfleet Starship: forward circular saucer, engineering hull, twin warp nacelles
                // Twin warp nacelles
                drawRoundRect(Color(0xFF94A3B8), Offset(cx - 20f, cy - 2f), Size(6f, 28f), CornerRadius(3f, 3f))
                drawRoundRect(Color(0xFF94A3B8), Offset(cx + 14f, cy - 2f), Size(6f, 28f), CornerRadius(3f, 3f))
                drawRect(Color(0xFF00E5FF), Offset(cx - 18.5f, cy + 3f), Size(3f, 20f))
                drawRect(Color(0xFF00E5FF), Offset(cx + 15.5f, cy + 3f), Size(3f, 20f))
                // Pylons
                drawLine(hullColor, Offset(cx - 6f, cy + 8f), Offset(cx - 17f, cy + 12f), 4f)
                drawLine(hullColor, Offset(cx + 6f, cy + 8f), Offset(cx + 17f, cy + 12f), 4f)
                // Engineering hull
                drawRoundRect(hullColor, Offset(cx - 5f, cy - 4f), Size(10f, 24f), CornerRadius(4f, 4f))
                // Primary saucer section
                drawCircle(hullColor, radius = 17f, center = Offset(cx, cy - 10f))
                drawCircle(Color(0xFF334155), radius = 17f, center = Offset(cx, cy - 10f), style = Stroke(1.5f))
                drawCircle(accent, radius = 4.5f, center = Offset(cx, cy - 10f))
            }
            AircraftType.BORG_CUBE -> {
                // Top-down armored Borg Cube with glowing neon-green assimilation grid
                drawRect(Color(0xFF1E293B), Offset(cx - 20f, cy - 20f), Size(40f, 40f))
                drawRect(Color(0xFF00E676), Offset(cx - 20f, cy - 20f), Size(40f, 40f), style = Stroke(2.2f))
                for (g in -12..12 step 8) {
                    drawLine(Color(0xFF00E676).copy(alpha = 0.65f), Offset(cx + g, cy - 18f), Offset(cx + g, cy + 18f), 1.4f)
                    drawLine(Color(0xFF00E676).copy(alpha = 0.65f), Offset(cx - 18f, cy + g), Offset(cx + 18f, cy + g), 1.4f)
                }
                drawCircle(Color(0xFF00E676), radius = 5f, center = Offset(cx, cy))
            }
            AircraftType.BLACK_BOAT -> {
                // Top-down Perahu Hitam (Nocturnal flying combat skiff)
                val boatPath = Path().apply {
                    moveTo(cx, cy - 27f)
                    quadraticTo(cx + 14f, cy - 6f, cx + 11f, cy + 20f)
                    lineTo(cx - 11f, cy + 20f)
                    quadraticTo(cx - 14f, cy - 6f, cx, cy - 27f)
                    close()
                }
                drawPath(boatPath, color = Color(0xFF0F172A))
                drawPath(boatPath, color = Color(0xFFFF3D57), style = Stroke(2f))
                // Cross ribs & outrigger fins
                drawLine(Color(0xFF334155), Offset(cx - 9f, cy - 6f), Offset(cx + 9f, cy - 6f), 2.5f)
                drawLine(Color(0xFF334155), Offset(cx - 10f, cy + 6f), Offset(cx + 10f, cy + 6f), 2.5f)
                drawLine(Color(0xFFFF3D57), Offset(cx - 18f, cy + 4f), Offset(cx + 18f, cy + 4f), 2.2f)
                // Twin jet wakes
                drawCircle(Color(0xFFFF5252), radius = 3.5f, center = Offset(cx - 5f, cy + 23f))
                drawCircle(Color(0xFFFF5252), radius = 3.5f, center = Offset(cx + 5f, cy + 23f))
            }
            else -> {
                // Sleek swept-wing Top-Down Fighter Jet
                val jetPath = Path().apply {
                    moveTo(cx, cy - 25f)
                    lineTo(cx + 6f, cy - 8f)
                    lineTo(cx + 24f, cy + 8f)
                    lineTo(cx + 22f, cy + 14f)
                    lineTo(cx + 7f, cy + 10f)
                    lineTo(cx + 10f, cy + 21f)
                    lineTo(cx + 3f, cy + 19f)
                    lineTo(cx, cy + 23f)
                    lineTo(cx - 3f, cy + 19f)
                    lineTo(cx - 10f, cy + 21f)
                    lineTo(cx - 7f, cy + 10f)
                    lineTo(cx - 22f, cy + 14f)
                    lineTo(cx - 24f, cy + 8f)
                    lineTo(cx - 6f, cy - 8f)
                    close()
                }
                drawPath(jetPath, color = hullColor)
                drawPath(jetPath, color = accent, style = Stroke(1.8f))
                // Cockpit canopy
                drawRoundRect(
                    color = accent.copy(alpha = 0.85f),
                    topLeft = Offset(cx - 3.2f, cy - 14f),
                    size = Size(6.4f, 11f),
                    cornerRadius = CornerRadius(3f, 3f)
                )
                // Twin afterburners
                val flame = 4.5f + 1.5f * sin(serverTimeMs * 0.04f)
                drawCircle(Color(0xFFFFB300), radius = flame, center = Offset(cx - 4f, cy + 24f))
                drawCircle(Color(0xFFFFB300), radius = flame, center = Offset(cx + 4f, cy + 24f))
            }
        }
    }

    fun DrawScope.drawDropItem(drop: ArenaDropItem, sx: Float, sy: Float, serverTimeMs: Long) {
        val pulse = 1f + 0.14f * sin(drop.pulsePhase)
        if (drop.type == DropItemType.MBG_TRAY_MAGNET) {
            // Rotating MBG Food Tray with magnetic ring & particles
            drawCircle(
                color = Color(0xFFE040FB).copy(alpha = 0.25f),
                radius = 30f * pulse,
                center = Offset(sx, sy),
                style = Stroke(width = 2.5f)
            )
            rotate(degrees = (serverTimeMs * 0.14f) % 360f, pivot = Offset(sx, sy)) {
                drawRoundRect(Color(0xFFE2E8F0), Offset(sx - 16f, sy - 12f), Size(32f, 24f), CornerRadius(4f, 4f))
                drawRoundRect(Color(0xFFE040FB), Offset(sx - 16f, sy - 12f), Size(32f, 24f), CornerRadius(4f, 4f), style = Stroke(2f))
                // Rice, Lauk, Veggies
                drawRect(Color.White, Offset(sx - 13f, sy - 9f), Size(11f, 8f))
                drawRect(Color(0xFFF59E0B), Offset(sx + 2f, sy - 9f), Size(11f, 8f))
                drawRect(Color(0xFF22C55E), Offset(sx - 13f, sy + 2f), Size(11f, 7f))
                drawRect(Color(0xFFEF4444), Offset(sx + 2f, sy + 2f), Size(11f, 7f))
            }
            return
        }

        val color = when (drop.type.category) {
            ItemCategory.DIVINE -> Color(0xFFFFD54F)
            ItemCategory.EVIL -> Color(0xFFFF1744)
            ItemCategory.RARE -> Color(0xFF38BDF8)
            ItemCategory.ANOMALY -> Color(0xFFA855F7)
            else -> Color(0xFF00E676)
        }
        drawCircle(color.copy(alpha = 0.24f), radius = 22f * pulse, center = Offset(sx, sy))
        drawCircle(color, radius = 14f, center = Offset(sx, sy), style = Stroke(2.5f))
        drawCircle(color, radius = 6f, center = Offset(sx, sy))
    }
}
