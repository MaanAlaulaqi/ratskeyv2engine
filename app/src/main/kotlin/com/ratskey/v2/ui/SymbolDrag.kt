package com.ratskey.v2.ui

import kotlin.math.hypot

/** A modal one-contact gesture, independent of letter recognition. */
internal class SymbolDrag(
    val pointerId: Int,
    private val x: Float,
    private val y: Float,
    private val slop: Int,
) {
    var moved = false
        private set

    fun update(x: Float, y: Float) {
        if (hypot(x - this.x, y - this.y) > slop) moved = true
    }

    fun result(code: Int?): Result =
        when {
            !moved -> Result.KeepOpen
            code != null && code >= 32 && Character.isValidCodePoint(code) -> Result.Commit(code)
            else -> Result.Cancel
        }

    sealed interface Result {
        data object KeepOpen : Result

        data object Cancel : Result

        data class Commit(val code: Int) : Result
    }
}
