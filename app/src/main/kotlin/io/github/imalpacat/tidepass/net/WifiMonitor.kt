package io.github.imalpacat.tidepass.net

import android.content.Context
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiManager
import io.github.imalpacat.tidepass.core.net.BoundNetwork
import java.io.IOException
import java.net.DatagramSocket
import java.net.InetAddress
import java.security.MessageDigest
import javax.net.SocketFactory
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged

/** The Wi-Fi connection as the system describes it. Mobile data and VPNs never appear here. */
sealed interface WifiStatus {
    data object Off : WifiStatus
    data object Disconnected : WifiStatus
    data class Connected(val network: Network, val captive: Boolean, val validated: Boolean, val attributes: List<String>) : WifiStatus {
        val id: Long get() = network.networkHandle
    }
}

class WifiMonitor(private val context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)
    private val wifi = context.getSystemService(WifiManager::class.java)

    val status: Flow<WifiStatus> = callbackFlow {
        val capabilities = mutableMapOf<Network, NetworkCapabilities>()
        val links = mutableMapOf<Network, LinkProperties>()

        fun publish() {
            val network = capabilities.keys.lastOrNull { it in links }
            trySend(if (network == null) idle() else describe(network, capabilities.getValue(network), links.getValue(network)))
        }

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                capabilities[network] = caps
                publish()
            }

            override fun onLinkPropertiesChanged(network: Network, properties: LinkProperties) {
                links[network] = properties
                publish()
            }

            override fun onLost(network: Network) {
                capabilities -= network
                links -= network
                publish()
            }
        }
        send(idle())
        connectivity.registerNetworkCallback(wifiRequest(), callback)
        awaitClose { connectivity.unregisterNetworkCallback(callback) }
    }.conflate().distinctUntilChanged()

    /** Wi-Fi being switched off and merely not being connected call for different advice. */
    private fun idle(): WifiStatus = if (wifi.isWifiEnabled) WifiStatus.Disconnected else WifiStatus.Off

    private fun describe(network: Network, caps: NetworkCapabilities, link: LinkProperties) = WifiStatus.Connected(
        network = network,
        captive = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_CAPTIVE_PORTAL),
        validated = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED),
        attributes = listOfNotNull(link.dhcpServerAddress?.hostAddress, link.domains) +
            link.dnsServers.mapNotNull { it.hostAddress }.filter { '.' in it }.sorted()
    )

    fun bind(connected: WifiStatus.Connected): BoundNetwork = AndroidBoundNetwork(connected.network)

    private inner class AndroidBoundNetwork(private val network: Network) : BoundNetwork {
        override val socketFactory: SocketFactory = network.socketFactory
        override fun resolve(host: String): List<InetAddress> = network.getAllByName(host).toList()

        override fun isBlockedByVpn(): Boolean = try {
            DatagramSocket().use(network::bindSocket)
            false
        } catch (_: IOException) {
            // The system refuses the socket although the network is there: a VPN without allowBypass.
            connectivity.getNetworkCapabilities(network) != null
        }

        override suspend fun awaitLost() {
            val gone = CompletableDeferred<Unit>()
            val callback = object : ConnectivityManager.NetworkCallback() {
                override fun onLost(lost: Network) {
                    if (lost == network) gone.complete(Unit)
                }
            }
            connectivity.registerNetworkCallback(wifiRequest(), callback)
            try {
                // It may have gone before we started listening.
                if (connectivity.getNetworkCapabilities(network) != null) gone.await()
            } finally {
                connectivity.unregisterNetworkCallback(callback)
            }
        }

        override fun reportConnectivity(hasInternet: Boolean) = connectivity.reportNetworkConnectivity(network, hasInternet)
    }

    companion object {
        fun wifiRequest(): NetworkRequest = NetworkRequest.Builder().addTransportType(NetworkCapabilities.TRANSPORT_WIFI).build()
    }
}

/**
 * Recognises the guest network again without knowing its name, which would need the location permission.
 * Only a salted hash of its DHCP and DNS servers is kept, so the stored value says nothing about the site.
 */
object NetworkFingerprint {
    fun of(attributes: List<String>, salt: String): String? {
        if (attributes.isEmpty()) return null
        val digest = MessageDigest.getInstance("SHA-256").digest((listOf(salt) + attributes).joinToString("|").encodeToByteArray())
        return digest.take(16).joinToString("") { "%02x".format(it) }
    }
}
