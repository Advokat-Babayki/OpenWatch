package com.openwatch.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HryFacePresetsTest {
    @Test
    fun `presets fit the 240x298 screen and use valid layout values`() {
        val presets = HryFacePresets.all
        assertTrue(presets.size >= 6)
        assertEquals(presets.size, presets.map { it.id }.toSet().size)
        assertEquals(presets.size, presets.map { it.name }.toSet().size)
        for (preset in presets) {
            val layout = preset.layout
            assertTrue(preset.id, preset.id.isNotBlank())
            assertTrue(preset.name, preset.name.isNotBlank())
            assertTrue(preset.id, preset.backgroundRes != 0)
            assertTrue(preset.id, preset.previewRes != 0)
            assertTrue(preset.id, layout.timeX in 0..140)
            assertTrue(preset.id, layout.timeY in 0..218)
            assertTrue(preset.id, layout.color in 0..0xFFFF)
            assertTrue(preset.id, layout.aboveTime in 0..4)
            assertTrue(preset.id, layout.belowTime in 0..4)
        }
    }
}
