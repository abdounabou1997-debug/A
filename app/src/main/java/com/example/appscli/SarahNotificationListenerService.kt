package com.example.appscli

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.core.app.NotificationManagerCompat
import java.util.concurrent.ConcurrentHashMap

data class NotificationOpenOutcome(
    val success: Boolean,
    val message: String,
    val openedSnapshot: NotificationSnapshot? = null
)

/**
 * Bridge interface allowing live NotificationListenerService access on device and clean fakes in tests.
 */
interface NotificationBridge {
    fun isListenerEnabled(context: Context): Boolean
    fun listNotifications(): List<NotificationSnapshot>
    fun findById(id: String): NotificationSnapshot?
    fun openNotification(id: String): NotificationOpenOutcome
}

object LiveNotificationBridge : NotificationBridge {

    private data class StoredNotification(
        val snapshot: NotificationSnapshot,
        val contentIntent: PendingIntent?
    )

    private val entriesByAlias = ConcurrentHashMap<String, StoredNotification>()
    private val aliasByKey = ConcurrentHashMap<String, String>()

    @Volatile
    var isConnected: Boolean = false
        internal set

    @Volatile
    internal var activeServiceInstance: SarahNotificationListenerService? = null

    override fun isListenerEnabled(context: Context): Boolean {
        return isConnected || NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)
    }

    override fun listNotifications(): List<NotificationSnapshot> {
        activeServiceInstance?.refreshActiveNotifications()
        return entriesByAlias.values
            .map { it.snapshot }
            .sortedByDescending { it.postTimeMs }
    }

    override fun findById(id: String): NotificationSnapshot? {
        activeServiceInstance?.refreshActiveNotifications()
        val normalized = normalizeId(id)
        entriesByAlias[normalized]?.let { return it.snapshot }
        return entriesByAlias.values.firstOrNull {
            it.snapshot.key.equals(id.trim(), ignoreCase = true) ||
                it.snapshot.id.equals(id.trim(), ignoreCase = true)
        }?.snapshot
    }

    override fun openNotification(id: String): NotificationOpenOutcome {
        activeServiceInstance?.refreshActiveNotifications()
        val normalized = normalizeId(id)
        val stored = entriesByAlias[normalized]
            ?: entriesByAlias.values.firstOrNull {
                it.snapshot.key.equals(id.trim(), ignoreCase = true) ||
                    it.snapshot.id.equals(id.trim(), ignoreCase = true)
            }
            ?: return NotificationOpenOutcome(
                success = false,
                message = "No active notification matching '$id'. Run 'notifications list' to see active IDs."
            )

        val pi = stored.contentIntent
            ?: return NotificationOpenOutcome(
                success = false,
                message = "Notification '${stored.snapshot.id}' (${stored.snapshot.appLabel}) does not expose an open action.",
                openedSnapshot = stored.snapshot
            )

        return runCatching {
            pi.send()
            NotificationOpenOutcome(
                success = true,
                message = "Opened notification ${stored.snapshot.id} (${stored.snapshot.appLabel}: ${stored.snapshot.title}).",
                openedSnapshot = stored.snapshot
            )
        }.getOrElse { err ->
            NotificationOpenOutcome(
                success = false,
                message = "Could not open notification ${stored.snapshot.id}: ${err.localizedMessage ?: "PendingIntent canceled"}",
                openedSnapshot = stored.snapshot
            )
        }
    }

    internal fun updateFromStatusBarNotifications(
        context: Context,
        list: Array<StatusBarNotification>?
    ) {
        entriesByAlias.clear()
        aliasByKey.clear()
        if (list == null) return

        val pm = context.packageManager
        val sorted = list.sortedByDescending { it.postTime }
        sorted.forEachIndexed { idx, sbn ->
            val alias = "n${idx + 1}"
            val extras = sbn.notification?.extras
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
            val text = (
                extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                    ?: extras?.getCharSequence(Notification.EXTRA_TEXT)
                )?.toString()?.trim().orEmpty()
            val appLabel = runCatching {
                val appInfo = pm.getApplicationInfo(sbn.packageName, 0)
                pm.getApplicationLabel(appInfo).toString()
            }.getOrElse { sbn.packageName }

            val snap = NotificationSnapshot(
                id = alias,
                key = sbn.key,
                packageName = sbn.packageName,
                appLabel = appLabel,
                title = title.ifBlank { appLabel },
                text = text,
                postTimeMs = sbn.postTime,
                hasContentIntent = sbn.notification?.contentIntent != null,
                isOngoing = sbn.isOngoing
            )
            entriesByAlias[alias] = StoredNotification(
                snapshot = snap,
                contentIntent = sbn.notification?.contentIntent
            )
            aliasByKey[sbn.key] = alias
        }
    }

    private fun normalizeId(raw: String): String {
        val clean = raw.trim().lowercase()
        return if (clean.all { it.isDigit() } && clean.isNotEmpty()) "n$clean" else clean
    }

    fun openNotificationListenerSettings(context: Context) {
        val intent = Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
    }
}

class SarahNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        LiveNotificationBridge.isConnected = true
        LiveNotificationBridge.activeServiceInstance = this
        refreshActiveNotifications()
    }

    override fun onListenerDisconnected() {
        LiveNotificationBridge.isConnected = false
        if (LiveNotificationBridge.activeServiceInstance === this) {
            LiveNotificationBridge.activeServiceInstance = null
        }
        super.onListenerDisconnected()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        refreshActiveNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        refreshActiveNotifications()
    }

    fun refreshActiveNotifications() {
        runCatching {
            val active = activeNotifications
            LiveNotificationBridge.updateFromStatusBarNotifications(applicationContext, active)
        }
    }
}
