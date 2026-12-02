package com.ratskey.v2.ui.settings.appearance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SettingsAccentPickerTest {
    @Test fun acceptsOpaqueRgbWithOrWithoutHash() {
        assertEquals(0xffff0095.toInt(), parseSettingsAccent("FF0095"))
        assertEquals(0xff01abcf.toInt(), parseSettingsAccent(" #01abCf "))
        assertEquals(0xff000000.toInt(), parseSettingsAccent("000000"))
        assertEquals(0xffffffff.toInt(), parseSettingsAccent("#FFFFFF"))
    }

    @Test fun rejectsAlphaShorthandAndMalformedColors() {
        listOf("", "#fff", "ffFF0095", "#FF009G", "##FF0095", "+F0095").forEach {
            assertNull(parseSettingsAccent(it))
        }
    }
}
