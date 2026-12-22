package io.github.imalpacat.sesame.core.state

/** Every state the product can be in. UI copy, colour and progress all derive from this one value. */
public enum class AuthPhase(public val kind: Kind) {
    NotConfigured(Kind.Idle),
    WifiOff(Kind.Idle),
    WaitingForNetwork(Kind.Idle),
    Connected(Kind.Idle),
    CheckingNetwork(Kind.Working),
    SessionValid(Kind.Online),

    /** Online, on a Wi-Fi that has never asked us to sign in. It may be the guest network on a good day, or any other. */
    OpenNetwork(Kind.Online),
    SignInRequired(Kind.Attention),
    DiscoveringPortal(Kind.Working),
    AwaitingPortalApproval(Kind.Attention),
    PreparingForm(Kind.Working),
    RequestingCode(Kind.Working),
    AwaitingCode(Kind.Working),
    VerifyingCode(Kind.Working),
    Submitting(Kind.Working),
    VerifyingInternet(Kind.Working),
    Authenticated(Kind.Online),
    Expired(Kind.Attention),
    NetworkChanged(Kind.Idle),
    CertificateMismatch(Kind.Attention),
    PortalUnavailable(Kind.Attention),
    ActionRequired(Kind.Attention),
    CoolingDown(Kind.Attention)
    ;

    public enum class Kind { Idle, Working, Online, Attention }

    public val isWorking: Boolean get() = kind == Kind.Working
    public val isOnline: Boolean get() = kind == Kind.Online
}

/** Why a run stopped. Carries no user data, so it is safe to log and to show. */
public enum class Problem {
    NoTargetNetwork,
    NoInternet,
    BlockedByVpn,
    DnsFailure,
    PortalUnsupported,
    PortalUnreachable,
    PortalRejectedPhone,
    InviterRequired,
    SmsNotOffered,
    CertificateMismatch,

    /** The user said that the sign-in page is not theirs. Nothing was sent. */
    PortalDeclined,
    CodeTimeout,
    CodeRejected,
    StillOffline,
    RateLimited,
    PhoneMissing,
    AutomationOff,

    /** A defect in the app itself. Shown rather than swallowed. */
    Unexpected
}

public data class AuthState(
    val phase: AuthPhase,
    val problem: Problem? = null,
    /** Short message supplied by the portal itself, already stripped of digits that could identify the user. */
    val portalMessage: String? = null,
    val retryAfterMillis: Long? = null
)
