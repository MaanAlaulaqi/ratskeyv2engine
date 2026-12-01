package com.ratskey.v2.layout

import org.junit.Assert.*
import org.junit.Test

class LayoutPreferenceTest {
    @Test
    fun absentChoiceUsesNativeDefaultAndInvalidChoicesAreRejected() {
        assertEquals("default", LayoutPreference.resolve(true, null))
        assertEquals("default", LayoutPreference.resolve(true, "bad"))
        assertEquals("default", LayoutPreference.resolve(false, "qwerty"))
        assertEquals("qwertz", LayoutPreference.resolve(true, "qwertz"))
    }

    @Test
    fun preferenceKeysDoNotLeakAcrossLanguages() {
        val choices =
            mapOf(LayoutPreference.key("en") to "dvorak", LayoutPreference.key("de") to "qwerty")
        assertEquals("default", LayoutPreference.resolve(true, choices[LayoutPreference.key("fr")]))
        assertEquals("dvorak", LayoutPreference.resolve(true, choices[LayoutPreference.key("en")]))
        assertEquals("qwerty", LayoutPreference.resolve(true, choices[LayoutPreference.key("de")]))
    }
}
