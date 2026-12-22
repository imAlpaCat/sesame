package io.github.imalpacat.tidepass.core.portal

import kotlinx.serialization.Serializable
import okhttp3.HttpUrl

/**
 * What the user agreed to when they confirmed the sign-in page, and what every later run is held to.
 *
 * Campus and office portals are commonly reached by IP address while their certificate names a domain. A
 * browser can only report a mismatch and offer "Continue". We do better where we can: remember the operator
 * *domain* and verify the certificate against that.
 */
@Serializable
public sealed interface PortalTrust {
    /** [name] is a DNS name from a publicly trusted certificate, e.g. `*.example.org`. Survives renewals. */
    @Serializable
    public data class OperatorDomain(val name: String) : PortalTrust {
        /** A concrete host the certificate has to cover. */
        val verificationHost: String get() = if (name.startsWith("*.")) "portal" + name.drop(1) else name

        override fun covers(host: String): Boolean {
            if (host.equals(name, ignoreCase = true)) return true
            if (name.startsWith("*.")) return host.endsWith(name.drop(1), ignoreCase = true)
            val mine = registrable(name) ?: return false
            return registrable(host) == mine
        }

        private fun registrable(host: String): String? =
            runCatching { HttpUrl.Builder().scheme("https").host(host).build().topPrivateDomain() }.getOrNull()
    }

    /**
     * The equivalent of tapping "Continue" on the system sign-in page: accepts exactly one certificate,
     * for the portal of one network. Only used when no public authority vouches for the portal.
     */
    @Serializable
    public data class AcceptedCertificate(val sha256: String) : PortalTrust {
        override fun covers(host: String): Boolean = true
    }

    /** Whether the portal may send the user's phone number and code on to [host]. */
    public fun covers(host: String): Boolean
}

/** What a portal presented during the handshake, before anything was sent to it. */
public data class PortalIdentity(val names: List<String>, val issuer: String, val sha256: String, val publiclyTrusted: Boolean) {
    /** The rule we will hold this portal to if the user agrees. */
    public fun toTrust(entryHost: String): PortalTrust {
        val name = names.firstOrNull { it.equals(entryHost, ignoreCase = true) } ?: names.firstOrNull { '.' in it }
        return if (publiclyTrusted && name != null) PortalTrust.OperatorDomain(name) else PortalTrust.AcceptedCertificate(sha256)
    }
}
