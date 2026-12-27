package com.fishbot.capture

import java.util.concurrent.CopyOnWriteArrayList

/**
 * Which app is in front, as the accessibility service sees it.
 *
 * The bubble needs this in both directions: it gets out of the way over the app's own pages and
 * comes back the moment he leaves them. A window-state change is reported for every app switch,
 * including one made from the recents screen, so the two directions are the same signal.
 *
 * Nothing here touches the screen: it is a package name and a list of listeners.
 */
object ForegroundApp {

    @Volatile
    var current: String = ""
        private set

    private val listeners = CopyOnWriteArrayList<(String) -> Unit>()

    /** Test seam: no report at all, which is the state a phone starts in. */
    fun clearForTest() {
        current = ""
    }

    fun set(packageName: String) {
        if (packageName.isEmpty() || packageName == current) return
        current = packageName
        for (listener in listeners) {
            runCatching { listener(packageName) }
        }
    }

    /** Registers and immediately reports the current value, so a late listener is never out of date. */
    fun addListener(listener: (String) -> Unit) {
        listeners.add(listener)
        runCatching { listener(current) }
    }

    fun removeListener(listener: (String) -> Unit) {
        listeners.remove(listener)
    }
}
