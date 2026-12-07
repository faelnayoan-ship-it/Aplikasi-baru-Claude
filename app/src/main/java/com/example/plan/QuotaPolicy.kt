package com.example.plan

/**
 * Pure decision logic for the FREE quota and PRO status. No Android / Firebase here, so it is unit tested.
 * All inputs are SERVER times (epoch millis) taken from Firestore.
 */
object QuotaPolicy {

    const val WINDOW_MS = PlanRepository.FREE_WINDOW_MS   // 1 hour of protection
    const val CYCLE_MS = PlanRepository.FREE_CYCLE_MS     // 1h use + 5h wait = next start allowed after 6h

    sealed class Decision {
        /** A FREE window is still running (also when the app was restarted or reinstalled). */
        data class InWindow(val remainingMs: Long, val untilNextStartMs: Long) : Decision()
        /** Window used up; must wait [waitMs] for the next one. */
        data class Cooldown(val waitMs: Long) : Decision()
        /** No window yet, or the 6h cycle is over: a new window may start now. */
        object StartNew : Decision()
    }

    fun decide(serverNowMs: Long, lastStartMs: Long?): Decision {
        if (lastStartMs == null) return Decision.StartNew
        val windowEnd = lastStartMs + WINDOW_MS
        val nextStart = lastStartMs + CYCLE_MS
        return when {
            serverNowMs < lastStartMs -> Decision.Cooldown(nextStart - serverNowMs) // clock skew: never grant extra
            serverNowMs < windowEnd -> Decision.InWindow(windowEnd - serverNowMs, nextStart - serverNowMs)
            serverNowMs < nextStart -> Decision.Cooldown(nextStart - serverNowMs)
            else -> Decision.StartNew
        }
    }

    /** PRO only counts while proUntil (written by the owner / backend) is still in the future on the SERVER clock. */
    fun isProActive(plan: String?, proUntilMs: Long?, serverNowMs: Long): Boolean =
        plan == "PRO" && proUntilMs != null && proUntilMs > serverNowMs
}
