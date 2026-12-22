package io.github.imalpacat.tidepass.ui

import android.text.format.DateFormat
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.imalpacat.tidepass.R
import io.github.imalpacat.tidepass.core.session.SessionEstimator
import io.github.imalpacat.tidepass.core.state.AuthPhase
import io.github.imalpacat.tidepass.core.state.AuthPhase.Kind
import io.github.imalpacat.tidepass.core.state.Problem
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class HomeActions(
    val signIn: () -> Unit = {},
    val stop: () -> Unit = {},
    val setUp: () -> Unit = {},
    val openWifi: () -> Unit = {},
    val reconfirm: () -> Unit = {},
    val enterCode: (String) -> Boolean = { false },
    val setAutomatic: (Boolean) -> Unit = {},
    val openSettings: () -> Unit = {}
)

@Composable
fun HomeScreen(state: UiState, actions: HomeActions) {
    Scaffold(bottomBar = { HomeBottom(state, actions) }) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = maxHeight)) {
                TopBar(actions.openSettings)
                Headline(state)
                TideGauge(
                    level = gaugeLevel(state),
                    moving = state.auth.phase.isWorking,
                    description = state.sessionRemainingMillis?.takeIf { state.auth.phase.isOnline && it > 0 }
                        ?.let { stringResource(R.string.gauge_description, duration(it)) },
                    // The tide takes whatever is left. When space is short it gives way; words and controls never do.
                    modifier = Modifier.fillMaxWidth().weight(1f)
                )
                Column(Modifier.widthIn(max = 600.dp).align(Alignment.CenterHorizontally)) {
                    AnimatedVisibility(state.auth.phase == AuthPhase.AwaitingCode) {
                        CodeEntry(state.auth.problem == Problem.CodeRejected, actions.enterCode)
                    }
                    Facts(state)
                    Hairline()
                    SwitchRow(
                        stringResource(R.string.auto_title),
                        stringResource(if (state.automatic) R.string.auto_on else R.string.auto_off),
                        state.automatic,
                        actions.setAutomatic
                    )
                }
            }
        }
    }
}

@Composable
private fun TopBar(openSettings: () -> Unit) = Row(
    Modifier.fillMaxWidth().padding(start = Edge, end = 12.dp, top = 8.dp),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterVertically
) {
    Mark()
    Text(stringResource(R.string.app_name), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
    IconButton(openSettings) { Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.home_settings)) }
}

