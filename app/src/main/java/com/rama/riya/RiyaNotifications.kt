package com.rama.riya

import android.app.Notification
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Keeps the latest notifications IN MEMORY ONLY (never written to disk) so Riya can read, summarize and reply to them
 * when you ask. Needs: Settings > Notifications > Notification access > Riya (on).
 */
class RiyaNotifications : NotificationListenerService() {

    class Item(
        val key: String,
        val pkg: String,
        val app: String,
        val title: String,
        val text: String,
        val time: Long,
        val reply: Notification.Action?
    ) {
        @Volatile var read = false
    }

    companion object {
        @Volatile var connected = false
        private val items = CopyOnWriteArrayList<Item>()
        fun snapshot(): List<Item> = items.toList()
    }

    override fun onListenerConnected() {
        connected = true
        try { activeNotifications?.forEach { add(it, true) } } catch (e: Exception) { }
    }

    override fun onListenerDisconnected() { connected = false }

    override fun onNotificationPosted(sbn: StatusBarNotification?) { if (sbn != null) add(sbn, false) }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        if (sbn != null) items.removeAll { it.key == sbn.key }
    }

    private fun add(sbn: StatusBarNotification, existing: Boolean) {
        try {
            if (sbn.packageName == packageName) return
            val n = sbn.notification ?: return
            if (n.flags and Notification.FLAG_ONGOING_EVENT != 0) return      // music players, calls, downloads
            if (n.flags and Notification.FLAG_GROUP_SUMMARY != 0) return
            val ex = n.extras ?: return
            val title = ex.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty().trim()
            var text = (ex.getCharSequence(Notification.EXTRA_BIG_TEXT) ?: ex.getCharSequence(Notification.EXTRA_TEXT))
                ?.toString().orEmpty().trim()
            // chat apps: the newest line of the conversation
            @Suppress("DEPRECATION")
            val msgs = ex.getParcelableArray(Notification.EXTRA_MESSAGES)
            val last = msgs?.lastOrNull() as? Bundle
            val mt = last?.getCharSequence("text")?.toString()?.trim().orEmpty()
            if (mt.isNotEmpty()) text = mt
            if (title.isEmpty() && text.isEmpty()) return
            val app = try {
                packageManager.getApplicationLabel(packageManager.getApplicationInfo(sbn.packageName, 0)).toString()
            } catch (e: Exception) { sbn.packageName }
            items.removeAll { it.key == sbn.key }
            val item = Item(sbn.key, sbn.packageName, app, title, text, sbn.postTime, replyAction(n))
            items.add(item)
            while (items.size > 40) items.removeAt(0)
        } catch (e: Exception) { }
    }

    private fun replyAction(n: Notification): Notification.Action? {
        val all = ArrayList<Notification.Action>()
        n.actions?.let { all.addAll(it) }
        try { all.addAll(Notification.WearableExtender(n).actions) } catch (e: Exception) { }
        return all.firstOrNull { a -> a.actionIntent != null && a.remoteInputs?.any { it.allowFreeFormInput } == true }
    }
}
