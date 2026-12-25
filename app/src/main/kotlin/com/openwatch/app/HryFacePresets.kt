package com.openwatch.app

import androidx.annotation.DrawableRes
import com.openwatch.protocol.HryFaceLayout

/**
 * Готовый циферблат HryFine: фон 240×298 (рисует tools/make_faces.py) и раскладка
 * блока времени 100×80 (сверху шаги, в середине время, снизу дата).
 */
data class HryFacePreset(
    val id: String,
    val name: String,
    @DrawableRes val backgroundRes: Int,
    @DrawableRes val previewRes: Int,
    val layout: HryFaceLayout,
)

object HryFacePresets {
    val all: List<HryFacePreset> = listOf(
        HryFacePreset(
            id = "night_city",
            name = "Ночной город",
            backgroundRes = R.drawable.face_night_city,
            previewRes = R.drawable.face_night_city_preview,
            layout = HryFaceLayout(timeX = 70, timeY = 78, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "neon",
            name = "Неон",
            backgroundRes = R.drawable.face_neon,
            previewRes = R.drawable.face_neon_preview,
            layout = HryFaceLayout(timeX = 70, timeY = 96, color = 0x073F, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "sunset",
            name = "Закат",
            backgroundRes = R.drawable.face_sunset,
            previewRes = R.drawable.face_sunset_preview,
            layout = HryFaceLayout(timeX = 70, timeY = 20, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "space",
            name = "Космос",
            backgroundRes = R.drawable.face_space,
            previewRes = R.drawable.face_space_preview,
            layout = HryFaceLayout(timeX = 70, timeY = 100, color = 0xFF55, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "minimal",
            name = "Минимал",
            backgroundRes = R.drawable.face_minimal,
            previewRes = R.drawable.face_minimal_preview,
            layout = HryFaceLayout(timeX = 70, timeY = 100, color = 0x1082, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "forest",
            name = "Лес",
            backgroundRes = R.drawable.face_forest,
            previewRes = R.drawable.face_forest_preview,
            layout = HryFaceLayout(timeX = 70, timeY = 86, color = 0xEFFD, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "waves",
            name = "Волны",
            backgroundRes = R.drawable.face_waves,
            previewRes = R.drawable.face_waves_preview,
            layout = HryFaceLayout(timeX = 70, timeY = 100, color = 0xFFFF, aboveTime = 4, belowTime = 1),
        ),
        HryFacePreset(
            id = "matrix",
            name = "Матрица",
            backgroundRes = R.drawable.face_matrix,
            previewRes = R.drawable.face_matrix_preview,
            layout = HryFaceLayout(timeX = 70, timeY = 100, color = 0x07EC, aboveTime = 4, belowTime = 1),
        ),
    )
}
