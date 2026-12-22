package io.github.imalpacat.tidepass.core.net

import java.net.InetAddress
import javax.net.SocketFactory

/**
 * One specific Wi-Fi connection. Everything the app sends goes through this, never through the phone's
 * default route: with mobile data or a VPN on, the default route says nothing about the guest network.
 */
public interface BoundNetwork {
    public val socketFactory: SocketFactory
    public fun resolve(host: String): List<InetAddress>

    /** True when a VPN forbids other apps to use this Wi-Fi directly, so nothing we send can reach it. */
    public fun isBlockedByVpn(): Boolean = false

    /** Suspends until this connection is gone. */
    public suspend fun awaitLost()

    /** Tells the system what we observed, so its own validation catches up quickly. */
    public fun reportConnectivity(hasInternet: Boolean)
}
