package com.ratskey.v2.ui.shared

import kotlin.math.pow
import kotlin.math.roundToInt

/** Pure ARGB compositing and contrast. Settings and IME choose their own surface roles. */
internal object ColorContrast {
    private val black = 0xff000000.toInt()
    private val white = 0xffffffff.toInt()

    fun ratio(foreground: Int, background: Int): Double {
        val bg = composite(background, black)
        val fg = composite(foreground, bg)
        val a = luminance(fg)
        val b = luminance(bg)
        return (maxOf(a, b) + .05) / (minOf(a, b) + .05)
    }

    fun readable(preferred: Int, fallback: Int, bg: Int): Int = when {
        ratio(preferred, bg) >= 4.5 -> preferred
        ratio(fallback, bg) >= 4.5 -> fallback
        ratio(white, bg) >= ratio(black, bg) -> white
        else -> black
    }

    private fun luminance(color: Int): Double {
        fun linear(channel: Int): Double {
            val v = channel / 255.0
            return if (v <= .04045) v / 12.92 else ((v + .055) / 1.055).pow(2.4)
        }
        return .2126 * linear(color ushr 16 and 0xff) +
            .7152 * linear(color ushr 8 and 0xff) + .0722 * linear(color and 0xff)
    }

    fun mix(foreground: Int, background: Int, weight: Double): Int {
        fun channel(shift: Int): Int =
            (((foreground ushr shift and 0xff) * weight) +
                ((background ushr shift and 0xff) * (1 - weight))).roundToInt()
        return black or (channel(16) shl 16) or (channel(8) shl 8) or channel(0)
    }

    fun composite(foreground: Int, opaqueBackground: Int): Int =
        mix(foreground, opaqueBackground, (foreground ushr 24 and 0xff) / 255.0)
}
