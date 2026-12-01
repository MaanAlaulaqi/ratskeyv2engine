package com.ratskey.v2.ui

import com.ratskey.v2.data.ThemeSelectionDefaults
import org.junit.Assert.assertEquals
import org.junit.Test

class ThemeSelectionDefaultsTest {
    @Test
    fun freshEmptyInstallChoosesCarbon() {
        assertEquals("Carbon", ThemeSelectionDefaults.initialName(true, true, true))
    }

    @Test
    fun upgradesAndExistingProfilesRetainGraphiteFallback() {
        assertEquals("Graphite", ThemeSelectionDefaults.initialName(false, true, true))
        assertEquals("Graphite", ThemeSelectionDefaults.initialName(true, false, true))
        assertEquals("Graphite", ThemeSelectionDefaults.initialName(true, true, false))
    }
}
