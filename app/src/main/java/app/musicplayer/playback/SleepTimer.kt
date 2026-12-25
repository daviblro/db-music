package app.musicplayer.playback

import android.os.Handler
import android.os.Looper
import androidx.media3.common.DeviceInfo
import androidx.media3.common.Player
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** On a Cast device the volume is the device's own: fades and ReplayGain leave it alone. */
internal val Player.isRemote get() = deviceInfo.playbackType == DeviceInfo.PLAYBACK_TYPE_REMOTE

/** Sleep timer shared by UI and service. Stops playback at [State.endAt] or, optionally, after the current song. */
object SleepTimer {
    data class State(val endAt: Long = 0L, val finishSong: Boolean = false, val waitingForSongEnd: Boolean = false, val fadeOut: Boolean = false) {
        val active get() = endAt > 0L
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val handler = Handler(Looper.getMainLooper())
    private var player: Player? = null

    private const val FADE_MS = 10_000L
    /** How far the timer has turned the volume down (1 = not at all). */
    var fade = 1f
        private set

    private val fire = Runnable {
        val s = _state.value
        if (s.finishSong && player?.isPlaying == true) {
            restoreVolume()
            _state.value = s.copy(waitingForSongEnd = true)
        } else {
            player?.pause()
            cancel()
        }
    }

    /** "Fade out · Last 10 sec": lowers the volume step by step before the timer fires. */
    private val fadeStep = object : Runnable {
        override fun run() {
            val left = _state.value.endAt - System.currentTimeMillis()
            if (!_state.value.active || left <= 0) return
            fade = (left.toFloat() / FADE_MS).coerceIn(0f, 1f)
            applyVolume()
            handler.postDelayed(this, 500)
        }
    }

    private fun applyVolume() { player?.let { if (!it.isRemote) it.volume = ReplayGain.current * fade } }

    private fun restoreVolume() {
        handler.removeCallbacks(fadeStep)
        if (fade < 1f) { fade = 1f; applyVolume() }
    }

    fun start(player: Player, minutes: Int, finishSong: Boolean, fadeOut: Boolean = _state.value.fadeOut) = startFor(player, minutes * 60_000L, finishSong, fadeOut)

    private fun startFor(player: Player, ms: Long, finishSong: Boolean, fadeOut: Boolean) {
        cancel()
        this.player = player
        _state.value = State(System.currentTimeMillis() + ms, finishSong, fadeOut = fadeOut)
        handler.postDelayed(fire, ms)
        if (fadeOut && !finishSong) handler.postDelayed(fadeStep, (ms - FADE_MS).coerceAtLeast(0))
    }

    fun extend(minutes: Int) {
        val s = _state.value
        if (!s.active) return
        val left = (s.endAt - System.currentTimeMillis()).coerceAtLeast(0)
        startFor(player ?: return, (left + minutes * 60_000L).coerceAtLeast(60_000L), s.finishSong, s.fadeOut)
    }

    fun cancel() {
        handler.removeCallbacks(fire)
        restoreVolume()
        _state.value = State()
    }

    /** Called by the service whenever the current track changes. */
    fun onTrackChanged(p: Player) {
        if (_state.value.waitingForSongEnd) { p.pause(); cancel() }
    }

    /** The song it was waiting for has ended, and playback with it. */
    fun onSongEnded() { if (_state.value.waitingForSongEnd) cancel() }

    /** The clock behind [fire] stands still while the phone sleeps, so a timer can be long over when playback resumes. */
    fun onResumed() {
        val s = _state.value
        if (s.active && !s.waitingForSongEnd && System.currentTimeMillis() > s.endAt + 1000) cancel()
    }
}
