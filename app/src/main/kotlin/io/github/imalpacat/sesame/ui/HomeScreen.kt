package io.github.imalpacat.sesame.ui

import android.text.format.DateFormat
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.clearText
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.imalpacat.sesame.R
import io.github.imalpacat.sesame.core.state.AuthPhase
import io.github.imalpacat.sesame.core.state.AuthPhase.Kind
import io.github.imalpacat.sesame.core.state.Problem
import io.github.imalpacat.sesame.data.HistoryKind
import io.github.imalpacat.sesame.ui.room.Doorway
import io.github.imalpacat.sesame.ui.room.LocalRoom
import java.text.SimpleDateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.delay

data class HomeActions(
    val signIn: () -> Unit = {},
    val stop: () -> Unit = {},
    val setUp: () -> Unit = {},
    val openWifi: () -> Unit = {},
    val reconfirm: () -> Unit = {},
    val enterCode: (String) -> Boolean = { false },
    val setAutomatic: (Boolean) -> Unit = {},
    val openSettings: () -> Unit = {},
    val openRecords: () -> Unit = {}
)

@Composable
fun HomeScreen(state: UiState, actions: HomeActions) {
    val phase = state.auth.phase
    val room = LocalRoom.current
    var wasOpen by remember { mutableStateOf(false) }
    LaunchedEffect(phase) {
        // Every return to the app looks again, and is mostly done at once. The door need not flinch each time.
        if (phase == AuthPhase.CheckingNetwork) delay(QUICK_CHECK)
        room.door = doorway(phase, wasOpen)
        if (phase != AuthPhase.CheckingNetwork) wasOpen = phase.isOnline
    }
    val knock = when {
        phase.isWorking -> null
        phase.isOnline || phase == AuthPhase.Connected -> R.string.action_recheck
        phase == AuthPhase.SignInRequired || phase == AuthPhase.Expired -> R.string.action_signin
        else -> null
    }
    Stage(
        header = {
            val named = state.knownGuestNetwork == true && state.wifi !in setOf(WifiSummary.Off, WifiSummary.Disconnected)
            TopBar(state.networkName.takeIf { named }) {
                IconButton(actions.openSettings) { Icon(painterResource(R.drawable.ic_settings), stringResource(R.string.home_settings)) }
            }
            Headline(state)
        },
        footer = { Controls(state, actions) },
        door = {
            // Knocking on the door does what its state suggests. Every action also exists as words somewhere.
            if (knock != null) {
                val label = stringResource(knock)
                Box(
                    Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = actions.signIn)
                        .semantics { contentDescription = label }
                )
            }
        }
    )
}

/** How far a run has come is how far the door is open. */
private fun doorway(phase: AuthPhase, wasOpen: Boolean): Doorway = when (phase) {
    AuthPhase.SessionValid, AuthPhase.Authenticated -> Doorway(1f, pace = 7f)
    AuthPhase.CheckingNetwork -> if (wasOpen) Doorway(0.82f, pace = 9f) else Doorway(0.03f, pace = 16f)
    AuthPhase.DiscoveringPortal, AuthPhase.AwaitingPortalApproval, AuthPhase.PreparingForm -> Doorway(0.07f, pace = 16f)
    AuthPhase.RequestingCode -> Doorway(0.12f, pace = 16f)
    AuthPhase.AwaitingCode -> Doorway(0.17f, pace = 16f, breathing = true)
    AuthPhase.VerifyingCode, AuthPhase.Submitting -> Doorway(0.36f, pace = 16f)
    AuthPhase.VerifyingInternet -> Doorway(0.55f, pace = 16f)
    AuthPhase.WifiOff, AuthPhase.WaitingForNetwork, AuthPhase.NetworkChanged -> Doorway(glow = 0.22f)
    AuthPhase.NotConfigured, AuthPhase.Connected, AuthPhase.SignInRequired, AuthPhase.Expired -> Doorway()
    else -> Doorway(warning = phase.kind == Kind.Attention)
}

@Composable
private fun Headline(state: UiState) = Column(Modifier.fillMaxWidth().padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }) {
    Title(stringResource(StatusText.title(state.auth)), Modifier.padding(top = 4.dp))
    val line = Modifier.padding(top = 6.dp).widthIn(max = 520.dp)
    Paragraph(explanation(state), line)
    state.auth.portalMessage?.let { Paragraph(stringResource(R.string.portal_says, it), line) }
    state.auth.retryAfterMillis?.let { Paragraph(stringResource(R.string.retry_in, duration(it)), line) }
}

