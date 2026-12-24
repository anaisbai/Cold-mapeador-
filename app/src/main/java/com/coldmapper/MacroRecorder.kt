package com.coldmapper

import android.content.Context

/**
 * A macro consists of screen-relative tap steps. Coordinates are fractions (0..1),
 * so the saved sequence can be reused at different screen resolutions.
 */
class MacroRecorder {
    private val steps = mutableListOf<MacroStep>()
    fun addTap(xPercent: Int, yPercent: Int, delayAfterMs: Long = 120L) {
        steps += MacroStep((xPercent.coerceIn(0, 100) / 100f), (yPercent.coerceIn(0, 100) / 100f), delayAfterMs.coerceIn(40L, 2000L))
    }
    fun clear() = steps.clear()
    fun replace(items: List<MacroStep>) { steps.clear(); steps.addAll(items) }
    fun snapshot(): List<MacroStep> = steps.toList()
}

