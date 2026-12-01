package com.example.ui.render

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.example.engine.combat.HazardKind
import com.example.engine.combat.ParticleKind
import com.example.engine.combat.RenderFrameSnapshot
import com.example.engine.terrain.TerrainBundle
import com.example.model.ArenaType
import com.example.model.WeaponType
import com.example.ui.render.AircraftRenderer.drawCombatUnit
import com.example.ui.render.AircraftRenderer.drawDropItem

@Composable
fun BattlefieldCanvas(
    terrain: TerrainBundle,
    frame: RenderFrameSnapshot,
    lockedTargetId: String?,
    modifier: Modifier = Modifier
) {
    val terrainBitmap = remember(terrain.bitmap) {
        terrain.bitmap?.asImageBitmap()
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val player = frame.playerUnit
        val camX = ((player?.x ?: (frame.worldWidth * 0.5f)) - size.width * 0.5f)
            .coerceIn(0f, maxOf(0f, frame.worldWidth - size.width))
        val camY = ((player?.y ?: (frame.worldHeight * 0.5f)) - size.height * 0.5f)
            .coerceIn(0f, maxOf(0f, frame.worldHeight - size.height))

        // 1. Draw Cached Procedural Terrain (Viewport Culled via src/dst rect)
        if (terrainBitmap != null) {
            val scaleX = terrainBitmap.width.toFloat() / frame.worldWidth
            val scaleY = terrainBitmap.height.toFloat() / frame.worldHeight
            val srcLeft = (camX * scaleX).toInt().coerceIn(0, terrainBitmap.width - 1)
            val srcTop = (camY * scaleY).toInt().coerceIn(0, terrainBitmap.height - 1)
            val srcW = (size.width * scaleX).toInt().coerceIn(1, terrainBitmap.width - srcLeft)
            val srcH = (size.height * scaleY).toInt().coerceIn(1, terrainBitmap.height - srcTop)

            drawImage(
                image = terrainBitmap,
                srcOffset = IntOffset(srcLeft, srcTop),
                srcSize = IntSize(srcW, srcH),
                dstOffset = IntOffset.Zero,
                dstSize = IntSize(size.width.toInt(), size.height.toInt())
            )
        }

        // 2. Dynamic Craters & Lava/Cosmic Glow
        for (c in terrain.craters) {
            val sx = c.x - camX
            val sy = c.y - camY
            if (sx < -c.radius || sx > size.width + c.radius || sy < -c.radius || sy > size.height + c.radius) continue
            if (c.glowing) {
                val glowColor = if (frame.arenaType == ArenaType.COSMIC_ANOMALY) Color(0xFF7C3AED) else Color(0xFFFF5722)
                drawCircle(glowColor.copy(alpha = 0.28f), radius = c.radius * 0.72f, center = Offset(sx, sy))
            }
            drawCircle(Color.Black.copy(alpha = 0.25f), radius = c.radius * 0.9f, center = Offset(sx, sy), style = Stroke(3f))
        }

        // 3. Obstacles (Mountain peaks / Urban towers / Silos)
        for (obs in terrain.obstacles) {
            val sx = obs.x - camX
            val sy = obs.y - camY
            if (sx < -obs.radius || sx > size.width + obs.radius || sy < -obs.radius || sy > size.height + obs.radius) continue
            drawCircle(Color.Black.copy(alpha = 0.26f), radius = obs.radius, center = Offset(sx + 10f, sy + 10f))
            drawCircle(Color(0xFF94A3B8).copy(alpha = 0.22f), radius = obs.radius, center = Offset(sx, sy), style = Stroke(2f))
        }

        // 4. Hazards (Black Holes, Orbital Strikes)
        for (h in frame.hazards) {
            val sx = h.x - camX
            val sy = h.y - camY
            when (h.kind) {
                HazardKind.BLACK_HOLE -> {
                    drawCircle(Color.Black, radius = 38f, center = Offset(sx, sy))
                    drawCircle(Color(0xFF7C3AED).copy(alpha = 0.55f), radius = h.radius, center = Offset(sx, sy), style = Stroke(3.5f))
                }
                HazardKind.ORBITAL_STRIKE -> {
                    drawCircle(Color(0xFF00E5FF).copy(alpha = 0.24f), radius = h.radius, center = Offset(sx, sy))
                    drawCircle(Color.White, radius = h.radius * 0.45f, center = Offset(sx, sy), style = Stroke(4f))
                }
                else -> {
                    drawCircle(Color(0xFFFFB300).copy(alpha = 0.28f), radius = h.radius, center = Offset(sx, sy))
                }
            }
        }

        // 5. Drops (Regular, Rare, Anomaly, Divine, Evil, MBG Tray Magnet)
        for (drop in frame.drops) {
            val sx = drop.x - camX
            val sy = drop.y - camY
            if (sx < -60f || sx > size.width + 60f || sy < -60f || sy > size.height + 60f) continue
            drawDropItem(drop, sx, sy, frame.serverTimeMs)
        }

        // 6. Projectiles & Missiles
        for (p in frame.projectiles) {
            val sx = p.x - camX
            val sy = p.y - camY
            if (sx < -40f || sx > size.width + 40f || sy < -40f || sy > size.height + 40f) continue
            val col = when (p.weapon) {
                WeaponType.LASER, WeaponType.MEGA_LASER -> Color(0xFF00E5FF)
                WeaponType.PLASMA_CANNON -> Color(0xFFA855F7)
                WeaponType.NUCLEAR_MISSILE -> Color(0xFFFF1744)
                WeaponType.EMP, WeaponType.LIGHTNING -> Color(0xFF38BDF8)
                else -> if (p.weapon.isMissileOrOrdnance) Color(0xFFFFB300) else Color(0xFFFDE047)
            }
            if (p.weapon.isMissileOrOrdnance) {
                drawCircle(col.copy(alpha = 0.35f), radius = p.radius * 1.8f, center = Offset(sx, sy))
            }
            drawCircle(col, radius = p.radius, center = Offset(sx, sy))
        }

        // 7. Combat Units (Viewport Culled)
        for (u in frame.units) {
            if (!u.isAlive) continue
            val sx = u.x - camX
            val sy = u.y - camY
            if (sx < -90f || sx > size.width + 90f || sy < -90f || sy > size.height + 90f) continue
            drawCombatUnit(u, sx, sy, frame.serverTimeMs, isLockedTarget = (u.id == lockedTargetId))
        }

        // 8. Pooled Particles & Weather
        for (pt in frame.particles) {
            if (!pt.active) continue
            val sx = pt.x - camX
            val sy = pt.y - camY
            if (sx < -30f || sx > size.width + 30f || sy < -30f || sy > size.height + 30f) continue
            val alpha = (1f - pt.lifeMs / pt.maxLifeMs).coerceIn(0f, 1f)
            val c = Color(pt.colorHex).copy(alpha = alpha * 0.85f)
            when (pt.kind) {
                ParticleKind.WEATHER_RAIN -> drawLine(c, Offset(sx, sy), Offset(sx - 6f, sy + 18f), 1.8f)
                else -> drawCircle(c, radius = pt.size * (0.4f + 0.6f * alpha), center = Offset(sx, sy))
            }
        }

        // 9. Parallax Atmospheric Cloud / Fog Layer
        val driftX = (frame.serverTimeMs * 0.035f) % 600f
        val fogAlpha = frame.arenaType.fogAlpha
        if (fogAlpha > 0.01f) {
            for (i in 0..4) {
                val cx = ((i * 340f - camX * 1.18f + driftX) % (size.width + 360f)) - 180f
                val cy = ((i * 210f - camY * 1.15f) % (size.height + 260f)) - 130f
                drawCircle(
                    color = Color.White.copy(alpha = fogAlpha * 0.38f),
                    radius = 155f,
                    center = Offset(cx, cy)
                )
            }
        }

        // 10. Damage Vignette Flash on Local Player
        if (player != null && player.damageFlashAlpha > 0.05f) {
            drawRect(
                color = Color(0xFFFF1744).copy(alpha = player.damageFlashAlpha * 0.22f),
                topLeft = Offset.Zero,
                size = size
            )
        }
    }
}
