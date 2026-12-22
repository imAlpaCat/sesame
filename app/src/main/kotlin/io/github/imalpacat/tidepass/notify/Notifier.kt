package io.github.imalpacat.tidepass.notify

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.imalpacat.tidepass.MainActivity
import io.github.imalpacat.tidepass.R
import io.github.imalpacat.tidepass.core.flow.Outcome
import io.github.imalpacat.tidepass.core.state.Problem
import io.github.imalpacat.tidepass.ui.StatusText

/** Speaks up only when the user is needed, or once when an unattended sign-in succeeded. */
class Notifier(private val base: Context) {
    private val manager = NotificationManagerCompat.from(base)

    /** Resources in the language chosen inside the app, which below Android 13 the application context lacks. */
    private val strings get() = ContextCompat.getContextForLanguage(base)

    fun createChannels() {
        manager.createNotificationChannels(
            listOf(
                NotificationChannel(ATTENTION, strings.getString(R.string.channel_attention), NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(RESULT, strings.getString(R.string.channel_result), NotificationManager.IMPORTANCE_LOW)
            )
        )
    }

    fun codeArrived() = post(ATTENTION, R.string.notify_code_title, R.string.notify_code_text)

    /** [visible]: the user is looking at the app, which already says all of this. */
    fun onOutcome(outcome: Outcome, notifySuccess: Boolean, visible: Boolean) {
        when (outcome) {
            Outcome.SignedIn, Outcome.AlreadyOnline, Outcome.NetworkLost, Outcome.OtherNetwork -> manager.cancel(ATTENTION, ID)
            else -> manager.cancel(RESULT, ID)
        }
        if (visible) return
        when (outcome) {
            Outcome.SignedIn -> if (notifySuccess) post(RESULT, R.string.notify_success_title, R.string.notify_success_text)

            is Outcome.NeedsApproval -> post(ATTENTION, R.string.notify_signin_title, R.string.notify_signin_text)

            is Outcome.Stopped -> when (outcome.problem) {
                Problem.AutomationOff -> post(ATTENTION, R.string.notify_signin_title, R.string.notify_signin_text)

                in actionable -> post(ATTENTION, R.string.notify_failed_title, StatusText.explain(outcome.problem))

                // Some café's portal, a network without internet: not ours to complain about.
                else -> Unit
            }

            else -> Unit
        }
    }

    fun clear() {
        manager.cancel(ATTENTION, ID)
        manager.cancel(RESULT, ID)
    }

    private fun post(channel: String, title: Int, text: Int) {
        if (ContextCompat.checkSelfPermission(base, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) {
            return
        }
        val open = PendingIntent.getActivity(
            base,
            0,
            Intent(base, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val body = strings.getString(text)
        manager.notify(
            channel,
            ID,
            NotificationCompat.Builder(base, channel)
                .setSmallIcon(R.drawable.ic_mark)
                .setColor(ContextCompat.getColor(base, R.color.brand))
                .setContentTitle(strings.getString(title))
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setContentIntent(open)
                .setAutoCancel(true)
                .setTimeoutAfter(if (channel == RESULT) 30 * 60_000L else 6 * 60 * 60_000L)
                .build()
        )
    }

    private companion object {
        const val ATTENTION = "attention"
        const val RESULT = "result"
        const val ID = 1
        val actionable = setOf(
            Problem.PortalRejectedPhone,
            Problem.InviterRequired,
            Problem.SmsNotOffered,
            Problem.CodeTimeout,
            Problem.CodeRejected,
            Problem.StillOffline,
            // Only ever raised for a portal of the kind the user has confirmed before.
            Problem.CertificateMismatch,
            Problem.BlockedByVpn,
            Problem.Unexpected
        )
    }
}
