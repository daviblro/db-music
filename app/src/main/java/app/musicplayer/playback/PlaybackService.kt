package app.musicplayer.playback

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioManager
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import app.musicplayer.playback.decoder.NativeAudioExtractor
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import app.musicplayer.App
import app.musicplayer.MainActivity
import app.musicplayer.data.AppSettings
import app.musicplayer.data.Song
import app.musicplayer.data.db.PlayEvent
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import androidx.media3.cast.CastPlayer
import androidx.media3.session.SessionError
import androidx.media3.cast.SessionAvailabilityListener
import androidx.media3.common.MimeTypes
import app.musicplayer.cast.LocalMediaServer
import com.google.android.gms.cast.framework.CastContext
import com.google.common.util.concurrent.SettableFuture
import app.musicplayer.widgets.WidgetState
import app.musicplayer.widgets.Widgets
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

fun Song.toMediaItem(): MediaItem = MediaItem.Builder()
    .setMediaId(id.toString())
    .setUri(uri)
    .setMediaMetadata(
        MediaMetadata.Builder()
            .setTitle(title)
            .setArtist(artist)
            .setAlbumTitle(album)
            .setAlbumArtist(albumArtist)
            .setArtworkUri(artUri)
            .setGenre(genre)
            .setIsPlayable(true)
            .setIsBrowsable(false)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .build(),
    )
    .build()

@UnstableApi
class PlaybackService : MediaLibraryService() {
    private lateinit var player: ExoPlayer
    private var session: MediaLibrarySession? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val app get() = application as App

    private var currentId: Long? = null
    private var currentStart = 0L
    private var listenedMs = 0L
    private var lastTick = 0L
    private var crossfadeJob: Job? = null
    /** Second decoder that keeps playing the outgoing track while the next one fades in. */
    private var tail: ExoPlayer? = null
    private val systemEffects = SystemEffects()
    private var castPlayer: CastPlayer? = null
    private var mediaServer: LocalMediaServer? = null
    /** The player the session currently drives: the local ExoPlayer, or the Cast device. */
    private val active: Player get() = session?.player ?: player
    private val musicAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build()
    /** ExoPlayer pauses instead of ducking for speech content, which is how "Lower volume on focal loss" = off is honoured. */
    private val noDuckAttributes = AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build()
    private var duckApplied: Boolean? = null
    /** ReplayGain volume of the current track (1 = unchanged). */
    @Volatile private var rgVolume = 1f
    private var rgKey = ""

