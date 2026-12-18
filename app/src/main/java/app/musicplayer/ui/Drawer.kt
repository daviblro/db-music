package app.musicplayer.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.DocumentScanner
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.outlined.MonitorHeart
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.compose.currentBackStackEntryAsState
import app.musicplayer.App
import app.musicplayer.ui.components.ArtistImages
import app.musicplayer.ui.components.Artwork
import coil3.compose.AsyncImage

@Composable
fun AppDrawer(onClose: () -> Unit) {
    val app = App.instance
    val actions = LocalActions.current
    val lib by app.repository.library.collectAsState()
    val ps by app.player.state.collectAsState()
    val route = actions.nav.currentBackStackEntryAsState().value?.destination?.route
    ModalDrawerSheet(
        drawerContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        drawerShape = RoundedCornerShape(topEnd = 20.dp, bottomEnd = 20.dp),
        windowInsets = androidx.compose.foundation.layout.WindowInsets(0),
        modifier = Modifier.width(304.dp),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            // hero: current song over the artist photo (or its artwork, blurred)
            Box(Modifier.fillMaxWidth()) {
                val art = ps.current?.artUri
                val artistPhoto = ps.current?.let { ArtistImages.image(it.artist).value }
                if (artistPhoto != null) {
                    AsyncImage(artistPhoto, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(0.15f), Color.Black.copy(0.7f)))))
                } else if (art != null && Build.VERSION.SDK_INT >= 31) {
                    AsyncImage(art, null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize().blur(25.dp))
                    Box(Modifier.matchParentSize().background(Brush.verticalGradient(listOf(Color.Black.copy(0.2f), MaterialTheme.colorScheme.surfaceContainerLow))))
                }
                Row(Modifier.statusBarsPadding().padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Artwork(art, Modifier.size(56.dp), RoundedCornerShape(12.dp))
                    Spacer(Modifier.width(14.dp))
                    Column {
                        Text(ps.current?.title ?: "Nothing playing", style = MaterialTheme.typography.titleMedium.copy(fontSize = 16.sp, fontWeight = FontWeight.SemiBold), color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(ps.current?.artist ?: "", style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp), color = Color.White.copy(alpha = 0.8f), maxLines = 1)
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            Spacer(Modifier.height(3.dp))
            fun go(r: String) { onClose(); actions.navigate(r) }
            DrawerRow(Icons.Outlined.LibraryMusic, "Library", lib.songs.size, selected = route == Routes.HOME) { onClose(); actions.nav.navigate(Routes.HOME) { popUpTo(0) } }
            DrawerRow(Icons.Outlined.Folder, "Folders", lib.folders.size, selected = route == Routes.FOLDERS) { go(Routes.FOLDERS) }
            DrawerRow(Icons.AutoMirrored.Filled.QueueMusic, "Playing queue", ps.queue.size) { onClose(); if (ps.queue.isNotEmpty()) actions.queueOpen = true else actions.toast("Nothing in the queue") }
            DrawerRow(Icons.Outlined.BarChart, "Equalizer", selected = route == Routes.EQUALIZER) { go(Routes.EQUALIZER) }
            DrawerRow(Icons.Outlined.MonitorHeart, "Listening stats", selected = route == Routes.STATS) { go(Routes.STATS) }
            DrawerRow(Icons.Outlined.DocumentScanner, "Scan media") {
                onClose(); actions.toast("Scanning files")
                app.repository.scanMedia { n -> actions.toast("Scanned $n files") }
            }
            DrawerRow(Icons.Outlined.Settings, "Settings", selected = route == Routes.SETTINGS) { go(Routes.SETTINGS) }
            DrawerRow(Icons.Outlined.Info, "About", selected = route == Routes.ABOUT) { go(Routes.ABOUT) }
            Spacer(Modifier.height(13.dp))
        }
    }
}

@Composable
private fun DrawerRow(icon: ImageVector, title: String, count: Int? = null, selected: Boolean = false, onClick: () -> Unit) {
    NavigationDrawerItem(
        icon = { Icon(icon, null) },
        label = { Text(title, fontSize = 15.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) },
        badge = { if (count != null) Text("$count", style = MaterialTheme.typography.labelMedium) },
        selected = selected,
        onClick = onClick,
        colors = NavigationDrawerItemDefaults.colors(selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer),
        modifier = Modifier.padding(horizontal = 12.dp, vertical = 0.dp).height(52.dp),
    )
}
