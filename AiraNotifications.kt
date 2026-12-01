package com.aira.assistant

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Aane wali notifications (WhatsApp, SMS, ...) yaad rakhti hai taake Aira parh kar suna sake. */
class AiraNotifications : NotificationListenerService() {
    companion object {
        private val items = ArrayDeque<String>()
        @Synchronized fun add(s: String) { items.addFirst(s); while (items.size > 25) items.removeLast() }
        @Synchronized fun recent(): String =
            if (items.isEmpty()) "Koi nayi notification nahi" else items.take(15).joinToString("\n")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName || sbn.isOngoing) return
        val e = sbn.notification.extras
        val title = e.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = e.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()
        if (title.isBlank() && text.isBlank()) return
        val app = try {
            packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
        } catch (_: Exception) { sbn.packageName }
        add("$app: $title - $text".take(200))
    }
}
