package com.fishbot.record

import com.fishbot.capture.*
import com.fishbot.safety.*
import com.fishbot.store.*
import com.fishbot.ui.*

import android.content.Context
import android.content.SharedPreferences

/**
 * Capture statistics that outlive the process: the numbers of the last session and the best
 * numbers ever, kept in SharedPreferences so closing the app never resets them.
 *
 * A session starts when a projection is granted and ends on pause or on stop. Counters are fed
 * by the capture loop; a session that caught nothing still counts as a session.
 */
object SessionStats {

    private const val PREFS = "fishbot_stats"

    private const val K_LAST_FISH = "last_fish"
    private const val K_LAST_STARS = "last_stars"
    private const val K_LAST_DEPTH = "last_depth"
    private const val K_BEST_FISH = "best_fish"
    private const val K_BEST_STARS = "best_stars"
    private const val K_BEST_DEPTH = "best_depth"
    private const val K_SESSIONS = "sessions"

    /** One column of the stats table. */
    data class Numbers(val fish: Int = 0, val stars: Int = 0, val depth: Int = 0)

    private var prefs: SharedPreferences? = null

    /** Counters of the session running right now; committed by [endSession]. */
    @Volatile private var liveFish = 0
    @Volatile private var liveStars = 0
    @Volatile private var liveDepth = 0
    @Volatile private var inSession = false

    private fun prefs(context: Context): SharedPreferences {
        val cached = prefs
        if (cached != null) return cached
        val p = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = p
        return p
    }

    /** Called when a projection is granted: a new session begins. */
    @Synchronized
    fun beginSession(context: Context) {
        liveFish = 0
        liveStars = 0
        liveDepth = 0
        inSession = true
        val p = prefs(context)
        p.edit().putInt(K_SESSIONS, p.getInt(K_SESSIONS, 0) + 1).apply()
    }

    /**
     * Fish caught in the session running right now. The catch limit is checked against this, so
     * the bot stops fishing on its own count instead of a number read off the screen.
     */
    @Synchronized
    fun liveCatches(): Int = if (inSession) liveFish else 0

    /** Stars collected in the session running right now. */
    @Synchronized
    fun liveStarCount(): Int = if (inSession) liveStars else 0

    /** Records one caught fish. Harmless when no session is running. */
    @Synchronized
    fun recordCatch(stars: Int, depth: Int) {
        if (!inSession) return
        liveFish++
        liveStars += if (stars > 0) stars else 0
        if (depth > liveDepth) liveDepth = depth
    }

    /** Records the deepest point reached so far in the session. */
    @Synchronized
    fun recordDepth(depth: Int) {
        if (!inSession) return
        if (depth > liveDepth) liveDepth = depth
    }

    /** Called on pause: the numbers so far become the "last session" column, the run continues. */
    @Synchronized
    fun commit(context: Context) {
        if (!inSession) return
        val p = prefs(context)
        val e = p.edit()
        e.putInt(K_LAST_FISH, liveFish)
        e.putInt(K_LAST_STARS, liveStars)
        e.putInt(K_LAST_DEPTH, liveDepth)
        if (liveFish > p.getInt(K_BEST_FISH, 0)) e.putInt(K_BEST_FISH, liveFish)
        if (liveStars > p.getInt(K_BEST_STARS, 0)) e.putInt(K_BEST_STARS, liveStars)
        if (liveDepth > p.getInt(K_BEST_DEPTH, 0)) e.putInt(K_BEST_DEPTH, liveDepth)
        e.apply()
    }

    /** Called when capture stops for good: commit what the session reached and close it. */
    @Synchronized
    fun endSession(context: Context) {
        commit(context)
        inSession = false
    }

    fun last(context: Context): Numbers {
        val p = prefs(context)
        return Numbers(p.getInt(K_LAST_FISH, 0), p.getInt(K_LAST_STARS, 0), p.getInt(K_LAST_DEPTH, 0))
    }

    fun best(context: Context): Numbers {
        val p = prefs(context)
        return Numbers(p.getInt(K_BEST_FISH, 0), p.getInt(K_BEST_STARS, 0), p.getInt(K_BEST_DEPTH, 0))
    }

    /** How many capture sessions have ever been started on this phone. */
    fun sessions(context: Context): Int = prefs(context).getInt(K_SESSIONS, 0)
}
