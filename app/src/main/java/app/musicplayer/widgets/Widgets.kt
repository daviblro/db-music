package app.musicplayer.widgets

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.view.KeyEvent
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.edit
import coil3.toBitmap
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.MediaButtonReceiver
import app.musicplayer.MainActivity
import app.musicplayer.R
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.size.Size
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** Snapshot of what the widgets show; persisted so a freshly placed widget can draw without the service. */
data class WidgetState(val title: String, val artist: String, val art: String?, val playing: Boolean, val songId: Long = -1, val favorite: Boolean = false)

/**
 * Home-screen widgets. Each provider only names its layout; [Widgets] renders the shared view ids
 * (art, title, artist, prev / play / next) and wires the buttons to media-button broadcasts so they
 * work whether or not the playback service is running.
 */
abstract class BaseWidget(private val layout: Int) : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        Widgets.render(context, this::class.java, layout, ids, Widgets.load(context), null)
        Widgets.refreshArt(context)
    }
}

class WidgetCard : BaseWidget(R.layout.widget_card)
class WidgetCardColored : BaseWidget(R.layout.widget_card_colored)
class WidgetLarge : BaseWidget(R.layout.widget_large)
class WidgetSquare : BaseWidget(R.layout.widget_square)
class WidgetArtwork : BaseWidget(R.layout.widget_artwork)
class WidgetText : BaseWidget(R.layout.widget_text)
class WidgetTextImage : BaseWidget(R.layout.widget_text_image)

object Widgets {
    private val providers = listOf(
        WidgetCard::class.java to R.layout.widget_card,
        WidgetCardColored::class.java to R.layout.widget_card_colored,
        WidgetLarge::class.java to R.layout.widget_large,
        WidgetSquare::class.java to R.layout.widget_square,
        WidgetArtwork::class.java to R.layout.widget_artwork,
        WidgetText::class.java to R.layout.widget_text,
        WidgetTextImage::class.java to R.layout.widget_text_image,
    )
    private var artKey: String? = null
    private var artBitmap: Bitmap? = null

    fun load(ctx: Context): WidgetState {
        val p = ctx.getSharedPreferences("widget", Context.MODE_PRIVATE)
        return WidgetState(
            p.getString("title", null) ?: "Nothing playing", p.getString("artist", null) ?: "Tap to open the app",
            p.getString("art", null), p.getBoolean("playing", false), p.getLong("id", -1), p.getBoolean("fav", false),
        )
    }

    /** Called by the playback service whenever the song or play state changes. */
    fun update(ctx: Context, state: WidgetState) {
        ctx.getSharedPreferences("widget", Context.MODE_PRIVATE).edit {
            putString("title", state.title); putString("artist", state.artist); putString("art", state.art); putBoolean("playing", state.playing)
            putLong("id", state.songId); putBoolean("fav", state.favorite)
        }
        renderAll(ctx, state, artBitmap.takeIf { artKey == state.art })
        if (artKey != state.art) refreshArt(ctx)
    }

    fun refreshArt(ctx: Context) {
        val state = load(ctx)
        val key = state.art
        if (key == null) { artKey = null; artBitmap = null; renderAll(ctx, state, null); return }
        val request = ImageRequest.Builder(ctx).data(Uri.parse(key)).size(Size(360, 360)).allowHardware(false)
            .target(
                onSuccess = { img -> artKey = key; artBitmap = img.toBitmap(360, 360); renderAll(ctx, load(ctx), artBitmap) },
                onError = { artKey = key; artBitmap = null; renderAll(ctx, load(ctx), null) },
            ).build()
        SingletonImageLoader.get(ctx).enqueue(request)
    }

    private fun renderAll(ctx: Context, state: WidgetState, art: Bitmap?) {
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
        views.setOnClickPendingIntent(R.id.w_play, mediaButton(ctx, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        views.setOnClickPendingIntent(R.id.w_next, mediaButton(ctx, KeyEvent.KEYCODE_MEDIA_NEXT))
        views.setOnClickPendingIntent(R.id.w_prev, mediaButton(ctx, KeyEvent.KEYCODE_MEDIA_PREVIOUS))
        views.setImageViewResource(R.id.w_fav, if (state.favorite) R.drawable.ic_w_fav_on else R.drawable.ic_w_fav_off)
        views.setContentDescription(R.id.w_fav, if (state.favorite) "Remove from favorites" else "Add to favorites")
        views.setOnClickPendingIntent(
            R.id.w_fav,
            PendingIntent.getBroadcast(ctx, 1, Intent(ctx, WidgetActionReceiver::class.java).setAction(WidgetActionReceiver.TOGGLE_FAVORITE), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT),
        )
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).putExtra(MainActivity.EXTRA_OPEN_PLAYER, true).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        views.setOnClickPendingIntent(R.id.w_root, open)
        views.setViewVisibility(R.id.w_artist, if (state.artist.isBlank()) View.GONE else View.VISIBLE)
        AppWidgetManager.getInstance(ctx).updateAppWidget(ids, views)
    }

    @androidx.annotation.OptIn(UnstableApi::class)
    private fun mediaButton(ctx: Context, key: Int): PendingIntent {
        val intent = Intent(Intent.ACTION_MEDIA_BUTTON).setClass(ctx, MediaButtonReceiver::class.java)
            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(KeyEvent.ACTION_DOWN, key))
        return PendingIntent.getBroadcast(ctx, key, intent, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
}

/** Heart button on the widgets: toggles the current song in Favorites. */
class WidgetActionReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != TOGGLE_FAVORITE) return
        val state = Widgets.load(context)
        if (state.songId < 0) return
        val pending = goAsync()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                val dao = app.musicplayer.App.instance.db.dao()
                val fav = state.songId in dao.favoriteIds().first()
                if (fav) dao.removeFavorite(state.songId) else dao.addFavorite(app.musicplayer.data.db.FavoriteEntity(state.songId))
                Widgets.update(context, state.copy(favorite = !fav))
            } finally { pending.finish() }
        }
    }

    companion object { const val TOGGLE_FAVORITE = "app.musicplayer.widget.TOGGLE_FAVORITE" }
}
