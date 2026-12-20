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
        fun goHome(): Boolean = current?.performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME) ?: false
        fun hasVisibleText(text: String): Boolean = current?.containsVisibleText(text) ?: false
        fun clickFirstVideoResult(): Boolean = current?.clickFirstVideo() ?: false
        fun pressEnter(): Boolean = current?.pressImeEnter() ?: false
        fun screenSummary(): String = current?.readVisibleScreen().orEmpty()
        fun activePackageName(): String = current?.readActivePackageName().orEmpty()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        current = this
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}

    override fun onInterrupt() {}

    /**
     * Returns a small, privacy-conscious description of the current screen for local AI planning.
     * Editable fields and password nodes are excluded so typed secrets are never copied into the prompt.
     */
    private fun readActivePackageName(): String = rootInActiveWindow?.packageName?.toString().orEmpty()

    private fun readVisibleScreen(): String {
        val root = rootInActiveWindow ?: return ""
        val app = root.packageName?.toString()?.take(100).orEmpty()
        val labels = linkedSetOf<String>()
        fun collect(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 12 || labels.size >= 45) return
            if (node.isVisibleToUser && !node.isPassword && !node.isEditable) {
                val label = (node.text?.toString() ?: node.contentDescription?.toString())
                    ?.trim()?.take(120).orEmpty()
                if (label.isNotBlank()) {
                    labels.add((if (node.isClickable) "[нажимаемый элемент] " else "- ") + label)
                }
            }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let { collect(it, depth + 1) }
                if (labels.size >= 45) break
            }
        }
        collect(root, 0)
        return buildString {
            if (app.isNotBlank()) append("Текущее приложение: ").append(app).append('\n')
            append(labels.joinToString("\n").take(1800))
        }
    }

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

    private fun containsVisibleText(query: String): Boolean {
        val root = rootInActiveWindow ?: return false
        val nodes = try { root.findAccessibilityNodeInfosByText(query) }
            catch (_: Exception) { emptyList<AccessibilityNodeInfo>() }
        return nodes.any { it.isVisibleToUser }
    }

    private fun clickFirstVideo(): Boolean {
        val root = rootInActiveWindow ?: return false
        val excluded = setOf(
            "home", "shorts", "subscriptions", "library", "search", "главная",
            "подписки", "вы", "назад", "поиск", "история", "скачанные"
        )
        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val maxClickableArea = screenWidth.toLong() * screenHeight.toLong() * 3L / 4L
        data class VideoCandidate(val clickable: AccessibilityNodeInfo, val top: Int, val area: Long)
        val candidates = mutableListOf<VideoCandidate>()

        fun collect(node: AccessibilityNodeInfo, depth: Int) {
            if (depth > 12 || candidates.size >= 80) return
            if (node.isVisibleToUser && !node.isPassword && !node.isEditable) {
                val label = (node.text?.toString()
                    ?: node.contentDescription?.toString()).orEmpty().trim()
                val normalized = label.lowercase()
                val looksLikeTitle = label.length >= 12 &&
                    normalized !in excluded &&
                    normalized !in setOf("реклама", "прямой эфир", "live", "воспроизвести")

                if (looksLikeTitle) {
                    var clickable: AccessibilityNodeInfo? = node
                    var parentDepth = 0
                    while (clickable != null && parentDepth < 6) {
                        if (clickable.isVisibleToUser && clickable.isClickable && clickable.isEnabled) {
                            val bounds = android.graphics.Rect()
                            clickable.getBoundsInScreen(bounds)
                            val width = bounds.width().coerceAtLeast(0)
                            val height = bounds.height().coerceAtLeast(0)
                            val area = width.toLong() * height.toLong()
                            // Ignore full-screen containers and tiny controls; the target should
                            // be a real result card or its title/thumb, not the page itself.
                            if (bounds.top > 120 && width > 0 && height > 0 &&
                                area in 1L..maxClickableArea) {
                                candidates.add(VideoCandidate(clickable, bounds.top, area))
                            }
                            break
                        }
                        clickable = clickable.parent
                        parentDepth++
                    }
                }
            }
            for (i in 0 until node.childCount) {
                node.getChild(i)?.let { collect(it, depth + 1) }
                if (candidates.size >= 80) break
            }
        }

        collect(root, 0)
        val first = candidates.minWithOrNull(
            compareBy<VideoCandidate> { it.top }.thenBy { it.area }
        ) ?: return false
        return first.clickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
    }

    private fun pressImeEnter(): Boolean {
        val root = rootInActiveWindow ?: return false
        val focused = root.findFocus(AccessibilityNodeInfo.FOCUS_INPUT) ?: return false
        return focused.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)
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
