package com.coldmapper

import kotlin.math.abs
import kotlin.math.sign

/** Transforma deltas relativos do mouse em deltas ajustados para o perfil. */
object MouseMotionProcessor {
    fun apply(
        rawX: Float,
        rawY: Float,
        sensitivity: Int,
        invertX: Boolean,
        invertY: Boolean,
        curve: String
    ): Pair<Float, Float> {
        val gain = sensitivity.coerceIn(0, 200) / 100f
        fun shape(v: Float): Float {
            val magnitude = abs(v)
            val curved = when (curve.lowercase()) {
                "linear" -> magnitude
                "precisa" -> magnitude * magnitude / (1f + magnitude)
                else -> magnitude * (0.65f + 0.35f * magnitude / (1f + magnitude))
            }
            return sign(v) * curved
        }
        val x = shape(rawX) * gain * if (invertX) -1f else 1f
        val y = shape(rawY) * gain * if (invertY) -1f else 1f
        return x to y
    }
}
