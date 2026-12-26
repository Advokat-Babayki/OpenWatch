package com.openwatch.app

import android.content.Intent
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.Text
import com.openwatch.app.ui.OpenWatchRoot
import com.openwatch.app.ui.OpenWatchTheme
import com.openwatch.app.ui.RescueBle

class MainActivity : ComponentActivity() {
    private var rescueBle: RescueBle? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.action == ACTION_RESCUE_OTA) {
            // Только спасение: без обычного экрана, чтобы штатный автоподключатель не мешал.
            startRescue(intent)
            setContent {
                OpenWatchTheme {
                    Text("Спасатель запущен: смотри строки OWRESCUE в logcat")
                }
            }
            return
        }
        setContent {
            OpenWatchTheme {
                OpenWatchRoot()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.action == ACTION_RESCUE_OTA) startRescue(intent)
    }

    /** Запуск аварийного спасения из adb без нажатий: am start -a com.openwatch.app.RESCUE_OTA --es addr <MAC>. */
    private fun startRescue(intent: Intent) {
        val address = intent.getStringExtra("addr") ?: return
        Log.i("OWRESCUE", "intent addr=$address")
        FileLog.append("RESCUE intent addr=$address")
        runCatching { (application as OpenWatchApplication).container.watch.disconnect() }
        val ble = RescueBle(this) { line ->
            Log.i("OWRESCUE", line)
            FileLog.append("RESCUE $line")
        }
        rescueBle = ble
        ble.start(address, 0)
    }

    override fun onDestroy() {
        rescueBle?.close()
        super.onDestroy()
    }

    companion object {
        const val ACTION_RESCUE_OTA = "com.openwatch.app.RESCUE_OTA"
    }
}
