package com.openwatch.app

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.openwatch.app.ui.OpenWatchRoot
import com.openwatch.app.ui.OpenWatchTheme
import com.openwatch.app.ui.RescueBle

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleRescue(intent)
        enableEdgeToEdge()
        setContent {
            OpenWatchTheme {
                OpenWatchRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleRescue(intent)
    }

    /** Запуск аварийного спасения из adb без нажатий: am start -a com.openwatch.app.RESCUE_OTA --es addr <MAC>. */
    private fun handleRescue(intent: Intent?) {
        if (intent?.action != ACTION_RESCUE_OTA) return
        val address = intent.getStringExtra("addr") ?: return
        Log.i("OWRESCUE", "intent addr=$address")
        FileLog.append("RESCUE intent addr=$address")
        val ble = RescueBle(this) { line ->
            Log.i("OWRESCUE", line)
            FileLog.append("RESCUE $line")
        }
        ble.start(address, 0)
    }

    companion object {
        const val ACTION_RESCUE_OTA = "com.openwatch.app.RESCUE_OTA"
    }
}
