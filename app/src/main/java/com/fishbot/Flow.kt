package com.fishbot

import android.content.Context
import org.json.JSONObject

/** What to do when a step's reference image is on screen. */
enum class StepAction { TAP, WAIT, FINISHED }

/** What to do when a step never shows up in time. */
enum class StepFallback { RETRY, SKIP, STOP }

/**
 * One step of an event flow: a reference image to look for, and the action to take when it is
 * found. Everything here comes from the game profile, so the engine never names a game or an event.
 */
data class FlowStep(
    val id: String,
    val image: String?,
    val action: StepAction,
    val timeoutMs: Long,
    val fallback: StepFallback,
    val repeat: Boolean = false,
    val threshold: Double = 0.86
)

/**
 * One known event type: the image that identifies it on the events screen, and the short flow that
 * plays it. An event that is not on screen today is simply not queued.
 */
data class FlowEvent(
    val id: String,
    val name: String,
    val entry: String?,
    val steps: List<FlowStep>
)

/** Every event type the profile knows about. */
data class Flow(val events: List<FlowEvent>) {
    val isEmpty: Boolean get() = events.isEmpty()
}

/**
 * Reads the `events` array out of a game profile: the known event types, each with the image that
 * identifies it and a short ordered list of steps.
 *
 * ```json
 * "events": [
 *   { "id": "event-1", "name": "الحدث", "entry": "games/x/events/event-1.png",
 *     "steps": [
 *       { "image": "games/x/steps/start.png", "action": "tap", "timeoutMs": 15000 },
 *       { "image": "games/x/steps/play.png",  "action": "tap", "repeat": true },
 *       { "image": "games/x/steps/done.png",  "action": "finished", "timeoutMs": 20000 }
 *     ]}
 * ]
 * ```
 */
object FlowLoader {

    fun load(context: Context, profile: GameProfile): Flow {
        val text = try {
            context.assets.open("games/${profile.id}/profile.json").bufferedReader().use { it.readText() }
        } catch (e: Exception) {
            return Flow(emptyList())
        }
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            return Flow(emptyList())
        }
        val array = root.optJSONArray("events") ?: root.optJSONArray("flow") ?: return Flow(emptyList())
        val events = ArrayList<FlowEvent>()
        for (i in 0 until array.length()) {
            val event = array.optJSONObject(i) ?: continue
            val stepsJson = event.optJSONArray("steps") ?: continue
            val steps = ArrayList<FlowStep>()
            for (j in 0 until stepsJson.length()) {
                val step = stepsJson.optJSONObject(j) ?: continue
                val image = step.optString("image").takeIf { it.isNotBlank() }
                // A step whose image is not in the APK is dropped: never guess and never tap blind.
                if (image != null && !exists(context, image)) continue
                val action = when (step.optString("action", "tap").lowercase()) {
                    "wait" -> StepAction.WAIT
                    "finished" -> StepAction.FINISHED
                    else -> StepAction.TAP
                }
                val fallback = when (step.optString("fallback", "retry").lowercase()) {
                    "skip" -> StepFallback.SKIP
                    "stop" -> StepFallback.STOP
                    else -> StepFallback.RETRY
                }
                steps.add(
                    FlowStep(
                        id = step.optString("id", "step-$j"),
                        image = image,
                        action = action,
                        timeoutMs = step.optLong("timeoutMs", 12000L).coerceIn(1000L, 120000L),
                        fallback = fallback,
                        repeat = step.optBoolean("repeat", false),
                        threshold = step.optDouble("threshold", 0.86).coerceIn(0.5, 0.99)
                    )
                )
            }
            if (steps.isEmpty()) continue
            val id = event.optString("id", "event-$i")
            val entry = event.optString("entry").takeIf { it.isNotBlank() && exists(context, it) }
            events.add(FlowEvent(id = id, name = event.optString("name", id), entry = entry, steps = steps))
        }
        return Flow(events)
    }

    private fun exists(context: Context, path: String): Boolean = try {
        context.assets.open(path).close()
        true
    } catch (e: Exception) {
        false
    }
}
