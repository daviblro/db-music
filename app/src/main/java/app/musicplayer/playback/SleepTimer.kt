package app.musicplayer.playback

import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Sleep timer shared by UI and service. Stops playback at [endAt] or, optionally, after the current song. */
object SleepTimer {
    data class State(val endAt: Long = 0L, val finishSong: Boolean = false, val waitingForSongEnd: Boolean = false, val fadeOut: Boolean = false) {
        val active get() = endAt > 0L
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val handler = Handler(Looper.getMainLooper())
    private var player: Player? = null

    private const val FADE_MS = 10_000L
    private var volumeBeforeFade = -1f

    private val fire = Runnable {
        val s = _state.value
        if (s.finishSong && player?.isPlaying == true) {
            restoreVolume()
            _state.value = s.copy(waitingForSongEnd = true)
        } else {
            player?.pause()
            restoreVolume()
            _state.value = State()
        }
    }

    /** "Fade out · Last 10 sec": lowers the volume step by step before the timer fires. */
    private val fadeStep = object : Runnable {
        override fun run() {
            val p = player ?: return
            val left = _state.value.endAt - System.currentTimeMillis()
            if (!_state.value.active || left <= 0) return
            if (volumeBeforeFade < 0) volumeBeforeFade = p.volume
            p.volume = volumeBeforeFade * (left.toFloat() / FADE_MS).coerceIn(0f, 1f)
            handler.postDelayed(this, 500)
        }
    }

    private fun restoreVolume() {
        handler.removeCallbacks(fadeStep)
        if (volumeBeforeFade >= 0) player?.volume = volumeBeforeFade
        volumeBeforeFade = -1f
    }

    fun start(player: Player, minutes: Int, finishSong: Boolean, fadeOut: Boolean = _state.value.fadeOut) {
        this.player = player
        handler.removeCallbacks(fire)
        restoreVolume()
        val end = System.currentTimeMillis() + minutes * 60_000L
        _state.value = State(end, finishSong, fadeOut = fadeOut)
        handler.postDelayed(fire, minutes * 60_000L)
        if (fadeOut && !finishSong) handler.postDelayed(fadeStep, (minutes * 60_000L - FADE_MS).coerceAtLeast(0))
    }

    fun extend(minutes: Int) {
        val s = _state.value
        if (!s.active) return
        val p = player ?: return
        val remaining = (s.endAt - System.currentTimeMillis()).coerceAtLeast(0) / 60_000 + minutes
        start(p, remaining.toInt().coerceAtLeast(1), s.finishSong, s.fadeOut)
    }

    fun cancel() {
        handler.removeCallbacks(fire)
        restoreVolume()
        _state.value = State()
    }

    /** Called by the service whenever the current track changes. */
    fun onTrackChanged(p: Player) {
        if (_state.value.waitingForSongEnd) {
            p.pause()
            _state.value = State()
        }
    }
}
