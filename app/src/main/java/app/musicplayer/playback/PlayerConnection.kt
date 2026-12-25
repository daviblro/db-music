package app.musicplayer.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.widget.Toast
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
import kotlinx.coroutines.Job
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

/**
 * What is left of a saved queue once the songs that are gone are dropped: the songs, the index to resume at, and the
 * position (0 when the song that was playing is gone).
 */
internal fun <T : Any> resumeQueue(ids: List<String>, index: Int, position: Long, find: (Long) -> T?): Triple<List<T>, Int, Long> {
    val found = ids.map { id -> id.toLongOrNull()?.let(find) }
    val songs = found.filterNotNull()
    val at = found.take(index.coerceAtLeast(0)).count { it != null }.coerceIn(0, (songs.size - 1).coerceAtLeast(0))
    return Triple(songs, at, if (found.getOrNull(index) != null) position else 0L)
}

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
    private var connecting = false
    private var started = false
    /** The player's index of each song in [queue]; songs that left the library stay in the player but aren't shown. */
    private var rows: List<Int> = emptyList()
    private var queue: List<Song> = emptyList()
    private var builtFrom: Pair<Timeline, Any>? = null
    private var fadeJob: Job? = null
    private var fadingOut = false

    val favorites: StateFlow<Set<Long>> = dao.favoriteIds().map { it.toSet() }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun connect() {
        if (controller != null || connecting) return
        connecting = true
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            connecting = false
            val c = runCatching { future.get() }.getOrNull()
            if (c == null) {
                if (pending.isNotEmpty()) Toast.makeText(context, "Couldn't start playback", Toast.LENGTH_LONG).show()
                pending.clear()
                return@addListener
            }
            controller = c
            c.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) { sync() }
            })
            pending.forEach { it(c) }
            pending.clear()
            sync()
            if (!restored) restoreQueue(c)
        }, MoreExecutors.directExecutor())

        if (started) return
        started = true
        scope.launch { repository.library.collect { sync() } }
        scope.launch {
            while (isActive) {
                controller?.let { if (it.isPlaying && _position.subscriptionCount.value > 0) _position.value = it.currentPosition }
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
        val library = repository.library.value
        val lib = library.byId
        val timeline = c.currentTimeline
        // Going through the whole queue is only needed when it or the library changed, not on every play, pause or seek
        if (builtFrom?.first !== timeline || builtFrom?.second !== library) {
            builtFrom = timeline to library
            val all = (0 until c.mediaItemCount).map { c.getMediaItemAt(it).mediaId }
            val shown = all.mapIndexedNotNull { i, id -> id.toLongOrNull()?.let(lib::get)?.let { i to it } }
            rows = shown.map { it.first }; queue = shown.map { it.second }
        }
        val cur = c.currentMediaItem
        _state.value = PlayerState(
            current = cur?.mediaId?.toLongOrNull()?.let(lib::get),
            externalItem = if (cur != null && cur.mediaId.toLongOrNull() == null) cur.mediaMetadata else null,
            isPlaying = c.isPlaying,
            duration = c.duration.coerceAtLeast(0),
            repeatMode = c.repeatMode,
            shuffle = c.shuffleModeEnabled,
            queue = queue,
            index = rows.binarySearch(c.currentMediaItemIndex).coerceAtLeast(-1),
            speed = c.playbackParameters.speed,
        )
        _position.value = c.currentPosition
    }

    /** [PlaybackService] saves the queue. */
    private fun restoreQueue(c: MediaController) {
        scope.launch {
            if (c.mediaItemCount == 0) {
                val lib = repository.library.first { it.loaded }.byId
                val (songs, idx, pos) = resumeQueue(prefs.getString("ids", "").orEmpty().split(','), prefs.getInt("index", 0), prefs.getLong("pos", 0), lib::get)
                // Something may have been started while the library was loading
                if (songs.isNotEmpty() && c.mediaItemCount == 0) {
                    // The saved queue is already in shuffled order: turn shuffle on before it is loaded so it isn't reshuffled
                    c.shuffleModeEnabled = prefs.getBoolean("shuffle", false)
                    c.setMediaItems(songs.map { it.toMediaItem() }, idx, pos)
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
        c.prepare(); playNowInFull(c)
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

    fun togglePlay() = withController { c -> if (c.isPlaying && !fadingOut) fadePause(c) else fadePlay(c) }

    /** Stops a fade halfway; true when there was one, so the volume is still off. */
    private fun cutFade(): Boolean {
        val cut = fadeJob?.isActive == true
        fadeJob?.cancel(); fadingOut = false
        return cut
    }

    /** After an error the player has to load its song again before it can play. */
    private fun wake(c: MediaController) { if (c.playbackState == Player.STATE_IDLE && c.mediaItemCount > 0) c.prepare() }

    private fun playNowInFull(c: MediaController) {
        // Only after a fade: the service already set the new song's own volume, which isn't known here yet
        if (cutFade() && !c.isRemote) c.volume = ReplayGain.current
        c.play()
    }

    private fun fadePlay(c: MediaController) {
        wake(c)
        val ms = settings.state.value.fadeMs
        if (ms <= 0 || c.isRemote) { playNowInFull(c); return }
        cutFade()
        fadeJob = scope.launch {
            c.volume = 0f; c.play()
            val steps = 10
            repeat(steps) { i -> delay(ms.toLong() / steps); c.volume = (i + 1f) / steps * ReplayGain.current }
        }
    }

    private fun fadePause(c: MediaController) {
        val ms = settings.state.value.fadeMs
        cutFade()
        if (ms <= 0 || c.isRemote) { c.pause(); return }
        fadingOut = true
        fadeJob = scope.launch {
            val steps = 10
            repeat(steps) { i -> delay(ms.toLong() / steps); c.volume = (1f - (i + 1f) / steps) * ReplayGain.current }
            c.pause(); c.volume = ReplayGain.current; fadingOut = false
        }
    }

    fun next() = withController { it.seekToNext(); wake(it) }
    fun previous() = withController { wake(it); if (it.currentPosition > 3000) it.seekTo(0) else it.seekToPrevious() }
    fun seekTo(ms: Long) = withController { it.seekTo(ms) }
    fun seekBy(ms: Long) = withController { it.seekTo((it.currentPosition + ms).coerceAtLeast(0)) }
    /** Queue actions take an index in [PlayerState.queue]. */
    private fun row(index: Int) = rows.getOrElse(index) { index }
    fun skipTo(index: Int) = withController { it.seekTo(row(index), 0); wake(it); playNowInFull(it) }

    fun cycleRepeat() = withController {
        it.repeatMode = when (it.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
    }

    fun toggleShuffle() = withController { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    fun removeAt(index: Int) = withController { it.removeMediaItem(row(index)) }
    fun move(from: Int, to: Int) = withController { it.moveMediaItem(row(from), row(to)) }
    fun clearQueue() = withController { it.clearMediaItems() }

    /** Swipe-down on the mini player: stop, empty the queue (and the saved one) so the player goes away. */
    fun dismiss() = withController { it.stop(); it.clearMediaItems() }

    fun setSpeedPitch(speed: Float, pitch: Float) {
        settings.setSpeed(speed); settings.setPitch(pitch)
    }

    /** The file of [songId] was just rewritten (tags, lyrics): read it again from where it is. */
    fun reloadIfCurrent(songId: Long) {
        val c = controller ?: return
        if (c.currentMediaItem?.mediaId != songId.toString() || c.isRemote || c.playbackState == Player.STATE_IDLE) return
        c.stop(); c.prepare()
    }

    val controllerOrNull: Player? get() = controller

    fun startSleepTimer(minutes: Int, finishSong: Boolean, fadeOut: Boolean = false) = withController { SleepTimer.start(it, minutes, finishSong, fadeOut) }

    fun isFavorite(id: Long) = favorites.value.contains(id)

    fun toggleFavorite(song: Song) {
        scope.launch(Dispatchers.IO) {
            if (favorites.value.contains(song.id)) dao.removeFavorite(song.id) else dao.addFavorite(FavoriteEntity(song.id))
        }
    }
}
