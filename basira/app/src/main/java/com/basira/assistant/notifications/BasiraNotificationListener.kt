package com.basira.assistant.notifications

import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONArray

class BasiraNotificationListener : NotificationListenerService() {
    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        val title = sbn.notification.extras.getString("android.title").orEmpty()
        val text = sbn.notification.extras.getString("android.text").orEmpty()
        val value = listOf(title, text).filter { it.isNotBlank() }.joinToString(": ")
        if (value.isBlank()) return
        val preferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val items = JSONArray(preferences.getString(KEY_ITEMS, "[]"))
        items.put(0, value)
        while (items.length() > 20) items.remove(items.length() - 1)
        preferences.edit().putString(KEY_ITEMS, items.toString()).apply()
    }

    companion object {
        private const val PREFS_NAME = "basira_notifications"
        private const val KEY_ITEMS = "items"

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            return enabled.contains(context.packageName)
        }

        fun latest(context: Context, limit: Int = 3): List<String> {
            val preferences = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val array = JSONArray(preferences.getString(KEY_ITEMS, "[]"))
            return buildList {
                for (index in 0 until minOf(array.length(), limit)) {
                    array.optString(index).takeIf { it.isNotBlank() }?.let(::add)
                }
            }
        }

        fun openSettings(context: Context) {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
