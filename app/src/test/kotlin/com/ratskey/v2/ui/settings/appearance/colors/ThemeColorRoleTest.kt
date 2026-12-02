package com.ratskey.v2.ui.settings.appearance.colors

import com.ratskey.v2.data.KeyboardTheme
import com.ratskey.v2.data.ThemeFill
import com.ratskey.v2.data.FillMode
import org.junit.Assert.*
import org.junit.Test

class ThemeColorRoleTest {
    @Test fun roleHexShowsAlphaWithoutDiscardingIt() {
        assertEquals("#123456", roleColorHex(0xff123456.toInt()))
        assertEquals("#80123456", roleColorHex(0x80123456.toInt()))
        assertEquals(0x80123456.toInt(), parseRoleHex("#123456", 0x80ffffff.toInt()))
        assertEquals(0xff123456.toInt(), parseRoleHex("#FF123456", 0x80123456.toInt()))
        assertNull(parseRoleHex("#FFGGFF", 0xff000000.toInt()))
    }

    @Test fun eachRoleOnlyChangesItsOwnColorAndFill() {
        val original = KeyboardTheme.carbon()
        val color = 0xff123456.toInt()
        val fill = ThemeFill(mode = FillMode.LINEAR, angle = 137)
        for (role in ThemeColorRole.entries) {
            val changed = role.apply(original, color, fill)
            assertEquals(color, role.color(changed))
            if (role.fill(original) != null) assertEquals(fill, role.fill(changed))
            for (other in ThemeColorRole.entries.filterNot { it == role }) {
                assertEquals(other.color(original), other.color(changed))
                assertEquals(other.fill(original), other.fill(changed))
            }
            assertEquals(original.appearance, changed.appearance)
            assertEquals(original.name, changed.name)
        }
    }
}
