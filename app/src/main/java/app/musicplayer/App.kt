package app.musicplayer

import android.app.Application
import app.musicplayer.data.MediaRepository
import app.musicplayer.data.SettingsStore
import app.musicplayer.data.db.AppDatabase
import app.musicplayer.playback.PlayerConnection
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.request.crossfade
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class App : Application(), SingletonImageLoader.Factory {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    val db by lazy { AppDatabase.create(this) }
    val settings by lazy { SettingsStore(this, scope) }
    val repository by lazy { MediaRepository(this, db.dao(), settings, scope) }
    /** Every listening event, newest first (feeds history, home rows, mixes and stats). */
    val events by lazy {
        db.dao().eventsSince(0).stateIn(scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyList())
    }
    val playlists by lazy { app.musicplayer.data.PlaylistRepository(this, db.dao(), repository, scope) }
    val player by lazy { PlayerConnection(this, repository, settings, db.dao(), scope) }

    override fun onCreate() {
        super.onCreate()
        instance = this
        app.musicplayer.data.CoverStore.init(this)
        app.musicplayer.data.SongArt.init(packageName)
        // The library follows the setting by itself; this is what builds the artwork addresses
        scope.launch {
            settings.state.map { it.mediaStoreArt }.distinctUntilChanged().collect { app.musicplayer.data.SongArt.useMediaStore = it }
        }
        // Tag saves that were cut short
        scope.launch { app.musicplayer.data.TagWriter.recover(this@App) }
    }

    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .crossfade(true)
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.2).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("images")).maxSizeBytes(64L * 1024 * 1024).build() }
            .build()

    companion object {
        lateinit var instance: App
            private set
    }
}
