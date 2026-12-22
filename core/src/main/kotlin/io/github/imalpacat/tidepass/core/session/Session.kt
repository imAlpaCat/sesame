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

/** When we last signed in. How long that lasts is up to the network, so nothing here predicts an end. */
@Serializable
public data class SessionRecord(
    val since: Stamp,
    /** True when we signed in ourselves and therefore know the real start; false when we merely found it online. */
    val exactStart: Boolean
)
