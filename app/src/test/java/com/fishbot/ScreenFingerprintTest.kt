package com.fishbot

import com.fishbot.record.ScreenFingerprint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The keys, against the labels his own tree page showed. The point of the test is the third case:
 * the same event with a different step count has to keep the same key.
 */
class ScreenFingerprintTest {

    private val eventsScreen = listOf(
        "اللي البوت شايفه",
        "مسار 85 متعلم",
        "العناصر",
        "الحساب",
        "الاحداث",
        "حدث 1",
        "3 خطوات",
        "الصيد بالرمح تحت الماء",
        "حدث 2",
        "4 خطوات",
        "الصيد بالرمح في البحر المفتوح",
        "حدث 3",
        "1 خطوات",
        "الصيد العادي"
    )

    @Test
    fun theEventKeyIsTheNameAndNotTheCount() {
        assertEquals("الصيد بالرمح في البحر المفتوح", ScreenFingerprint.eventKey(eventsScreen))
    }

    @Test
    fun theSameEventWithFewerStepsKeepsItsKey() {
        val later = eventsScreen.map { if (it == "4 خطوات") "2 خطوات" else it }
        assertEquals(ScreenFingerprint.eventKey(eventsScreen), ScreenFingerprint.eventKey(later))
    }

    @Test
    fun theOrdinalIsReadButNeverUsedAsTheKey() {
        assertEquals(1, ScreenFingerprint.eventOrdinal(eventsScreen))
        assertEquals("الصيد بالرمح في البحر المفتوح", ScreenFingerprint.eventKey(eventsScreen))
    }

    @Test
    fun aCountAndAHeaderAreNeverAnIdentity() {
        assertNull(ScreenFingerprint.eventKey(listOf("الاحداث", "3 خطوات", "حدث 2")))
    }

    @Test
    fun theAccountIsTheNameAfterTheAccountHeader() {
        assertEquals("مسار #", ScreenFingerprint.accountKey(listOf("العناصر", "الحساب", "مسار 85", "الاحداث")))
    }

    @Test
    fun theEventKeyDoesNotDependOnTheAccount() {
        // Same event seen on two accounts: one shared event, two runs.
        val onFirst = listOf("الحساب", "مسار 85") + eventsScreen
        val onSecond = listOf("الحساب", "مسار 86") + eventsScreen
        assertEquals(ScreenFingerprint.eventKey(onFirst), ScreenFingerprint.eventKey(onSecond))
        assertEquals("مسار #", ScreenFingerprint.accountKey(onSecond))
    }

    @Test
    fun oneWordTypedTwoWaysIsOneKey() {
        assertEquals(ScreenFingerprint.normalise("الصيد بالرمح تحت الماء"),
            ScreenFingerprint.normalise("الصيد بالرمح تحت الماء"))
        assertEquals(ScreenFingerprint.normalise("أحمد"), ScreenFingerprint.normalise("احمد"))
    }
}
