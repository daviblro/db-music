package app.musicplayer.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import androidx.core.app.NotificationCompat
import app.musicplayer.BuildConfig
import app.musicplayer.MainActivity
import app.musicplayer.R

private const val UPDATED_NOTIFICATION = 4021
internal const val CONFIRM_NOTIFICATION = 4022

/** A notification about an update that starts [open] when tapped. */
internal fun notifyUpdate(context: Context, id: Int, title: String, text: String, open: Intent) {
    val nm = context.getSystemService(NotificationManager::class.java) ?: return
    nm.createNotificationChannel(NotificationChannel("updates", "App updates", NotificationManager.IMPORTANCE_DEFAULT))
    val tap = PendingIntent.getActivity(context, id, open, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    val n = NotificationCompat.Builder(context, "updates")
        .setSmallIcon(R.drawable.ic_notification)
        .setContentTitle(title)
        .setContentText(text)
        .setContentIntent(tap)
        .setAutoCancel(true)
        .build()
    runCatching { nm.notify(id, n) }
}

/** Result of the PackageInstaller session the updater committed. */
class UpdateInstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!Updater.isCurrent(intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1))) return
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java) else intent.getParcelableExtra(Intent.EXTRA_INTENT)
                confirm?.let { Updater.confirm(context, it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            }
            PackageInstaller.STATUS_SUCCESS -> Updater.onInstallResult(context, true, null)
            PackageInstaller.STATUS_FAILURE_ABORTED -> Updater.onInstallResult(context, false, "The update was cancelled")
            PackageInstaller.STATUS_FAILURE_CONFLICT, PackageInstaller.STATUS_FAILURE_INCOMPATIBLE ->
                Updater.onInstallResult(context, false, "This version can't replace the installed app (it is signed with a different key)")
            else -> Updater.onInstallResult(context, false, intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE))
        }
    }

    companion object { const val ACTION = "app.musicplayer.update.INSTALL_RESULT" }
}

/** After an update the old process is gone: a notification brings the user back to the new version. */
class UpdatedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        Updater.updatesDir(context).deleteRecursively()
        context.getSystemService(NotificationManager::class.java)?.cancel(CONFIRM_NOTIFICATION)
        notifyUpdate(
            context, UPDATED_NOTIFICATION, "Updated to ${BuildConfig.VERSION_NAME}", "Tap to open and see what's new",
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    }
}
