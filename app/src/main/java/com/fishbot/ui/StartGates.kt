package com.fishbot.ui

import android.app.Activity
import android.content.Intent
import com.fishbot.R
import com.fishbot.capture.FishAccessibilityService
import com.fishbot.safety.SafetyCheck
import com.fishbot.safety.SafetyGuard

/**
 * The gates every start has to pass, in one place, for every surface that starts one - and the two that
 * only warn, so a page cannot turn one into the other by forgetting it.
 *
 * They lived inside HomeActivity, which was the only page that could ask them - so the events page,
 * which is its own window with its own host, asked none of them: «شغّل المسار» there went straight to
 * the consent prompt, and with accessibility off the run began with no hands. That is the same
 * failure he reported from his phone, reached from the app's newest surface.
 *
 * These are extension functions on Activity rather than a class, because the refusal opens a system
 * screen and speaks in the activity's own strings: every caller is an Activity, and each one keeps
 * its own page's follow-up through the callback.
 */

/**
 * What every start has to pass first, whichever control asked for it: the accessibility service the
 * bot acts through, the notification that is the run's own stop, and safe mode, which only a check that
 * actually passes can clear. Every refusal says why, so no caller can claim a start that did not happen.
 *
 * Two more are checked here and only warned about - the overlay, which costs the bubble rather than the
 * run because the notification carries the stop too, and battery optimisation, which costs the guarantee
 * that the system will not end the run half way. They are warnings because both were walls in front of a
 * run that would have worked.
 *
 * [onFailed] is the page's own reaction to a failed check - home redraws its status, a page with no
 * status passes nothing.
 */
