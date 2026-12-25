package app.musicplayer.ui.player

/** A time as a screen reader should say it: "1 minute 5 seconds". */
internal fun spokenTime(ms: Long): String {
    val s = ms.coerceAtLeast(0) / 1000
    fun part(n: Long, unit: String) = if (n == 0L) null else "$n $unit${if (n == 1L) "" else "s"}"
    return listOfNotNull(part(s / 3600, "hour"), part(s / 60 % 60, "minute"), part(s % 60, "second")).joinToString(" ").ifEmpty { "0 seconds" }
}

/** Where a value swinging 0 → 1 → 0 is after [time], when one way takes [leg]. */
internal fun swing(time: Long, leg: Long): Float {
    val p = (time % (2 * leg)).toFloat() / leg
    return if (p > 1) 2 - p else p
}
