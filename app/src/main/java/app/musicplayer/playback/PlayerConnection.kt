package app.musicplayer.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.musicplayer.data.MediaRepository
import app.musicplayer.data.SettingsStore
import app.musicplayer.data.Song
import app.musicplayer.data.db.FavoriteEntity
import app.musicplayer.data.db.MusicDao
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

data class PlayerState(
    val current: Song? = null,
    val externalItem: MediaMetadata? = null,
    val isPlaying: Boolean = false,
    val duration: Long = 0,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val shuffle: Boolean = false,
    val queue: List<Song> = emptyList(),
    val index: Int = 0,
    val speed: Float = 1f,
)

class PlayerConnection(
    private val context: Context,
    private val repository: MediaRepository,
    private val settings: SettingsStore,
    private val dao: MusicDao,
    private val scope: CoroutineScope,
) {
    private var controller: MediaController? = null
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state
    private val _position = MutableStateFlow(0L)
    val position: StateFlow<Long> = _position
    private val pending = mutableListOf<(MediaController) -> Unit>()
    private val prefs = context.getSharedPreferences("queue", Context.MODE_PRIVATE)
    private var restored = false

    val favorites: StateFlow<Set<Long>> = dao.favoriteIds().map { it.toSet() }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun connect() {
        if (controller != null) return
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            val c = runCatching { future.get() }.getOrNull() ?: return@addListener
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) { sync() }
            })
            pending.forEach { it(c) }
            pending.clear()
            sync()
            if (!restored) restoreQueue(c)
        }, MoreExecutors.directExecutor())

        scope.launch { repository.library.collect { sync() } }
        scope.launch {
            while (isActive) {
                controller?.let { _position.value = it.currentPosition }
                delay(250)
            }
        }
    }

    private fun withController(block: (MediaController) -> Unit) {
        val c = controller
        if (c != null) block(c) else { pending += block; connect() }
    }

    private fun sync() {
        val c = controller ?: return
        val lib = repository.library.value.byId
        val queue = (0 until c.mediaItemCount).mapNotNull { c.getMediaItemAt(it).mediaId.toLongOrNull()?.let(lib::get) }
        val cur = c.currentMediaItem
        _state.value = PlayerState(
            current = cur?.mediaId?.toLongOrNull()?.let(lib::get),
            externalItem = if (cur != null && cur.mediaId.toLongOrNull() == null) cur.mediaMetadata else null,
            isPlaying = c.isPlaying,
            duration = c.duration.coerceAtLeast(0),
            repeatMode = c.repeatMode,
            shuffle = c.shuffleModeEnabled,
            queue = queue,
            index = c.currentMediaItemIndex,
            speed = c.playbackParameters.speed,
        )
        _position.value = c.currentPosition
        saveQueue(c)
    }

    private fun saveQueue(c: MediaController) {
        if (!restored) return
        val ids = (0 until c.mediaItemCount).joinToString(",") { c.getMediaItemAt(it).mediaId }
        prefs.edit {
            putString("ids", ids); putInt("index", c.currentMediaItemIndex)
            putLong("pos", c.currentPosition); putBoolean("shuffle", c.shuffleModeEnabled); putInt("repeat", c.repeatMode)
        }
    }

    private fun restoreQueue(c: MediaController) {
        scope.launch {
            if (c.mediaItemCount == 0) {
                val lib = repository.library.first { it.loaded }.byId
                val ids = prefs.getString("ids", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.mapNotNull(lib::get)
                if (ids.isNotEmpty()) {
                    val idx = prefs.getInt("index", 0).coerceIn(0, ids.lastIndex)
                    // The saved queue is already in shuffled order: turn shuffle on before it is loaded so it isn't reshuffled
                    c.shuffleModeEnabled = prefs.getBoolean("shuffle", false)
                    c.setMediaItems(ids.map { it.toMediaItem() }, idx, prefs.getLong("pos", 0))
                    c.repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
                    c.prepare()
                }
            }
            restored = true
            sync()
        }
    }

    // ---------------------------------------------------------------- actions

    fun play(songs: List<Song>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (songs.isEmpty()) return
        withController { c ->
            val keep = settings.state.value.keepShuffle && c.shuffleModeEnabled
            val start = if (shuffle) songs.indices.random() else startIndex.coerceIn(0, songs.lastIndex)
            // The service shuffles the queue when shuffle turns on, so set the new list first, in its own order
            c.shuffleModeEnabled = false
            c.setMediaItems(songs.map { it.toMediaItem() }, start, 0)
            c.shuffleModeEnabled = shuffle || keep
            c.prepare()
            fadePlay(c)
        }
    }

    fun shuffle(songs: List<Song>) = play(songs, 0, shuffle = true)

    fun playUri(uri: Uri) = withController { c ->
        c.setMediaItem(MediaItem.Builder().setUri(uri).setMediaId(uri.toString()).build())
        c.prepare(); c.play()
    }

    fun playNext(songs: List<Song>) = withController { c ->
        if (c.mediaItemCount == 0) { play(songs); return@withController }
        c.addMediaItems(c.currentMediaItemIndex + 1, songs.map { it.toMediaItem() })
    }

    /** Plays [song] from [positionMs] without losing the queue: it goes right after the current song. */
    fun playNow(song: Song, positionMs: Long) = withController { c ->
        val next = c.currentMediaItemIndex + 1
        when {
            c.mediaItemCount == 0 -> c.setMediaItem(song.toMediaItem(), positionMs)
            c.currentMediaItem?.mediaId == song.id.toString() -> c.seekTo(positionMs)
            else -> {
                if (next >= c.mediaItemCount || c.getMediaItemAt(next).mediaId != song.id.toString()) c.addMediaItem(next, song.toMediaItem())
                c.seekTo(next, positionMs)
            }
        }
        c.prepare(); fadePlay(c)
    }

    /** The position right now; [position] only refreshes four times a second. */
    fun livePosition(): Long = controller?.currentPosition ?: 0

    /** Stop at the end of the current song instead of moving on (the lyrics editor). [PlaybackService] follows it. */
    val stopAtEnd = MutableStateFlow(false)

    fun addToQueue(songs: List<Song>) = withController { c ->
        if (c.mediaItemCount == 0) { play(songs); return@withController }
        c.addMediaItems(songs.map { it.toMediaItem() })
    }

    fun togglePlay() = withController { c -> if (c.isPlaying) fadePause(c) else fadePlay(c) }

    private fun fadePlay(c: MediaController) {
        val ms = settings.state.value.fadeMs
        if (ms <= 0) { c.volume = 1f; c.play(); return }
        scope.launch {
            c.volume = 0f; c.play()
            val steps = 10
            repeat(steps) { i -> delay(ms.toLong() / steps); c.volume = (i + 1f) / steps }
        }
    }

    private fun fadePause(c: MediaController) {
        val ms = settings.state.value.fadeMs
        if (ms <= 0) { c.pause(); return }
        scope.launch {
            val steps = 10
            repeat(steps) { i -> delay(ms.toLong() / steps); c.volume = 1f - (i + 1f) / steps }
            c.pause(); c.volume = 1f
        }
    }

    fun next() = withController { it.seekToNext() }
    fun previous() = withController { if (it.currentPosition > 3000) it.seekTo(0) else it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun seekBy(ms: Long) = withController { it.seekTo((it.currentPosition + ms).coerceAtLeast(0)) }
    fun skipTo(index: Int) = withController { it.seekTo(index, 0); it.play() }

    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun removeAt(index: Int) = withController { it.removeMediaItem(index) }
    fun move(from: Int, to: Int) = withController { it.moveMediaItem(from, to) }
    fun clearQueue() = withController { it.clearMediaItems() }

    /** Swipe-down on the mini player: stop, empty the queue (and the saved one) so the player goes away. */
    fun dismiss() = withController { it.stop(); it.clearMediaItems() }

    fun setSpeedPitch(speed: Float, pitch: Float) {
        settings.setSpeed(speed); settings.setPitch(pitch)
    }

    fun setVolume(v: Float) = withController { it.volume = v }

    val controllerOrNull: Player? get() = controller

    fun startSleepTimer(minutes: Int, finishSong: Boolean, fadeOut: Boolean = false) = withController { SleepTimer.start(it, minutes, finishSong, fadeOut) }

    fun isFavorite(id: Long) = favorites.value.contains(id)

    fun toggleFavorite(song: Song) {
        scope.launch(Dispatchers.IO) {
            if (favorites.value.contains(song.id)) dao.removeFavorite(song.id) else dao.addFavorite(FavoriteEntity(song.id))
        }
    }

    /** Order in which songs will actually be played (respecting shuffle). */
    fun playbackOrder(): List<Int> {
        val c = controller ?: return emptyList()
        val tl = c.currentTimeline
        if (tl.isEmpty) return emptyList()
        val out = mutableListOf<Int>()
        var i = tl.getFirstWindowIndex(c.shuffleModeEnabled)
        while (i != C_INDEX_UNSET && out.size < tl.windowCount) {
            out += i
            i = tl.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
        }
        return out
    }

    private companion object { const val C_INDEX_UNSET = androidx.media3.common.C.INDEX_UNSET }
}

@Suppress("unused")
private fun Timeline.isEmptyTimeline() = isEmpty
