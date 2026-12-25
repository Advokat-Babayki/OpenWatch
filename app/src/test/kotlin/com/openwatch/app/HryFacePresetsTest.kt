package com.openwatch.app

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class HryFacePresetsTest {
    @Test
    fun `presets fit the 240x298 screen and use valid layout values`() {
        val presets = HryFacePresets.all
        assertTrue(presets.size >= 20)
        assertEquals(presets.size, presets.map { it.id }.toSet().size)
        assertEquals(presets.size, presets.map { it.name }.toSet().size)
        for (preset in presets) {
            val layout = preset.layout
            assertTrue(preset.id, preset.id.isNotBlank())
            assertTrue(preset.name, preset.name.isNotBlank())
            assertTrue(preset.id, preset.backgroundRes != 0)
            assertTrue(preset.id, preset.previewRes != 0)
            // Панель под блок 127×90: (timeX-6, timeY-4) .. (timeX+134, timeY+96) в экране 240×298.
            assertTrue(preset.id, layout.timeX in 6..106)
            assertTrue(preset.id, layout.timeY in 4..202)
            assertTrue(preset.id, layout.color in 0..0xFFFF)
            assertTrue(preset.id, layout.aboveTime in 0..4)
            assertTrue(preset.id, layout.belowTime in 0..4)
        }
    }
}
