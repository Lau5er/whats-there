package de.lau5er.whatsthere.sync

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import de.lau5er.whatsthere.MainActivity
import de.lau5er.whatsthere.R
import de.lau5er.whatsthere.data.ForeignAddition

// "Ben added bread": shown after a background sync brought items others put on shared lists.
object ListNotifications {
    private const val CHANNEL = "list_updates"
    private const val ID = 1

    fun show(context: Context, added: List<ForeignAddition>) {
        if (added.isEmpty() || !NotificationManagerCompat.from(context).areNotificationsEnabled()) return
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, context.getString(R.string.notification_channel), NotificationManager.IMPORTANCE_DEFAULT)
        )
        val names = added.joinToString { it.itemName }
        val by = added.mapNotNull { it.byUsername }.distinct().singleOrNull()
        val text = when {
            added.size == 1 && by != null -> context.getString(R.string.notification_one, by, names)
            by != null -> context.getString(R.string.notification_many_by, by, added.size, names)
            else -> context.getString(R.string.notification_many, added.size, names)
        }
        val open = PendingIntent.getActivity(
            context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(context.getString(R.string.app_name))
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
}
