package com.openwatch.app

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Plain-text diagnostic log accessible from the app's external files directory. */
object FileLog {
    @Volatile private var file: File? = null
    private val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)

    fun init(context: Context) {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        file = File(dir, "openwatch.log")
    }

    @Synchronized
    fun append(line: String) {
        val target = file ?: return
        runCatching {
            if (target.length() > 1_000_000) target.writeText("")
            target.appendText("${stamp.format(Date())} $line\n")
        }
    }

    fun path(): String? = file?.absolutePath
}
