package com.example.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaPolicyTest {
    private val min = 60_000L
    private val hour = 60 * min
    private val t0 = 1_700_000_000_000L

    @Test fun newUserMayStartFreeWindow() {
        assertEquals(QuotaPolicy.Decision.StartNew, QuotaPolicy.decide(t0, null))
    }

    @Test fun insideFirstHourKeepsRunningAndReportsRemaining() {
        val d = QuotaPolicy.decide(t0 + 59 * min, t0) as QuotaPolicy.Decision.InWindow
        assertEquals(1 * min, d.remainingMs)
        assertEquals(6 * hour - 59 * min, d.untilNextStartMs)
    }

    @Test fun afterOneHourWaitStartsAndLasts5Hours() {
        val d = QuotaPolicy.decide(t0 + hour, t0) as QuotaPolicy.Decision.Cooldown
        assertEquals(5 * hour, d.waitMs)
    }

    @Test fun lastMinuteOfWaitIsStillBlocked() {
        val d = QuotaPolicy.decide(t0 + 6 * hour - min, t0) as QuotaPolicy.Decision.Cooldown
        assertEquals(min, d.waitMs)
    }

    @Test fun quotaReturnsAfterSixHours() {
        assertEquals(QuotaPolicy.Decision.StartNew, QuotaPolicy.decide(t0 + 6 * hour, t0))
        assertEquals(QuotaPolicy.Decision.StartNew, QuotaPolicy.decide(t0 + 30 * hour, t0))
    }

    @Test fun serverClockBeforeLastStartNeverGrantsExtraQuota() {
        assertTrue(QuotaPolicy.decide(t0 - hour, t0) is QuotaPolicy.Decision.Cooldown)
    }

    @Test fun proActiveOnlyWhileProUntilIsInTheFuture() {
        assertTrue(QuotaPolicy.isProActive("PRO", t0 + hour, t0))
        assertFalse(QuotaPolicy.isProActive("PRO", t0 - 1, t0))   // expired -> back to FREE
        assertFalse(QuotaPolicy.isProActive("PRO", t0, t0))
    }

    @Test fun proNeedsBothPlanFieldAndExpiry() {
        assertFalse(QuotaPolicy.isProActive("FREE", t0 + hour, t0))
        assertFalse(QuotaPolicy.isProActive("PRO", null, t0))
        assertFalse(QuotaPolicy.isProActive(null, t0 + hour, t0))
    }
}