    private fun renderers() = object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink =
            DefaultAudioSink.Builder(context)
                .setAudioProcessors(arrayOf(EffectsProcessor()))
                .build()
    }.setEnableAudioFloatOutput(false)

    /** Progressive sources whose extractors include the native APE / WavPack / DSD decoder. */
    private fun mediaSources() = DefaultMediaSourceFactory(this, NativeAudioExtractor.factory(this, app.settings.state.value.customDecoder))

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                AudioManager.ACTION_HEADSET_PLUG -> {
                    val plugged = intent.getIntExtra("state", 0) == 1
                    if (plugged && !isInitialStickyBroadcast && app.settings.state.value.autoPlay && player.mediaItemCount > 0) player.play()
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        player = ExoPlayer.Builder(this, renderers(), mediaSources())
            .setAudioAttributes(musicAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        // Shuffle reorders the queue itself (see shuffleAround), so the player's own order stays the list order
        player.setShuffleOrder(ShuffleOrder.UnshuffledShuffleOrder(0))

        player.addListener(object : Player.Listener {
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                // Reorder after this callback: changing the queue inside it breaks the session's state.
                // An empty queue at this point is one about to be restored, already in shuffled order.
                val hadQueue = player.mediaItemCount > 0
                mainHandler.post {
                    if (player.shuffleModeEnabled != shuffleModeEnabled) return@post
                    if (!shuffleModeEnabled) unshuffle()
                    else if (!hadQueue) unshuffledIds = null
                    else { unshuffledIds = queueItems().map { it.mediaId }; shuffleAround() }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Shuffle never runs out: when the last song starts, everything else is shuffled again after it
                if (!reordering && reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && player.shuffleModeEnabled &&
                    player.repeatMode != Player.REPEAT_MODE_ONE && player.currentMediaItemIndex == player.mediaItemCount - 1
                ) mainHandler.post { if (player.shuffleModeEnabled && !player.hasNextMediaItem()) shuffleAround() }
                flushListen()
                currentId = mediaItem?.mediaId?.toLongOrNull()
                currentStart = System.currentTimeMillis()
                listenedMs = 0
                SleepTimer.onTrackChanged(player)
                updateReplayGain()
                if (app.settings.state.value.crossfadeSec > 0) fadeIn()
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                lastTick = System.currentTimeMillis()
                if (!isPlaying && !player.playWhenReady) dropTail()
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                systemEffects.apply(audioSessionId, app.settings.state.value.engine == "system")
            }

            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED)) pushWidgets()
            }
        })

        val intent = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).putExtra("open_player", true),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaLibrarySession.Builder(this, player, LibraryCallback())
            .setSessionActivity(intent)
            .build()

        setupCast()
        scope.launch { app.db.dao().favoriteIds().collect { favoriteIds = it.toSet(); pushWidgets() } }

        ContextCompat.registerReceiver(this, noisyReceiver, IntentFilter(AudioManager.ACTION_HEADSET_PLUG), ContextCompat.RECEIVER_EXPORTED)

        scope.launch {
            app.settings.state.collect { applySettings(it) }
        }
        scope.launch { app.player.stopAtEnd.collect { player.pauseAtEndOfMediaItems = it } }
        // listened-time accounting + crossfade-out watcher
        scope.launch {
            lastTick = System.currentTimeMillis()
            while (isActive) {
                delay(500)
                val now = System.currentTimeMillis()
                if (player.isPlaying) listenedMs += now - lastTick
                lastTick = now
                val cf = app.settings.state.value.crossfadeSec * 1000L
                if (cf > 0 && tail == null && !player.pauseAtEndOfMediaItems && player.isPlaying && player.duration > cf * 2 &&
                    player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE
                ) {
                    val left = player.duration - player.currentPosition
                    if (left in 1..cf) startCrossfade(left)
                }
            }
        }
    }

    // ---- Shuffle -------------------------------------------------------------------------------

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    /** Queue order before shuffle was turned on, restored when it is turned off. */
    private var unshuffledIds: List<String>? = null
    private var reordering = false

    private fun queueItems() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it) }

    /** Rebuilds the queue as [before] + the current song + [after], without interrupting the current song. */
    private fun arrange(before: List<MediaItem>, after: List<MediaItem>) {
        val cur = player.currentMediaItemIndex
        if (cur < 0 || cur >= player.mediaItemCount) return
        reordering = true
        try {
            if (cur + 1 < player.mediaItemCount) player.removeMediaItems(cur + 1, player.mediaItemCount)
            if (cur > 0) player.removeMediaItems(0, cur)
            if (before.isNotEmpty()) player.addMediaItems(0, before)
            if (after.isNotEmpty()) player.addMediaItems(after)
        } finally { reordering = false }
    }

    /** The current song first, then every other song of the queue in a new random order. */
    private fun shuffleAround() {
        val all = queueItems()
        val cur = player.currentMediaItemIndex
        if (all.size < 2 || cur !in all.indices) return
        arrange(emptyList(), all.filterIndexed { i, _ -> i != cur }.shuffled())
    }

    /** Puts the queue back in its order from before shuffle; songs added meanwhile go at the end. */
    private fun unshuffle() {
        val orig = unshuffledIds ?: return
        unshuffledIds = null
        val all = queueItems()
        val cur = player.currentMediaItemIndex
        if (cur !in all.indices) return
        val byId = all.withIndex().groupByTo(LinkedHashMap()) { it.value.mediaId }.mapValues { ArrayDeque(it.value) }
        val ordered = orig.mapNotNull { byId[it]?.removeFirstOrNull() }.toMutableList()
        ordered += byId.values.flatten().sortedBy { it.index }
        val pos = ordered.indexOfFirst { it.index == cur }
        arrange(ordered.take(pos).map { it.value }, ordered.drop(pos + 1).map { it.value })
    }

    // ---- Cast ----------------------------------------------------------------------------------

    private fun setupCast() {
        val ctx = runCatching { CastContext.getSharedInstance(this) }.getOrNull() ?: return
        val cp = CastPlayer(ctx)
        castPlayer = cp
        cp.addListener(object : Player.Listener {
            override fun onEvents(p: Player, events: Player.Events) {
                if (session?.player === cp && events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED)) pushWidgets()
            }
        })
        cp.setSessionAvailabilityListener(object : SessionAvailabilityListener {
            override fun onCastSessionAvailable() = switchTo(cp)
            override fun onCastSessionUnavailable() = switchTo(player)
        })
        if (cp.isCastSessionAvailable) switchTo(cp)
    }

    /** Moves the queue, position and play state between the phone and the Cast device. */
    private fun switchTo(target: Player) {
        val from = active
        if (from === target) return
        val ids = (0 until from.mediaItemCount).map { from.getMediaItemAt(it).mediaId }
        val index = from.currentMediaItemIndex
        val pos = from.currentPosition
        val wasPlaying = from.playWhenReady
        if (from === player) { dropTail(); player.pause() } else from.stop()
        scope.launch {
            if (!app.repository.library.value.loaded) app.repository.refresh()
            val lib = app.repository.library.first { it.loaded }.byId
            val songs = ids.mapNotNull { it.toLongOrNull()?.let(lib::get) }
            val items = if (target === player) songs.map { it.toMediaItem() } else {
                val server = mediaServer ?: LocalMediaServer(this@PlaybackService).also { it.start(); mediaServer = it }
                val base = server.baseUrl()
                if (base == null) { session?.player = player; return@launch }
                songs.map { song ->
                    val item = song.toMediaItem()
                    item.buildUpon()
                        .setUri("$base/song/${song.id}")
                        .setMimeType(contentResolver.getType(android.net.Uri.parse(song.uri.toString())) ?: MimeTypes.AUDIO_MPEG)
                        .setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkUri(android.net.Uri.parse("$base/art/${song.id}")).build())
                        .build()
                }
            }
            session?.player = target
            if (items.isNotEmpty()) {
                target.setMediaItems(items, index.coerceIn(0, items.lastIndex), pos)
                target.prepare()
                // Back on the phone: only keep playing when the user asked for it
                target.playWhenReady = if (target === player) wasPlaying && app.settings.state.value.castResumeOnPhone else wasPlaying
            }
            if (target === player) { mediaServer?.stop(); mediaServer = null }
            pushWidgets()
        }
    }

    private var favoriteIds: Set<Long> = emptySet()

    private fun pushWidgets() {
        val item = active.currentMediaItem
        val md = item?.mediaMetadata
        val id = item?.mediaId?.toLongOrNull() ?: -1
        Widgets.update(
            this,
            WidgetState(
                title = md?.title?.toString() ?: "Nothing playing",
                artist = md?.artist?.toString().orEmpty(),
                // while casting the artwork points at the phone's own server; use the local one
                art = if (id >= 0) app.repository.library.value.byId[id]?.artUri?.toString() ?: md?.artworkUri?.toString() else null,
                playing = active.playWhenReady && active.mediaItemCount > 0,
                songId = id,
                favorite = id in favoriteIds,
            ),
        )
    }

    /**
     * Crossfade: a second player picks up the outgoing track at the same position and fades out
     * while the main player has already moved to the next track and fades in, so both overlap.
     */
    private fun startCrossfade(left: Long) {
        val item = player.currentMediaItem ?: return
        val pos = player.currentPosition
        val t = ExoPlayer.Builder(this, renderers(), mediaSources()).setAudioAttributes(musicAttributes, false).build()
        tail = t
        t.setMediaItem(item)
        t.playbackParameters = player.playbackParameters
        t.prepare(); t.seekTo(pos); t.volume = player.volume; t.play()
        player.seekToNextMediaItem()
        scope.launch {
            val steps = 20
            val start = t.volume
            repeat(steps) { i -> delay(left / steps); if (tail === t) t.volume = start * (1f - (i + 1f) / steps) }
            if (tail === t) dropTail()
        }
    }

    private fun dropTail() {
        tail?.release()
        tail = null
    }

    private fun fadeIn() {
        crossfadeJob?.cancel()
        val cf = app.settings.state.value.crossfadeSec * 1000L
        crossfadeJob = scope.launch {
            player.volume = 0.05f
            val steps = 20
            repeat(steps) { i -> delay(cf / steps); player.volume = (i + 1f) / steps * rgVolume }
        }
    }

    private var lastEqKey = ""
    private fun updateReplayGain() {
        val s = app.settings.state.value
        val song = currentId?.let { app.repository.library.value.byId[it] }
        val key = "${song?.id}|${s.replayGainMode}|${s.replayGainPreamp}|${s.replayGainPreampUntagged}"
        if (key == rgKey) return
        rgKey = key
        if (song == null || s.replayGainMode == 0) { rgVolume = 1f; if (crossfadeJob?.isActive != true) player.volume = 1f; return }
        scope.launch {
            val gains = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { ReplayGain.read(this@PlaybackService, song.uri) }
            if (currentId != song.id) return@launch
            rgVolume = ReplayGain.volume(gains, s.replayGainMode, s.replayGainPreamp, s.replayGainPreampUntagged)
            if (crossfadeJob?.isActive != true) player.volume = rgVolume
        }
    }

    private fun applySettings(s: AppSettings) {
        if (duckApplied != s.duckOnFocusLoss) {
            duckApplied = s.duckOnFocusLoss
            player.setAudioAttributes(if (s.duckOnFocusLoss) musicAttributes else noDuckAttributes, true)
        }
        updateReplayGain()
        // "Gapless playback: remove gaps of silence between the tracks"
        player.skipSilenceEnabled = s.gapless
        val pitch = if (s.lockPitch) s.speed else s.pitch
        player.playbackParameters = PlaybackParameters(s.speed, pitch)
        val freqs = EffectsParams.freqs
        val gains = s.eqBands.split(',').mapNotNull { it.toFloatOrNull() }
        val key = "${s.eqEnabled}|${s.eqBands}|${s.bassBoost}|${s.virtualizer}|${s.loudness}|${s.autoEqProfile}|${s.autoEqEnabled}|${s.autoEqTarget}"
        if (key != lastEqKey) {
            lastEqKey = key
            EffectsParams.enabled = s.eqEnabled
            if (gains.isNotEmpty()) {
                EffectsParams.freqs = when (gains.size) { 16 -> EffectsParams.FREQS_16; 32 -> EffectsParams.FREQS_32; else -> EffectsParams.FREQS_10 }
                EffectsParams.gains = gains.toFloatArray()
            } else {
                EffectsParams.gains = FloatArray(freqs.size)
            }
            EffectsParams.bassBoost = s.bassBoost
            EffectsParams.surround = s.virtualizer
            EffectsParams.volumeBoost = s.loudness
            EffectsParams.correction = if (s.autoEqName.isBlank() || !s.autoEqEnabled) null else AutoEq.Profile.decode(s.autoEqProfile)?.let { p ->
                AutoEq.withTarget(p, runCatching { AutoEq.Target.valueOf(s.autoEqTarget) }.getOrDefault(AutoEq.Target.NEUTRAL)) }
            EffectsParams.bump()
        }
        EffectsParams.bypass = s.engine == "system"
        systemEffects.apply(player.audioSessionId, s.engine == "system")
    }

    private fun flushListen() {
        val id = currentId ?: return
        val ms = listenedMs
        if (ms >= 5000) {
            val start = currentStart
            scope.launch(Dispatchers.IO) { app.db.dao().insertEvent(PlayEvent(songId = id, timestamp = start, listenedMs = ms)) }
        }
        listenedMs = 0
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!player.playWhenReady || player.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        flushListen()
        dropTail()
        castPlayer?.setSessionAvailabilityListener(null)
        castPlayer?.release()
        mediaServer?.stop()
        systemEffects.release()
        runCatching { unregisterReceiver(noisyReceiver) }
        session?.run { player.release(); release() }
        session = null
        scope.cancel()
        super.onDestroy()
    }

    /** Browse tree for Android Auto / other controllers: Songs, Albums, Artists, Playlists. */
    private inner class LibraryCallback : MediaLibrarySession.Callback {
        private fun folder(id: String, title: String) = MediaItem.Builder().setMediaId(id)
            .setMediaMetadata(MediaMetadata.Builder().setTitle(title).setIsBrowsable(true).setIsPlayable(false)
                .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED).build()).build()

        override fun onGetLibraryRoot(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, params: LibraryParams?): ListenableFuture<LibraryResult<MediaItem>> =
            Futures.immediateFuture(LibraryResult.ofItem(folder("root", "Library"), params))

        override fun onGetChildren(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, parentId: String, page: Int, pageSize: Int, params: LibraryParams?): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> {
            val lib = app.repository.library.value
            val items: List<MediaItem> = when {
                parentId == "root" -> listOf(folder("songs", "Songs"), folder("albums", "Albums"), folder("artists", "Artists"))
                parentId == "songs" -> lib.songs.sortedBy { it.title.lowercase() }.map { it.toMediaItem() }
                parentId == "albums" -> lib.albums.sortedBy { it.title.lowercase() }.map { folder("album:${it.id}", it.title) }
                parentId == "artists" -> lib.artists.sortedBy { it.name.lowercase() }.map { folder("artist:${it.name}", it.name) }
                parentId.startsWith("album:") -> lib.album(parentId.removePrefix("album:").toLong())?.songs.orEmpty().map { it.toMediaItem() }
                parentId.startsWith("artist:") -> lib.artist(parentId.removePrefix("artist:"))?.songs.orEmpty().map { it.toMediaItem() }
                else -> emptyList()
            }
            return Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.copyOf(items), params))
        }

        override fun onGetItem(session: MediaLibrarySession, browser: MediaSession.ControllerInfo, mediaId: String): ListenableFuture<LibraryResult<MediaItem>> {
            val song = mediaId.toLongOrNull()?.let { app.repository.library.value.byId[it] }
            return Futures.immediateFuture(
                if (song != null) LibraryResult.ofItem(song.toMediaItem(), null) else LibraryResult.ofError(SessionError.ERROR_BAD_VALUE),
            )
        }

        /** Media button / widget press while the service was stopped: bring back the saved queue. */
        override fun onPlaybackResumption(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, isForPlayback: Boolean): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            scope.launch {
                if (!app.repository.library.value.loaded) app.repository.refresh()
                val lib = app.repository.library.first { it.loaded }.byId
                val prefs = getSharedPreferences("queue", Context.MODE_PRIVATE)
                val items = prefs.getString("ids", "").orEmpty().split(',').mapNotNull { it.toLongOrNull() }.mapNotNull(lib::get).map { it.toMediaItem() }
                if (items.isEmpty()) result.setException(IllegalStateException("Nothing to resume"))
                else result.set(MediaSession.MediaItemsWithStartPosition(items, prefs.getInt("index", 0).coerceIn(0, items.lastIndex), prefs.getLong("pos", 0)))
            }
            return result
        }

        override fun onAddMediaItems(mediaSession: MediaSession, controller: MediaSession.ControllerInfo, mediaItems: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> {
            val lib = app.repository.library.value
            val resolved = mediaItems.map { item ->
                if (item.localConfiguration != null) item
                else item.mediaId.toLongOrNull()?.let { lib.byId[it]?.toMediaItem() } ?: item
            }.toMutableList()
            return Futures.immediateFuture(resolved)
        }
    }
}
