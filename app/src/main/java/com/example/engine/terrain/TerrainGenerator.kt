package com.example.engine.terrain

import android.graphics.Bitmap
import android.graphics.Color
import com.example.model.ArenaType
import com.example.model.PerformanceQuality
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

data class TerrainObstacle(
    val x: Float,
    val y: Float,
    val radius: Float,
    val height: Float,
    val label: String
)

data class TerrainCrater(
    val x: Float,
    val y: Float,
    val radius: Float,
    val glowing: Boolean
)

data class TerrainBundle(
    val arenaType: ArenaType,
    val worldWidth: Float,
    val worldHeight: Float,
    val gridWidth: Int,
    val gridHeight: Int,
    val heightMap: FloatArray,
    val pixels: IntArray,
    val bitmap: Bitmap?,
    val obstacles: List<TerrainObstacle>,
    val craters: List<TerrainCrater>
)

object TerrainGenerator {
    const val WORLD_WIDTH = 3600f
    const val WORLD_HEIGHT = 2400f

    private val cache = HashMap<Pair<ArenaType, PerformanceQuality>, TerrainBundle>()

    fun getOrGenerate(arena: ArenaType, quality: PerformanceQuality): TerrainBundle {
        val key = arena to quality
        cache[key]?.let { return it }
        val bundle = generate(arena, quality)
        cache[key] = bundle
        return bundle
    }

