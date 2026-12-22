package io.github.imalpacat.tidepass

import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.platform.app.InstrumentationRegistry
import io.github.imalpacat.tidepass.core.net.BoundNetwork
import io.github.imalpacat.tidepass.core.portal.PortalTls
import java.net.InetAddress
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Android's trust manager behaves differently from the JVM's once an app has per-domain network settings, so
 * recognising a publicly trusted certificate has to be checked on a device. Needs internet access.
 */
class PlatformTrustTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    @Test fun publicCertificateIsRecognisedAsPublic() = runBlocking {
        val network = connectivity.activeNetwork
        assumeTrue(network != null && connectivity.getNetworkCapabilities(network)!!.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED))
        val bound = object : BoundNetwork {
            override val socketFactory = network!!.socketFactory
            override fun resolve(host: String): List<InetAddress> = network!!.getAllByName(host).toList()
            override suspend fun awaitLost() = awaitCancellation()
            override fun reportConnectivity(hasInternet: Boolean) = Unit
        }
        val identity = PortalTls().inspect(bound, "www.gstatic.com", 443)
        assertTrue("${identity.names} by ${identity.issuer}", identity.publiclyTrusted)
    }
}
