package com.openwatch.app

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.openwatch.app.ui.HomeScreen
import com.openwatch.app.ui.OpenWatchTheme
import com.openwatch.core.AlarmList
import com.openwatch.core.BatteryState
import com.openwatch.core.ConnectionState
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.DeviceInfo
import com.openwatch.core.WatchAlarm
import com.openwatch.core.WatchSnapshot
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class HomeScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun disconnectedHomeShowsConnectCallToAction() {
        composeRule.setContent {
            OpenWatchTheme {
                HomeScreen(
                    state = ConnectionState(status = ConnectionStatus.IDLE),
                    battery = null,
                    info = null,
                    snapshot = WatchSnapshot(),
                    onOpenScan = {},
                    onFind = {},
                    onReconnect = {},
                    onAddAlarm = { _, _, _ -> },
                    onUpdateAlarm = { _, _, _, _ -> },
                    onDeleteAlarm = {},
                )
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.not_connected_title)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.find_watch)).assertExists().assertIsEnabled()
    }

    @Test
    fun connectedHomeShowsBatteryAndAlarms() {
        val alarm = WatchAlarm(
            index = 0,
            year = 2026,
            month = 12,
            day = 14,
            hour = 7,
            minute = 30,
            serialId = 0,
            repeatMask = 0x1F,
            rawHex = "",
        )
        composeRule.setContent {
            OpenWatchTheme {
                HomeScreen(
                    state = ConnectionState(
                        status = ConnectionStatus.READY,
                        deviceName = "Watch 10 Pro Max",
                        address = "00:00:00:00:00:00",
                    ),
                    battery = BatteryState(percent = 57),
                    info = DeviceInfo(name = "Watch 10 Pro Max", firmware = "V1.3"),
                    snapshot = WatchSnapshot(alarms = AlarmList("", listOf(alarm))),
                    onOpenScan = {},
                    onFind = {},
                    onReconnect = {},
                    onAddAlarm = { _, _, _ -> },
                    onUpdateAlarm = { _, _, _, _ -> },
                    onDeleteAlarm = {},
                )
            }
        }
        composeRule.onNodeWithText("Watch 10 Pro Max").assertExists()
        composeRule.onNodeWithText("57%").assertExists()
        composeRule.onNodeWithText("07:30").assertExists()
        composeRule.onNodeWithText(context.getString(R.string.alarm_weekdays)).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.find_watch_action)).assertExists()
    }
}
