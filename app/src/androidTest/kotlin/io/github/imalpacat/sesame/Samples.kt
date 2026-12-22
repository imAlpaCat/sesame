package io.github.imalpacat.sesame

import io.github.imalpacat.sesame.core.portal.PortalTrust
import io.github.imalpacat.sesame.core.session.SessionRecord
import io.github.imalpacat.sesame.core.session.Stamp
import io.github.imalpacat.sesame.core.state.AuthPhase
import io.github.imalpacat.sesame.core.state.AuthState
import io.github.imalpacat.sesame.core.state.Problem
import io.github.imalpacat.sesame.data.CodeAccess
import io.github.imalpacat.sesame.data.HistoryEntry
import io.github.imalpacat.sesame.data.HistoryKind
import io.github.imalpacat.sesame.data.ThemeChoice
import io.github.imalpacat.sesame.ui.UiState
import io.github.imalpacat.sesame.ui.WifiSummary

/** Invented data only. */
object Samples {
    private const val MINUTE = 60_000L
    private const val HOUR = 3_600_000L
    private const val DAY = 24 * HOUR
    private val now = System.currentTimeMillis()

    fun state(phase: AuthPhase, problem: Problem? = null, signedInHoursAgo: Long? = null, dark: Boolean = false) = UiState(
        auth = AuthState(phase, problem, retryAfterMillis = if (phase == AuthPhase.CoolingDown) 9 * 60_000L else null),
        onboarded = true,
        networkName = "Demo-Guest",
        session = if (phase.isOnline) {
            SessionRecord(
                Stamp(now - (signedInHoursAgo ?: 0) * HOUR, 0, 1),
                exactStart = signedInHoursAgo != null
            )
        } else {
            null
        },
        automatic = true,
        approval = null,
        maskedPhone = "138 •••• 0000",
        codeAccess = CodeAccess.HandsFree,
        theme = if (dark) ThemeChoice.Dark else ThemeChoice.Light,
        notifySuccess = true,
        trust = PortalTrust.OperatorDomain("*.guest.example"),
        history = history(signedInHoursAgo ?: 6),
        wifi = when (phase) {
            AuthPhase.WifiOff -> WifiSummary.Off
            AuthPhase.WaitingForNetwork -> WifiSummary.Disconnected
            else -> if (phase.isOnline) WifiSummary.Validated else WifiSummary.Captive
        },
        knownGuestNetwork = true
    )

    /** One sign-in a day: mostly by itself, once by hand, one day away and one attempt that failed first. */
    private fun history(hoursAgo: Long): List<HistoryEntry> {
        val latest = now - hoursAgo * HOUR
        return listOf(
            HistoryEntry(latest, HistoryKind.SignedIn, automatic = true, seconds = 21),
            HistoryEntry(latest - 20_000, HistoryKind.CodeRequested, automatic = true),
            HistoryEntry(latest - 25_000, HistoryKind.Expired, automatic = true),
            HistoryEntry(latest - 1 * DAY, HistoryKind.SignedIn, automatic = true, seconds = 18),
            HistoryEntry(latest - 2 * DAY, HistoryKind.SignedIn, automatic = false, seconds = 34),
            HistoryEntry(latest - 2 * DAY - 4 * MINUTE, HistoryKind.Failed, automatic = true, problem = Problem.CodeTimeout),
            HistoryEntry(latest - 4 * DAY, HistoryKind.SignedIn, automatic = true, seconds = 23),
            HistoryEntry(latest - 5 * DAY, HistoryKind.SignedIn, automatic = true, seconds = 19)
        )
    }
}
