package com.openwatch.app

/** Циферблат «как из магазина»: WF-файл в assets/wf и картинка-превью в галерее. */
data class WfFacePreset(val nameRes: Int, val asset: String, val previewRes: Int)

object WfFacePresets {
    val all = listOf(
        WfFacePreset(R.string.face_wf_arrows, "wf_arrows.bin", R.drawable.wf_arrows_preview),
        WfFacePreset(R.string.face_wf_digits, "wf_digits.bin", R.drawable.wf_digits_preview),
        // Магазинный образец «как есть» — проверка канала OTA main=5 (PROJECT_LOG 2.7.0).
        WfFacePreset(R.string.face_wf_store, "wf_store_11297.bin", R.drawable.wf_store_11297_preview),
    )
}
