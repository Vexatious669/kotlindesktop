package me.enivzoy.anilife.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class RecapSelectorTest {
    @Test
    fun recapDurationsUseHoursOnlyWhenNeeded() {
        assertEquals("0:00", formatRecapDuration(0))
        assertEquals("20:00", formatRecapDuration(1_200))
        assertEquals("1:00:00", formatRecapDuration(3_600))
        assertEquals("1:02:03", formatRecapDuration(3_723))
        assertEquals("0:00", formatRecapDuration(-5))
    }
}