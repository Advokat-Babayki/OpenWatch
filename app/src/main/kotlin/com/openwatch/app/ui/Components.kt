package com.openwatch.app.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.openwatch.app.R
import com.openwatch.core.ConnectionStatus
import com.openwatch.core.Feature
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun SectionCard(
    title: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)),
        shape = RoundedCornerShape(20.dp),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (title != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    trailing?.invoke()
                }
            }
            content()
        }
    }
}

@Composable
fun StatusBadge(status: ConnectionStatus) {
    val color = when (status) {
        ConnectionStatus.READY -> Color(0xFF6EE7B7)
        ConnectionStatus.CONNECTING,
        ConnectionStatus.DISCOVERING,
        ConnectionStatus.RECONNECTING,
        ConnectionStatus.SCANNING,
        -> Color(0xFFFCD34D)
        ConnectionStatus.FAILED,
        ConnectionStatus.PERMISSION_REQUIRED,
        ConnectionStatus.BLUETOOTH_OFF,
        -> MaterialTheme.colorScheme.error
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(
        color = color.copy(alpha = 0.14f),
        contentColor = color,
        shape = RoundedCornerShape(999.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier
                    .size(7.dp)
                    .background(color, CircleShape),
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = statusLabel(status),
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
fun statusLabel(status: ConnectionStatus): String = stringResource(
    when (status) {
        ConnectionStatus.IDLE -> R.string.status_idle
        ConnectionStatus.SCANNING -> R.string.status_scanning
        ConnectionStatus.CONNECTING -> R.string.status_connecting
        ConnectionStatus.DISCOVERING -> R.string.status_discovering
        ConnectionStatus.READY -> R.string.status_ready
        ConnectionStatus.RECONNECTING -> R.string.status_reconnecting
        ConnectionStatus.DISCONNECTED -> R.string.status_disconnected
        ConnectionStatus.BLUETOOTH_OFF -> R.string.status_bluetooth_off
        ConnectionStatus.PERMISSION_REQUIRED -> R.string.status_permission
        ConnectionStatus.FAILED -> R.string.status_failed
    },
)

@Composable
fun InfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1.4f),
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun EmptyHint(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
fun RawBlock(text: String) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            fontFamily = FontFamily.Monospace,
            modifier = Modifier.padding(12.dp),
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ActionTile(
    icon: ImageVector,
    label: String,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        contentColor = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(22.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun featureLabel(feature: Feature): String {
    val resource = when (feature) {
        Feature.PUSH_CALL -> R.string.feature_push_call
        Feature.SOS -> R.string.feature_sos
        Feature.DRINK_WATER -> R.string.feature_drink
        Feature.SEDENTARY -> R.string.feature_sedentary
        Feature.WEATHER_7DAY -> R.string.feature_weather
        Feature.WATCHFACE_SET -> R.string.feature_faces
        Feature.WATCHFACE_CUSTOM -> R.string.feature_custom_faces
        Feature.USER_NAME -> R.string.feature_user_name
        Feature.OTA -> R.string.feature_ota
        Feature.RAISE_WAKE -> R.string.feature_raise_wake
        Feature.LANGUAGE -> R.string.feature_language
        Feature.HOUR_FORMAT_SWITCH -> R.string.feature_hour_format
        Feature.CONTACTS -> R.string.feature_contacts
        Feature.PAIR -> R.string.feature_pair
        Feature.DEVICE_INFO -> R.string.feature_device_info
        else -> null
    }
    return if (resource != null) stringResource(resource) else feature.name
}

val homeFeatureList: List<Feature> = listOf(
    Feature.PUSH_CALL,
    Feature.SOS,
    Feature.DRINK_WATER,
    Feature.SEDENTARY,
    Feature.WEATHER_7DAY,
    Feature.WATCHFACE_SET,
    Feature.RAISE_WAKE,
    Feature.LANGUAGE,
    Feature.HOUR_FORMAT_SWITCH,
    Feature.CONTACTS,
)

val deviceFeatureList: List<Feature> = homeFeatureList + listOf(
    Feature.WATCHFACE_CUSTOM,
    Feature.WATCHFACE_PUSH,
    Feature.USER_NAME,
    Feature.DEVICE_INFO,
    Feature.PAIR,
    Feature.OTA,
)

@Composable
fun VerticalGap(height: Int = 8) {
    Spacer(Modifier.height(height.dp))
}

fun formatTimestamp(timestamp: Long?): String? = timestamp?.let {
    SimpleDateFormat("HH:mm dd.MM", Locale.getDefault()).format(Date(it))
}

fun formatLogTime(timestamp: Long): String =
    SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
