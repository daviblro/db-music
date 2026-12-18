package app.musicplayer.ui

import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavHostController
import app.musicplayer.App
import app.musicplayer.data.Album
import app.musicplayer.data.Artist
import app.musicplayer.data.Playlist
import app.musicplayer.data.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"; const val ALBUMS = "albums"; const val SONGS = "songs"
    const val PLAYLISTS = "playlists"; const val ARTISTS = "artists"; const val GENRES = "genres"
    const val FOLDERS = "folders"; const val SEARCH = "search"; const val STATS = "stats"
    const val EQUALIZER = "equalizer"; const val SETTINGS = "settings"; const val ABOUT = "about"
    fun album(id: Long) = "album/$id"
    fun artist(name: String, albumArtist: Boolean = false) = "artist/${Uri.encode(name)}?aa=$albumArtist"
    fun playlist(id: Long) = "playlist/$id"
    fun genre(name: String) = "genre/${Uri.encode(name)}"
    fun folder(path: String) = "folder/${Uri.encode(path)}"
    fun list(kind: String) = "list/$kind"
    fun settings(page: String) = "settings/$page"
    fun tagEditor(id: Long) = "tags/$id"
    fun albumTagEditor(id: Long) = "albumtags/$id"
    fun lyrics(id: Long) = "lyrics/$id"
}

/** Special song lists reachable from home shortcuts / drawer. */
object ListKind {
    const val HISTORY = "history"; const val FAVORITES = "favorites"; const val MOST_PLAYED = "most_played"
    const val RECENTLY_ADDED = "recently_added"; const val QUEUE = "queue"
}

class UiActions(
    val nav: NavHostController,
    val snackbar: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    var songMenu by mutableStateOf<Song?>(null)
    var songMenuPlaylistId by mutableStateOf<Long?>(null)
    var songMenuQueueIndex by mutableStateOf<Int?>(null)
    var albumMenu by mutableStateOf<Album?>(null)
    var artistMenu by mutableStateOf<Artist?>(null)
    var playlistMenu by mutableStateOf<Playlist?>(null)
    var addToPlaylist by mutableStateOf<List<Song>?>(null)
    var details by mutableStateOf<Song?>(null)
    var deleteSongs by mutableStateOf<List<Song>?>(null)
    /** Songs picked in selection mode (long-press a song), and the list they were picked from ("Select all"). */
    val selection = androidx.compose.runtime.mutableStateListOf<Song>()
    var selectionPool by mutableStateOf<List<Song>>(emptyList())
    var selectionRoute: String? = null
    fun toggleSelect(song: Song, pool: List<Song>) {
        if (selection.isEmpty()) selectionRoute = nav.currentBackStackEntry?.id
        selectionPool = pool
        if (selection.any { it.id == song.id }) selection.removeAll { it.id == song.id } else selection.add(song)
    }
    /** Album whose cover is being fetched from the Cover Art Archive. */
    var fetchCoverFor by mutableStateOf<app.musicplayer.data.Album?>(null)
    var playerExpanded by mutableStateOf(false)
    var queueOpen by mutableStateOf(false)
    var sleepTimerOpen by mutableStateOf(false)
    var speedOpen by mutableStateOf(false)
    var nowPlayingMore by mutableStateOf<Song?>(null)
    var createPlaylistWith by mutableStateOf<List<Song>?>(null)
    var drawerRequest by mutableStateOf(0)

    fun navigate(route: String) {
        playerExpanded = false
        nav.navigate(route) { launchSingleTop = true }
    }

    fun openAlbum(id: Long) = navigate(Routes.album(id))
    fun openArtist(name: String) {
        val s = App.instance.settings.state.value
        val target = if (s.multipleArtists && s.alwaysFirstArtist) name.split(*s.artistSeparators.toCharArray()).first().trim() else name
        navigate(Routes.artist(target))
    }
    fun openAlbumArtist(name: String) = navigate(Routes.artist(name, true))
    fun openFolder(path: String) = navigate(Routes.folder(path))

    fun openSongMenu(song: Song, playlistId: Long? = null, queueIndex: Int? = null) {
        songMenuPlaylistId = playlistId; songMenuQueueIndex = queueIndex; songMenu = song
    }

    fun toast(msg: String) {
        scope.launch { snackbar.currentSnackbarData?.dismiss(); snackbar.showSnackbar(msg) }
    }

    fun openDrawer() { drawerRequest++ }
}

val LocalActions = staticCompositionLocalOf<UiActions> { error("no actions") }