internal fun Activity.startGates(onFailed: () -> Unit = {}): Boolean {
    // Counted once, in the order they run, so a refusal can say how many are still ahead instead
    // of him finding out one press and one trip out of the app at a time. Empty unless two or
    // more are shut, which leaves the ordinary single-gate press exactly as it was.
    // The service gate's two states, read once: the count's name for it and the refusal below have to
    // say the same thing, and a second read of the system's list is a second chance to disagree.
    val serviceUp = FishAccessibilityService.instance != null
    val serviceListed = !serviceUp && com.fishbot.capture.BubbleControl.accessibilityOn(this)
    val ahead = Gates.summary(
        listOf(
            Gates.Gate(Gates.serviceName(serviceUp, serviceListed), !serviceUp),
            // The two warnings count only while they still refuse. Their one press has already been
            // spent in most of the states this line is read in - it is printed by the gate below them -
            // and a count that kept them said «مقفول 3 ... واحدة واحدة» about gates the next press
            // walks straight past. The button was taught the same lesson in 0859e50; this is the line.
            Gates.Gate(
                "الظهور فوق التطبيقات",
                Gates.warnCounts(!android.provider.Settings.canDrawOverlays(this), overlayWarned())
            ),
            Gates.Gate("الإشعارات", !runNotificationOn()),
            Gates.Gate(
                "توفير الطاقة",
                Gates.warnCounts(!ignoresBatteryOptimizations(), batteryAttempted())
            )
        )
    )
    // Walked, not written out: the order is Gates.START_GATE_ORDER, and a gate that refuses returns from here.
    // The bodies below are the same sentences and the same side effects they always were - what moved is where
    // the order lives, because it has been wrong twice and a comment did not stop it.
    for (gate in Gates.START_GATE_ORDER) {
        when (gate) {
            Gates.StartGate.SERVICE -> {
            if (!serviceUp) {
                // Two states wear the same refusal. «مقفولة» is the service switched off, and the row in
                // متقدم says so. The other is the service listed as on in the system settings while the
                // app has no connection to it - the process was killed and has not come back, which is
                // what an OEM battery saver does to an accessibility service. The row then says «مفتوحة
                // — البوت بيقرأ الشاشة» and this gate said «مش مفعّلة», which is a page contradicting
                // itself and a fix that cannot be found.
                //
                // The line said where to go and left him to get there: the overlay gate already opens
                // its own system screen on the same press, so this one does too. One press, the screen
                // that fixes it, and a sentence that matches the state he is actually in.
                val listed = serviceListed
                Say.refuse(
                    this,
                    ahead + (if (listed) Gates.SERVICE_LISTED_LINE
                    else getString(R.string.msg_a11y_off))
                    // Nothing is appended here. The diagnostic line for this state is this sentence itself, and
                    // the page's own line (Diagnosis.blocked) covers the faults a start cannot fix - so a second
                    // sentence under this one could only say the same thing in other words, which it did.
                )
                askForAccessibility()
                return false
            }
            }
            Gates.StartGate.OVERLAY_WARNING -> {
            // The bubble is one of two stop controls, and the other one does not need this permission: the
            // run's own notification carries an ACTION_STOP, and the session cannot start at all without
            // notifications (the gate below). So a missing overlay costs him the thumb control, not the run -
            // it is a warning now, and it says which control he is missing. Gating it put a wall in front of a
            // run that would have worked, which is the wall he keeps meeting.
            // The warning's own key, not the one askForOverlayPermission reads: marking that one first made
            // its guarded-install branch always true, so this press opened the restricted-settings dialog
            // instead of the system page the button promises - on every downloaded build, which is how every
            // build reaches him.
            when (Gates.warnRoute(!android.provider.Settings.canDrawOverlays(this), overlayWarned())) {
                // The press opens the system's overlay page, and the caller starts the capture consent the
                // moment this returns true: two system screens fired back to back fight over the front, and if
                // the settings page wins the consent prompt never appears. So the first press refuses and
                // opens the page.
                Gates.WarnRoute.OPEN -> {
                    Say.show(
                        this,
                        "الظهور فوق التطبيقات مش مفعّل، الفقاعة مش هتظهر، والإيقاف هيفضل من الإشعار. " +
                            "البداية اتأجلت دوسة واحدة: دوس بدء تاني لما ترجع، فعّلتها أو سبتها."
                    )
                    noteOverlayWarned()
                    askForOverlayPermission()
                    return false
                }
                // The second press is the one the sentence promised: the run starts, and the line names the
                // control he is missing instead of opening the same page again. Notifications are a hard gate
                // further down, so the stop control is still on this path.
                Gates.WarnRoute.RUN ->
                    Say.show(this, "الفقاعة مش هتظهر، والإيقاف من الإشعار")
                null -> Unit
            }
            }
            Gates.StartGate.NOTIFICATIONS -> {
            // The session's own notification is the run's stop control, and the lines that say a save
            // did not land arrive through the shade. He asked for this to be gated at the start rather
            // than warned about on a page: a run he cannot see or stop is not one worth starting.
            // Which screen answers this is not the same answer every time. Android 13+ draws the
            // POST_NOTIFICATIONS dialog twice and then stops drawing it: from the third ask on,
            // requestPermissions returns «denied» without showing anything at all. This gate asked on every
            // press, so a fresh install that had already been refused once - the launch ask spends the first
            // one - met a sentence naming a fault and a press that opened no screen: a start he could not
            // make, and nothing on the page that could make it. Past the ask, the app's own notification page
            // is the only place the switch lives, so that is where the press goes, and the sentence says
            // which screen opened instead of leaving him to find it.
            when (Gates.notifyRoute(
                android.os.Build.VERSION.SDK_INT, notificationsGranted(), runNotificationOn(), notificationsAsked()
            )) {
                Gates.NotifyRoute.ASK -> {
                    markNotificationsAsked()
                    Say.refuse(
                        this,
                        ahead + "الإشعارات مقفولة — وافق على السؤال اللي فتح، وبعدها دوس بدء تاني"
                    )
                    runCatching {
                        requestPermissions(
                            arrayOf(android.Manifest.permission.POST_NOTIFICATIONS),
                            HomeActivity.REQUEST_NOTIFICATIONS
                        )
                    }
                    return false
                }
                Gates.NotifyRoute.SETTINGS -> {
                    val opened = openNotificationSettings()
                    // What opened, not only that something did. ACTION_APP_NOTIFICATION_SETTINGS is not
                    // answered by every ROM, and the fallback lands on the settings list: a sentence that
                    // called that «صفحة إشعارات التطبيق» sent him looking for a page he was not on.
                    val where = when (opened) {
                        NotifyScreen.APP -> "فتحت صفحة إشعارات التطبيق"
                        NotifyScreen.ROOT -> "فتحت الإعدادات — إشعارات ← " + runCatching {
                            packageManager.getApplicationLabel(applicationInfo).toString()
                        }.getOrDefault(packageName)
                        NotifyScreen.NONE -> ""
                    }
                    val line = if (opened != NotifyScreen.NONE) {
                        // Two different switches, and the sentence names the one that is actually shut: the
                        // app's notifications, or the capture channel on its own.
                        if (captureChannelBlocked()) {
                            // The channel's name from the resource the service creates it with, so the word in
                            // this sentence is the word in his settings list and the two cannot drift.
                            "قناة " + getString(R.string.notice_channel) +
                                " مقفولة لوحدها — " + where + "، فعّلها وارجع دوس بدء"
                        } else {
                            where + "، فعّلها وارجع دوس بدء"
                        }
                    } else {
                        // No page opened, so the sentence is the page: the name it is under is the one the
                        // Apps list shows, read from the package manager, never written here.
                        "مقدرتش أفتح الصفحة — إعدادات النظام ← الإشعارات ← " + runCatching {
                            packageManager.getApplicationLabel(applicationInfo).toString()
                        }.getOrDefault(packageName)
                    }
                    Say.refuse(this, ahead + "الإشعارات مقفولة — " + line)
                    return false
                }
                null -> {}
            }
            // The check runs on every press, not only while safe mode is on.
            //
            // It used to sit inside `if (SafetyGuard.safeMode(this))`, so with safe mode off nothing looked here at all
            // and the service's own check (CaptureService.onStartCommand) was the first one to read the phone - after the
            // session had already started, where a failure closes the tap gate and stops the service with nothing on the
            // page. He pressed ابدأ and watched nothing happen: a refusal with no sentence, reached from the one press the
            // service gate cannot refuse. The service keeps its check as the last line of defence; with this gate in
            // front of it, it is never the thing he meets.
            }
            Gates.StartGate.SAFETY -> {
            val inSafeMode = SafetyGuard.safeMode(this)
            // In safe mode the live check runs: a stored pass for this build is not the reading that clears it, and the
            // state that armed safe mode is exactly the state a stored pass was measured before. Everywhere else the
            // stored pass is enough, which is the same rule the service applies with its own ensure.
            val safety = if (inSafeMode) {
                SafetyCheck.run(this, SafetyCheck.buildTag(this))
            } else {
                SafetyCheck.ensure(this)
            }
            if (!safety.passed) {
                // Why it was refused, in front of him and not only in the log: a refusal with no reason reads as the app
                // being broken. The run is refused, not the app: his pages stay open, the log can be shared, and the
                // sentence names the assertion that failed and says what to send. A gate that closed the app on a
                // failure would take away the one file that says what went wrong.
                Say.refuse(
                    this,
                    SafetyCheck.refusalLine(
                        if (inSafeMode) SafetyGuard.safeSentence(this) else "",
                        safety.failures,
                        // The build as well, the same three facts the service's own refusal carries: this is the sentence he
                        // actually reads and screenshots - the press on ابدأ - and the build it happened on is the one thing
                        // a sentence read on a phone cannot be asked for later.
                        SafetyCheck.buildTag(this)
                    )
                )
                onFailed()
                return false
            }
            // Safe mode is cleared only by a check that actually passes, never by a tap alone - and only where it was on:
            // exitSafeMode records that this stint was left by a passing check, so calling it on an ordinary press would
            // write that fact for a stint that never happened and stop safe mode arming on this install.
            if (inSafeMode) SafetyGuard.exitSafeMode(this)
            }
            Gates.StartGate.PAUSED -> {
            // A capture he paused by hand gives a run no frame at all: it dies five seconds later on the dead man, with a
            // sentence about the camera, on a state this app set itself. The switch that undoes it is on home, so the press is
            // refused with the sentence that names it - here, after every gate that refuses on its own account and before the
            // two warnings that let the press through. Asked earlier it hid the screen the button promised: with notifications
            // off the button said «الدوسة بتفتح مكانها» and the press refused without opening it, and with safe mode on the
            // button promised the safety check while the press refused before it - so the one press that clears safe mode was
            // the one this refused.
            //
            // And not in the start button: a paused capture is a running one (CaptureService.pause refuses otherwise), so the
            // button's first branch is «إيقاف» and a pause gate there can never be drawn.
            Gates.pausedStartLine(com.fishbot.capture.CaptureService.paused)?.let { line ->
                Say.refuse(this, line)
                return false
            }
            }
            Gates.StartGate.BATTERY_WARNING -> {
            // Battery optimisation is durability, not capability: the run starts and plays, and what he
            // loses is the guarantee that the system will not stop it half way. It is a warning now, and the
            // sentence says what actually happens - a run the phone ended is recorded as a cut run with its
            // last activity, so it is no longer a mystery either. The row in متقدم carries the state, and the
            // press that fixes it is still one press away.
            when (Gates.warnRoute(!ignoresBatteryOptimizations(), batteryAttempted())) {
                Gates.WarnRoute.OPEN -> {
                    Say.show(this, "توفير الطاقة ممكن يقطع التشغيل في نصه. " + askIgnoreBattery())
                    noteBatteryAttempt()
                    // Same shape as the overlay: askIgnoreBattery opens a system screen, and returning true here
                    // would put the capture consent on top of it.
                    return false
                }
                // Durability, not capability: the run plays, and what he loses is the guarantee that the phone
                // will not end it half way.
                Gates.WarnRoute.RUN ->
                    Say.show(this, "توفير الطاقة شغال — ممكن يقطع التشغيل في نصه")
                null -> Unit
            }
            }
        }
    }
    return true
}

