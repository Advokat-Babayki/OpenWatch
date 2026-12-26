package com.openwatch.app

import androidx.annotation.DrawableRes
import androidx.annotation.StringRes
import com.openwatch.protocol.HryFaceLayout

/**
 * Готовый циферблат HryFine: фон 240×298 (рисует tools/make_faces.py) и раскладка
 * блока времени 127×90 (сверху шаги, в середине время, снизу дата).
 */
data class HryFacePreset(
    val id: String,
    @StringRes val nameRes: Int,
    @DrawableRes val backgroundRes: Int,
    @DrawableRes val previewRes: Int,
    val layout: HryFaceLayout,
)

object HryFacePresets {
    val all: List<HryFacePreset> = listOf(
        HryFacePreset(
            id = "night_city",
            nameRes = R.string.face_preset_night_city,
            backgroundRes = R.drawable.face_night_city,
            previewRes = R.drawable.face_night_city_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 78, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "neon",
            nameRes = R.string.face_preset_neon,
            backgroundRes = R.drawable.face_neon,
            previewRes = R.drawable.face_neon_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 96, color = 0x073F, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "sunset",
            nameRes = R.string.face_preset_sunset,
            backgroundRes = R.drawable.face_sunset,
            previewRes = R.drawable.face_sunset_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 20, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "space",
            nameRes = R.string.face_preset_space,
            backgroundRes = R.drawable.face_space,
            previewRes = R.drawable.face_space_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0xFF55, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "minimal",
            nameRes = R.string.face_preset_minimal,
            backgroundRes = R.drawable.face_minimal,
            previewRes = R.drawable.face_minimal_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0x1082, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "forest",
            nameRes = R.string.face_preset_forest,
            backgroundRes = R.drawable.face_forest,
            previewRes = R.drawable.face_forest_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 86, color = 0xEFFD, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "waves",
            nameRes = R.string.face_preset_waves,
            backgroundRes = R.drawable.face_waves,
            previewRes = R.drawable.face_waves_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "matrix",
            nameRes = R.string.face_preset_matrix,
            backgroundRes = R.drawable.face_matrix,
            previewRes = R.drawable.face_matrix_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0x07EC, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "mountains",
            nameRes = R.string.face_preset_mountains,
            backgroundRes = R.drawable.face_mountains,
            previewRes = R.drawable.face_mountains_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 90, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "desert",
            nameRes = R.string.face_preset_desert,
            backgroundRes = R.drawable.face_desert,
            previewRes = R.drawable.face_desert_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 90, color = 0xFF9A, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "ocean",
            nameRes = R.string.face_preset_ocean,
            backgroundRes = R.drawable.face_ocean,
            previewRes = R.drawable.face_ocean_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "aurora",
            nameRes = R.string.face_preset_aurora,
            backgroundRes = R.drawable.face_aurora,
            previewRes = R.drawable.face_aurora_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 90, color = 0xEFFE, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "sakura",
            nameRes = R.string.face_preset_sakura,
            backgroundRes = R.drawable.face_sakura,
            previewRes = R.drawable.face_sakura_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 90, color = 0x5947, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "winter",
            nameRes = R.string.face_preset_winter,
            backgroundRes = R.drawable.face_winter,
            previewRes = R.drawable.face_winter_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 90, color = 0x0949, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "volcano",
            nameRes = R.string.face_preset_volcano,
            backgroundRes = R.drawable.face_volcano,
            previewRes = R.drawable.face_volcano_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 60, color = 0xFF16, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "cyber",
            nameRes = R.string.face_preset_cyber,
            backgroundRes = R.drawable.face_cyber,
            previewRes = R.drawable.face_cyber_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0x079F, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "retro",
            nameRes = R.string.face_preset_retro,
            backgroundRes = R.drawable.face_retro,
            previewRes = R.drawable.face_retro_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0x7FEF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "geometric",
            nameRes = R.string.face_preset_geometric,
            backgroundRes = R.drawable.face_geometric,
            previewRes = R.drawable.face_geometric_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "gradient",
            nameRes = R.string.face_preset_gradient,
            backgroundRes = R.drawable.face_gradient,
            previewRes = R.drawable.face_gradient_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "nebula",
            nameRes = R.string.face_preset_nebula,
            backgroundRes = R.drawable.face_nebula,
            previewRes = R.drawable.face_nebula_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0xFF5F, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "fire",
            nameRes = R.string.face_preset_fire,
            backgroundRes = R.drawable.face_fire,
            previewRes = R.drawable.face_fire_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 70, color = 0xFE8F, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "ice",
            nameRes = R.string.face_preset_ice,
            backgroundRes = R.drawable.face_ice,
            previewRes = R.drawable.face_ice_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0xEFDF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "pixel",
            nameRes = R.string.face_preset_pixel,
            backgroundRes = R.drawable.face_pixel,
            previewRes = R.drawable.face_pixel_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 90, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "rainbow",
            nameRes = R.string.face_preset_rainbow,
            backgroundRes = R.drawable.face_rainbow,
            previewRes = R.drawable.face_rainbow_preview,
            layout = HryFaceLayout(timeX = 56, timeY = 100, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
    )
}
