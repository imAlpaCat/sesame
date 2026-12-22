package io.github.imalpacat.tidepass

import androidx.test.platform.app.InstrumentationRegistry
import io.github.imalpacat.tidepass.data.PhoneVault
import io.github.imalpacat.tidepass.net.NetworkFingerprint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VaultTest {
    @Test fun phoneRoundTripsAndIsNotReadableAtRest() {
        val vault = PhoneVault()
        val sealed = vault.seal("+8613800000000")
        assertFalse("138" in sealed)
        assertNotEquals("a fresh IV every time", sealed, vault.seal("+8613800000000"))
        assertEquals("+8613800000000", vault.open(sealed))
        assertNull(vault.open("not base64 at all"))
        vault.destroyKey()
        assertNull("unreadable once the key is destroyed", vault.open(sealed))
    }

    @Test fun fingerprintDependsOnSaltAndHidesItsInput() {
        val attributes = listOf("192.0.2.1", "192.0.2.53")
        val print = NetworkFingerprint.of(attributes, "a")!!
        assertEquals(print, NetworkFingerprint.of(attributes, "a"))
        assertNotEquals(print, NetworkFingerprint.of(attributes, "b"))
        assertFalse("192" in print && "." in print)
        assertNull(NetworkFingerprint.of(emptyList(), "a"))
    }

    @Test fun packageAsksForNothingUnexpected() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val info = context.packageManager.getPackageInfo(context.packageName, android.content.pm.PackageManager.GET_PERMISSIONS)
        val requested = info.requestedPermissions.orEmpty().toSet()
        for (unwanted in listOf(
            "READ_SMS",
            "ACCESS_FINE_LOCATION",
            "ACCESS_COARSE_LOCATION",
            "READ_PHONE_STATE",
            "BIND_NOTIFICATION_LISTENER_SERVICE"
        )) {
            assertFalse(unwanted, "android.permission.$unwanted" in requested)
        }
    }
}
