package io.github.imalpacat.tidepass.core.flow

import io.github.imalpacat.tidepass.core.state.Problem

/**
 * What has to happen after a run so that the next captive Wi-Fi is not missed.
 *
 * The system's network watch fires once, and at once if a captive Wi-Fi is already there. So it can only be
 * set again when the network is open or gone. Otherwise [delayMillis] brings us back to look again.
 *
 * What counts is the system's opinion, [flaggedCaptive], not ours: the two disagree for a while after every
 * sign-in, and for good on networks that let only some checks through.
 */
public data class NextCheck(val watch: Boolean, val delayMillis: Long?) {
    public companion object {
        public const val RETRY_MILLIS: Long = 15 * 60_000L
        private const val GRACE_MILLIS = 30_000L

        /** Delay until just after the session should end, or null when that is unknown or already past. */
        public fun whenSessionEnds(sessionRemainingMillis: Long?): Long? = sessionRemainingMillis?.takeIf { it > 0 }?.plus(GRACE_MILLIS)

        public fun after(outcome: Outcome, sessionRemainingMillis: Long?, flaggedCaptive: Boolean): NextCheck {
            val next = after(outcome, sessionRemainingMillis)
            return if (next.watch && flaggedCaptive) NextCheck(watch = false, delayMillis = RETRY_MILLIS) else next
        }

        private fun after(outcome: Outcome, sessionRemainingMillis: Long?): NextCheck = when (outcome) {
            Outcome.SignedIn, Outcome.AlreadyOnline ->
                NextCheck(watch = true, delayMillis = whenSessionEnds(sessionRemainingMillis))

            Outcome.NetworkLost, Outcome.OtherNetwork, Outcome.Stopped(Problem.NoTargetNetwork) -> NextCheck(watch = true, delayMillis = null)

            // Never costs a message by itself: RequestPolicy decides about those.
            is Outcome.Stopped, is Outcome.NeedsApproval, Outcome.Busy -> NextCheck(watch = false, delayMillis = RETRY_MILLIS)
        }
    }
}
