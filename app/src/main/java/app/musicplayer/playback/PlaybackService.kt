package app.musicplayer.playback

import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.net.wifi.WifiManager
import android.os.Bundle
import android.os.PowerManager
import android.provider.MediaStore
import android.widget.Toast
import androidx.core.content.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import app.musicplayer.playback.decoder.NativeAudioExtractor
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import app.musicplayer.App
import app.musicplayer.MainActivity
import app.musicplayer.data.AppSettings
import app.musicplayer.data.Library
import app.musicplayer.data.Song
import app.musicplayer.data.SongRelink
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
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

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
    private var handingOver = false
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
    private var rgVolume by ReplayGain::current
    private var rgKey = ""

    private fun renderers() = object : DefaultRenderersFactory(this) {
        override fun buildAudioSink(context: Context, enableFloatOutput: Boolean, enableAudioTrackPlaybackParams: Boolean): AudioSink {
            val chain = AudioChain()
            return chain.wrap(DefaultAudioSink.Builder(context)
                .setAudioProcessorChain(chain)
                // Media3 keeps 500 ms ready; a busy phone or a locked screen can stall longer than that
                .setAudioTrackBufferSizeProvider(DefaultAudioTrackBufferSizeProvider.Builder().setTargetPcmBufferDurationUs(800_000).build())
                .build())
        }
    }.setEnableAudioFloatOutput(false)

    /** Progressive sources whose extractors include the native APE / WavPack / DSD decoder. */
    private fun mediaSources() = DefaultMediaSourceFactory(this, NativeAudioExtractor.factory(this, app.settings.state.value.customDecoder))

    /** "Auto play": headphones or a speaker, by cable, USB or Bluetooth, were connected. */
    private val outputs = object : AudioDeviceCallback() {
        private var first = true
        override fun onAudioDevicesAdded(added: Array<AudioDeviceInfo>) {
            // The first call only lists what is already connected
            if (first) { first = false; return }
            if (!app.settings.state.value.autoPlay || active !== player || player.mediaItemCount == 0 || player.playWhenReady) return
            if (added.any { it.isSink && it.type in HEADPHONES }) { if (player.playbackState == Player.STATE_IDLE) player.prepare(); player.play() }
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
        app.repository.onSongsRelinked = ::relink

        player.addListener(object : Player.Listener {
            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                // Reorder after this callback: changing the queue inside it breaks the session's state.
                // An empty queue at this point is one about to be restored, already in shuffled order.
                val before = queueItems().map { it.mediaId }
                mainHandler.post {
                    if (player.shuffleModeEnabled != shuffleModeEnabled) return@post
                    // A new list may have been loaded meanwhile: the old order isn't for it
                    if (!shuffleModeEnabled) { if (queueItems().map { it.mediaId } == before) unshuffle() else unshuffledIds = null }
                    else if (before.isEmpty()) unshuffledIds = queuePrefs.getString("unshuffled", null)?.split(',')
                    else { unshuffledIds = queueItems().map { it.mediaId }; shuffleAround() }
                }
            }

            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                // Shuffle never runs out: when the last song starts, everything else is shuffled again after it
                if (!reordering && reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && player.shuffleModeEnabled &&
                    player.repeatMode != Player.REPEAT_MODE_ONE && player.currentMediaItemIndex == player.mediaItemCount - 1
                ) mainHandler.post { if (player.shuffleModeEnabled && !player.hasNextMediaItem()) shuffleAround() }
                trackChanged(player, mediaItem)
                // Fade in only for the crossfade's own change; a skip or a new list starts at full volume, without the old song
                if (handingOver) player.volume = 0f else {
                    dropTail()
                    if (crossfadeJob?.isActive == true) { crossfadeJob?.cancel(); setVolume(rgVolume) }
                }
                updateReplayGain()
                mainHandler.post(::refreshCurrent)
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                lastTick = System.currentTimeMillis()
                if (isPlaying) { errorsInARow = 0; SleepTimer.onResumed() }
                if (!isPlaying && (!player.playWhenReady || player.playbackSuppressionReason != Player.PLAYBACK_SUPPRESSION_REASON_NONE)) dropTail()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) SleepTimer.onSongEnded()
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) SleepTimer.onSongEnded()
            }

            override fun onTimelineChanged(timeline: Timeline, reason: Int) { if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) readNextGain() }
            override fun onRepeatModeChanged(repeatMode: Int) = readNextGain()

            /** A song that can't be played (damaged, deleted) must not end the music. */
            override fun onPlayerError(error: PlaybackException) {
                val item = player.currentMediaItem
                val song = item?.mediaId?.toLongOrNull()?.let { app.repository.library.value.byId[it] }
                if (song != null && song.uri != item.localConfiguration?.uri) {
                    // Its file got another address while it was the current song (see relink)
                    val at = player.currentMediaItemIndex
                    val position = player.currentPosition
                    player.replaceMediaItem(at, song.toMediaItem())
                    player.seekTo(at, position)
                    player.prepare()
                    return
                }
                val title = player.currentMediaItem?.mediaMetadata?.title ?: "this song"
                Toast.makeText(this@PlaybackService, "Can't play $title", Toast.LENGTH_LONG).show()
                if (++errorsInARow <= MAX_ERRORS && player.hasNextMediaItem()) { player.seekToNextMediaItem(); player.prepare() }
            }

            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                systemEffects.apply(audioSessionId, app.settings.state.value.engine == "system")
            }

            override fun onEvents(p: Player, events: Player.Events) {
                if (events.containsAny(Player.EVENT_MEDIA_ITEM_TRANSITION, Player.EVENT_IS_PLAYING_CHANGED, Player.EVENT_MEDIA_METADATA_CHANGED, Player.EVENT_PLAY_WHEN_READY_CHANGED)) pushWidgets()
                if (active === player) saveQueue(events)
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

        getSystemService(AudioManager::class.java).registerAudioDeviceCallback(outputs, mainHandler)

        scope.launch {
            app.settings.state.collect { applySettings(it) }
        }
        scope.launch {
            combine(app.player.stopAtEnd, SleepTimer.state) { stop, timer -> stop || timer.waitingForSongEnd }.collect { player.pauseAtEndOfMediaItems = it }
        }
        scope.launch { app.repository.library.collect { refreshCurrent() } }
        // listened-time accounting + crossfade-out watcher
        scope.launch {
            lastTick = System.currentTimeMillis()
            while (isActive) {
                delay(500)
                val now = System.currentTimeMillis()
                if (active.isPlaying) {
                    listenedMs += now - lastTick
                    if (now - savedAt > SAVE_EVERY_MS) savePosition()
                }
                lastTick = now
                val cf = app.settings.state.value.crossfadeSec * 1000L
                if (cf > 0 && tail == null && active === player && !player.pauseAtEndOfMediaItems && player.isPlaying && player.duration > cf * 2 &&
                    player.hasNextMediaItem() && player.repeatMode != Player.REPEAT_MODE_ONE
                ) {
                    val left = player.duration - player.currentPosition
                    if (left in 1..cf + TAIL_LEAD_MS && noTailFor != player.currentMediaItemIndex) startCrossfade(left, cf)
                }
            }
        }
    }

    // ---- Shuffle -------------------------------------------------------------------------------

    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
    /** Queue order before shuffle was turned on, restored when it is turned off. */
    private var unshuffledIds: List<String>? = null
        set(value) { field = value; queuePrefs.edit { putString("unshuffled", value?.joinToString(",")) } }

    /** The files of loaded songs now have other ids in the library ([moves], old to new). */
    private fun relink(moves: Map<Long, Long>) {
        fun moved(id: String) = id.toLongOrNull()?.let { moves[it] }?.toString() ?: id
        currentId = currentId?.let { moves[it] ?: it }
        unshuffledIds?.let { ids -> unshuffledIds = ids.map(::moved) }
        for (i in 0 until player.mediaItemCount) {
            val item = player.getMediaItemAt(i)
            val id = moved(item.mediaId)
            if (id == item.mediaId) continue
            val b = item.buildUpon().setMediaId(id)
            val to = id.toLong()
            // The current item keeps its address, so playback isn't interrupted. Extra-format songs (outside this range) all do
            if (i != player.currentMediaItemIndex && to > 0 && to < SongRelink.PARKED) b.setUri(ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, to))
            player.replaceMediaItem(i, b.build())
        }
    }

    /** Shows edited tags or a new cover in the notification: the queue has the details from when the song was added. */
    private fun refreshCurrent() {
        val item = player.currentMediaItem ?: return
        val now = item.mediaId.toLongOrNull()?.let { app.repository.library.value.byId[it] }?.toMediaItem()?.mediaMetadata ?: return
        val was = item.mediaMetadata
        if (was.title == now.title && was.artist == now.artist && was.albumTitle == now.albumTitle && was.artworkUri == now.artworkUri) return
        // With the same address this doesn't interrupt playback
        player.replaceMediaItem(player.currentMediaItemIndex, item.buildUpon().setMediaMetadata(now).build())
    }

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

    // ---- Saved queue ---------------------------------------------------------------------------

    private val queuePrefs by lazy { getSharedPreferences("queue", Context.MODE_PRIVATE) }
    private var savedAt = 0L
    /** An empty player is only saved once it had something in it: at the start it is empty because nothing was restored yet. */
    private var hadQueue = false

    private fun saveQueue(events: Player.Events) {
        val p = active
        if (p.mediaItemCount > 0) hadQueue = true else if (!hadQueue) return
        if (events.contains(Player.EVENT_TIMELINE_CHANGED)) queuePrefs.edit { putString("ids", (0 until p.mediaItemCount).joinToString(",") { p.getMediaItemAt(it).mediaId }) }
        // The Cast device has no shuffle or repeat of its own to save
        if (p === player) queuePrefs.edit { putBoolean("shuffle", p.shuffleModeEnabled); putInt("repeat", p.repeatMode) }
        savePosition()
    }

    private fun savePosition() {
        savedAt = System.currentTimeMillis()
        queuePrefs.edit { putInt("index", active.currentMediaItemIndex); putLong("pos", active.currentPosition) }
    }

    // ---- Cast ----------------------------------------------------------------------------------

    private fun setupCast() {
        val ctx = runCatching { CastContext.getSharedInstance(this) }.getOrNull() ?: return
        val cp = CastPlayer(ctx)
        castPlayer = cp
        cp.addListener(object : Player.Listener {
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) { if (session?.player === cp) trackChanged(cp, mediaItem) }
            override fun onEvents(p: Player, events: Player.Events) {
                if (session?.player === cp && cp.mediaItemCount > 0) saveQueue(events)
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
        val repeat = from.repeatMode
        val wasPlaying = from.playWhenReady
        if (from === player) { dropTail(); player.pause() } else from.stop()
        scope.launch {
            if (!app.repository.library.value.loaded) app.repository.refresh()
            val lib = app.repository.library.first { it.loaded }.byId
            val (songs, at, position) = resumeQueue(ids, index, pos, lib::get)
            val items = if (target === player) songs.map { it.toMediaItem() } else {
                val server = mediaServer ?: LocalMediaServer(this@PlaybackService).also { it.start(); mediaServer = it; stayAwake(true) }
                val base = server.baseUrl()
                if (base == null) { session?.player = player; server.stop(); mediaServer = null; stayAwake(false); return@launch }
                songs.map { song ->
                    val item = song.toMediaItem()
                    item.buildUpon()
                        .setUri("$base/song/${song.id}")
                        .setMimeType(song.mimeType.ifBlank { MimeTypes.AUDIO_MPEG })
                        .setMediaMetadata(item.mediaMetadata.buildUpon().setArtworkUri(android.net.Uri.parse("$base/art/${song.id}")).build())
                        .build()
                }
            }
            session?.player = target
            if (items.isNotEmpty()) {
                target.repeatMode = repeat // first: a Cast device gets it along with the queue
                target.setMediaItems(items, at, position)
                target.prepare()
                // Back on the phone: only keep playing when the user asked for it
                target.playWhenReady = if (target === player) wasPlaying && app.settings.state.value.castResumeOnPhone else wasPlaying
            }
            if (target === player) { mediaServer?.stop(); mediaServer = null; stayAwake(false) }
            pushWidgets()
        }
    }

    private var castLocks: Pair<PowerManager.WakeLock, WifiManager.WifiLock>? = null

    /** The Cast device fetches every song from this phone, which must keep answering with its screen off. */
    @Suppress("DEPRECATION") // the replacement mode only works with the screen on
    private fun stayAwake(on: Boolean) {
        castLocks?.let { (cpu, wifi) -> if (cpu.isHeld) cpu.release(); if (wifi.isHeld) wifi.release() }
        castLocks = if (!on) null else (
            getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "OwnMusic:cast") to
                applicationContext.getSystemService(WifiManager::class.java).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "OwnMusic:cast")
            ).also { (cpu, wifi) -> cpu.acquire(CAST_LOCK_MS); wifi.acquire() }
    }

    private var favoriteIds: Set<Long> = emptySet()

    private fun pushWidgets() {
        // A service that was only just created has nothing loaded: keep what the widgets show from last time
        if (active.mediaItemCount == 0 && !hadQueue) return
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
    private fun startCrossfade(left: Long, cf: Long) {
        val item = player.currentMediaItem ?: return
        val index = player.currentMediaItemIndex
        // The second decoder needs time to start: get it ready a little ahead and hand over once it is playing,
        // or the outgoing track drops out for a moment
        val lead = (left - cf).coerceIn(minOf(500L, left / 2), TAIL_LEAD_MS)
        val at = player.currentPosition + lead
        val t = ExoPlayer.Builder(this, renderers(), mediaSources()).setAudioAttributes(musicAttributes, false).build()
        tail = t
        // Same session, so the system's equalizer stays on it
        if (player.audioSessionId != C.AUDIO_SESSION_ID_UNSET) t.audioSessionId = player.audioSessionId
        t.setMediaItem(item, at)
        t.playbackParameters = player.playbackParameters
        t.volume = 0f
        t.prepare()
        scope.launch {
            fun same() = tail === t && player.isPlaying && player.currentMediaItemIndex == index && !player.pauseAtEndOfMediaItems
            val lag = tailLag
            while (same() && player.currentPosition < at - lag) delay(5)
            var running = false
            if (same() && t.playbackState == Player.STATE_READY) {
                t.play()
                // Unheard for a moment: the position of a player that has only just started isn't reliable yet
                withTimeoutOrNull(1200) { while (t.currentPosition < at + 200) delay(5); running = true }
            }
            if (!running || !same()) {
                // Too slow: let the song play to its end instead of cutting it off
                if (tail === t) { dropTail(); noTailFor = index }
                return@launch
            }
            // How late the second decoder came in, to start it earlier the next time. By half, as the measure is not exact
            tailLag = (lag + (player.currentPosition - t.currentPosition) / 2).coerceIn(0, 400)
            val start = player.volume
            val fade = (player.duration - player.currentPosition).coerceIn(500, cf)
            t.volume = start
            handingOver = true
            try { player.seekToNextMediaItem() } finally { handingOver = false }
            fadeIn(fade)
            val steps = 20
            repeat(steps) { i -> delay(fade / steps); if (tail === t) t.volume = start * (1f - (i + 1f) / steps) }
            if (tail === t) dropTail()
        }
    }

    /** Milliseconds the second decoder comes in late on this phone, kept so that only the first crossfade ever is a guess. */
    private var tailLag: Long
        get() = queuePrefs.getLong("tailLag", 150)
        set(v) = queuePrefs.edit { putLong("tailLag", v) }

    /** Queue index whose crossfade was given up. */
    private var noTailFor = -1

    private fun dropTail() {
        tail?.release()
        tail = null
    }

    private fun fadeIn(ms: Long) {
        crossfadeJob?.cancel()
        crossfadeJob = scope.launch {
            val steps = 20
            repeat(steps) { i -> setVolume((i + 1f) / steps * rgVolume); delay(ms / steps) }
        }
    }

    private fun setVolume(v: Float) { player.volume = v * SleepTimer.fade }

    private var errorsInARow = 0

    /** Statistics and the sleep timer, for the phone's player and the Cast device alike. */
    private fun trackChanged(p: Player, item: MediaItem?) {
        flushListen()
        listenedMs = 0 // a file from outside the library is not flushed
        currentId = item?.mediaId?.toLongOrNull()
        currentStart = System.currentTimeMillis()
        noTailFor = -1
        SleepTimer.onTrackChanged(p)
    }

    private var lastEqKey = ""
    private fun updateReplayGain() {
        val s = app.settings.state.value
        val lib = app.repository.library.value.byId
        val song = currentId?.let(lib::get)
        val key = "${song?.id}|${s.replayGainMode}|${s.replayGainPreamp}|${s.replayGainPreampUntagged}"
        if (key == rgKey) return
        rgKey = key
        if (song == null || s.replayGainMode == 0) { rgVolume = 1f; if (crossfadeJob?.isActive != true && !handingOver) setVolume(1f); return }
        fun use(gains: Pair<Float?, Float?>) {
            rgVolume = ReplayGain.volume(gains, s.replayGainMode, s.replayGainPreamp, s.replayGainPreampUntagged)
            if (crossfadeJob?.isActive != true && !handingOver) setVolume(rgVolume)
        }
        val known = ReplayGain.cached(song.uri)?.also(::use)
        if (known == null) scope.launch {
            val gains = withContext(Dispatchers.IO) { ReplayGain.read(this@PlaybackService, song.uri) }
            if (currentId == song.id) use(gains)
        }
        readNextGain()
    }

    /** Reads the next song's gain ahead, so its volume is right from the first moment. */
    private fun readNextGain() {
        if (app.settings.state.value.replayGainMode == 0) return
        val next = player.nextMediaItemIndex.takeIf { it != C.INDEX_UNSET }?.let { player.getMediaItemAt(it).mediaId.toLongOrNull() }
            ?.let(app.repository.library.value.byId::get) ?: return
        if (ReplayGain.cached(next.uri) == null) scope.launch(Dispatchers.IO) { ReplayGain.read(this@PlaybackService, next.uri) }
    }

    private fun applySettings(s: AppSettings) {
        if (duckApplied != s.duckOnFocusLoss) {
            duckApplied = s.duckOnFocusLoss
            player.setAudioAttributes(if (s.duckOnFocusLoss) musicAttributes else noDuckAttributes, true)
        }
        updateReplayGain()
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
            app.scope.launch(Dispatchers.IO) { app.db.dao().insertEvent(PlayEvent(songId = id, timestamp = start, listenedMs = ms)) }
        }
        listenedMs = 0
    }

    private companion object {
        const val TAIL_LEAD_MS = 2_000L
        const val SAVE_EVERY_MS = 15_000L
        const val MAX_ERRORS = 5
        const val CAST_LOCK_MS = 12 * 60 * 60_000L
        val HEADPHONES = setOf(
            AudioDeviceInfo.TYPE_WIRED_HEADSET, AudioDeviceInfo.TYPE_WIRED_HEADPHONES, AudioDeviceInfo.TYPE_USB_HEADSET,
            AudioDeviceInfo.TYPE_BLUETOOTH_A2DP, AudioDeviceInfo.TYPE_HEARING_AID, AudioDeviceInfo.TYPE_BLE_HEADSET,
        )
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (!active.playWhenReady || active.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        app.repository.onSongsRelinked = null
        flushListen()
        dropTail()
        castPlayer?.setSessionAvailabilityListener(null)
        castPlayer?.release()
        mediaServer?.stop()
        stayAwake(false)
        systemEffects.release()
        getSystemService(AudioManager::class.java).unregisterAudioDeviceCallback(outputs)
        session?.release()
        player.release()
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
            val result = SettableFuture.create<LibraryResult<ImmutableList<MediaItem>>>()
            scope.launch {
                // A car can ask before the app was ever opened
                if (!app.repository.library.value.loaded) app.repository.refresh()
                val items = children(app.repository.library.first { it.loaded }, parentId)
                val from = minOf(page.toLong() * pageSize, items.size.toLong()).toInt()
                result.set(LibraryResult.ofItemList(ImmutableList.copyOf(items.drop(from).take(pageSize)), params))
            }
            return result
        }

        private fun children(lib: Library, parentId: String): List<MediaItem> =
            when {
                parentId == "root" -> listOf(folder("songs", "Songs"), folder("albums", "Albums"), folder("artists", "Artists"))
                parentId == "songs" -> lib.songs.sortedBy { it.title.lowercase() }.map { it.toMediaItem() }
                parentId == "albums" -> lib.albums.sortedBy { it.title.lowercase() }.map { folder("album:${it.id}", it.title) }
                parentId == "artists" -> lib.artists.sortedBy { it.name.lowercase() }.map { folder("artist:${it.name}", it.name) }
                parentId.startsWith("album:") -> parentId.removePrefix("album:").toLongOrNull()?.let(lib::album)?.songs.orEmpty().map { it.toMediaItem() }
                parentId.startsWith("artist:") -> lib.artist(parentId.removePrefix("artist:"))?.songs.orEmpty().map { it.toMediaItem() }
                else -> emptyList()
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
                val prefs = queuePrefs
                val (songs, index, pos) = resumeQueue(prefs.getString("ids", "").orEmpty().split(','), prefs.getInt("index", 0), prefs.getLong("pos", 0), lib::get)
                if (songs.isEmpty()) result.setException(IllegalStateException("Nothing to resume"))
                else {
                    // Before the songs are loaded: the saved order is already the shuffled one
                    if (player.mediaItemCount == 0) player.shuffleModeEnabled = prefs.getBoolean("shuffle", false)
                    player.repeatMode = prefs.getInt("repeat", Player.REPEAT_MODE_OFF)
                    result.set(MediaSession.MediaItemsWithStartPosition(songs.map { it.toMediaItem() }, index, pos))
                }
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
