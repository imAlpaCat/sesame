package io.github.imalpacat.sesame.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.imalpacat.sesame.MainActivity
import io.github.imalpacat.sesame.R
import io.github.imalpacat.sesame.core.flow.Outcome
import io.github.imalpacat.sesame.core.state.Problem
import io.github.imalpacat.sesame.ui.StatusText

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

    /** Required while [io.github.imalpacat.sesame.background.SignInService] runs. Runs are short; most end before Android shows it. */
    fun progress(): Notification = builder(RESULT, R.string.state_submitting)
        .setOngoing(true)
        .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_DEFERRED)
        .build()

    fun codeArrived() = post(ATTENTION, R.string.notify_code_title, strings.getString(R.string.notify_code_text))

    /** [visible]: the user is looking at the app, which already says all of this. */
    fun onOutcome(outcome: Outcome, notifySuccess: Boolean, visible: Boolean) {
        when (outcome) {
            Outcome.SignedIn, Outcome.AlreadyOnline, Outcome.NetworkLost, Outcome.OtherNetwork -> manager.cancel(ATTENTION, ID)
            else -> manager.cancel(RESULT, ID)
        }
        if (visible) return
        when (outcome) {
            Outcome.SignedIn -> if (notifySuccess) post(RESULT, R.string.notify_success_title, null)

            is Outcome.NeedsApproval -> post(ATTENTION, R.string.notify_signin_title, strings.getString(R.string.notify_signin_text))

            is Outcome.Stopped -> when (outcome.problem) {
                Problem.AutomationOff -> post(ATTENTION, R.string.notify_signin_title, strings.getString(R.string.notify_signin_text))

                in actionable -> post(ATTENTION, R.string.notify_failed_title, failure(outcome.problem))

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

    private fun failure(problem: Problem): String =
        StatusText.reason(problem)?.let { strings.getString(R.string.notify_retry, strings.getString(it)) }
            ?: strings.getString(StatusText.explain(problem))

    private fun post(channel: String, title: Int, body: String?) {
        if (ContextCompat.checkSelfPermission(base, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED &&
            android.os.Build.VERSION.SDK_INT >= 33
        ) {
            return
        }
        manager.notify(
            channel,
            ID,
            builder(channel, title)
                .setContentText(body)
                .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                .setAutoCancel(true)
                .setTimeoutAfter(if (channel == RESULT) 30 * 60_000L else 6 * 60 * 60_000L)
                .build()
        )
    }

    private fun builder(channel: String, title: Int): NotificationCompat.Builder {
        val open = PendingIntent.getActivity(
            base,
            0,
            Intent(base, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(base, channel)
            .setSmallIcon(R.drawable.ic_mark)
            .setColor(ContextCompat.getColor(base, R.color.brand))
            .setContentTitle(strings.getString(title))
            .setContentIntent(open)
    }

    companion object {
        const val PROGRESS_ID = 2
        private const val ATTENTION = "attention"
        private const val RESULT = "result"
        private const val ID = 1
        private val actionable = setOf(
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
