package de.lau5er.whatsthere.sync

import de.lau5er.whatsthere.resources.*
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.lau5er.whatsthere.data.ForeignAddition
import de.lau5er.whatsthere.data.SecurityAlerts
import org.jetbrains.compose.resources.getString

// "Ben added bread": shown after a background sync brought items others put on shared lists.
object ListNotifications {
    private const val CHANNEL = "list_updates"
    private const val ID = 1

    suspend fun show(context: Context, added: List<ForeignAddition>) {
        if (added.isEmpty() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, getString(Res.string.notification_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )
        val names = added.joinToString { it.itemName }
        val by = added.mapNotNull { it.byUsername }.distinct().singleOrNull()
        val text = when {
            added.size == 1 && by != null -> getString(Res.string.notification_one, by, names)
            by != null -> getString(Res.string.notification_many_by, by, added.size, names)
            else -> getString(Res.string.notification_many, added.size, names)
        }
        val open = openAppIntent(context, requestCode = 0)
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(context.resources.getIdentifier("ic_launcher_monochrome", "drawable", context.packageName))
            .setContentTitle(getString(Res.string.app_name))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(ID, notification)
        } catch (_: SecurityException) {
            // Permission withdrawn meanwhile: nothing to show.
        }
    }

    // Admins: someone keeps typing wrong passwords. Once per burst; the app shows the details.
    suspend fun showSecurity(context: Context, alerts: List<SecurityAlerts.Alert>) {
        if (alerts.isEmpty() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(SECURITY_CHANNEL, getString(Res.string.security_channel), NotificationManager.IMPORTANCE_HIGH)
        )
        val invalidName = getString(Res.string.failed_login_invalid_name)
        val text = getString(
            Res.string.security_alert_text,
            alerts.joinToString { "${it.label.ifEmpty { invalidName }} (${it.attempts}×)" }
        )
        val open = openAppIntent(context, requestCode = 1)
        val notification = NotificationCompat.Builder(context, SECURITY_CHANNEL)
            .setSmallIcon(context.resources.getIdentifier("ic_launcher_monochrome", "drawable", context.packageName))
            .setContentTitle(getString(Res.string.security_alert_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(SECURITY_ID, notification)
        } catch (_: SecurityException) {
            // Permission withdrawn meanwhile: nothing to show.
        }
    }

    private const val SECURITY_CHANNEL = "security"
    private const val SECURITY_ID = 2
}

// Opens the app where the user left it.
private fun openAppIntent(context: Context, requestCode: Int): PendingIntent = PendingIntent.getActivity(
    context,
    requestCode,
    context.packageManager.getLaunchIntentForPackage(context.packageName),
    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
)