internal fun Activity.notificationsGranted(): Boolean =
    android.os.Build.VERSION.SDK_INT < 33 ||
        checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED

/**
 * Whether this app has already spent its POST_NOTIFICATIONS ask.
 *
 * The launch ask in HomeActivity writes the same key, so a dialog answered there counts here: the
 * system's own rule is two dialogs and never a third, and the gate has to know which of the two it
 * is on before it decides where a press goes.
 */
internal fun Activity.notificationsAsked(): Boolean =
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE)
        .getBoolean(HomeActivity.KEY_NOTIF_ASKED, false)

internal fun Activity.markNotificationsAsked() {
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE)
        .edit().putBoolean(HomeActivity.KEY_NOTIF_ASKED, true).apply()
}

/**
 * Whether the capture channel itself is switched off.
 *
 * Android 8+ has two switches here: the app's notifications and this channel. A channel at
 * IMPORTANCE_NONE leaves areNotificationsEnabled() true while every notify is dropped, which is the
 * run with no stop button the service refuses - one system dialog too late. A channel that does not
 * exist yet is not a blocked one: the service creates it on its first start, and a gate that refused
 * on its absence would refuse the very first run.
 */
internal fun Activity.captureChannelBlocked(): Boolean = try {
    getSystemService(android.app.NotificationManager::class.java)
        ?.getNotificationChannel(SafetyCheck.CAPTURE_CHANNEL)
        ?.importance == android.app.NotificationManager.IMPORTANCE_NONE
} catch (_: Throwable) {
    false
}

