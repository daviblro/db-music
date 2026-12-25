package app.musicplayer.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import app.musicplayer.App
import app.musicplayer.MainActivity
import app.musicplayer.R
import app.musicplayer.data.db.FavoriteEntity
import app.musicplayer.playback.PlaybackService
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Scale
import coil3.size.Size
import coil3.toBitmap
import com.google.common.util.concurrent.MoreExecutors
import kotlinx.coroutines.Job
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** Snapshot of what the widgets show; persisted so a freshly placed widget can draw without the service. */
data class WidgetState(val title: String, val artist: String, val art: String?, val playing: Boolean, val songId: Long = -1, val favorite: Boolean = false)

/**
 * Home-screen widgets. Each provider only names its layout; [Widgets] renders the shared view ids
 * (art, title, artist, prev / play / next) and wires the buttons. Play is a media-button broadcast, so it works
 * whether or not the playback service is running; previous, next and the heart go to [WidgetActionReceiver].
 */
abstract class BaseWidget(private val layout: Int) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        Widgets.place(context, this::class.java, layout, ids).invokeOnCompletion { pending?.finish() }
    }
}

class WidgetCard : BaseWidget(R.layout.widget_card)
class WidgetCardColored : BaseWidget(R.layout.widget_card_colored)
class WidgetLarge : BaseWidget(R.layout.widget_large)
class WidgetSquare : BaseWidget(R.layout.widget_square)
class WidgetArtwork : BaseWidget(R.layout.widget_artwork)
class WidgetText : BaseWidget(R.layout.widget_text)
class WidgetTextImage : BaseWidget(R.layout.widget_text_image)

/** Main thread only. */
object Widgets {
    private const val ART_PX = 360
    private val providers = listOf(
        WidgetCard::class.java to R.layout.widget_card,
        WidgetCardColored::class.java to R.layout.widget_card_colored,
        WidgetLarge::class.java to R.layout.widget_large,
        WidgetSquare::class.java to R.layout.widget_square,
        WidgetArtwork::class.java to R.layout.widget_artwork,
        WidgetText::class.java to R.layout.widget_text,
        WidgetTextImage::class.java to R.layout.widget_text_image,
    )
    internal val scope = MainScope()
    private var artKey: String? = null
    private var artBitmap: Bitmap? = null
    private var shown: Pair<WidgetState, Bitmap?>? = null
    /** True once the playback service has reported in this process; until then a stored "playing" is left over. */
    private var live = false

