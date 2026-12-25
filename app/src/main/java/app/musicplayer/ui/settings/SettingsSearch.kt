package app.musicplayer.ui.settings

/** One setting as "Find a setting" lists it. [title] is the row's own title, [page] where it is. */
data class SettingHit(val title: String, val page: String, val keywords: String = "")

val PAGE_TITLES = mapOf(
    "themes" to "Themes & Colors", "nowplaying" to "Now playing", "customization" to "Customization",
    "library" to "Library", "playlists" to "Playlists", "images" to "Images", "audio" to "Audio",
    "equalizer" to "Equalizer", "backup" to "Backup & restore", "about" to "About",
)

private val SETTINGS = listOf(
    SettingHit("App theme", "themes", "light dark system"),
    SettingHit("Use system Material You", "themes", "wallpaper colors"),
    SettingHit("Use extra dark colors", "themes", "amoled black"),
    SettingHit("Custom palette", "themes", "accent colors"),
    SettingHit("Now Playing Theme", "nowplaying", "player background blur gradient"),
    SettingHit("Show song info", "nowplaying", "format bitrate frequency"),
    SettingHit("Show volume slider", "nowplaying"),
    SettingHit("Extra controls", "nowplaying", "mini player previous next"),
    SettingHit("Manage bottom tabs", "customization", "tab bar"),
    SettingHit("Manage home rows", "customization", "sections"),
    SettingHit("Show See all button", "customization", "details"),
    SettingHit("Multiple artists support", "library", "split separators"),
    SettingHit("Symbols to split artists", "library", "separators words feat"),
    SettingHit("Always navigate to first artist", "library", "go to artist"),
    SettingHit("Multiple genres support", "library", "split separators"),
    SettingHit("Symbols to split genres", "library", "separators words"),
    SettingHit("Whitelist", "library", "folders only show"),
    SettingHit("Blacklist", "library", "folders hide exclude"),
    SettingHit("Duration range", "library", "filter short long songs"),
    SettingHit("Album artists", "library", "artists tab"),
    SettingHit("Include Singles", "library", "albums single song"),
    SettingHit("Extra formats folders", "library", "ape wavpack dsd dsf dff"),
    SettingHit("Playlist export path", "playlists", "m3u save folder"),
    SettingHit("Last added playlist interval", "playlists", "recently added days"),
    SettingHit("Recently played playlist interval", "playlists", "days"),
    SettingHit("Clear image cache", "images", "artwork storage"),
    SettingHit("Use MediaStore provided artworks", "images", "album art cover"),
    SettingHit("Auto download metadata", "images", "artist images bio wifi"),
    SettingHit("Fade music on play / pause", "audio", "fade in out"),
    SettingHit("Crossfade", "audio", "overlap"),
    SettingHit("Gapless playback", "audio", "silence gap trim"),
    SettingHit("Keep shuffle mode", "audio"),
    SettingHit("Playback engine", "audio", "enhanced system"),
    SettingHit("Custom decoder", "audio", "ape wavpack dsd"),
    SettingHit("EQ Band Count", "audio", "equalizer 10 16 32 bands"),
    SettingHit("ReplayGain source mode", "audio", "loudness normalize volume track album"),
    SettingHit("ReplayGain preamp", "audio", "volume gain"),
    SettingHit("Lower volume on focal loss", "audio", "duck ducking focus notification"),
    SettingHit("Auto play", "audio", "headset headphones bluetooth usb"),
    SettingHit("Equalizer presets", "equalizer", "bands rock pop jazz"),
    SettingHit("Headphone correction", "equalizer", "autoeq"),
    SettingHit("Bass boost", "equalizer"),
    SettingHit("Surround sound", "equalizer", "virtualizer stereo"),
    SettingHit("Volume boost", "equalizer", "loudness amplify"),
    SettingHit("Create backup", "backup", "export save"),
    SettingHit("Restore from backup", "backup", "import oto"),
    SettingHit("Automatic backups", "backup"),
    SettingHit("Backup frequency", "backup", "daily weekly monthly"),
    SettingHit("Backup folder", "backup", "last backup"),
    SettingHit("Check for updates", "about", "update version"),
    SettingHit("Check automatically", "about", "updates"),
    SettingHit("Include pre-releases", "about", "beta updates"),
    SettingHit("Changelog", "about", "what's new"),
    SettingHit("Open source licences", "about", "licenses"),
)

/** The settings whose title or keywords contain every word of [query]. */
fun findSettings(query: String): List<SettingHit> {
    val words = query.trim().split(' ').filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    return SETTINGS.filter { s -> words.all { (s.title + " " + s.keywords).contains(it, ignoreCase = true) } }
}