/**
 * The gate's question, and the same two the service asks before it posts the stop button.
 *
 * It asked only the app-level switch, so a blocked capture channel passed every gate, the capture
 * consent was answered, and CaptureService then refused and stopped itself: a start that cost a system
 * dialog and produced nothing, with the refusal in a place he was not looking at.
 */
internal fun Activity.runNotificationOn(): Boolean =
    SafetyCheck.runNotificationOn(notificationsOn(), captureChannelBlocked())

/** Whether the app may post notifications, the same rule the settings row reads. */
internal fun Activity.notificationsOn(): Boolean = try {
    val nm = getSystemService(android.app.NotificationManager::class.java)
    nm?.areNotificationsEnabled() ?: false
} catch (_: Throwable) {
    false
}

/**
 * The app's own notification page: once the system's dialog is spent, the switch lives here and
 * nowhere else.
 *
 * Returns which screen opened - the app's own notification page, the settings list it fell back to,
 * or nothing - so the sentence that follows names the page he is actually looking at instead of
 * claiming one that never came up.
 */
internal enum class NotifyScreen { APP, ROOT, NONE }

internal fun Activity.openNotificationSettings(): NotifyScreen {
    val direct = runCatching {
        startActivity(
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName)
        )
    }.isSuccess
    if (direct) return NotifyScreen.APP
    // The fallback is the system settings list, which is one step further from the switch but still a
    // page he can use - and a different page, which is why the caller is told which one opened.
    return if (runCatching { startActivity(Intent(android.provider.Settings.ACTION_SETTINGS)) }.isSuccess)
        NotifyScreen.ROOT else NotifyScreen.NONE
}

