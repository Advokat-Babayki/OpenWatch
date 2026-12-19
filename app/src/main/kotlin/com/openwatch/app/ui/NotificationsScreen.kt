package com.openwatch.app.ui

import android.widget.ImageView
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.openwatch.app.AppSettings
import com.openwatch.app.R

@Composable
fun NotificationsScreen(
    settings: AppSettings,
    apps: Map<String, String>,
    listenerEnabled: Boolean,
    onToggleNotifications: (Boolean) -> Unit,
    onToggleNoDuplicate: (Boolean) -> Unit,
    onTogglePackage: (String, Boolean) -> Unit,
    onOpenListener: () -> Unit,
) {
    val context = LocalContext.current
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (!listenerEnabled) {
            item {
                SectionCard(title = stringResource(R.string.notifications_permission)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Filled.NotificationsActive,
                            contentDescription = null,
                            modifier = Modifier.size(22.dp),
                            tint = MaterialTheme.colorScheme.error,
                        )
                        Spacer(Modifier.width(10.dp))
                        Text(
                            text = stringResource(R.string.permission_missing),
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                    OutlinedButton(onClick = onOpenListener, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Filled.Settings, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.open_settings))
                    }
                }
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = stringResource(R.string.forward_notifications),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = settings.notificationsEnabled,
                        onCheckedChange = onToggleNotifications,
                    )
                }
                if (settings.notificationsEnabled && !listenerEnabled) {
                    Text(
                        text = stringResource(R.string.notification_access_required),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }

        item {
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.no_duplicate_notifications),
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        Text(
                            text = stringResource(R.string.no_duplicate_notifications_hint),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = settings.noDuplicateNotifications,
                        onCheckedChange = onToggleNoDuplicate,
                    )
                }
            }
        }

        item {
            Text(
                text = stringResource(R.string.apps_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        if (apps.isEmpty()) {
            item {
                EmptyHint(stringResource(R.string.apps_empty))
            }
        } else {
            items(apps.entries.sortedBy { it.value.lowercase() }, key = { it.key }) { (packageName, label) ->
                SectionCard(modifier = Modifier.padding(bottom = 2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AndroidView(
                            factory = { ctx ->
                                ImageView(ctx).apply {
                                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                                    setImageDrawable(
                                        runCatching { ctx.packageManager.getApplicationIcon(packageName) }
                                            .getOrNull(),
                                    )
                                }
                            },
                            update = { view ->
                                view.setImageDrawable(
                                    runCatching { context.packageManager.getApplicationIcon(packageName) }
                                        .getOrNull(),
                                )
                            },
                            modifier = Modifier.size(36.dp),
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                        Switch(
                            checked = packageName !in settings.disabledPackages,
                            onCheckedChange = { onTogglePackage(packageName, it) },
                        )
                    }
                }
            }
        }
    }
}
