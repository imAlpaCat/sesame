package io.github.imalpacat.tidepass.core.session

import kotlinx.serialization.Serializable

/**
 * A moment recorded on both clocks. Elapsed time is immune to the user changing the date but resets on
 * reboot; wall time survives reboots but can be changed. [ageAt] uses whichever one is trustworthy.
 */
@Serializable
public data class Stamp(val wallMillis: Long, val elapsedMillis: Long, val bootCount: Int) {
    /** Milliseconds since this stamp, or null when neither clock can answer. */
    public fun ageAt(now: Stamp): Long? = when {
        now.bootCount == bootCount && now.elapsedMillis >= elapsedMillis -> now.elapsedMillis - elapsedMillis
        now.wallMillis >= wallMillis -> now.wallMillis - wallMillis
        else -> null
    }
}

public fun interface Clock {
    public fun now(): Stamp
}

@Serializable
public data class SessionRecord(
    val since: Stamp,
    /** True when we signed in ourselves and therefore know the real start; false when we merely found it online. */
    val exactStart: Boolean
)

public object SessionEstimator {
    public const val VALIDITY_MILLIS: Long = 24 * 60 * 60 * 1000L
    public const val SOON_MILLIS: Long = 60 * 60 * 1000L

    public enum class Estimate { Unknown, Valid, ExpiringSoon, PastDue }

    /** An estimate for display and scheduling only. Whether the network works is always decided by a probe. */
    public fun estimate(record: SessionRecord?, now: Stamp): Estimate {
        val remaining = remainingMillis(record, now) ?: return Estimate.Unknown
        return when {
            remaining <= 0 -> Estimate.PastDue
            remaining <= SOON_MILLIS -> Estimate.ExpiringSoon
            else -> Estimate.Valid
        }
    }

    public fun remainingMillis(record: SessionRecord?, now: Stamp): Long? {
        if (record == null || !record.exactStart) return null
        return record.since.ageAt(now)?.let { VALIDITY_MILLIS - it }
    }
}