/**
 * A system screen, opened in one tap, with a sentence saying which one actually opened.
 *
 * The direct screen is the one he needs - this app's own permission page, not the list of every
 * app on the phone, which is where he got lost. An OEM that does not answer it gets the app's
 * detail page instead, and the word he reads names the one he is looking at, so a page that is
 * not the one he expected is still a page he can use.
 */
internal fun Activity.openSystemScreen(primary: Intent, said: String): String {
    if (runCatching { startActivity(primary) }.isSuccess) return said
    val details = Intent(
        android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        android.net.Uri.parse("package:$packageName")
    )
    return if (runCatching { startActivity(details) }.isSuccess) {
        "الشاشة المباشرة مش موجودة عندك — فتحت صفحة التطبيق: الأذونات ← الظهور فوق التطبيقات"
    } else {
        "مقدرتش أفتح الإعدادات — افتحها من إعدادات النظام: التطبيقات ← " +
            runCatching { packageManager.getApplicationLabel(applicationInfo).toString() }
                .getOrDefault(packageName) + " ← الأذونات"
    }
}

/**
 * Whether the system has been told to leave this app alone in the background.
 *
 * Unknown answers false, which is the cautious side and the honest one: this decides whether the page
 * says the app's durability is settled, and a read that threw is not evidence that it is. False means
 * the battery gate offers its one press and the row in متقدم says the guarantee is not there - an
 * invitation, not an accusation, and it is what the app would say to someone who never set it. It used
 * to answer true, which turned "could not ask" into "the system has been told", and the one thing the
 * page exists to warn about was the one thing it then stayed quiet about.
 */
internal fun Activity.ignoresBatteryOptimizations(): Boolean = try {
    // A null PowerManager is the same answer as a throw: this function could not ask, so the app does
    // not claim the system has been told to leave it alone. Only the catch was changed when this rule
    // was written, and the null branch beside it kept the old answer - so a device whose PowerManager
    // does not resolve still read as exempt, the row in متقدم said «النظام سايب البوت يشتغل» about a
    // system nobody had asked, and the battery gate said nothing about a run the phone can end half way.
    getSystemService(android.os.PowerManager::class.java)
        ?.isIgnoringBatteryOptimizations(packageName) ?: false
} catch (_: Throwable) {
    false
}

/**
 * The screen that lets the app keep running, in one tap, with a sentence naming the one that
 * actually opened.
 *
 * The direct request is what he needs - it asks about this app, not about a list of every app on
 * the phone. It throws on a build that has not declared the request permission, so the list is
 * the fallback, and the third sentence is the honest one when neither opens.
 */
