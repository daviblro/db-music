package app.musicplayer.playback

import android.os.Handler
import android.os.Looper
import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Sleep timer shared by UI and service. Stops playback at [endAt] or, optionally, after the current song. */
object SleepTimer {
    data class State(val endAt: Long = 0L, val finishSong: Boolean = false, val waitingForSongEnd: Boolean = false) {
        val active get() = endAt > 0L
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val handler = Handler(Looper.getMainLooper())
    private var player: Player? = null

    private val fire = Runnable {
        val s = _state.value
        if (s.finishSong && player?.isPlaying == true) {
            _state.value = s.copy(waitingForSongEnd = true)
        } else {
            player?.pause()
            _state.value = State()
        }
    }

    fun start(player: Player, minutes: Int, finishSong: Boolean) {
        this.player = player
        handler.removeCallbacks(fire)
        val end = System.currentTimeMillis() + minutes * 60_000L
        _state.value = State(end, finishSong)
        handler.postDelayed(fire, minutes * 60_000L)
    }

    fun extend(minutes: Int) {
        val s = _state.value
        if (!s.active) return
        val p = player ?: return
        val remaining = (s.endAt - System.currentTimeMillis()).coerceAtLeast(0) / 60_000 + minutes
        start(p, remaining.toInt().coerceAtLeast(1), s.finishSong)
    }

    fun cancel() {
        handler.removeCallbacks(fire)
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
