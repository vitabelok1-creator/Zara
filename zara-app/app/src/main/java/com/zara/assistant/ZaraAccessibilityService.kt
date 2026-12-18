package com.zara.assistant

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Bundle
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class ZaraAccessibilityService : AccessibilityService() {
    companion object {
        @Volatile private var current: ZaraAccessibilityService? = null

        fun clickText(text: String): Boolean = current?.clickVisibleText(text) ?: false
        fun typeText(text: String): Boolean = current?.setFocusedText(text) ?: false
        fun scroll(up: Boolean): Boolean = current?.scrollScreen(up) ?: false
        fun globalBack(): Boolean = current?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) ?: false
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        current = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    private fun clickVisibleText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val nodes = try { root.findAccessibilityNodeInfosByText(query) } catch (_: Exception) { emptyList<AccessibilityNodeInfo>() }
        for (node in nodes) {
            var candidate: AccessibilityNodeInfo? = node
            var depth = 0
            while (candidate != null && depth < 6) {
                if (candidate.isClickable && candidate.isEnabled) {
                    if (candidate.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true
                }
                candidate = candidate.parent
                depth++
            }
        }
        return false
    }

    private fun setFocusedText(text: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        if (!focused.isEditable || !focused.isEnabled) return false
        val args = Bundle().apply { putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text) }
        return focused.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
    }

    private fun scrollScreen(up: Boolean): Boolean {
        val metrics = resources.displayMetrics
        val x = metrics.widthPixels / 2f
        val startY = if (up) metrics.heightPixels * 0.35f else metrics.heightPixels * 0.72f
        val endY = if (up) metrics.heightPixels * 0.72f else metrics.heightPixels * 0.35f
        val path = Path().apply { moveTo(x, startY); lineTo(x, endY) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 420))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    override fun onUnbind(intent: android.content.Intent?): Boolean {
        if (current === this) current = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        if (current === this) current = null
        super.onDestroy()
    }
}
