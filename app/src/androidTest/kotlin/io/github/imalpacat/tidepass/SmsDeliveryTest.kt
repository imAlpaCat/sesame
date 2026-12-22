package io.github.imalpacat.tidepass

import android.Manifest
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import io.github.imalpacat.tidepass.core.sms.GuestCodeParser
import io.github.imalpacat.tidepass.data.CodeAccess
import io.github.imalpacat.tidepass.sms.VerificationCodes
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Real system SMS broadcasts. Something outside has to send the messages, so this only runs from
 * scripts/test-sms.sh against an emulator and is skipped everywhere else.
 */
class SmsDeliveryTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private val mode = InstrumentationRegistry.getArguments().getString("sms")

    @Test fun handsFreeReceivesOnlyTheVisitorCode() = runBlocking {
        assumeTrue(mode == "direct")
        instrumentation.uiAutomation.grantRuntimePermission(context.packageName, Manifest.permission.RECEIVE_SMS)
        val codes = VerificationCodes(context) { CodeAccess.HandsFree }
        codes.open(GuestCodeParser("0000")).use { listener ->
            Log.i(TAG, "ready")
            assertEquals("000123", withTimeout(40_000) { listener.codes.receive() }.value)
            assertNull("unrelated messages must be ignored", withTimeoutOrNull(1_000) { listener.codes.receive() })
        }
        assertFalse("nothing is accepted once the window is closed", codes.enterManually("000123"))
    }

    @Test fun consentSheetIsOfferedWithoutSmsPermission() = runBlocking {
        assumeTrue(mode == "consent")
        val codes = VerificationCodes(context) { CodeAccess.AskEachTime }
        codes.open(GuestCodeParser("0000")).use {
            Log.i(TAG, "ready")
            val sheet = withTimeout(40_000) { codes.pendingConsent.filterNotNull().first() }
            assertEquals("com.google.android.gms", sheet.resolveActivity(context.packageManager).packageName)
        }
    }

    private companion object {
        const val TAG = "SmsDeliveryTest"
    }
}
