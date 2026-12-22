package io.github.imalpacat.sesame.ui

import androidx.annotation.StringRes
import io.github.imalpacat.sesame.R
import io.github.imalpacat.sesame.core.state.AuthPhase
import io.github.imalpacat.sesame.core.state.AuthState
import io.github.imalpacat.sesame.core.state.Problem

/** Turns states into words. Every phase and problem has to be handled, which the compiler enforces. */
object StatusText {
    /** Names what went wrong where that is known; "can't sign in" alone helps nobody. */
    @StringRes
    fun title(state: AuthState): Int = when (val problem = state.problem.takeIf { state.phase.kind == AuthPhase.Kind.Attention }) {
        null -> title(state.phase)
        Problem.PortalDeclined -> R.string.title_declined
        Problem.BlockedByVpn -> R.string.state_action
        Problem.AutomationOff -> R.string.state_signin
        else -> reason(problem) ?: title(state.phase)
    }

    /** What happened, for problems whose [explain] text says only what to do about them. */
    @StringRes
    fun reason(problem: Problem): Int? = when (problem) {
        Problem.CodeTimeout -> R.string.title_code_timeout
        Problem.PortalRejectedPhone -> R.string.title_no_code
        Problem.StillOffline -> R.string.title_still_offline
        else -> null
    }

    @StringRes
    fun title(phase: AuthPhase): Int = when (phase) {
        AuthPhase.NotConfigured -> R.string.state_unconfigured
        AuthPhase.ActionRequired -> R.string.state_action
        AuthPhase.WifiOff -> R.string.state_wifi_off
        AuthPhase.WaitingForNetwork -> R.string.state_waiting
        AuthPhase.Connected -> R.string.state_connected
        AuthPhase.CheckingNetwork, AuthPhase.VerifyingInternet -> R.string.state_checking
        AuthPhase.SessionValid, AuthPhase.OpenNetwork -> R.string.state_online
        AuthPhase.SignInRequired -> R.string.state_signin
        AuthPhase.DiscoveringPortal -> R.string.state_discovering
        AuthPhase.AwaitingPortalApproval -> R.string.state_approval
        AuthPhase.PreparingForm -> R.string.state_preparing
        AuthPhase.RequestingCode -> R.string.state_requesting
        AuthPhase.AwaitingCode -> R.string.state_awaiting
        AuthPhase.VerifyingCode, AuthPhase.Submitting -> R.string.state_submitting
        AuthPhase.Authenticated -> R.string.state_signed_in
        AuthPhase.Expired -> R.string.state_expired
        AuthPhase.NetworkChanged -> R.string.state_changed
        AuthPhase.CertificateMismatch -> R.string.state_certificate
        AuthPhase.PortalUnavailable -> R.string.state_unavailable
        AuthPhase.CoolingDown -> R.string.state_cooldown
    }

    @StringRes
    fun short(phase: AuthPhase): Int = when {
        phase == AuthPhase.NotConfigured -> R.string.short_unconfigured
        phase == AuthPhase.WifiOff -> R.string.short_off
        phase == AuthPhase.WaitingForNetwork || phase == AuthPhase.NetworkChanged -> R.string.short_waiting
        phase == AuthPhase.Connected -> R.string.short_connected
        phase.isWorking -> R.string.short_working
        phase.isOnline -> R.string.short_online
        else -> R.string.short_attention
    }

    @StringRes
    fun explain(problem: Problem): Int = when (problem) {
        Problem.NoTargetNetwork -> R.string.state_waiting_detail
        Problem.NoInternet -> R.string.problem_no_internet
        Problem.DnsFailure -> R.string.problem_dns
        Problem.PortalUnsupported -> R.string.problem_unsupported
        Problem.PortalUnreachable -> R.string.problem_unreachable
        Problem.PortalRejectedPhone -> R.string.problem_phone_rejected
        Problem.InviterRequired -> R.string.problem_inviter
        Problem.SmsNotOffered -> R.string.problem_sms_missing
        Problem.CertificateMismatch -> R.string.state_certificate_detail
        Problem.PortalDeclined -> R.string.problem_declined
        Problem.CodeTimeout -> R.string.problem_code_timeout
        Problem.CodeRejected -> R.string.problem_code_rejected
        Problem.StillOffline -> R.string.problem_still_offline
        Problem.RateLimited -> R.string.problem_rate_limited
        Problem.PhoneMissing -> R.string.problem_phone_missing
        Problem.BlockedByVpn -> R.string.problem_vpn
        Problem.Unexpected -> R.string.problem_unexpected
        Problem.AutomationOff -> R.string.problem_automation_off
    }
}
