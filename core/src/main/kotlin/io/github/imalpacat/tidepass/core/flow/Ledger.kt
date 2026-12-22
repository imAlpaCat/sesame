package io.github.imalpacat.tidepass.core.flow

import io.github.imalpacat.tidepass.core.session.SessionRecord
import io.github.imalpacat.tidepass.core.session.Stamp
import kotlinx.serialization.Serializable

/** Facts that must survive process death so a restart can never cause a second SMS. */
@Serializable
public data class Ledger(
    val session: SessionRecord? = null,
    val codeRequests: List<CodeRequest> = emptyList(),
    /** The latest request whose code has not been used yet. */
    val pendingRequest: Stamp? = null,
    /** True from a request until the network is seen working. */
    val unresolved: Boolean = false
)

@Serializable
public data class CodeRequest(val at: Stamp, val automatic: Boolean)

public interface LedgerStore {
    public suspend fun read(): Ledger
    public suspend fun update(transform: (Ledger) -> Ledger)
}

/** Decides whether another SMS may be requested. */
public object RequestPolicy {
    /** The portal itself enforces 60 s between messages. */
    public const val MIN_INTERVAL_MILLIS: Long = 60_000L
    public const val CODE_VALID_MILLIS: Long = 10 * 60_000L
    public const val AUTOMATIC_INTERVAL_MILLIS: Long = 15 * 60_000L

    /**
     * After a message that did not lead to a working connection, sending more on our own is unlikely to help:
     * most often the system withholds the texts from us. Until then only the user may ask again.
     */
    public const val AUTOMATIC_INTERVAL_AFTER_FAILURE_MILLIS: Long = 6 * 60 * 60_000L
    public const val AUTOMATIC_PER_DAY: Int = 10
    private const val DAY_MILLIS = 24 * 60 * 60_000L

    public sealed interface Decision {
        public data object Allowed : Decision

        /** A message is already on its way; wait for that one. */
        public data object UsePending : Decision
        public data class Wait(val millis: Long) : Decision
    }

    public fun decide(ledger: Ledger, now: Stamp, automatic: Boolean): Decision {
        val pendingAge = ledger.pendingRequest?.ageAt(now)
        // Someone who taps "sign in" again after a minute wants a new message; an automatic run does not.
        val reuseWindow = if (automatic) CODE_VALID_MILLIS else MIN_INTERVAL_MILLIS
        if (pendingAge != null && pendingAge < reuseWindow) return Decision.UsePending

        // A stamp from the future (clock set back, then a reboot) counts as "just now" for automatic runs.
        // It must not lock the user out, and their next request clears it.
        val ages = ledger.codeRequests.mapNotNull { r -> (r.at.ageAt(now) ?: 0L.takeIf { automatic })?.let { it to r.automatic } }
        val latest = ages.minOfOrNull { it.first }
        val interval = when {
            !automatic -> MIN_INTERVAL_MILLIS
            ledger.unresolved -> AUTOMATIC_INTERVAL_AFTER_FAILURE_MILLIS
            else -> AUTOMATIC_INTERVAL_MILLIS
        }
        if (latest != null && latest < interval) return Decision.Wait(interval - latest)

        val today = ages.filter { it.second && it.first < DAY_MILLIS }.map { it.first }
        if (automatic && today.size >= AUTOMATIC_PER_DAY) return Decision.Wait(DAY_MILLIS - today.max())
        return Decision.Allowed
    }

    public fun recordRequest(ledger: Ledger, now: Stamp, automatic: Boolean): Ledger = ledger.copy(
        codeRequests = (ledger.codeRequests.filter { it.at.ageAt(now) != null } + CodeRequest(now, automatic)).takeLast(12),
        pendingRequest = now,
        unresolved = true
    )
}
