package app.musicplayer.ui

import androidx.compose.material.icons.filled.Headphones
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.CastConnected
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Speaker
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.mediarouter.media.MediaControlIntent
import androidx.mediarouter.media.MediaRouteSelector
import androidx.mediarouter.media.MediaRouter
import app.musicplayer.App
import app.musicplayer.cast.LocalMediaServer
import com.google.android.gms.cast.CastMediaControlIntent
import com.google.android.gms.cast.framework.CastContext
import kotlinx.coroutines.delay

/**
 * "Play on…" sheet: lists Cast speakers and TVs on the network, connects / disconnects, and explains
 * what to check when nothing is found. Starting a session hands playback to the Cast device
 * (see PlaybackService.switchTo).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CastSheet(onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val app = App.instance
    val settings by app.settings.state.collectAsState()
    val castReady = remember { runCatching { CastContext.getSharedInstance(ctx) }.isSuccess }
    val router = remember { MediaRouter.getInstance(ctx) }
    val selector = remember {
        MediaRouteSelector.Builder()
            .addControlCategory(CastMediaControlIntent.categoryForCast(CastMediaControlIntent.DEFAULT_MEDIA_RECEIVER_APPLICATION_ID))
            .addControlCategory(MediaControlIntent.CATEGORY_REMOTE_PLAYBACK)
            .build()
    }
    var tick by remember { mutableIntStateOf(0) }
    var scanning by remember { mutableStateOf(true) }
    val onWifi = remember(tick) { LocalMediaServer.onWifi(ctx) }

    DisposableEffect(Unit) {
        val cb = object : MediaRouter.Callback() {
            override fun onRouteAdded(r: MediaRouter, route: MediaRouter.RouteInfo) { tick++ }
            override fun onRouteRemoved(r: MediaRouter, route: MediaRouter.RouteInfo) { tick++ }
            override fun onRouteChanged(r: MediaRouter, route: MediaRouter.RouteInfo) { tick++ }
            override fun onRouteSelected(r: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) { tick++ }
            override fun onRouteUnselected(r: MediaRouter, route: MediaRouter.RouteInfo, reason: Int) { tick++ }
        }
        router.addCallback(selector, cb, MediaRouter.CALLBACK_FLAG_PERFORM_ACTIVE_SCAN)
        onDispose { router.removeCallback(cb) }
    }
    LaunchedEffect(Unit) { delay(6000); scanning = false }

    val routes = remember(tick) { router.routes.filter { !it.isDefault && it.isEnabled && it.matchesSelector(selector) && !it.isBluetooth } }
    val selected = remember(tick) { router.selectedRoute.takeIf { !it.isDefault && it.matchesSelector(selector) } }

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Text(
                (if (selected != null) "Casting" else "Output").uppercase(),
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 1.sp),
                color = MaterialTheme.colorScheme.tertiary,
            )
            Text(selected?.name ?: "Cast audio", fontSize = 28.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 4.dp, bottom = 16.dp))

            when {
                !castReady -> Notice(Icons.Default.Cast, "Casting isn't available", "This device is missing Google Play services, which Cast needs.")
                !onWifi && selected == null -> {
                    Notice(Icons.Default.WifiOff, "Not on Wi‑Fi", "Speakers and TVs are discovered over Wi‑Fi. Join the same network as your device and try again.")
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { ctx.startActivity(Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); tick++ }, modifier = Modifier.fillMaxWidth()) { Text("Wi‑Fi settings") }
                }
                else -> {
                    val headphones = remember(tick) { hasHeadphones(ctx) }
                    DeviceRow(if (headphones) Icons.Default.Headphones else Icons.Default.PhoneAndroid, if (headphones) "Headphones" else "Phone speaker", if (selected == null) "Playing here" else null, selected == null) {
                        router.unselect(MediaRouter.UNSELECT_REASON_STOPPED); tick++
                    }
                    routes.forEach { route ->
                        val icon = if (route.deviceType == MediaRouter.RouteInfo.DEVICE_TYPE_TV) Icons.Default.Tv else Icons.Default.Speaker
                        val status = when {
                            route.isSelected && route.connectionState == MediaRouter.RouteInfo.CONNECTION_STATE_CONNECTING -> "Connecting…"
                            route.isSelected -> "Connected"
                            else -> route.description
                        }
                        DeviceRow(if (route.isSelected) Icons.Default.CastConnected else icon, route.name, status, route.isSelected) { router.selectRoute(route); tick++ }
                    }
                    if (routes.isEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        if (scanning) {
                            Text("Searching for speakers and TVs…", style = MaterialTheme.typography.titleMedium)
                            LinearProgressIndicator(Modifier.fillMaxWidth().padding(vertical = 12.dp))
                        } else {
                            Notice(Icons.Default.Cast, "No cast devices nearby", "Check that the speaker or TV is switched on, set up, and on the same Wi‑Fi network as this phone.")
                        }
                    } else if (scanning) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 10.dp)) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                            Text("Still looking…", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(start = 10.dp))
                        }
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    .toggleable(settings.castResumeOnPhone, role = Role.Switch, onValueChange = app.settings::setCastResumeOnPhone).padding(vertical = 8.dp),
            ) {
                Text("Continue on this phone when casting ends", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
                Switch(settings.castResumeOnPhone, null)
            }
            if (selected != null) {
                OutlinedButton(onClick = { router.unselect(MediaRouter.UNSELECT_REASON_STOPPED); onDismiss() }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { Text("Stop casting") }
            }
        }
    }
}

@Composable
private fun DeviceRow(icon: ImageVector, name: String, status: String?, selected: Boolean, onClick: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable(onClick = onClick),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Icon(icon, null, modifier = Modifier.size(24.dp))
            Column(Modifier.padding(start = 16.dp).weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                if (!status.isNullOrBlank()) Text(status, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun Notice(icon: ImageVector, title: String, body: String) {
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainer, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            Box(Modifier.padding(top = 2.dp)) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary) }
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}


/** True when a wired, USB or Bluetooth headset is connected, so local playback goes there instead of the speaker. */
private fun hasHeadphones(ctx: android.content.Context): Boolean {
    val am = ctx.getSystemService(android.media.AudioManager::class.java) ?: return false
    val types = setOf(
        android.media.AudioDeviceInfo.TYPE_WIRED_HEADPHONES, android.media.AudioDeviceInfo.TYPE_WIRED_HEADSET,
        android.media.AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, android.media.AudioDeviceInfo.TYPE_USB_HEADSET,
        android.media.AudioDeviceInfo.TYPE_BLE_HEADSET,
    )
    return am.getDevices(android.media.AudioManager.GET_DEVICES_OUTPUTS).any { it.type in types }
}
