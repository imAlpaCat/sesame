package io.github.imalpacat.sesame.core.portal

import io.github.imalpacat.sesame.core.net.BoundNetwork
import io.github.imalpacat.sesame.core.net.PortalEntry
import io.github.imalpacat.sesame.core.sms.GuestCode
import io.github.imalpacat.sesame.core.state.Problem
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import javax.net.ssl.SSLPeerUnverifiedException

/** Knows one vendor's sign-in protocol. Supporting another portal means adding another adapter. */
public interface PortalAdapter {
    public fun recognises(entry: PortalEntry): Boolean

    /** Loads what the page itself would load. No side effects on the server. */
    public suspend fun open(network: BoundNetwork, entry: PortalEntry, trust: PortalTrust): PortalSession
}

public interface PortalSession {
    /** Asks the portal to text a code to [phone] (E.164). Sends exactly one request. */
    public suspend fun requestCode(phone: String)

    public suspend fun submit(phone: String, code: GuestCode): SubmitResult
}

public sealed interface SubmitResult {
    /** The gateway took the form. Whether we are online is for the probe to say. */
    public data class Accepted(val trace: String) : SubmitResult
    public data object CodeRejected : SubmitResult
}

public class PortalException(public val problem: Problem, public val portalMessage: String? = null, cause: Throwable? = null) :
    Exception(problem.name, cause) {
    /** True when the failure happened before the request can have left the phone. */
    public val neverSent: Boolean
        get() = problem == Problem.CertificateMismatch || cause is SSLHandshakeException || cause is SSLPeerUnverifiedException ||
            cause is ConnectException || cause is UnknownHostException ||
            cause is NoRouteToHostException
}
