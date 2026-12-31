package bayern.kickner.ruinborn.android

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import bayern.kickner.ruinborn.R
import java.util.Properties

/** An alarm of [HomeAlarms] rings: shows its message. A tap on it opens the app. */
class HomeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(TITLE) ?: return
        val text = intent.getStringExtra(TEXT) ?: return
        val manager = context.getSystemService(NotificationManager::class.java)
        val name = context.assets.open("i18n/strings.properties").reader().use { Properties().apply { load(it) } }.getProperty("home.channel")
        manager.createNotificationChannel(NotificationChannel(CHANNEL, name, NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 0, Intent(context, AndroidLauncher::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK), PendingIntent.FLAG_IMMUTABLE)
        // The next one replaces it: whoever is home now matters, not who was home before.
        manager.notify(
            1,
            Notification.Builder(context, CHANNEL).setSmallIcon(R.drawable.ic_home).setContentTitle(title).setContentText(text).setStyle(Notification.BigTextStyle().bigText(text))
                .setCategory(Notification.CATEGORY_REMINDER).setContentIntent(open).setAutoCancel(true).build(),
        )
    }

    companion object {
        const val TITLE = "title"
        const val TEXT = "text"
        private const val CHANNEL = "home"
    }
}
