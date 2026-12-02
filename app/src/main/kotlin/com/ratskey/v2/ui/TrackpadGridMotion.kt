package com.ratskey.v2.ui

/** Fraction-of-cell phase; a grid is stationary unless an edge step was accepted. */
internal class TrackpadGridMotion {
    data class Phase(val x: Float, val y: Float, val animating: Boolean)

    private var x = 0f
    private var y = 0f
    private var directionX = 0
    private var directionY = 0
    private var lastTime: Long? = null

    fun reset() {
        stop()
        x = 0f
        y = 0f
    }

    fun start(horizontal: Int, vertical: Int, now: Long) {
        if (directionX == horizontal && directionY == vertical) return
        directionX = horizontal
        directionY = vertical
        lastTime = now
    }

    fun stop() {
        directionX = 0
        directionY = 0
        lastTime = null
    }

    fun sample(now: Long, reducedMotion: Boolean): Phase {
        val elapsed = lastTime?.let { (now - it).coerceAtLeast(0L) } ?: 0L
        val moving = directionX != 0 || directionY != 0
        if (moving) lastTime = now
        if (moving && !reducedMotion) {
            // One grid cell per 400ms, opposite to cursor travel. Wrap seamlessly.
            val travel = elapsed / 400f
            x = wrap(x - directionX * travel)
            y = wrap(y - directionY * travel)
        }
        return Phase(x, y, moving && !reducedMotion)
    }

    private fun wrap(value: Float): Float = ((value % 1f) + 1f) % 1f
}
