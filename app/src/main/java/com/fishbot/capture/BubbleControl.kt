package com.fishbot.capture

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings

/**
 * The bubble switch, in one place.
 *
 * It used to live inside the settings page, which made that page the owner of a service's
 * lifecycle. The home screen has the same switch now, and two copies of "is the overlay allowed"
 * is exactly how one of them ends up flipping a switch that does nothing. The rule is unchanged
 * from where it was written: the bubble needs the accessibility service and the overlay permission
 * before it can be on, and asking for it while either is missing asks for the missing one instead
 * of pretending it turned on.
 */
object BubbleControl {

    /**
     * Why the bubble last refused to come up, in one line, or empty when it did.
     *
     * The service wrote its refusal to the log file and stopped: the switch went back to off with
     * nothing said, which is the state he reported as «الفقاعة مش بتظهر». The line is kept here so
     * the press that failed can say it, and cleared the moment a bubble really starts.
     */
    @Volatile
    var lastRefusal: String = ""
        private set

    fun noteRefusal(line: String) {
        lastRefusal = line
    }

    fun clearRefusal() {
        lastRefusal = ""
    }

    /**
     * Whether this build arrived as a downloaded or copied APK, which is how every build reaches him.
     *
     * Android 13+ greys out the accessibility service for an app installed from a file or a download,
     * lists it under «Downloaded apps», and says the setting is unavailable. The app-op that holds the
     * real answer needs MANAGE_APPOPS to read and AOSP made it unreadable on purpose, so the install
     * source is the honest inference: a throw, an unknown source or an older system counts as not
     * guarded, because a wrong «guarded» sends him to a dialog he does not need.
     */
    fun guardedInstall(context: Context): Boolean {
        return try {
            if (android.os.Build.VERSION.SDK_INT < 33) false
            else {
                val info = context.packageManager.getInstallSourceInfo(context.packageName)
                if (android.os.Build.VERSION.SDK_INT >= 34) {
                    info.packageSource == android.content.pm.PackageInstaller.PACKAGE_SOURCE_LOCAL_FILE ||
                        info.packageSource == android.content.pm.PackageInstaller.PACKAGE_SOURCE_DOWNLOADED_FILE
                } else {
                    // getPackageSource() and the two constants above are API 34. On 33 the same question
                    // is answered by there being no installer at all: a store or a package manager
                    // always leaves one behind, a copied or downloaded file does not.
                    info.installingPackageName == null && info.initiatingPackageName == null
                }
            }
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * What a press did, or what it needs first. The caller decides how to say it.
     *
     * [ON_AND_OVERLAY] is a press that came on and had to turn the app's own «فوق التطبيقات» switch on
     * with it. It is a separate value because the page has to say it: a switch that comes on beside the
     * one he pressed, in silence, is the app changing something he did not ask for.
     */
    enum class State { ON, ON_AND_OVERLAY, OFF, NEEDS_ACCESSIBILITY, NEEDS_OVERLAY }

    private fun prefs(context: Context) =
        context.getSharedPreferences(BubbleService.PREFS, Context.MODE_PRIVATE)

    /**
     * «فوق التطبيقات» as a real switch: whether the app may draw over other apps at all.
     *
     * The permission and the choice are two different things, and he asked for the second one. Off
     * means the app draws no overlay even when the permission is granted - the bubble included,
     * since the bubble is an overlay. The stop control stays in the capture notification, so a run
     * is never unstoppable.
     */
    fun overlayOn(context: Context): Boolean {
        val p = prefs(context)
        return overlayFrom(
            present = p.contains(BubbleService.KEY_OVERLAY_ON),
            value = p.getBoolean(BubbleService.KEY_OVERLAY_ON, true),
            chosen = p.getBoolean(KEY_OVERLAY_CHOSEN, false)
        )
    }

    /**
     * The overlay switch's read, as one pure decision.
     *
     * The same rule as the bubble's own switch, and for the same reason: the fallback is ON, so a value
     * that went missing - a kill between his press and the background write, or a restore from a backup
     * taken before he turned it off - put the app back over other apps with the switch reading ON and
     * nobody having touched it. A device that has never stored either keeps today's behaviour.
     */
    fun overlayFrom(present: Boolean, value: Boolean, chosen: Boolean): Boolean = when {
        present -> value
        chosen -> false
        else -> true
    }

    /** Stores the choice. Returns false when it was asked to turn on and the permission is missing. */
    fun setOverlay(context: Context, want: Boolean): Boolean {
        if (!want) {
            prefs(context).edit()
                .putBoolean(BubbleService.KEY_OVERLAY_ON, false)
                .putBoolean(KEY_OVERLAY_CHOSEN, true)
                .commit()
            runCatching { context.stopService(Intent(context, BubbleService::class.java)) }
            return true
        }
        if (!Settings.canDrawOverlays(context)) return false
        prefs(context).edit()
            .putBoolean(BubbleService.KEY_OVERLAY_ON, true)
            .putBoolean(KEY_OVERLAY_CHOSEN, true)
            .commit()
        if (wantedStored(context)) {
            runCatching { context.startService(Intent(context, BubbleService::class.java)) }
        }
        return true
    }

    /** The saved choice, and only when the app can actually honour it. */
    fun isOn(context: Context): Boolean = wantedStored(context) && canRun(context)

    /**
     * Whether the bubble is actually on his screen: the switch is on and nothing is refusing it.
     *
     * `isOn` answers about the switch and the three gates, and the system can still refuse the bubble's
     * own window or its notification after all of them - the state `missing` names. A sentence that told
     * him to stop the teach from the bubble was then naming a control that was not there, which is the
     * one thing these sentences exist to avoid. One question, asked here, so four call sites cannot
     * answer it four ways.
     *
     * The service itself is the last of those gates and the one nothing was asking: the switch, the
     * permission and the overlay can all be in place while the bubble's own service is gone - the system
     * reclaims it, and the app writes «bubble: the accessibility service it was added to is gone» into the
     * log rather than into [lastRefusal], which is what `missing` reads. So the teach's own sentence named
     * the bubble as where he stops a teach that had no bubble to stop it. Asked here, the answer is no,
     * and the sentence falls back to the capture notification - which exists for the whole of every
     * session, bubble or no bubble.
     */
    fun onScreen(context: Context): Boolean =
        isOn(context) && missing(context) == null && BubbleService.instance != null

    /** Whether he has the bubble switched on, whatever the gates say about it right now. */
    fun isWanted(context: Context): Boolean = wantedStored(context)

    /**
     * The switch as he left it, and only that.
     *
     * The fallback is ON, so a value that went missing read as a bubble over his game that nothing
     * asked for: the service stays alive while the switch is off, and a kill before the background
     * write lands loses his off. The marker is written beside the value, and a device that has one
     * without a value reads OFF - the same rule the other three switches follow.
     */
    fun wantedStored(context: Context): Boolean {
        val p = prefs(context)
        if (p.contains(BubbleService.KEY_BUBBLE_ON)) return p.getBoolean(BubbleService.KEY_BUBBLE_ON, true)
        return !p.getBoolean(KEY_BUBBLE_CHOSEN, false)
    }

    /** Written beside the value the first time he touches the switch. See [wantedStored]. */
    private const val KEY_BUBBLE_CHOSEN = "bubble_on.chosen"

    /** Written beside the overlay value the first time he touches its switch. See [overlayFrom]. */
    private const val KEY_OVERLAY_CHOSEN = "overlay_on.chosen"

    /**
     * Which gate is shut for the bubble, in the words the cell shows, or null when none is.
     *
     * The switch went back off on its own with nothing beside it saying why, and the permission it needed
     * was the one thing he could not guess. This is that sentence, and it names the gate by the name the
     * system screen uses.
     */
    fun missing(context: Context): String? = when {
        // The name the rest of the app uses. This row renders under the bubble switch on home, and it
        // carried the older name for the same setting while every other line used this one - two names
        // for one thing, and this is the row he reads when the switch went back off by itself.
        !accessibilityOn(context) -> "محتاج خدمة Accessibility"
        !Settings.canDrawOverlays(context) -> "محتاج إذن الظهور فوق التطبيقات"
        !overlayOn(context) -> "الظهور فوق التطبيقات مقفول"
        // The switch and every permission in place and the service still not reachable: the system
        // lists it as on and the app cannot talk to it. Gates has a sentence for this state and the
        // diagnosis page said nothing was wrong with it.
        FishAccessibilityService.instance == null ->
            "الخدمة مفتوحة بس مش واصلة — اقفلها وافتحها من إعداداتها"
        // All three gates can be open and the bubble still never appears: the system can refuse the
        // service's own foreground notification, and that refusal used to be a line in a log file.
        // The service writes it here when it happens and clears it when a bubble really comes up.
        lastRefusal.isNotEmpty() -> lastRefusal
        else -> null
    }

    /**
     * Starts the bubble for a session that is now running, when he has it switched on and both
     * gates are open.
     *
     * The bubble is the stop and pause control he uses over the game, and it is a service of its own.
     * Nothing started it when a capture session started, so the only session that ever had a bubble
     * was the one right after he flipped the switch: the capture service stops the bubble when a
     * session ends, and the next session began with no control on the screen. He had to come back to
     * the app and toggle the switch twice to get it again.
     *
     * Returns false when the bubble is off, or when a gate is shut - in which case nothing is started
     * and the capture notification is still his stop control.
     */
    fun startForSession(context: Context): Boolean {
        if (!isOn(context)) return false
        return runCatching {
            context.startService(Intent(context, BubbleService::class.java))
        }.isSuccess
    }

    fun canRun(context: Context): Boolean =
        accessibilityOn(context) && Settings.canDrawOverlays(context) && overlayOn(context)

    /**
     * What a press that wants the bubble on does, decided from the three gates alone.
     *
     * Pure, so the order is testable without a phone: the accessibility service first, then the
     * system's overlay permission, then the app's own «فوق التطبيقات» switch. The last of the three is
     * not a permission and has no system screen: it is this app's own switch, and the only page that
     * can change it is the one he is pressing on.
     */
    fun wantedFor(accessibility: Boolean, overlayPermission: Boolean, overlayChoice: Boolean): State = when {
        !accessibility -> State.NEEDS_ACCESSIBILITY
        !overlayPermission -> State.NEEDS_OVERLAY
        !overlayChoice -> State.ON_AND_OVERLAY
        else -> State.ON
    }

    /**
     * Turns the bubble on or off. Off is always honoured. On is honoured when the gates are open, and
     * the one gate that is the app's own switch is turned on with it rather than refused.
     */
    fun set(context: Context, want: Boolean): State {
        if (!want) {
            // A refusal describes a bubble that was being started. Off is not that state, and a line
            // left over under a switch that is off names a failure that is no longer happening.
            clearRefusal()
            // commit, and the marker beside it: the fallback is ON, so a lost write is a bubble back
            // over his game.
            prefs(context).edit()
                .putBoolean(BubbleService.KEY_BUBBLE_ON, false)
                .putBoolean(KEY_BUBBLE_CHOSEN, true)
                .commit()
            runCatching { context.stopService(Intent(context, BubbleService::class.java)) }
            return State.OFF
        }
        // A refused attempt does not erase his choice: it says which gate is shut and leaves the stored
        // value alone. Clearing it meant a switch that had to be turned on again after he fixed the
        // permission - and until he did, nothing on the page said why it went back off.
        val wanted = wantedFor(
            accessibilityOn(context), Settings.canDrawOverlays(context), overlayOn(context)
        )
        if (wanted == State.NEEDS_ACCESSIBILITY || wanted == State.NEEDS_OVERLAY) return wanted
        // «فوق التطبيقات» was the only thing left shut, and this press asked for the bubble - which is
        // an overlay. It used to be refused like the other two, so the press opened the system's overlay
        // page for a permission that was already granted, where nothing on the phone could change
        // anything: the bubble could not be turned back on from its own cell at all, and no line said
        // why. The switch is turned on here, with the bubble, and the returned state is what the page
        // says out loud.
        if (wanted == State.ON_AND_OVERLAY) {
            prefs(context).edit()
                .putBoolean(BubbleService.KEY_OVERLAY_ON, true)
                .putBoolean(KEY_OVERLAY_CHOSEN, true)
                .commit()
        }
        prefs(context).edit()
            .putBoolean(BubbleService.KEY_BUBBLE_ON, true)
            .putBoolean(KEY_BUBBLE_CHOSEN, true)
            .commit()
        runCatching { context.startService(Intent(context, BubbleService::class.java)) }
        return wanted
    }

    /** The system screen for the gate that is shut. */
    fun askFor(context: Context, state: State): Boolean = when (state) {
        State.NEEDS_OVERLAY -> runCatching {
            context.startActivity(
                Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrElse { false }
        State.NEEDS_ACCESSIBILITY -> runCatching {
            context.startActivity(
                Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            true
        }.getOrElse { false }
        else -> false
    }

    /**
     * One rule for "is the service on": it is connected now, or the system's list names it - in
     * either the flat or the short form, because Android writes both - compared as component names,
     * not as two strings this builds itself.
     */
    fun accessibilityOn(context: Context): Boolean {
        if (FishAccessibilityService.isConnected || FishAccessibilityService.instance != null) return true
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        return enabled.split(':').any { names(context, it) }
    }

    /**
     * Whether one entry of the system's enabled-services list names this app's service.
     *
     * Compared as component names, because that is what the setting holds and what the system itself
     * compares: most phones write `ComponentName.flattenToString()` («pkg/full.class») and some write
     * the short form («pkg/.rest.of.class»). The short form keeps the sub-package, and the string this
     * used to build was «pkg/.FishAccessibilityService» - the simple name, which no phone writes. So
     * the second half of the check could never match, and on a phone that stores the short form the
     * app called a service that was on «مقفولة» while the row that opens it read «مفتوحة»: the page
     * contradicting itself, one layer down.
     */
    fun names(context: Context, entry: String): Boolean {
        val name = entry.trim()
        if (name.isEmpty()) return false
        val mine = android.content.ComponentName(context, FishAccessibilityService::class.java)
        return android.content.ComponentName.unflattenFromString(name) == mine
    }
}