@Composable
private fun explanation(state: UiState): String {
    state.auth.problem?.let { return stringResource(StatusText.explain(it)) }
    if (!state.auth.phase.isOnline) return stringResource(StatusText.detail(state.auth.phase))
    val session = state.session?.takeIf { it.exactStart } ?: return stringResource(R.string.fact_found_online)
    // The record is written a moment after the session starts; until then the latest one is about an earlier day.
    val signIn = state.history.firstOrNull { it.kind == HistoryKind.SignedIn && it.wallMillis >= session.since.wallMillis }
        ?: return stringResource(R.string.state_signed_in_detail)
    val moment = moment(signIn.wallMillis)
    return if (signIn.seconds == null) {
        stringResource(if (signIn.automatic) R.string.online_auto else R.string.online_manual, moment)
    } else {
        pluralStringResource(
            if (signIn.automatic) R.plurals.online_auto_timed else R.plurals.online_manual_timed,
            signIn.seconds,
            moment,
            signIn.seconds
        )
    }
}

@Composable
private fun Controls(state: UiState, actions: HomeActions) {
    val phase = state.auth.phase
    when {
        phase == AuthPhase.NotConfigured || state.auth.problem == Problem.PhoneMissing -> MainButton(
            stringResource(R.string.action_setup),
            actions.setUp
        )

        phase == AuthPhase.WifiOff || phase == AuthPhase.WaitingForNetwork || phase == AuthPhase.NetworkChanged -> {
            Week(state, actions.openRecords)
            AutomaticOff(state, actions)
            QuietButton(stringResource(R.string.action_wifi), actions.openWifi)
        }

        phase == AuthPhase.CertificateMismatch -> MainButton(stringResource(R.string.action_reconfirm), actions.reconfirm)

        phase == AuthPhase.AwaitingCode -> {
            CodeEntry(state.auth.problem == Problem.CodeRejected, actions.enterCode)
            QuietButton(stringResource(R.string.action_stop), actions.stop)
        }

        phase.isWorking -> {
            if (phase == AuthPhase.VerifyingCode || phase == AuthPhase.Submitting) CodeAccepted()
            QuietButton(stringResource(R.string.action_stop), actions.stop)
        }

        phase.isOnline -> {
            Week(state, actions.openRecords)
            AutomaticOff(state, actions)
            QuietButton(stringResource(R.string.action_recheck), actions.signIn)
        }

        phase == AuthPhase.Connected -> QuietButton(stringResource(R.string.action_recheck), actions.signIn)

        else -> {
            val again = phase.kind == Kind.Attention && phase != AuthPhase.SignInRequired && phase != AuthPhase.Expired
            MainButton(stringResource(if (again) R.string.action_retry else R.string.action_signin), actions.signIn)
            if (state.auth.problem == Problem.CodeTimeout || state.auth.problem == Problem.PortalRejectedPhone) {
                QuietButton(stringResource(R.string.action_check_phone), actions.setUp)
            }
            if (!again) AutomaticOff(state, actions)
        }
    }
}

@Composable
private fun AutomaticOff(state: UiState, actions: HomeActions) {
    if (!state.automatic) QuietButton(stringResource(R.string.auto_off), { actions.setAutomatic(true) })
}

/** Seven doors for seven days: lit when it signed in by itself, half open when you did it, dark when it did not happen. */
@Composable
private fun Week(state: UiState, open: () -> Unit) {
    val zone = ZoneId.systemDefault()
    var today by remember { mutableStateOf(LocalDate.now(zone)) }
    LifecycleResumeEffect(Unit) {
        today = LocalDate.now(zone)
        onPauseOrDispose {}
    }
    val days = remember(state.history, today, zone) { week(state.history, today, zone) }
    val summary = stringResource(
        R.string.week_summary,
        days.count { it.mark == DayMark.Automatic },
        days.count { it.mark == DayMark.Manual }
    )
    val locale = currentLocale()
    Column(
        Modifier.fillMaxWidth().clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = open)
            .semantics(mergeDescendants = true) { contentDescription = summary }.padding(vertical = 8.dp),
        Arrangement.spacedBy(12.dp)
    ) {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.week_title), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
            Text(
                stringResource(R.string.settings_history),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        Row(Modifier.fillMaxWidth().clearAndSetSemantics {}, Arrangement.SpaceBetween) {
            days.forEachIndexed { index, day ->
                val isToday = index == days.lastIndex
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmallDoor(
                        when (day.mark) {
                            DayMark.None -> 0f
                            DayMark.Manual -> 0.5f
                            DayMark.Automatic -> 1f
                        },
                        Modifier.size(28.dp, 38.dp)
                    )
                    Text(
                        if (isToday) stringResource(R.string.day_today) else day.date.dayOfWeek.getDisplayName(TextStyle.NARROW, locale),
                        color = if (isToday) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                        style = if (isToday) MaterialTheme.typography.labelSmall else MaterialTheme.typography.bodySmall
                    )
                }
            }
        }
    }
}

