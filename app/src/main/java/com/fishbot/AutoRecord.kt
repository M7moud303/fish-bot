package com.fishbot

import android.content.Context
import android.widget.Toast

/**
 * Recording that starts and stops with capture. Using the phone while capture runs produces an
 * event without hunting for a button, and the event is saved under the account that was active,
 * which is named out loud at the start so it can never be the wrong one by accident.
 */
object AutoRecord {

    fun start(context: Context) {
        if (EventRecorder.active) return
        val service = FishAccessibilityService.instance
        if (service == null || !service.startTapCapture()) {
            SafetyLog.write(context, "recording not started: the service cannot see the screen")
            return
        }
        EventRecorder.start()
        RecordDiag.reset()
        LiveStatus.onRecordingStarted()
        val account = AccountStore.activeLabel(context)
        SafetyLog.write(context, "recording started on $account")
        Toast.makeText(context, "بسجّل على $account", Toast.LENGTH_SHORT).show()
    }

    fun stopAndSave(context: Context) {
        if (!EventRecorder.active) return
        val steps = EventRecorder.stop()
        FishAccessibilityService.instance?.stopTapCapture()
        LiveStatus.onRecordingStopped()
        if (steps.isEmpty()) {
            SafetyLog.write(context, "recording stopped: nothing was captured — ${RecordDiag.summary()}")
            return
        }
        val profile = GameProfiles.current()
        val id = "event-" + System.currentTimeMillis() / 1000
        val number = FlowLoader.load(context, profile).events.size + 1
        val saved = EventRecorder.save(context, profile, id, "حدث $number", steps, 0)
        // An account that was not read with certainty marks its event for review, so nothing it
        // recorded is ever treated as confirmed work.
        if (saved && AccountResolver.lastNote.isNotEmpty()) {
            EventStore.markReview(context, id, "الحساب مش متأكد")
        }
        val account = AccountStore.activeLabel(context)
        SafetyLog.write(
            context,
            if (saved) "event saved: حدث $number on $account" else "event save failed on $account"
        )
        if (saved) Toast.makeText(context, "اتسجل حدث على $account", Toast.LENGTH_SHORT).show()
    }
}
