package com.ratskey.v2.ui

import com.ratskey.v2.data.FillMode
import com.ratskey.v2.data.ThemeFill
import org.junit.Assert.*
import org.junit.Test

class ThemeFillTest {
    @Test
    fun stopEditingKeepsEndpointsAndOrder() {
        val fill = ThemeFill(FillMode.LINEAR, colors = listOf(1, 2), positions = listOf(0, 100))
        val added = fill.addStop().position(1, 70)
        assertEquals(listOf(0, 70, 100), added.positions)
        assertEquals(listOf(0, 30, 100), added.reverse().positions)
        assertEquals(added.colors.reversed(), added.reverse().colors)
        assertEquals(2, added.removeStop(1).colors.size)
        assertEquals(fill, fill.removeStop(0))
        assertEquals(listOf(0, 100), added.removeStop(0).positions)
        assertEquals(listOf(0, 100), added.removeStop(2).positions)
    }

    @Test
    fun validatesMalformedStops() {
        assertThrows(IllegalArgumentException::class.java) {
            ThemeFill(colors = listOf(1, 2, 3), positions = listOf(0, 110, 100))
        }
    }

    @Test
    fun legacyGradientMigration() {
        val fill = ThemeFill.legacy(1, 2, "Horizontal")
        assertEquals(FillMode.LINEAR, fill.mode)
        assertEquals(0, fill.angle)
        assertEquals(listOf(1, 2), fill.colors)
        assertEquals(FillMode.SOLID, ThemeFill.legacy(1, 2, "Solid").mode)
    }
}
