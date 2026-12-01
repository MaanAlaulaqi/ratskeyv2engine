package com.ratskey.v2.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class SymbolDragTest {
    @Test
    fun tapKeepsPageOpen() {
        val drag = SymbolDrag(1, 100f, 200f, 8)
        drag.update(103f, 202f)
        assertEquals(SymbolDrag.Result.KeepOpen, drag.result(null))
    }

    @Test
    fun dragCommitsOnlyChosenSymbol() {
        val drag = SymbolDrag(1, 100f, 200f, 8)
        drag.update(170f, 100f)
        assertEquals(SymbolDrag.Result.Commit('!'.code), drag.result('!'.code))
        assertEquals(SymbolDrag.Result.Cancel, drag.result(-5))
        assertEquals(SymbolDrag.Result.Cancel, drag.result(null))
    }

    @Test
    fun movingBackToOriginDoesNotTurnDragIntoTap() {
        val drag = SymbolDrag(1, 100f, 200f, 8)
        drag.update(150f, 100f)
        drag.update(100f, 200f)
        assertEquals(SymbolDrag.Result.Cancel, drag.result(-2))
    }
}
