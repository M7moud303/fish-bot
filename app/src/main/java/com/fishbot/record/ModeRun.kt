package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

/**
 * A request from the page to take him into one mode. The capture service owns the run itself; this
 * only carries which mode was asked for, and what it is doing right now.
 */
object ModeRun {

    @Volatile
    private var requested: String? = null

    @Volatile
    private var requestedIsRow = false

    @Volatile
    var running: String? = null
        private set

    /**
     * He pressed play. A row's mark, a mode on the tree page and the banner are all him saying "run
     * this", so the session they start is not a monitor run however «مراقبة فقط» is set: a monitor
     * run presses nothing, which is the opposite of what he asked for. The automatic path keeps his
     * default untouched.
     */
    @Volatile
    var handStarted: Boolean = false
        private set

    @Volatile
    var status: String = ""
        private set

    fun request(modeId: String) {
        requested = modeId
        requestedIsRow = false
        handStarted = true
        status = "مستني التشغيل"
    }

    fun requestRow(rowId: String) {
        requested = rowId
        requestedIsRow = true
        handStarted = true
        status = "مستني التشغيل"
    }

    fun isRow(): Boolean = requestedIsRow

    fun take(): String? {
        val id = requested
        requested = null
        running = id
        return id
    }

    fun pending(): String? = requested

    fun report(status: String) {
        this.status = status
    }

    fun finish() {
        requested = null
        running = null
        status = ""
    }

    fun cancel() {
        requested = null
        running = null
        status = "اتلغى"
    }
}
