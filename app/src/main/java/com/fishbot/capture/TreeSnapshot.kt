package com.fishbot.capture

import com.fishbot.record.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.view.accessibility.AccessibilityNodeInfo

/**
 * What the accessibility tree offered on the last screen the game was showing. It exists so he can
 * see, in one page, whether the game hands its text to Android or draws it into its own surface.
 *
 * It only reads: nothing here taps, records or keeps a picture. The list is replaced, never grown.
 */
object TreeSnapshot {

    data class Node(val text: String, val bounds: String, val clickable: Boolean, val kind: String)

    @Volatile var packageName: String = ""
        private set
    @Volatile var takenAt: Long = 0L
        private set
    @Volatile var nodes: List<Node> = emptyList()
        private set
    @Volatile var visited: Int = 0
        private set
    @Volatile var clickableCount: Int = 0
        private set

    private const val MAX_NODES = 400
    private const val MAX_DEPTH = 30

    /** One walk of the screen in front. Cheap, bounded, and never recursive past [MAX_DEPTH]. */
    fun capture(service: android.accessibilityservice.AccessibilityService, pkg: String) {
        val root = try {
            service.rootInActiveWindow
        } catch (e: Throwable) {
            null
        } ?: return
        val found = ArrayList<Node>()
        var seen = 0
        var clickable = 0
        try {
            val stack = ArrayDeque<Pair<AccessibilityNodeInfo, Int>>()
            stack.addLast(root to 0)
            while (stack.isNotEmpty() && seen < MAX_NODES) {
                val (node, depth) = stack.removeLast()
                seen++
                val label = buildString {
                    val text = node.text?.toString()?.trim().orEmpty()
                    val desc = node.contentDescription?.toString()?.trim().orEmpty()
                    if (text.isNotEmpty()) append(text)
                    if (desc.isNotEmpty()) {
                        if (isNotEmpty()) append(" · ")
                        append(desc)
                    }
                }
                if (label.isNotEmpty()) {
                    val bounds = android.graphics.Rect()
                    node.getBoundsInScreen(bounds)
                    if (node.isClickable) clickable++
                    found.add(
                        Node(
                            text = label,
                            bounds = "${bounds.left},${bounds.top} ${bounds.width()}×${bounds.height()}",
                            clickable = node.isClickable,
                            kind = node.className?.toString()?.substringAfterLast('.') ?: ""
                        )
                    )
                } else if (node.isClickable) {
                    clickable++
                }
                if (depth < MAX_DEPTH) {
                    for (i in 0 until node.childCount) {
                        val child = try {
                            node.getChild(i)
                        } catch (e: Throwable) {
                            null
                        } ?: continue
                        stack.addLast(child to depth + 1)
                    }
                }
            }
        } catch (e: Throwable) {
            SafetyLog.write(service, "tree walk stopped: ${e.message}")
        } finally {
            runCatching { root.recycle() }
        }
        packageName = pkg
        takenAt = System.currentTimeMillis()
        nodes = found
        visited = seen
        clickableCount = clickable
    }

    /** Lets a test stand in for a screen the game would have shown. */
    internal fun seedForTest(pkg: String, found: List<Node>, at: Long = System.currentTimeMillis()) {
        packageName = pkg
        nodes = found
        takenAt = at
        visited = found.size
        clickableCount = found.count { it.clickable }
    }

    fun clear() {
        packageName = ""
        takenAt = 0L
        nodes = emptyList()
        visited = 0
        clickableCount = 0
    }
}
