package com.ratskey.v2.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class GroupedSymbolSearchTest {
    @Test fun everyOpeningSectionIsFirstWithAllOtherGroupsPresent() {
        for (priority in SymbolSection.entries) {
            val order = searchSectionOrder(priority)
            assertEquals(priority, order.first())
            assertEquals(SymbolSection.entries.toSet(), order.toSet())
            assertEquals(3, order.size)
        }
    }
}
