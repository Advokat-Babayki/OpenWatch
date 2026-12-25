package com.openwatch.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Watch
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.openwatch.app.BuildConfig
import com.openwatch.app.R
import com.openwatch.app.WatchViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OpenWatchRoot(viewModel: WatchViewModel = viewModel()) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val state by viewModel.state.collectAsStateWithLifecycle()
    val watchKind by viewModel.watchKind.collectAsStateWithLifecycle()
    val battery by viewModel.battery.collectAsStateWithLifecycle()
    val info by viewModel.info.collectAsStateWithLifecycle()
    val snapshot by viewModel.snapshot.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val installedApps by viewModel.apps.collectAsStateWithLifecycle()
    val scanResults by viewModel.scanResults.collectAsStateWithLifecycle()
    val scanning by viewModel.scanning.collectAsStateWithLifecycle()
    val heartActive by viewModel.heartRateActive.collectAsStateWithLifecycle()
    val heartBpm by viewModel.heartRateBpm.collectAsStateWithLifecycle()
    val spo2Active by viewModel.spo2Active.collectAsStateWithLifecycle()
    val spo2 by viewModel.spo2.collectAsStateWithLifecycle()
    val dailyActivity by viewModel.dailyActivity.collectAsStateWithLifecycle()
    val bloodPressureActive by viewModel.bloodPressureActive.collectAsStateWithLifecycle()
    val bloodPressure by viewModel.bloodPressure.collectAsStateWithLifecycle()
    val weatherStatus by viewModel.weatherStatus.collectAsStateWithLifecycle()
    val dialUpload by viewModel.dialUpload.collectAsStateWithLifecycle()
    val faceUpload by viewModel.faceUpload.collectAsStateWithLifecycle()
    val features by viewModel.features.collectAsStateWithLifecycle()

    var showScan by remember { mutableStateOf(false) }
    var listenerEnabled by remember { mutableStateOf(false) }
    var pendingAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(context)
                    .contains(context.packageName)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        listenerEnabled = NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        val missing = blePermissions().any {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing) {
            scope.launch { snackbarHostState.showSnackbar(context.getString(R.string.msg_permission_needed)) }
        } else {
            pendingAction?.invoke()
        }
        pendingAction = null
    }

    val requireBle: (() -> Unit) -> Unit = { action ->
        val missing = blePermissions().filter {
            ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) {
            action()
        } else {
            pendingAction = action
            val extras = if (Build.VERSION.SDK_INT >= 33) {
                listOf(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                emptyList()
            }
            permissionLauncher.launch((missing + extras).toTypedArray())
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val route = backStackEntry?.destination?.route ?: "home"
    val title = when (route) {
        "device" -> stringResource(R.string.title_device)
        "notifications" -> stringResource(R.string.title_notifications)
        "health" -> stringResource(R.string.title_health)
        "settings" -> stringResource(R.string.title_settings)
        "contacts" -> stringResource(R.string.title_contacts)
        else -> stringResource(R.string.title_home)
    }
    val connected = state.status == com.openwatch.core.ConnectionStatus.READY

    val openListenerSettings: () -> Unit = {
        runCatching { context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
        Unit
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(title) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                    titleContentColor = MaterialTheme.colorScheme.onBackground,
                ),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                val items = listOf(
                    Triple("home", R.string.nav_home, Icons.Filled.Home),
                    Triple("device", R.string.nav_device, Icons.Filled.Watch),
                    Triple("notifications", R.string.nav_notifications, Icons.Filled.Notifications),
                    Triple("health", R.string.nav_health, Icons.Filled.Favorite),
                    Triple("settings", R.string.nav_settings, Icons.Filled.Settings),
                )
                items.forEach { (destination, label, icon) ->
                    NavigationBarItem(
                        selected = route == destination,
                        onClick = {
                            navController.navigate(destination) {
                                popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = { Icon(icon, contentDescription = null) },
                        label = {
                            Text(
                                text = stringResource(label),
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall,
                            )
                        },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = "home",
            modifier = Modifier.padding(innerPadding),
        ) {
            composable("home") {
                HomeScreen(
                    state = state,
                    battery = battery,
                    info = info,
                    snapshot = snapshot,
                    maxAlarms = if (watchKind == com.openwatch.core.WatchKind.VBAND) 3 else 5,
                    onOpenScan = {
                        showScan = true
                        requireBle { viewModel.startScan() }
                    },
                    onFind = viewModel::findWatch,
                    onReconnect = { requireBle { viewModel.reconnect() } },
                    onAddAlarm = viewModel::addAlarm,
                    onUpdateAlarm = viewModel::updateAlarm,
                    onDeleteAlarm = viewModel::deleteAlarm,
                )
            }
            composable("device") {
                DeviceScreen(
                    state = state,
                    battery = battery,
                    info = info,
                    onOpenScan = {
                        showScan = true
                        requireBle { viewModel.startScan() }
                    },
                    onFind = viewModel::findWatch,
                    onOpenCamera = viewModel::openCamera,
                    onOpenContacts = { navController.navigate("contacts") },
                    onReconnect = { requireBle { viewModel.reconnect() } },
                    onDisconnect = viewModel::disconnect,
                    onOpenBluetoothSettings = {
                        runCatching { context.startActivity(Intent(Settings.ACTION_BLUETOOTH_SETTINGS)) }
                        Unit
                    },
                )
            }
            composable("notifications") {
                NotificationsScreen(
                    settings = settings,
                    apps = installedApps,
                    listenerEnabled = listenerEnabled,
                    onToggleNotifications = viewModel::setNotificationsEnabled,
                    onToggleNoDuplicate = viewModel::setNoDuplicateNotifications,
                    onTogglePackage = viewModel::setPackageEnabled,
                    onOpenListener = openListenerSettings,
                )
            }
            composable("health") {
                val tempRunning = snapshot.vband?.measurement?.let { it.type == 5 && it.running } == true
                HealthScreen(
                    connected = connected,
                    stepGoal = settings.stepGoal,
                    heartActive = heartActive,
                    heartBpm = heartBpm,
                    pulseHistory = settings.pulseHistory,
                    spo2Active = spo2Active,
                    spo2 = spo2,
                    bloodPressureActive = bloodPressureActive,
                    bloodPressure = bloodPressure,
                    dailyActivity = dailyActivity,
                    activity = snapshot.activity,
                    activityUpdatedAt = snapshot.activityUpdatedAt,
                    activityHistory = settings.activityHistory,
                    heartRateHistory = settings.heartRateHistory,
                    bloodPressureHistory = settings.bloodPressureHistory,
                    spo2History = settings.spo2History,
                    sleepHistory = settings.sleepHistory,
                    onStartHeart = viewModel::startHeartRate,
                    onStopHeart = viewModel::stopHeartRate,
                    onStartSpo2 = viewModel::startSpo2,
                    onStopSpo2 = viewModel::stopSpo2,
                    onStartBloodPressure = viewModel::startBloodPressure,
                    onStopBloodPressure = viewModel::stopBloodPressure,
                    temperature = snapshot.vband?.temperatureDay?.records?.lastOrNull()?.celsius,
                    temperatureMeasuring = tempRunning,
                    onToggleTemperature = if (watchKind == com.openwatch.core.WatchKind.VBAND) {
                        { viewModel.vbandStartMeasurement(5, !tempRunning) }
                    } else {
                        null
                    },
                )
            }
            composable("contacts") {
                ContactsScreen(
                    contacts = settings.contacts,
                    connected = connected,
                    sosEnabled = watchKind != com.openwatch.core.WatchKind.VBAND,
                    syncSupported = watchKind != com.openwatch.core.WatchKind.VBAND,
                    onAdd = viewModel::addContact,
                    onDelete = viewModel::deleteContact,
                    onSync = viewModel::syncContacts,
                    onSos = viewModel::setSos,
                )
            }
            composable("settings") {
                if (watchKind == com.openwatch.core.WatchKind.VBAND) {
                    VbandSettingsScreen(
                        settings = settings,
                        snapshot = snapshot,
                        connected = connected,
                        weatherStatus = weatherStatus,
                        onWriteNotifications = viewModel::vbandWriteNotificationSettings,
                        onWriteReminders = viewModel::vbandWriteReminders,
                        onWriteAlarms = viewModel::vbandWriteAlarms,
                        onAlarmName = viewModel::vbandSetAlarmName,
                        onSelectDial = viewModel::vbandSelectDial,
                        onSetUnits = viewModel::vbandSetUnits,
                        onSet24Hour = viewModel::apply24Hour,
                        onDisconnectReminder = viewModel::vbandSetDisconnectReminder,
                        onTempMonitoring = viewModel::vbandSetTemperatureMonitoring,
                        onProfile = viewModel::vbandApplyProfile,
                        onSendNotification = viewModel::vbandSendNotification,
                        onSetDialStyle = viewModel::vbandSetDialStyle,
                        onSyncWeather = viewModel::syncWeather,
                        dialUpload = dialUpload,
                        onUploadDial = viewModel::vbandUploadDial,
                    )
                } else SettingsScreen(
                    settings = settings,
                    snapshot = snapshot,
                    connected = connected,
                    version = BuildConfig.VERSION_NAME,
                    onAutoConnect = viewModel::setAutoConnect,
                    onLanguage = viewModel::applyLanguage,
                    on24Hour = viewModel::apply24Hour,
                    onUnits = viewModel::applyUnits,
                    onStepGoal = viewModel::applyStepGoal,
                    onWaterSchedule = viewModel::setWaterSchedule,
                    onSedentarySchedule = viewModel::setSedentarySchedule,
                    onRaiseWake = viewModel::setRaiseWake,
                    onSleepMonitoring = viewModel::setSleepMonitoring,
                    onDnd = viewModel::setDnd,
                    onAutoHeart = viewModel::setAutoHeart,
                    onVibration = viewModel::setVibration,
                    onWearingLeft = viewModel::setWearingLeft,
                    onPowerSave = viewModel::setPowerSave,
                    onProfile = viewModel::applyProfile,
                    weatherStatus = weatherStatus,
                    onSyncWeather = viewModel::syncWeather,
                    onDisconnect = viewModel::disconnect,
                    faceUpload = faceUpload,
                    faceSize = com.openwatch.protocol.HryFace.screenSize(features),
                    onUploadFace = viewModel::hryUploadFace,
                    onUploadPreset = viewModel::hryUploadPreset,
                )
            }
        }
    }

    if (showScan) {
        ScanSheet(
            devices = scanResults,
            scanning = scanning,
            onScan = { requireBle { viewModel.startScan() } },
            onConnect = { device ->
                showScan = false
                requireBle { viewModel.connect(device) }
            },
            onDismiss = {
                showScan = false
                viewModel.stopScan()
            },
        )
    }
}

private fun blePermissions(): Array<String> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
    arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
} else {
    arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
}