private const val USUAL_CODE_LENGTH = 6
private const val QUICK_CHECK = 1_000L
private const val MAX_CODE_LENGTH = 8
private const val MIN_CODE_LENGTH = 4

/** One small door per digit. They light up as the code comes in, whoever types it. */
@Composable
private fun CodeEntry(rejected: Boolean, submit: (String) -> Boolean) {
    HideFromRecents()
    // Deliberately not saveable: a code must not end up in saved instance state.
    val field = remember { TextFieldState() }
    var invalid by remember(rejected) { mutableStateOf(rejected) }
    val code = field.text.toString()
    LaunchedEffect(code) { if (code.isNotEmpty()) invalid = false }
    fun send() {
        if (submit(field.text.toString())) field.clearText() else invalid = true
    }
    val label = stringResource(R.string.code_label)
    Column(Modifier.fillMaxWidth(), Arrangement.spacedBy(10.dp), Alignment.CenterHorizontally) {
        BasicTextField(
            field,
            Modifier.semantics { contentDescription = label }.heightIn(min = 48.dp),
            inputTransformation = { keep(MAX_CODE_LENGTH, Char::isDigit) },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword, imeAction = ImeAction.Done),
            onKeyboardAction = { send() },
            lineLimits = TextFieldLineLimits.SingleLine,
            decorator = { inner ->
                Box {
                    CodeDoors(code)
                    Box(Modifier.matchParentSize().alpha(0f)) { inner() }
                }
            }
        )
        if (invalid) {
            Text(
                stringResource(if (rejected) R.string.problem_code_rejected else R.string.code_invalid),
                color = MaterialTheme.room.attention,
                textAlign = TextAlign.Center,
                style = MaterialTheme.typography.bodyMedium
            )
        }
        if (code.length >= MIN_CODE_LENGTH) MainButton(stringResource(R.string.code_submit), ::send)
    }
}

@Composable
private fun CodeDoors(code: String) = Row(
    Modifier.clearAndSetSemantics {},
    Arrangement.spacedBy(if (code.length > USUAL_CODE_LENGTH) 6.dp else 12.dp)
) {
    repeat(maxOf(USUAL_CODE_LENGTH, code.length)) { index ->
        val digit = code.getOrNull(index)
        SmallDoor(if (digit != null) 1f else 0f, Modifier.size(32.dp, 42.dp)) {
            if (digit != null) {
                Text(digit.toString(), Modifier.padding(top = 4.dp), color = MaterialTheme.room.onLit, style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun CodeAccepted() {
    var lit by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { lit = true }
    Row(Modifier.fillMaxWidth().padding(bottom = 10.dp), Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
        repeat(USUAL_CODE_LENGTH) { SmallDoor(if (lit) 1f else 0f, Modifier.size(32.dp, 42.dp), delayMillis = it * 80) }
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

/** "Today 08:52". */
@Composable
fun moment(wallMillis: Long): String {
    val date = Instant.ofEpochMilli(wallMillis).atZone(ZoneId.systemDefault()).toLocalDate()
    return stringResource(R.string.moment, dayName(date), clock(wallMillis))
}

@Composable
fun dayName(date: LocalDate): String {
    val today = LocalDate.now()
    val locale = currentLocale()
    return when (date) {
        today -> stringResource(R.string.day_today)

        today.minusDays(1) -> stringResource(R.string.day_yesterday)

        // The year is left out: nothing the app shows is older than a few weeks.
        else -> SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "MMMdE"), locale)
            .format(Date.from(date.atStartOfDay(ZoneId.systemDefault()).toInstant()))
    }
}

@Composable
fun clock(wallMillis: Long): String {
    val locale = currentLocale()
    val skeleton = if (DateFormat.is24HourFormat(LocalContext.current)) "Hm" else "hm"
    return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, skeleton), locale).format(Date(wallMillis))
}
