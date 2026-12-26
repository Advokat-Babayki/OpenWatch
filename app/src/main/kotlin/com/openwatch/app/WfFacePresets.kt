package com.openwatch.app

/** Циферблат «как из магазина»: WF-файл в assets/wf и картинка-превью в галерее. */
data class WfFacePreset(val nameRes: Int, val asset: String, val previewRes: Int)

object WfFacePresets {
    val all = listOf(
        WfFacePreset(R.string.face_wf_arrows, "wf_arrows.bin", R.drawable.wf_arrows_preview),
        WfFacePreset(R.string.face_wf_emerald, "wf_analog_emerald.bin", R.drawable.wf_analog_emerald_preview),
        WfFacePreset(R.string.face_wf_sunset, "wf_analog_sunset.bin", R.drawable.wf_analog_sunset_preview),
        WfFacePreset(R.string.face_wf_neon, "wf_analog_neon.bin", R.drawable.wf_analog_neon_preview),
        WfFacePreset(R.string.face_wf_digits, "wf_digits.bin", R.drawable.wf_digits_preview),
        WfFacePreset(R.string.face_wf_classic, "wf_digits_classic.bin", R.drawable.wf_digits_classic_preview),
        WfFacePreset(R.string.face_wf_retro, "wf_digits_retro.bin", R.drawable.wf_digits_retro_preview),
        WfFacePreset(R.string.face_wf_mint, "wf_digits_mint.bin", R.drawable.wf_digits_mint_preview),
        WfFacePreset(R.string.face_wf_violet, "wf_digits_violet.bin", R.drawable.wf_digits_violet_preview),
        // Магазинный образец «как есть» — проверка канала OTA main=5 (PROJECT_LOG 2.7.0).
        WfFacePreset(R.string.face_wf_store, "wf_store_11297.bin", R.drawable.wf_store_11297_preview),
    )
}
