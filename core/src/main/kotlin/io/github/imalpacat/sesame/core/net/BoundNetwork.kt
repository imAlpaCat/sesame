package io.github.imalpacat.sesame.core.net

import java.net.InetAddress
import java.net.Proxy
import javax.net.SocketFactory
import okhttp3.Dns
import okhttp3.OkHttpClient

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

/**
 * The only way to build a client here. A VPN app may set a proxy for the whole phone, and OkHttp would use it by
 * default: our requests would then leave by whatever route the VPN picks and tell us about the wrong network.
 */
internal fun BoundNetwork.httpClient(): OkHttpClient.Builder = OkHttpClient.Builder()
    .proxy(Proxy.NO_PROXY)
    .socketFactory(socketFactory)
    .dns(Dns { resolve(it) })
    .followRedirects(false)
    .followSslRedirects(false)
    // A silently retried POST could send a second SMS.
    .retryOnConnectionFailure(false)