@Composable
private fun Headline(state: UiState) {
    val phase = state.auth.phase
    Column(Modifier.fillMaxWidth().padding(horizontal = Edge).padding(top = 20.dp, bottom = 12.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
        if (state.networkName != null && state.wifi !in setOf(WifiSummary.Off, WifiSummary.Disconnected) && state.knownGuestNetwork == true) {
            Text(state.networkName, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(
            stringResource(StatusText.title(phase)),
            Modifier.padding(top = 4.dp).semantics { heading() },
            style = MaterialTheme.typography.displaySmall,
            color = if (phase.kind == Kind.Attention) MaterialTheme.tide.attention else MaterialTheme.colorScheme.onSurface
        )
        Text(
            explanation(state),
            Modifier.padding(top = 8.dp).widthIn(max = 520.dp),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        state.auth.portalMessage?.let {
            Text(stringResource(R.string.portal_says, it), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
        }
        state.auth.retryAfterMillis?.let {
            Text(stringResource(R.string.retry_in, duration(it)), Modifier.padding(top = 4.dp), style = MaterialTheme.typography.bodyMedium)
        }
        AnimatedVisibility(StatusText.step(phase) != null) { Steps(StatusText.step(phase) ?: 0) }
    }
}

@Composable
private fun explanation(state: UiState): String {
    val problem = state.auth.problem
    if (problem != null) return stringResource(StatusText.explain(problem))
    val remaining = state.sessionRemainingMillis
    if (state.auth.phase.isOnline && remaining != null && remaining > 0) {
        return stringResource(StatusText.detail(state.auth.phase)) + " " + stringResource(R.string.remaining_left, duration(remaining))
    }
    return stringResource(StatusText.detail(state.auth.phase))
}

/** Where a run is, in the user's terms. Done steps stay filled so progress never seems to go backwards. */
@Composable
private fun Steps(active: Int) {
    val labels = listOf(R.string.step_entry, R.string.step_code, R.string.step_submit, R.string.step_confirm)
    Row(Modifier.fillMaxWidth().padding(top = 20.dp), Arrangement.spacedBy(8.dp)) {
        labels.forEachIndexed { index, label ->
            val reached = index <= active
            Column(Modifier.weight(1f)) {
                Box(
                    Modifier.fillMaxWidth().height(4.dp).clip(CircleShape)
                        .background(if (reached) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
                )
                Text(
                    stringResource(label),
                    Modifier.padding(top = 6.dp),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (index == active) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun CodeEntry(rejected: Boolean, submit: (String) -> Boolean) {
    // Deliberately not saveable: a code must not end up in saved instance state.
    var code by remember { mutableStateOf("") }
    var invalid by remember(rejected) { mutableStateOf(rejected) }
    fun send() {
        if (submit(code)) code = "" else invalid = true
    }
    Row(Modifier.fillMaxWidth().padding(horizontal = Edge, vertical = 12.dp), Arrangement.spacedBy(8.dp), Alignment.Top) {
        OutlinedTextField(
            code, {
                code = it.filter(Char::isDigit).take(8)
                invalid = false
            }, Modifier.weight(1f),
            label = { Text(stringResource(R.string.code_label)) }, singleLine = true, isError = invalid,
            supportingText = if (invalid) {
                (
                    {
                        Text(stringResource(if (rejected) R.string.problem_code_rejected else R.string.code_invalid))
                    }
                    )
            } else {
                null
            },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { send() }), shape = MaterialTheme.shapes.medium
        )
        TextButton(::send, Modifier.padding(top = 8.dp).heightIn(min = 56.dp)) { Text(stringResource(R.string.code_submit)) }
    }
}

@Composable
private fun Facts(state: UiState) {
    val session = state.session ?: return
    val format = momentFormat()
    val remaining = state.sessionRemainingMillis
    Column(Modifier.padding(horizontal = Edge, vertical = 16.dp), Arrangement.spacedBy(12.dp)) {
        Fact(
            stringResource(R.string.fact_signed_in),
            if (session.exactStart) format.format(Date(session.since.wallMillis)) else stringResource(R.string.fact_found_online)
        )
        Fact(
            stringResource(R.string.fact_expires),
            if (remaining != null && remaining > 0) {
                format.format(Date(System.currentTimeMillis() + remaining))
            } else {
                stringResource(R.string.fact_unknown)
            }
        )
    }
}

@Composable
private fun Fact(label: String, value: String) = Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp)) {
    Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(value, style = MaterialTheme.typography.bodyMedium)
}

@Composable
private fun HomeBottom(state: UiState, actions: HomeActions) = BottomActions {
    val phase = state.auth.phase
    val width = Modifier.widthIn(max = 552.dp)
    when {
        phase == AuthPhase.NotConfigured || state.auth.problem == Problem.PhoneMissing ->
            MainButton(stringResource(R.string.action_setup), actions.setUp, width)

        phase == AuthPhase.WifiOff || phase == AuthPhase.WaitingForNetwork || phase == AuthPhase.NetworkChanged ->
            MainButton(stringResource(R.string.action_wifi), actions.openWifi, width, quiet = true)

        phase == AuthPhase.CertificateMismatch -> MainButton(stringResource(R.string.action_reconfirm), actions.reconfirm, width)

        phase.isWorking -> MainButton(stringResource(R.string.action_stop), actions.stop, width, quiet = true)

        phase.isOnline || phase == AuthPhase.Connected ->
            MainButton(stringResource(R.string.action_recheck), actions.signIn, width, quiet = true)

        else -> MainButton(stringResource(R.string.action_signin), actions.signIn, width)
    }
}

private fun gaugeLevel(state: UiState): Float {
    val remaining = state.sessionRemainingMillis
    return when {
        state.auth.phase.isOnline && remaining != null -> 0.12f + 0.8f * remaining.coerceAtLeast(0) / SessionEstimator.VALIDITY_MILLIS

        // Online, but signed in elsewhere: we know it works, not for how long.
        state.auth.phase.isOnline -> 0.55f

        state.auth.phase.isWorking -> 0.35f

        else -> 0.1f
    }
}

@Composable
fun duration(millis: Long): String {
    val minutes = ((millis + 59_999) / 60_000).coerceAtLeast(1)
    return if (minutes >= 90) {
        stringResource(R.string.remaining_hours, ((minutes + 30) / 60).toInt())
    } else {
        stringResource(R.string.remaining_minutes, minutes.toInt())
    }
}

@Composable
fun currentLocale(): Locale = LocalConfiguration.current.locales[0]

/** Day and time without the year: nothing the app shows is older than a few weeks. */
@Composable
fun momentFormat(): SimpleDateFormat {
    val locale = currentLocale()
    val clock = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "MMMd$clock"), locale)
}
