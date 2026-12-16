package com.codex.appgoodwords.ui.screen

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthWindowTest {
    private val minute = 60_000L

    @Test fun nothingIsTrustedBeforeTheFirstAuthentication() {
        val w = AuthWindow(3 * minute)
        assertFalse(w.isValid(10 * minute))
        w.touch(10 * minute)
        assertFalse("a touch must not open a window that was never authenticated", w.isValid(10 * minute))
    }

    @Test fun anAuthenticationLastsUntilTheIdleLimit() {
        val w = AuthWindow(3 * minute)
        w.authenticated(10 * minute)
        assertTrue(w.isValid(10 * minute))
        assertTrue(w.isValid(13 * minute - 1))
        assertFalse(w.isValid(13 * minute))
    }

    @Test fun touchesKeepItOpenWhileInUse() {
        val w = AuthWindow(3 * minute)
        w.authenticated(0L)
        var now = 0L
        repeat(10) { now += 2 * minute; w.touch(now) }
        assertTrue("20 minutes of use with a touch every 2 minutes stays open", w.isValid(now + 2 * minute))
        assertFalse(w.isValid(now + 3 * minute))
    }

    @Test fun aTouchAfterTheLimitDoesNotRevive() {
        val w = AuthWindow(3 * minute)
        w.authenticated(minute)
        w.touch(5 * minute)
        assertFalse(w.isValid(5 * minute))
        w.authenticated(6 * minute)
        assertTrue(w.isValid(6 * minute))
    }

    @Test fun clearAndAClockGoingBackwardsBothClose() {
        val w = AuthWindow(3 * minute)
        w.authenticated(10 * minute)
        assertFalse("elapsed time never goes back; if it does, ask again", w.isValid(9 * minute))
        w.clear()
        assertFalse(w.isValid(10 * minute))
    }
}
