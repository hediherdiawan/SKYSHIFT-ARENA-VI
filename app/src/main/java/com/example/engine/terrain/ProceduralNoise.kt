package com.example.engine.terrain

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sin
import kotlin.math.sqrt

class ProceduralNoise(private val seed: Int) {

    private fun hash(ix: Int, iy: Int): Float {
        var h = ix * 374761393 + iy * 668265263 + seed * 1442695041
        h = (h xor (h ushr 13)) * 1274126177
        h = h xor (h ushr 16)
        return (h and 0x7fffffff).toFloat() / 0x7fffffff.toFloat()
    }

    private fun quintic(t: Float): Float = t * t * t * (t * (t * 6f - 15f) + 10f)

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun valueNoise(x: Float, y: Float): Float {
        val ix = floor(x).toInt()
        val iy = floor(y).toInt()
        val fx = quintic(x - ix)
        val fy = quintic(y - iy)

        val v00 = hash(ix, iy)
        val v10 = hash(ix + 1, iy)
        val v01 = hash(ix, iy + 1)
        val v11 = hash(ix + 1, iy + 1)

        val nx0 = lerp(v00, v10, fx)
        val nx1 = lerp(v01, v11, fx)
        return lerp(nx0, nx1, fy)
    }

    fun fbm(x: Float, y: Float, octaves: Int = 5, lacunarity: Float = 2.05f, gain: Float = 0.5f): Float {
        var sum = 0f
        var amp = 0.5f
        var freq = 1f
        var norm = 0f
        for (i in 0 until octaves) {
            sum += valueNoise(x * freq, y * freq) * amp
            norm += amp
            freq *= lacunarity
            amp *= gain
        }
        return if (norm > 0f) sum / norm else 0f
    }

    fun ridgedFbm(x: Float, y: Float, octaves: Int = 5): Float {
        var sum = 0f
        var amp = 0.5f
        var freq = 1f
        var norm = 0f
        var weight = 1f
        for (i in 0 until octaves) {
            val n = valueNoise(x * freq, y * freq)
            var signal = 1f - abs(n * 2f - 1f)
            signal *= signal * weight
            weight = (signal * 1.6f).coerceIn(0.2f, 1.0f)
            sum += signal * amp
            norm += amp
            freq *= 2.12f
            amp *= 0.5f
        }
        return if (norm > 0f) (sum / norm).coerceIn(0f, 1f) else 0f
    }

    fun warpedFbm(x: Float, y: Float, warpStrength: Float = 0.65f): Float {
        val wx = fbm(x + 3.7f, y + 8.3f, 3) - 0.5f
        val wy = fbm(x + 11.2f, y + 2.9f, 3) - 0.5f
        return fbm(x + wx * warpStrength, y + wy * warpStrength, 5)
    }

    fun duneRipples(x: Float, y: Float): Float {
        val warp = fbm(x * 0.6f, y * 0.6f, 3) * 2.2f
        val wave = sin((x * 3.8f + y * 1.7f + warp) * 3.14159f) * 0.5f + 0.5f
        return wave * 0.35f + fbm(x * 1.4f, y * 1.4f, 4) * 0.65f
    }

    fun distance(x1: Float, y1: Float, x2: Float, y2: Float): Float {
        val dx = x1 - x2
        val dy = y1 - y2
        return sqrt(dx * dx + dy * dy)
    }
}
