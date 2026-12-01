package com.aira.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/** Phone ko haath ki tarah chalane wali service: app kholna, tap, type, scroll. */
class AiraAccessibility : AccessibilityService() {
    companion object { var instance: AiraAccessibility? = null }

    override fun onServiceConnected() { instance = this }
    override fun onUnbind(intent: Intent?): Boolean { instance = null; return super.onUnbind(intent) }
    override fun onAccessibilityEvent(e: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    fun openApp(name: String): String {
        val pm = packageManager
        val apps = pm.queryIntentActivities(
            Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0
        )
        val m = apps.firstOrNull { it.loadLabel(pm).toString().contains(name, true) }
            ?: return "App nahi mili: $name"
        val i = pm.getLaunchIntentForPackage(m.activityInfo.packageName) ?: return "App khul nahi saki"
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        startActivity(i)
        return "${m.loadLabel(pm)} khul gayi"
    }

    fun readScreen(): String {
        val out = ArrayList<String>()
        fun walk(n: AccessibilityNodeInfo?) {
            if (n == null || out.size >= 60) return
            val t = (n.text ?: n.contentDescription)?.toString()
            if (!t.isNullOrBlank()) {
                val tag = if (n.isEditable) " [textbox]" else if (n.isClickable) " [button]" else ""
                out.add(t.take(60) + tag)
            }
            for (i in 0 until n.childCount) walk(n.getChild(i))
        }
        walk(rootInActiveWindow)
        return if (out.isEmpty()) "Screen par kuch nahi mila" else out.joinToString("\n")
    }

    fun tapText(t: String): String {
        val root = rootInActiveWindow ?: return "Screen nahi mili"
        var n: AccessibilityNodeInfo? = root.findAccessibilityNodeInfosByText(t).firstOrNull()
            ?: return "'$t' screen par nahi mila"
        while (n != null && !n.isClickable) n = n.parent
        return if (n?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) "'$t' dab gaya" else "Tap nahi hua"
    }

    fun typeText(t: String, submit: Boolean): String {
        val root = rootInActiveWindow ?: return "Screen nahi mili"
        val n = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: findEditable(root)
            ?: return "Koi text box nahi mila"
        n.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
        val args = Bundle().apply {
            putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, t)
        }
        if (!n.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return "Type nahi hua"
        if (submit && android.os.Build.VERSION.SDK_INT >= 30)
            n.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
        return "Likh diya"
    }

    private fun findEditable(n: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
        if (n == null) return null
        if (n.isEditable) return n
        for (i in 0 until n.childCount) findEditable(n.getChild(i))?.let { return it }
        return null
    }

    fun scroll(dir: String): String {
        val d = resources.displayMetrics
        val w = d.widthPixels.toFloat(); val h = d.heightPixels.toFloat()
        val p = Path()
        when (dir) {
            "up" -> { p.moveTo(w / 2, h * 0.25f); p.lineTo(w / 2, h * 0.75f) }
            "left" -> { p.moveTo(w * 0.8f, h / 2); p.lineTo(w * 0.2f, h / 2) }
            "right" -> { p.moveTo(w * 0.2f, h / 2); p.lineTo(w * 0.8f, h / 2) }
            else -> { p.moveTo(w / 2, h * 0.75f); p.lineTo(w / 2, h * 0.25f) }
        }
        dispatchGesture(
            GestureDescription.Builder()
                .addStroke(GestureDescription.StrokeDescription(p, 0, 220)).build(), null, null
        )
        return "Scroll $dir ho gaya"
    }

    /** Screen ke kisi bhi hisse par tap (percent me), double=true to like jaisa double tap. */
    fun tapAt(xPct: Double, yPct: Double, double: Boolean): String {
        val d = resources.displayMetrics
        val x = (d.widthPixels * xPct / 100).toFloat()
        val y = (d.heightPixels * yPct / 100).toFloat()
        val g = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 0, 50))
        if (double) g.addStroke(GestureDescription.StrokeDescription(Path().apply { moveTo(x, y) }, 160, 50))
        dispatchGesture(g.build(), null, null)
        return if (double) "Double tap ho gaya" else "Tap ho gaya"
    }

    fun system(name: String): String {
        val id = when (name) {
            "back" -> GLOBAL_ACTION_BACK
            "home" -> GLOBAL_ACTION_HOME
            "recents" -> GLOBAL_ACTION_RECENTS
            "notifications" -> GLOBAL_ACTION_NOTIFICATIONS
            "quick_settings" -> GLOBAL_ACTION_QUICK_SETTINGS
            "screenshot" -> GLOBAL_ACTION_TAKE_SCREENSHOT
            "lock" -> GLOBAL_ACTION_LOCK_SCREEN
            else -> return "Ye system action nahi: $name"
        }
        return if (performGlobalAction(id)) "$name ho gaya" else "$name nahi ho saka"
    }
}