    private fun prefs(ctx: Context) = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)

    fun load(ctx: Context): WidgetState {
        val p = prefs(ctx)
        return WidgetState(
            p.getString("title", null) ?: "Nothing playing", p.getString("artist", null) ?: "Tap to open the app",
            p.getString("art", null), live && p.getBoolean("playing", false), p.getLong("id", -1), p.getBoolean("fav", false),
        )
    }

    private fun save(ctx: Context, state: WidgetState) = prefs(ctx).edit {
        putString("title", state.title); putString("artist", state.artist); putString("art", state.art); putBoolean("playing", state.playing)
        putLong("id", state.songId); putBoolean("fav", state.favorite)
    }

    internal fun hasSavedQueue(ctx: Context) = ctx.getSharedPreferences("queue", Context.MODE_PRIVATE)
        .getString("ids", "").orEmpty().splitToSequence(',').any { it.toLongOrNull() != null }

    /** Called by the playback service whenever the song or play state changes. */
    fun update(ctx: Context, state: WidgetState) {
        val app = ctx.applicationContext
        live = true
        save(app, state)
        renderAll(app, state, artBitmap.takeIf { artKey == state.art })
        if (artKey != state.art) scope.launch { show(app) }
    }

    /** For receivers: saves [state] and draws it with its art before the broadcast ends. */
    internal suspend fun updateNow(ctx: Context, state: WidgetState) {
        save(ctx, state)
        show(ctx)
    }

    /** Draws the stored state once its art is loaded; a load that another song has overtaken draws nothing. */
    private suspend fun show(ctx: Context) {
        val key = load(ctx).art
        if (key != artKey) {
            val art = key?.let { loadArt(ctx, it) }
            if (load(ctx).art != key) return
            artKey = key; artBitmap = art
        }
        renderAll(ctx, load(ctx), artBitmap)
    }

    /** Draws newly placed (or restarted) widgets at once, then again when the art is there. */
    internal fun place(context: Context, cls: Class<*>, layout: Int, ids: IntArray): Job {
        val ctx = context.applicationContext
        val state = load(ctx)
        render(ctx, cls, layout, ids, state, artBitmap.takeIf { artKey == state.art })
        return scope.launch {
            val key = state.art ?: return@launch
            val art = if (key == artKey) artBitmap else loadArt(ctx, key)
            val now = load(ctx)
            if (now.art != key) return@launch
            artKey = key; artBitmap = art
            render(ctx, cls, layout, ids, now, art)
        }
    }

    private suspend fun loadArt(ctx: Context, key: String): Bitmap? = withTimeoutOrNull(5_000) {
        val request = ImageRequest.Builder(ctx).data(Uri.parse(key)).size(Size(ART_PX, ART_PX)).scale(Scale.FILL).allowHardware(false).build()
        (SingletonImageLoader.get(ctx).execute(request) as? SuccessResult)?.image?.toBitmap()?.let(::square)
    }

    /** The middle square, at most [ART_PX] wide, whatever the cover's shape. */
    private fun square(b: Bitmap): Bitmap {
        val side = minOf(b.width, b.height)
        val cut = Bitmap.createBitmap(b, (b.width - side) / 2, (b.height - side) / 2, side, side)
        return if (side > ART_PX) Bitmap.createScaledBitmap(cut, ART_PX, ART_PX, true) else cut
    }

    private fun renderAll(ctx: Context, state: WidgetState, art: Bitmap?) {
        // The service reports on every player event; the launcher only needs what differs from what it has
        val frame = state to art
        if (frame == shown) return
        shown = frame
        val manager = AppWidgetManager.getInstance(ctx)
        providers.forEach { (cls, layout) ->
            val ids = manager.getAppWidgetIds(ComponentName(ctx, cls))
            if (ids.isNotEmpty()) render(ctx, cls, layout, ids, state, art)
        }
    }

    fun render(ctx: Context, cls: Class<*>, layout: Int, ids: IntArray, state: WidgetState, art: Bitmap?) {
        val views = RemoteViews(ctx.packageName, layout)
        views.setTextViewText(R.id.w_title, state.title)
        views.setTextViewText(R.id.w_artist, state.artist)
        if (art != null) views.setImageViewBitmap(R.id.w_art, art) else views.setImageViewResource(R.id.w_art, R.drawable.widget_art_placeholder)
        views.setImageViewResource(R.id.w_play, if (state.playing) R.drawable.ic_w_pause else R.drawable.ic_w_play)
        views.setContentDescription(R.id.w_play, if (state.playing) "Pause" else "Play")
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // With nothing to resume, a play press starts a foreground service that never shows its notification, and Android
        // crashes the app for that: open it instead
        val canPlay = state.playing || (state.songId != -1L && hasSavedQueue(ctx))
        views.setOnClickPendingIntent(R.id.w_play, if (canPlay) mediaButton(ctx) else open)
        views.setOnClickPendingIntent(R.id.w_next, if (canPlay) action(ctx, WidgetActionReceiver.NEXT) else open)
        views.setOnClickPendingIntent(R.id.w_prev, if (canPlay) action(ctx, WidgetActionReceiver.PREVIOUS) else open)
        views.setImageViewResource(R.id.w_fav, if (state.favorite) R.drawable.ic_w_fav_on else R.drawable.ic_w_fav_off)
        views.setContentDescription(R.id.w_fav, if (state.favorite) "Remove from favorites" else "Add to favorites")
        views.setOnClickPendingIntent(R.id.w_fav, action(ctx, WidgetActionReceiver.TOGGLE_FAVORITE))
        views.setOnClickPendingIntent(R.id.w_root, open)
        views.setViewVisibility(R.id.w_artist, if (state.artist.isBlank()) View.GONE else View.VISIBLE)
        AppWidgetManager.getInstance(ctx).updateAppWidget(ids, views)
    }

    private fun action(ctx: Context, action: String) = PendingIntent.getBroadcast(
        ctx, 1, Intent(ctx, WidgetActionReceiver::class.java).setAction(action).addFlags(Intent.FLAG_RECEIVER_FOREGROUND),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    @androidx.annotation.OptIn(UnstableApi::class)
    internal fun mediaButtonIntent(ctx: Context, key: Int) = Intent(Intent.ACTION_MEDIA_BUTTON).setClass(ctx, MediaButtonReceiver::class.java)
        .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, key))

    private fun mediaButton(ctx: Context): PendingIntent {
        val key = KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        return PendingIntent.getBroadcast(ctx, key, mediaButtonIntent(ctx, key), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

/** The widget buttons the media-button receiver can't serve: previous and next (it drops both), and the heart. */
class WidgetActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            NEXT, PREVIOUS -> skip(app, intent.action == NEXT, goAsync())
            TOGGLE_FAVORITE -> toggleFavorite(app, goAsync())
        }
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun skip(app: Context, next: Boolean, pending: BroadcastReceiver.PendingResult) {
        Widgets.scope.launch {
            val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
            try {
                val c = withTimeoutOrNull(5_000) {
                    suspendCancellableCoroutine<MediaController?> { cont ->
                        future.addListener({ cont.resume(runCatching { future.get() }.getOrNull()) }, MoreExecutors.directExecutor())
                    }
                } ?: return@launch
                if (c.mediaItemCount > 0) {
                    if (next) c.seekToNext() else c.seekToPrevious()
                    // Releasing right away would drop the command
                    delay(500)
                } else if (Widgets.hasSavedQueue(app)) {
                    // The service wasn't running: a play press is what brings the saved queue back
                    app.sendBroadcast(Widgets.mediaButtonIntent(app, KeyEvent.KEYCODE_MEDIA_PLAY))
                }
            } finally {
                MediaController.releaseFuture(future)
                pending.finish()
            }
        }
    }

    private fun toggleFavorite(app: Context, pending: BroadcastReceiver.PendingResult) {
        Widgets.scope.launch {
            try {
                val id = Widgets.load(app).songId
                if (id < 0) return@launch
                val dao = App.instance.db.dao()
                val fav = id in dao.favoriteIds().first()
                if (fav) dao.removeFavorite(id) else dao.addFavorite(FavoriteEntity(id))
                // Unless the song changed meanwhile: a running service has drawn the new one already
                val now = Widgets.load(app)
                if (now.songId == id) Widgets.updateNow(app, now.copy(favorite = !fav))
            } finally { pending.finish() }
        }
    }

    companion object {
        const val TOGGLE_FAVORITE = "app.musicplayer.widget.TOGGLE_FAVORITE"
        const val NEXT = "app.musicplayer.widget.NEXT"
        const val PREVIOUS = "app.musicplayer.widget.PREVIOUS"
    }
}
