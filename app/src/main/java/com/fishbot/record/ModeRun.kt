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

    @Volatile
    var status: String = ""
        private set

    fun request(modeId: String) {
        requested = modeId
        requestedIsRow = false
        status = "مستني التشغيل"
    }

    fun requestRow(rowId: String) {
        requested = rowId
        requestedIsRow = true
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
