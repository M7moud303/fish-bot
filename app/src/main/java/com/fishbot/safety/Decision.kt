package com.fishbot.safety

import com.fishbot.capture.*
import com.fishbot.record.*
import com.fishbot.store.*
import com.fishbot.ui.*

/** Where a value the decision layer uses came from. */
enum class ValueSource { READ_FROM_SCREEN, DEFAULT }

/** A value plus its provenance, so the UI can label anything that is still a guess. */
data class Input<T>(val value: T, val source: ValueSource) {
    val isDefault: Boolean get() = source == ValueSource.DEFAULT
}

/**
 * What the on-screen reader publishes at runtime: gear levels, the catch limit, the items that are
 * actually available and the current depth. Until the reader lands every field stays empty and the
 * decision layer falls back to the user-editable defaults in config.json.
 */
data class ScreenReadings(
    val gearLevels: Map<String, Int> = emptyMap(),
    val catchLimit: Int? = null,
    val availableItems: List<String> = emptyList(),
    val depthMeters: Int? = null,
    val readAt: Long = 0L
) {
    val isEmpty: Boolean
        get() = gearLevels.isEmpty() && catchLimit == null &&
            availableItems.isEmpty() && depthMeters == null
}

/**
 * Holds the newest reading. The reader writes it, the decision layer only reads it, so landing the
 * reader later changes no other code: it publishes here and every gate picks the value up.
 */
object ScreenReader {
    @Volatile
    var readings: ScreenReadings = ScreenReadings()
        private set

    fun publish(next: ScreenReadings) {
        readings = next
    }

    fun clear() {
        readings = ScreenReadings()
    }
}

/** Everything the decision layer needs, each value carrying where it came from. */
data class DecisionInputs(
    val catchLimit: Input<Int>,
    val maxDepth: Input<Int>,
    val seats: Input<Int>,
    val matchThreshold: Input<Double>,
    val gearLevels: Input<Map<String, Int>>
) {
    /** True when at least one value came from the screen instead of a stored default. */
    val usesRuntimeValues: Boolean
        get() = !catchLimit.isDefault || !maxDepth.isDefault || !seats.isDefault ||
            !matchThreshold.isDefault || !gearLevels.isDefault
}

/**
 * The decision layer. It never hard-codes a number: every value arrives through [DecisionInputs],
 * which prefers a runtime reading and falls back to the stored default the user can edit.
 */
object Decision {

    /** Runtime readings win; anything the reader has not produced yet falls back to config. */
    fun inputs(config: BotConfig, readings: ScreenReadings = ScreenReader.readings): DecisionInputs =
        DecisionInputs(
            catchLimit = readings.catchLimit
                ?.let { Input(it, ValueSource.READ_FROM_SCREEN) }
                ?: Input(config.catchLimit, ValueSource.DEFAULT),
            maxDepth = Input(config.maxDepth, ValueSource.DEFAULT),
            seats = Input(config.seats, ValueSource.DEFAULT),
            matchThreshold = Input(config.matchThreshold, ValueSource.DEFAULT),
            gearLevels = if (readings.gearLevels.isEmpty()) {
                Input(emptyMap(), ValueSource.DEFAULT)
            } else {
                Input(readings.gearLevels, ValueSource.READ_FROM_SCREEN)
            }
        )

    /** The one gate the capture loop asks before it lets the bot fish. */
    fun catchAllowed(inputs: DecisionInputs, caughtThisSession: Int): Boolean {
        val limit = inputs.catchLimit.value
        // A limit that is not a real limit is not permission to catch for ever: a nonsense value
        // closes the gate instead of opening it, and the caller stops the run and says why.
        if (limit !in BotConfig.MIN_CATCH_LIMIT..BotConfig.MAX_CATCH_LIMIT) return false
        return caughtThisSession < limit
    }
}
