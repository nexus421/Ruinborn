package bayern.kickner.ruinborn.android

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import bayern.kickner.ruinborn.client.HomeMessage
import bayern.kickner.ruinborn.client.HomeMessages
import com.badlogic.gdx.Gdx

/**
 * Tells the player when troops come home while the app is closed (E-172): one alarm of the system for every message, no service and no server. After a
 * restart of the phone they are gone until the app was opened again.
 */
class HomeAlarms(private val app: AndroidLauncher) : HomeMessages {
    private val alarms = app.getSystemService(AlarmManager::class.java)
    private val messages = app.getSystemService(NotificationManager::class.java)
    private var waiting: ((Boolean) -> Unit)? = null
    private var inTheSettings = false

    /** The page of the system settings is in front of the app. */
    private var away = false

    private val exact: Boolean get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarms.canScheduleExactAlarms()
    override val allowed: Boolean get() = messages.areNotificationsEnabled() && exact

    override fun ask(done: (Boolean) -> Unit) = app.runOnUiThread {
        waiting = done
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && messages.areNotificationsEnabled().not()) {
            app.requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST)
        } else askForExactAlarms()
    }

    /** The answer to the first question. Without messages the second one would be pointless. */
    fun onAnswer(requestCode: Int) {
        if (requestCode != REQUEST || waiting == null) return
        if (messages.areNotificationsEnabled()) askForExactAlarms() else answer()
    }

    /** Since Android 12 the player allows exact alarms on a page of the system settings. */
    private fun askForExactAlarms() {
        if (exact) return answer()
        inTheSettings = true
        runCatching { app.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${app.packageName}"))) }.onFailure { answer() }
    }

    fun onPause() {
        away = inTheSettings
    }

    /** Back from the page of the system settings. The answer to the first question comes right before a resume as well, that one is not meant. */
    fun onResume() {
        if (away) answer()
    }

    private fun answer() {
        inTheSettings = false
        away = false
        val done = waiting ?: return
        waiting = null
        val result = allowed
        Gdx.app.postRunnable { done(result) }
    }

    /** The permission can be taken away at any moment, also between the check and the alarm. */
    @SuppressLint("MissingPermission")
    override fun set(messages: List<HomeMessage>) {
        clear()
        val now = System.currentTimeMillis()
        runCatching {
            messages.take(MOST).forEachIndexed { i, m -> alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, now + m.inMs, intent(i, m)!!) }
        }.onFailure { clear() }
    }

    override fun clear() {
        repeat(MOST) { i -> intent(i, null)?.let { alarms.cancel(it); it.cancel() } }
        messages.cancelAll()
    }

    /** The alarm number [i], `null` if there is none and no [message] for one. */
    private fun intent(i: Int, message: HomeMessage?): PendingIntent? {
        val to = Intent(app, HomeReceiver::class.java)
        message?.let { to.putExtra(HomeReceiver.TITLE, it.title).putExtra(HomeReceiver.TEXT, it.text) }
        return PendingIntent.getBroadcast(app, i, to, PendingIntent.FLAG_IMMUTABLE or if (message == null) PendingIntent.FLAG_NO_CREATE else PendingIntent.FLAG_UPDATE_CURRENT)
    }

    private companion object {
        const val REQUEST = 172

        /** Nobody has more marches at the same time. */
        const val MOST = 12
    }
}
