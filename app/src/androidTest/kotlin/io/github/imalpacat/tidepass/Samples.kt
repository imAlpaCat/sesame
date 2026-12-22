package io.github.imalpacat.tidepass

import io.github.imalpacat.tidepass.core.portal.PortalTrust
import io.github.imalpacat.tidepass.core.session.SessionRecord
import io.github.imalpacat.tidepass.core.session.Stamp
import io.github.imalpacat.tidepass.core.state.AuthPhase
import io.github.imalpacat.tidepass.core.state.AuthState
import io.github.imalpacat.tidepass.core.state.Problem
import io.github.imalpacat.tidepass.data.CodeAccess
import io.github.imalpacat.tidepass.data.HistoryEntry
import io.github.imalpacat.tidepass.data.HistoryKind
import io.github.imalpacat.tidepass.data.ThemeChoice
import io.github.imalpacat.tidepass.ui.UiState
import io.github.imalpacat.tidepass.ui.WifiSummary

/** Invented data only. */
object Samples {
    private const val HOUR = 3_600_000L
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
        history = listOf(
            HistoryEntry(now - 6 * HOUR, HistoryKind.SignedIn, automatic = true),
            HistoryEntry(now - 6 * HOUR - 20_000, HistoryKind.CodeRequested, automatic = true),
            HistoryEntry(now - 6 * HOUR - 25_000, HistoryKind.Expired, automatic = true),
            HistoryEntry(now - 31 * HOUR, HistoryKind.Failed, automatic = false, problem = Problem.CodeTimeout)
        ),
        wifi = when (phase) {
            AuthPhase.WifiOff -> WifiSummary.Off
            AuthPhase.WaitingForNetwork -> WifiSummary.Disconnected
            else -> if (phase.isOnline) WifiSummary.Validated else WifiSummary.Captive
        },
        knownGuestNetwork = true
    )
}