internal fun Activity.askIgnoreBattery(): String {
    val direct = Intent(
        android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
        android.net.Uri.parse("package:$packageName")
    )
    if (runCatching { startActivity(direct) }.isSuccess) {
        return "فتحت صفحة توفير الطاقة — دوس «مش محسّن» وارجع"
    }
    val list = Intent(android.provider.Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
    return if (runCatching { startActivity(list) }.isSuccess) {
        // The name the Apps list shows, read from the package manager like the two dialogs above: a hardcoded name on
        // the one screen where he has to find this app by eye in a list of every app on the phone is the rule those
        // two state, broken in the place it matters most.
        "فتحت قائمة توفير الطاقة — دور على " + runCatching {
            packageManager.getApplicationLabel(applicationInfo).toString()
        }.getOrDefault(packageName) + " واختار «مش محسّن»"
    } else {
        "مقدرتش أفتح توفير الطاقة — من إعدادات النظام: البطارية ← توفير الطاقة"
    }
}

/**
 * The accessibility screen, with the one step Android 13+ puts in front of it.
 *
 * The step is real, but this comment used to claim it fires for him, and it does not. Android
 * greys a service out under «Downloaded apps» for an app installed from a downloaded APK, and
 * that is not how this build reaches him: he installs over adb, and adb does not set the
 * restricted app-op. So [com.fishbot.capture.BubbleControl.guardedInstall] answers false on his
 * phone, the dialog below never opens, and the silent [BubbleControl.askFor] path is the correct
 * one - the system screen, with nothing in front of it. The dialog stays for a phone that really
 * is guarded: the unlock there is «السماح بالإعدادات المقيدة» in the app's own page, and it only
 * appears after the restricted-setting message has been seen once.
 *
 * Do not make the false branch open the dialog to "be safe": on his phone it would put a
 * three-step unlock in front of a screen that needs no unlock.
 */
internal fun Activity.askForAccessibility() {
    if (!com.fishbot.capture.BubbleControl.guardedInstall(this)) {
        com.fishbot.capture.BubbleControl.askFor(
            this, com.fishbot.capture.BubbleControl.State.NEEDS_ACCESSIBILITY
        )
        return
    }
    // The name the Apps list shows, read from the package manager. It is BOT_303, not Fish Bot, and a hardcoded name
    // here sent him looking for an entry that does not exist. Read, never written: the label is his phone's.
    val label = runCatching {
        packageManager.getApplicationLabel(applicationInfo).toString()
    }.getOrDefault(packageName)
    android.app.AlertDialog.Builder(this)
        .setTitle("الخدمة مقفولة على النسخة دي")
        .setMessage(
            "أندرويد بيمنع خدمة Accessibility لتطبيق متحمّل من بره. الترتيب اللي بيفتحها:\n" +
                "1. من إعدادات إمكانية الوصول (Accessibility) دوس اسم الخدمة — تلاقيها تحت «التطبيقات التي تم تنزيلها» في آخر القائمة — واقفل رسالة «السماح بالإعدادات المقيدة».\n" +
                "2. إعدادات ← التطبيقات ← $label ← الثلاث نقط ← «السماح بالإعدادات المقيدة».\n" +
                "3. اكتب بصمة أو رمز الجهاز، وارجع شغّل الخدمة.\n" +
                "ولو مفيش ثلاث نقط عندك، الجهاز مش مفعّل الحماية دي — شغّلها على طول."
        )
        // Step 1 first. The app-info item this dialog's step 2 names does not exist until the
        // restricted-setting message has been seen once, so a button that goes straight there lands
        // him on a page without the item the dialog promised - and the second press was identical to
        // the first. The first press opens the Accessibility screen and says what to do there; the
        // app page is offered once he has been sent to that screen.
        .setPositiveButton(
            if (accessibilityUnlockSent()) "افتح صفحة التطبيق" else "افتح إعدادات إمكانية الوصول"
        ) { _, _ ->
            if (accessibilityUnlockSent()) {
                openAppInfo()
            } else {
                noteUnlockSent()
                runCatching {
                    startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_ACCESSIBILITY_SETTINGS)
                    )
                }
            }
        }
        .setNegativeButton("تمام", null)
        .show()
}

/** The same unlock in front of «الظهور فوق التطبيقات»: some Android 15 ROMs guard it too. */
internal fun Activity.askForOverlay() {
    if (!com.fishbot.capture.BubbleControl.guardedInstall(this)) {
        com.fishbot.capture.BubbleControl.askFor(
            this, com.fishbot.capture.BubbleControl.State.NEEDS_OVERLAY
        )
        return
    }
    noteOverlayAttempt()
    // The dialog has been seen: the next press opens the page again instead of repeating it. Without this the second
    // press took this branch for ever - the dialog only offers app info, and the page that grants the overlay was
    // never opened again, so the way out of the guarded install was a dialog that repeated.
    noteOverlayUnlockSent()
    // The name the Apps list shows, read the same way the accessibility dialog reads it. It is BOT_303,
    // not Fish Bot: a hardcoded name here sent him looking for an entry that is not on his phone.
    val label = runCatching {
        packageManager.getApplicationLabel(applicationInfo).toString()
    }.getOrDefault(packageName)
    android.app.AlertDialog.Builder(this)
        .setTitle("الصلاحية مقفولة على النسخة دي")
        .setMessage(
            "لو «الظهور فوق التطبيقات» باين مقفول ومش بيتفتح:\n" +
                "إعدادات ← التطبيقات ← $label ← الثلاث نقط ← «السماح بالإعدادات المقيدة»، " +
                "وبعدين فعّل الصلاحية."
        )
        .setPositiveButton("افتح صفحة التطبيق") { _, _ -> openAppInfo() }
        .setNegativeButton("تمام", null)
        .show()
}