    fun generate(arena: ArenaType, quality: PerformanceQuality): TerrainBundle {
        val headless = generateHeadless(arena, quality)
        val bitmap = Bitmap.createBitmap(headless.gridWidth, headless.gridHeight, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(headless.pixels, 0, headless.gridWidth, 0, 0, headless.gridWidth, headless.gridHeight)
        return headless.copy(bitmap = bitmap)
    }

    fun generateHeadless(arena: ArenaType, quality: PerformanceQuality): TerrainBundle {
        val baseW = 720
        val baseH = 480
        val w = max(180, (baseW * quality.terrainScale).toInt())
        val h = max(120, (baseH * quality.terrainScale).toInt())
        val noise = ProceduralNoise(arena.seed)

        val craters = generateCraters(arena, noise)
        val heightMap = FloatArray(w * h)
        val detailMap = FloatArray(w * h)

        for (py in 0 until h) {
            val v = py.toFloat() / (h - 1)
            for (px in 0 until w) {
                val u = px.toFloat() / (w - 1)
                val idx = py * w + px
                var elev = sampleArenaHeight(arena, noise, u, v)
                // Apply bomb craters / calderas
                val wx = u * WORLD_WIDTH
                val wy = v * WORLD_HEIGHT
                for (c in craters) {
                    val d = noise.distance(wx, wy, c.x, c.y)
                    if (d < c.radius * 1.45f) {
                        val normD = d / c.radius
                        if (normD < 1f) {
                            elev -= (1f - normD * normD) * 0.22f
                        } else {
                            val rim = 1f - ((normD - 1f) / 0.45f)
                            elev += rim * 0.08f
                        }
                    }
                }
                heightMap[idx] = elev.coerceIn(0f, 1f)
                detailMap[idx] = noise.fbm(u * 38f, v * 26f, 3)
            }
        }

        // Compute directional sun vector
        val azRad = Math.toRadians(arena.sunAzimuthDeg.toDouble())
        val elRad = Math.toRadians(arena.sunElevationDeg.toDouble())
        val sx = (cos(azRad) * cos(elRad)).toFloat()
        val sy = (sin(azRad) * cos(elRad)).toFloat()
        val sz = sin(elRad).toFloat()

        val pixels = IntArray(w * h)
        val reliefScale = when (arena) {
            ArenaType.MOUNTAIN_WARFARE, ArenaType.DESERT_CANYON -> 14.5f
            ArenaType.URBAN_COMBAT, ArenaType.INDUSTRIAL_RUINS -> 18.0f
            ArenaType.VOLCANIC_HELL, ArenaType.COSMIC_ANOMALY -> 13.0f
            else -> 10.5f
        }

        val doShadows = quality.enableShadowPass
        for (py in 0 until h) {
            for (px in 0 until w) {
                val idx = py * w + px
                val centerH = heightMap[idx]
                val hL = heightMap[py * w + max(0, px - 1)]
                val hR = heightMap[py * w + min(w - 1, px + 1)]
                val hU = heightMap[max(0, py - 1) * w + px]
                val hD = heightMap[min(h - 1, py + 1) * w + px]

                // Normal mapping from height gradients
                val dx = (hR - hL) * reliefScale
                val dy = (hD - hU) * reliefScale
                val invLen = 1f / sqrt(dx * dx + dy * dy + 1f)
                val nx = -dx * invLen
                val ny = -dy * invLen
                val nz = invLen

                val ndotl = max(0.18f, nx * sx + ny * sy + nz * sz)

                // Ambient occlusion in valleys & crevices
                val avgNeighbor = (hL + hR + hU + hD) * 0.25f
                val concavity = (avgNeighbor - centerH).coerceAtLeast(0f)
                val ao = (1f - concavity * 5.2f).coerceIn(0.45f, 1f)

                // Cast shadow ray march along sun direction
                var shadowFactor = 1.0f
                if (doShadows && centerH > arena.waterLevel) {
                    val stepX = (sx * 1.4f)
                    val stepY = (sy * 1.4f)
                    for (s in 1..6) {
                        val rx = (px + stepX * s).toInt()
                        val ry = (py + stepY * s).toInt()
                        if (rx !in 0 until w || ry !in 0 until h) break
                        val rayH = heightMap[ry * w + rx]
                        val expected = centerH + s * 0.028f * sz
                        if (rayH > expected) {
                            shadowFactor = 0.56f
                            break
                        }
                    }
                }

                val baseColor = shadeTexel(arena, centerH, detailMap[idx], px.toFloat() / w, py.toFloat() / h, noise)
                val shade = (ndotl * ao * shadowFactor).coerceIn(0.24f, 1.28f)
                pixels[idx] = multiplyColor(baseColor, shade)
            }
        }

        val obstacles = extractObstacles(arena, heightMap, w, h)
        return TerrainBundle(
            arenaType = arena,
            worldWidth = WORLD_WIDTH,
            worldHeight = WORLD_HEIGHT,
            gridWidth = w,
            gridHeight = h,
            heightMap = heightMap,
            pixels = pixels,
            bitmap = null,
            obstacles = obstacles,
            craters = craters
        )
    }

    private fun generateCraters(arena: ArenaType, noise: ProceduralNoise): List<TerrainCrater> {
        val count = when (arena) {
            ArenaType.URBAN_COMBAT, ArenaType.INDUSTRIAL_RUINS, ArenaType.VOLCANIC_HELL -> 10
            ArenaType.COASTAL_BATTLEFIELD, ArenaType.COSMIC_ANOMALY -> 7
            else -> 4
        }
        return (0 until count).map { i ->
            val cx = 320f + noise.valueNoise(i * 4.3f, 1.9f) * (WORLD_WIDTH - 640f)
            val cy = 260f + noise.valueNoise(2.7f, i * 5.1f) * (WORLD_HEIGHT - 520f)
            val rad = 55f + noise.valueNoise(i * 7.7f, i * 2.1f) * 75f
            val glowing = arena == ArenaType.VOLCANIC_HELL || arena == ArenaType.COSMIC_ANOMALY || (arena == ArenaType.URBAN_COMBAT && i % 3 == 0)
            TerrainCrater(cx, cy, rad, glowing)
        }
    }

    private fun extractObstacles(arena: ArenaType, heightMap: FloatArray, w: Int, h: Int): List<TerrainObstacle> {
        val list = mutableListOf<TerrainObstacle>()
        val threshold = when (arena) {
            ArenaType.URBAN_COMBAT -> 0.72f
            ArenaType.MOUNTAIN_WARFARE, ArenaType.DESERT_CANYON -> 0.80f
            ArenaType.COSMIC_ANOMALY, ArenaType.VOLCANIC_HELL -> 0.78f
            else -> 0.84f
        }
        val stepX = max(1, w / 9)
        val stepY = max(1, h / 6)
        for (gy in stepY until h - stepY step stepY) {
            for (gx in stepX until w - stepX step stepX) {
                val elev = heightMap[gy * w + gx]
                if (elev >= threshold) {
                    val wx = (gx.toFloat() / w) * WORLD_WIDTH
                    val wy = (gy.toFloat() / h) * WORLD_HEIGHT
                    val label = when (arena) {
                        ArenaType.URBAN_COMBAT -> "Tower"
                        ArenaType.INDUSTRIAL_RUINS -> "Silo"
                        ArenaType.VOLCANIC_HELL -> "Caldera Spire"
                        ArenaType.COSMIC_ANOMALY -> "Crystal Monolith"
                        else -> "Peak"
                    }
                    list.add(TerrainObstacle(wx, wy, 52f + (elev - threshold) * 140f, elev, label))
                }
            }
        }
        return list.take(14)
    }

    private fun sampleArenaHeight(arena: ArenaType, noise: ProceduralNoise, u: Float, v: Float): Float {
        val sx = u * 7.5f
        val sy = v * 5.0f
        return when (arena) {
            ArenaType.MOUNTAIN_WARFARE -> {
                val ridges = noise.ridgedFbm(sx * 1.1f, sy * 1.1f, 5)
                val valley = noise.warpedFbm(sx * 0.75f, sy * 0.75f)
                (ridges * 0.68f + valley * 0.32f).coerceIn(0f, 1f)
            }
            ArenaType.TROPICAL_ISLAND -> {
                val dx = (u - 0.5f) * 1.85f
                val dy = (v - 0.5f) * 1.85f
                val radial = 1f - sqrt(dx * dx + dy * dy).coerceIn(0f, 1f)
                val islandNoise = noise.warpedFbm(sx * 0.9f, sy * 0.9f)
                val peak = noise.ridgedFbm(sx * 1.3f, sy * 1.3f, 4) * 0.3f
                (radial * 0.52f + islandNoise * 0.45f + peak).coerceIn(0f, 1f)
            }
            ArenaType.DENSE_JUNGLE -> {
                val river = kotlin.math.abs(v - (0.5f + sin(u * 7.5f) * 0.16f + (noise.fbm(sx, sy, 3) - 0.5f) * 0.15f))
                val riverCarve = if (river < 0.06f) (1f - river / 0.06f) * 0.42f else 0f
                val canopy = noise.fbm(sx * 2.6f, sy * 2.6f, 5) * 0.65f + noise.fbm(sx * 6.5f, sy * 6.5f, 3) * 0.35f
                (canopy - riverCarve).coerceIn(0f, 1f)
            }
            ArenaType.URBAN_COMBAT -> {
                val gx = (u * 14f) % 1f
                val gy = (v * 9f) % 1f
                val isRoad = gx < 0.16f || gy < 0.18f
                if (isRoad) {
                    0.18f + noise.fbm(sx * 4f, sy * 4f, 2) * 0.06f
                } else {
                    val blockId = floor(u * 14f) * 19f + floor(v * 9f) * 37f
                    val hBuilding = noise.valueNoise(blockId * 0.37f, blockId * 0.19f)
                    val ruin = noise.fbm(sx * 2.5f, sy * 2.5f, 3)
                    (0.38f + hBuilding * 0.48f - (if (ruin < 0.35f) 0.2f else 0f)).coerceIn(0.2f, 0.96f)
                }
            }
            ArenaType.DESERT_CANYON -> {
                val raw = noise.warpedFbm(sx * 0.85f, sy * 0.85f)
                // Terraced canyon steps
                val stepped = floor(raw * 6f) / 6f + (raw * 6f % 1f) * 0.25f
                val dunes = noise.duneRipples(sx * 1.4f, sy * 1.4f)
                (stepped * 0.72f + dunes * 0.28f).coerceIn(0f, 1f)
            }
            ArenaType.VOLCANIC_HELL -> {
                val lavaChannels = 1f - noise.ridgedFbm(sx * 0.9f, sy * 0.9f, 4)
                val rock = noise.fbm(sx * 1.6f, sy * 1.6f, 5)
                (rock * 0.65f + (1f - lavaChannels) * 0.35f).coerceIn(0f, 1f)
            }
            ArenaType.ARCTIC_STORM -> {
                val glacier = noise.ridgedFbm(sx * 1.0f, sy * 1.0f, 5)
                val drifts = noise.duneRipples(sx * 1.8f, sy * 1.8f)
                (glacier * 0.55f + drifts * 0.45f).coerceIn(0f, 1f)
            }
            ArenaType.INDUSTRIAL_RUINS -> {
                val gridX = (u * 11f) % 1f
                val gridY = (v * 7f) % 1f
                val pipeOrTank = (gridX in 0.25f..0.75f && gridY in 0.25f..0.75f)
                val base = noise.fbm(sx * 1.8f, sy * 1.8f, 4)
                if (pipeOrTank) (0.55f + base * 0.35f) else (0.14f + base * 0.25f)
            }
            ArenaType.COASTAL_BATTLEFIELD -> {
                val coastCurve = 0.46f + sin(v * 5.2f) * 0.10f + (noise.fbm(sx, sy, 3) - 0.5f) * 0.16f
                val landFactor = ((u - coastCurve) * 2.2f + 0.5f).coerceIn(0f, 1f)
                val cliffs = noise.ridgedFbm(sx * 1.5f, sy * 1.5f, 4)
                val waves = sin(u * 46f + noise.fbm(sx * 2f, sy * 2f, 2) * 3f) * 0.04f
                (landFactor * 0.7f + cliffs * 0.3f + (if (landFactor < 0.35f) waves else 0f)).coerceIn(0f, 1f)
            }
            ArenaType.COSMIC_ANOMALY -> {
                val plates = noise.ridgedFbm(sx * 1.2f, sy * 1.2f, 5)
                val voidRift = noise.warpedFbm(sx * 0.9f, sy * 0.9f)
                (plates * 0.62f + voidRift * 0.38f).coerceIn(0f, 1f)
            }
        }
    }

    private fun shadeTexel(
        arena: ArenaType,
        h: Float,
        detail: Float,
        u: Float,
        v: Float,
        noise: ProceduralNoise
    ): Int {
        val grain = (detail - 0.5f) * 0.14f
        val elev = (h + grain).coerceIn(0f, 1f)
        return when (arena) {
            ArenaType.MOUNTAIN_WARFARE -> when {
                elev < 0.18f -> blendRgb(0x1E3A2F, 0x2F4F3A, elev / 0.18f)
                elev < 0.42f -> blendRgb(0x364D34, 0x5A5D47, (elev - 0.18f) / 0.24f)
                elev < 0.72f -> blendRgb(0x5B5854, 0x7D7B78, (elev - 0.42f) / 0.30f)
                elev < 0.86f -> blendRgb(0x7D7B78, 0xCBD5E1, (elev - 0.72f) / 0.14f)
                else -> blendRgb(0xCBD5E1, 0xF8FAFC, (elev - 0.86f) / 0.14f)
            }
            ArenaType.TROPICAL_ISLAND -> when {
                elev < 0.28f -> blendRgb(0x062C49, 0x0B5E82, elev / 0.28f)
                elev < 0.45f -> blendRgb(0x0E7490, 0x2DD4BF, (elev - 0.28f) / 0.17f)
                elev < 0.53f -> blendRgb(0xE6D5AC, 0xF5E6C4, (elev - 0.45f) / 0.08f)
                elev < 0.78f -> blendRgb(0x1B5E20, 0x388E3C, (elev - 0.53f) / 0.25f)
                else -> blendRgb(0x4E5B47, 0x7A746B, (elev - 0.78f) / 0.22f)
            }
            ArenaType.DENSE_JUNGLE -> when {
                elev < 0.24f -> blendRgb(0x143D3B, 0x1E564F, elev / 0.24f)
                elev < 0.52f -> blendRgb(0x13381B, 0x1E5128, (elev - 0.24f) / 0.28f)
                elev < 0.78f -> blendRgb(0x23632C, 0x357A38, (elev - 0.52f) / 0.26f)
                else -> blendRgb(0x3E8E41, 0x58A651, (elev - 0.78f) / 0.22f)
            }
            ArenaType.URBAN_COMBAT -> when {
                elev < 0.26f -> blendRgb(0x1E242B, 0x2D3540, elev / 0.26f)
                elev < 0.50f -> blendRgb(0x3A414A, 0x525A65, (elev - 0.26f) / 0.24f)
                elev < 0.76f -> blendRgb(0x4F5864, 0x6D7785, (elev - 0.50f) / 0.26f)
                else -> blendRgb(0x6E7681, 0x94A3B8, (elev - 0.76f) / 0.24f)
            }
            ArenaType.DESERT_CANYON -> when {
                elev < 0.25f -> blendRgb(0x4A2511, 0x7C3F1D, elev / 0.25f)
                elev < 0.54f -> blendRgb(0x8C4A27, 0xB86B35, (elev - 0.25f) / 0.29f)
                elev < 0.78f -> blendRgb(0xC88446, 0xDFAA6B, (elev - 0.54f) / 0.24f)
                else -> blendRgb(0xDFAA6B, 0xEDD19C, (elev - 0.78f) / 0.22f)
            }
            ArenaType.VOLCANIC_HELL -> when {
                elev < 0.24f -> blendRgb(0xFF3D00, 0xFFD600, elev / 0.24f)
                elev < 0.34f -> blendRgb(0x7F1D1D, 0x291818, (elev - 0.24f) / 0.10f)
                elev < 0.68f -> blendRgb(0x1C1917, 0x332E2B, (elev - 0.34f) / 0.34f)
                else -> blendRgb(0x44403C, 0x675E58, (elev - 0.68f) / 0.32f)
            }
            ArenaType.ARCTIC_STORM -> when {
                elev < 0.22f -> blendRgb(0x0F3A5F, 0x1E6091, elev / 0.22f)
                elev < 0.52f -> blendRgb(0x4E80A8, 0x9CC2DF, (elev - 0.22f) / 0.30f)
                elev < 0.80f -> blendRgb(0xCBDCEB, 0xE2EEF8, (elev - 0.52f) / 0.28f)
                else -> blendRgb(0xE2EEF8, 0xFFFFFF, (elev - 0.80f) / 0.20f)
            }
            ArenaType.INDUSTRIAL_RUINS -> when {
                elev < 0.16f -> blendRgb(0x1A281E, 0x2F4B2C, elev / 0.16f)
                elev < 0.45f -> blendRgb(0x2B2F36, 0x454A52, (elev - 0.16f) / 0.29f)
                elev < 0.72f -> blendRgb(0x5C4332, 0x7A573C, (elev - 0.45f) / 0.27f)
                else -> blendRgb(0x64748B, 0x94A3B8, (elev - 0.72f) / 0.28f)
            }
            ArenaType.COASTAL_BATTLEFIELD -> when {
                elev < 0.30f -> blendRgb(0x072642, 0x0C4A6E, elev / 0.30f)
                elev < 0.46f -> blendRgb(0x0284C7, 0xBAE6FD, (elev - 0.30f) / 0.16f)
                elev < 0.54f -> blendRgb(0xD6C399, 0xE7D8B5, (elev - 0.46f) / 0.08f)
                elev < 0.78f -> blendRgb(0x4B5548, 0x6B7263, (elev - 0.54f) / 0.24f)
                else -> blendRgb(0x78716C, 0xA8A29E, (elev - 0.78f) / 0.22f)
            }
            ArenaType.COSMIC_ANOMALY -> {
                val rift = noise.valueNoise(u * 18f, v * 12f)
                when {
                    elev < 0.22f -> blendRgb(0x0B061A, 0x3B0764, elev / 0.22f)
                    elev < 0.36f -> if (rift > 0.55f) blendRgb(0x06B6D4, 0x7C3AED, (elev - 0.22f) / 0.14f) else blendRgb(0x1E1B4B, 0x312E81, (elev - 0.22f) / 0.14f)
                    elev < 0.74f -> blendRgb(0x1E1E2E, 0x3F3F5A, (elev - 0.36f) / 0.38f)
                    else -> blendRgb(0x6D28D9, 0x22D3EE, (elev - 0.74f) / 0.26f)
                }
            }
        }
    }

    private fun blendRgb(c1: Int, c2: Int, tRaw: Float): Int {
        val t = tRaw.coerceIn(0f, 1f)
        val r1 = (c1 ushr 16) and 0xFF
        val g1 = (c1 ushr 8) and 0xFF
        val b1 = c1 and 0xFF
        val r2 = (c2 ushr 16) and 0xFF
        val g2 = (c2 ushr 8) and 0xFF
        val b2 = c2 and 0xFF
        val r = (r1 + (r2 - r1) * t).toInt().coerceIn(0, 255)
        val g = (g1 + (g2 - g1) * t).toInt().coerceIn(0, 255)
        val b = (b1 + (b2 - b1) * t).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun multiplyColor(rgb: Int, factor: Float): Int {
        val r = (((rgb ushr 16) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val g = (((rgb ushr 8) and 0xFF) * factor).toInt().coerceIn(0, 255)
        val b = ((rgb and 0xFF) * factor).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }
}
