package com.basira.assistant.accessibility

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent

class BasiraAccessibilityService : AccessibilityService() {
    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED ||
            event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED
        ) {
            saveScreenText()
        }
    }

    override fun onInterrupt() = Unit

    override fun onServiceConnected() {
        super.onServiceConnected()
        activeService = this
        saveScreenText()
    }

    override fun onDestroy() {
        if (activeService === this) activeService = null
        super.onDestroy()
    }

    fun readScreen(): String? {
        saveScreenText()
        return preferences().getString(KEY_SCREEN_TEXT, null)
    }

    fun goBack(): Boolean = performGlobalAction(GLOBAL_ACTION_BACK)

    fun goHome(): Boolean = performGlobalAction(GLOBAL_ACTION_HOME)

    fun click(text: String): Boolean {
        val node = rootInActiveWindow?.findAccessibilityNodeInfosByText(text)
            ?.firstOrNull { it.isClickable } ?: return false
        return node.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun saveScreenText() {
        val text = rootInActiveWindow?.let { root ->
            buildString {
                fun appendNode(node: android.view.accessibility.AccessibilityNodeInfo) {
                    node.text?.let { append(it).append(' ') }
                    for (index in 0 until node.childCount) {
                        node.getChild(index)?.let { appendNode(it) }
                    }
                }
                appendNode(root)
            }
        }?.trim()
        if (!text.isNullOrBlank()) {
            preferences().edit().putString(KEY_SCREEN_TEXT, text.take(12000)).apply()
        }
    }

    private fun preferences() = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    companion object {
        var activeService: BasiraAccessibilityService? = null
            private set
        private const val PREFS_NAME = "basira_accessibility"
        private const val KEY_SCREEN_TEXT = "screen_text"

        fun isEnabled(context: Context): Boolean {
            val enabled = Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ) ?: return false
            return enabled.contains(context.packageName)
        }

        fun readScreen(context: Context): String? = context
            .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_SCREEN_TEXT, null)

        fun openSettings(context: Context) {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
