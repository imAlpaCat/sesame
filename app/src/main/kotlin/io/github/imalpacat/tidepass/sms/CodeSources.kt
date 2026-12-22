package io.github.imalpacat.tidepass.sms

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.provider.Telephony
import androidx.core.content.ContextCompat
import androidx.core.content.IntentCompat
import com.google.android.gms.auth.api.phone.SmsRetriever
import com.google.android.gms.common.api.CommonStatusCodes
import com.google.android.gms.common.api.Status
import io.github.imalpacat.tidepass.core.flow.CodeListener
import io.github.imalpacat.tidepass.core.flow.CodeSource
import io.github.imalpacat.tidepass.core.flow.FlowLog
import io.github.imalpacat.tidepass.core.sms.GuestCode
import io.github.imalpacat.tidepass.core.sms.GuestCodeParser
import io.github.imalpacat.tidepass.data.CodeAccess
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Brings together every channel the user allowed. Nothing is registered outside [open]..close, so the app
 * is deaf to messages except during the minutes it is waiting for a code it asked for.
 */
class VerificationCodes(
    private val context: Context,
    /** Told which way a code came in, never the code. */
    private val log: FlowLog = FlowLog { _, _ -> },
    private val access: suspend () -> CodeAccess
) : CodeSource {
    private class Window(val parser: GuestCodeParser, val codes: Channel<GuestCode>)

    @Volatile private var window: Window? = null
    private val consent = MutableStateFlow<Intent?>(null)

    /** The one-time consent sheet from Google Play services, waiting to be shown. */
    val pendingConsent: StateFlow<Intent?> = consent.asStateFlow()

    override suspend fun open(parser: GuestCodeParser): CodeListener {
        val opened = Window(parser, Channel(Channel.UNLIMITED))
        window = opened
        val direct = access() == CodeAccess.HandsFree && canReceiveSms(context)
        val releases = buildList {
            if (direct) add(listenDirectly(opened))
            // Also armed in hands-free mode: some systems withhold service texts from apps even with the
            // permission granted. The sheet then appears after a short grace period instead of nothing at all.
            add(listenWithConsent(if (direct) DIRECT_GRACE_MILLIS else 0))
        }
        return object : CodeListener {
            override val codes = opened.codes
            override fun close() {
                releases.forEach { it() }
                consent.value = null
                window = null
                opened.codes.close()
            }
        }
    }

    /** Returns false when the text is not a code or nobody is waiting for one. */
    fun enterManually(text: String): Boolean {
        val digits = text.filter(Char::isDigit)
        if (digits.length !in 4..8) return false
        return window?.accept(GuestCode(digits), "typed") ?: false
    }

    private fun Window.accept(code: GuestCode, way: String): Boolean {
        log.note("code", "arrived by $way")
        return codes.trySend(code).isSuccess
    }

    fun onConsentShown() {
        consent.value = null
    }

    fun onConsentGranted(message: String) {
        window?.let { open -> open.parser.parse(message)?.let { open.accept(it, "consent sheet") } }
    }

    private fun listenDirectly(window: Window): () -> Unit {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val text = Telephony.Sms.Intents.getMessagesFromIntent(intent).orEmpty().joinToString("") { it.messageBody.orEmpty() }
                window.parser.parse(text)?.let { window.accept(it, "sms permission") }
            }
        }
        // BROADCAST_SMS is held by the system only, so no other app can feed us a forged message.
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(Telephony.Sms.Intents.SMS_RECEIVED_ACTION),
            Manifest.permission.BROADCAST_SMS,
            null,
            ContextCompat.RECEIVER_EXPORTED
        )
        return { context.unregisterReceiver(receiver) }
    }

    private fun listenWithConsent(graceMillis: Long): () -> Unit {
        val handler = Handler(Looper.getMainLooper())
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                val extras = intent.extras ?: return

                @Suppress("DEPRECATION")
                val status = extras.get(SmsRetriever.EXTRA_STATUS) as? Status
                if (status?.statusCode != CommonStatusCodes.SUCCESS) return
                val sheet = IntentCompat.getParcelableExtra(intent, SmsRetriever.EXTRA_CONSENT_INTENT, Intent::class.java) ?: return
                // Launch nothing but Google Play services' own sheet.
                if (sheet.resolveActivity(context.packageManager)?.packageName == PLAY_SERVICES) {
                    handler.postDelayed({ consent.value = sheet }, graceMillis)
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(SmsRetriever.SMS_RETRIEVED_ACTION),
            SmsRetriever.SEND_PERMISSION,
            null,
            ContextCompat.RECEIVER_EXPORTED
        )
        // Without Play services this simply never fires; typing the code still works.
        SmsRetriever.getClient(context).startSmsUserConsent(null)
        return {
            handler.removeCallbacksAndMessages(null)
            context.unregisterReceiver(receiver)
        }
    }

    companion object {
        private const val DIRECT_GRACE_MILLIS = 3_000L
        private const val PLAY_SERVICES = "com.google.android.gms"

        fun canReceiveSms(context: Context): Boolean =
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED
    }
}