/**
 * The overlay permission, and the unlock only when the first attempt already failed.
 *
 * Most ROMs do not guard this one, so the first press goes straight to the page that flips it -
 * a dialog about restricted settings in front of a switch that works is friction for nothing. If
 * he comes back still without it and the build is a downloaded APK, the block is the likely
 * reason and the second press names the unlock instead.
 */
internal fun Activity.askForOverlayPermission() {
    val page = Intent(
        android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
        android.net.Uri.parse("package:$packageName")
    )
    if (!android.provider.Settings.canDrawOverlays(this) &&
        com.fishbot.capture.BubbleControl.guardedInstall(this) && overlayAttempted() && !overlayUnlockSent()
    ) {
        askForOverlay()
        return
    }
    // Both flags on the press that really opens the page. The first is this permission's own "sent and
    // came back without it"; the second is what the start button and the gate read to agree about
    // whether that page has already been opened. Stamping only the first left the two disagreeing: he
    // turned the overlay on from the card, got the page and came back without granting, and the button
    // still promised «الدوسة بتفتحه» while the press took its guarded-install branch and showed the
    // restricted-settings dialog instead of opening anything.
    if (!android.provider.Settings.canDrawOverlays(this)) {
        noteOverlayAttempt()
        noteOverlayWarned()
    }
    val said = openSystemScreen(page, "فتحت صفحة الظهور فوق التطبيقات — فعّلها وارجع")
    android.widget.Toast.makeText(this, said, android.widget.Toast.LENGTH_LONG).show()
}

/** The app's own page, where the three dots and the restricted-settings switch live. */
internal fun Activity.openAppInfo() {
    runCatching {
        startActivity(
            Intent(
                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                android.net.Uri.parse("package:$packageName")
            )
        )
    }
}

/**
 * He has been sent to the Accessibility screen for the unlock.
 *
 * The system does not let an app read whether the restricted setting was allowed, but «still off
 * after an attempt» is its signature, and that is what the row says on his return instead of
 * repeating «مقفولة» as if nothing had happened. It is also what decides which screen the unlock
 * dialog's button offers next: the app page only once this first step has been taken.
 */
internal fun Activity.noteUnlockSent() {
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE).edit().putBoolean(HomeActivity.KEY_UNLOCK_SENT, true).apply()
}

/** The same «sent and still blocked» signature, kept apart from the accessibility one. */
internal fun Activity.noteOverlayAttempt() {
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE).edit().putBoolean(HomeActivity.KEY_OVERLAY_SENT, true).apply()
}

/** The warning's own one-press flag: spent when the press opens the system page, nothing else. */
internal fun Activity.noteOverlayWarned() {
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE)
        .edit().putBoolean(KEY_OVERLAY_WARNED, true).apply()
}

internal fun Activity.overlayWarned(): Boolean =
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE)
        .getBoolean(KEY_OVERLAY_WARNED, false)

private const val KEY_OVERLAY_WARNED = "overlay_warned"

/** The battery warning's own one-press flag, the same shape as the overlay's. */
internal fun Activity.noteBatteryAttempt() {
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE)
        .edit().putBoolean(KEY_BATTERY_SENT, true).apply()
}

internal fun Activity.batteryAttempted(): Boolean =
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE)
        .getBoolean(KEY_BATTERY_SENT, false)

private const val KEY_BATTERY_SENT = "battery_warn_sent"

internal fun Activity.accessibilityUnlockSent(): Boolean =
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE)
        .getBoolean(HomeActivity.KEY_UNLOCK_SENT, false)

internal fun Activity.overlayAttempted(): Boolean =
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE).getBoolean(HomeActivity.KEY_OVERLAY_SENT, false)

/** Whether the restricted-settings dialog has been shown for the overlay: once seen, the press opens the page. */
internal fun Activity.noteOverlayUnlockSent() {
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE)
        .edit().putBoolean(KEY_OVERLAY_UNLOCK, true).apply()
}

internal fun Activity.overlayUnlockSent(): Boolean =
    getSharedPreferences("fishbot", android.content.Context.MODE_PRIVATE)
        .getBoolean(KEY_OVERLAY_UNLOCK, false)

private const val KEY_OVERLAY_UNLOCK = "overlay_unlock_sent"
