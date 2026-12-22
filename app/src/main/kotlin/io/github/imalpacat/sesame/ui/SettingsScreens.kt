package io.github.imalpacat.sesame.ui

import android.content.ClipData
import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import io.github.imalpacat.sesame.BuildConfig
import io.github.imalpacat.sesame.R
import io.github.imalpacat.sesame.core.portal.PortalTrust
import io.github.imalpacat.sesame.data.CodeAccess
import io.github.imalpacat.sesame.data.HistoryEntry
import io.github.imalpacat.sesame.data.HistoryKind
import io.github.imalpacat.sesame.data.ThemeChoice
import io.github.imalpacat.sesame.diagnostics.DiagnosticLine
import java.text.DateFormat
import java.time.ZoneId
import java.util.Date
import kotlinx.coroutines.launch

enum class Language(val tag: String, val label: Int) {
    System("", R.string.language_system),
    Chinese("zh-CN", R.string.language_zh),
    English("en", R.string.language_en)
}

/** Facts about the device that only the activity can look up; refreshed whenever it resumes. */
data class DeviceStatus(
    val notificationsAllowed: Boolean = true,
    val backgroundUnrestricted: Boolean = true,
    val smsAllowed: Boolean = false,
    val language: Language = Language.Chinese
)

data class SettingsActions(
    val back: () -> Unit = {},
    val open: (Screen) -> Unit = {},
    val savePhone: (String) -> Boolean = { true },
    val setAutomatic: (Boolean) -> Unit = {},
    val setNetworkName: (String) -> Unit = {},
    val forgetPortal: () -> Unit = {},
    val setCodeAccess: (CodeAccess) -> Unit = {},
    val openNotificationSettings: () -> Unit = {},
    val setNotifySuccess: (Boolean) -> Unit = {},
    val setLanguage: (Language) -> Unit = {},
    val setTheme: (ThemeChoice) -> Unit = {},
    val openSource: () -> Unit = {},
    val erase: () -> Unit = {}
)

private val GroupGap = 28.dp

private enum class Sheet { Phone, Network, Portal, Access, Language, Theme, Erase }

@Composable
fun SettingsScreen(state: UiState, device: DeviceStatus, actions: SettingsActions) {
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    val close = { sheet = null }
    Page(stringResource(R.string.settings_title), actions.back, R.drawable.ic_down) {
        SwitchRow(stringResource(R.string.auto_title), state.automatic, actions.setAutomatic)
        SettingRow(stringResource(R.string.settings_phone), state.maskedPhone) { sheet = Sheet.Phone }
        SettingRow(stringResource(R.string.settings_access), stringResource(accessLabel(effectiveAccess(state, device)))) { sheet = Sheet.Access }
        SettingRow(
            stringResource(R.string.settings_portal),
            when (val trust = state.trust) {
                null -> stringResource(R.string.settings_portal_unset)
                is PortalTrust.OperatorDomain -> trust.name.removePrefix("*.")
                is PortalTrust.AcceptedCertificate -> stringResource(R.string.settings_portal_certificate)
            },
            onClick = if (state.trust == null) null else ({ sheet = Sheet.Portal })
        )
        SettingRow(stringResource(R.string.settings_network), state.networkName ?: stringResource(R.string.settings_network_unset)) {
            sheet = Sheet.Network
        }

        Spacer(Modifier.height(GroupGap))
        SettingRow(
            stringResource(R.string.settings_background),
            stringResource(if (device.backgroundUnrestricted) R.string.settings_background_ok else R.string.settings_background_limited),
            attention = !device.backgroundUnrestricted
        ) { actions.open(Screen.Background) }
        SettingRow(
            stringResource(R.string.settings_notifications),
            stringResource(if (device.notificationsAllowed) R.string.settings_notifications_on else R.string.settings_notifications_off),
            attention = !device.notificationsAllowed,
            onClick = actions.openNotificationSettings
        )
        SwitchRow(stringResource(R.string.settings_success), state.notifySuccess, actions.setNotifySuccess)

        Spacer(Modifier.height(GroupGap))
        SettingRow(stringResource(R.string.settings_language), stringResource(device.language.label)) { sheet = Sheet.Language }
        SettingRow(stringResource(R.string.settings_theme), stringResource(themeLabel(state.theme))) { sheet = Sheet.Theme }

        Spacer(Modifier.height(GroupGap))
        SettingRow(stringResource(R.string.settings_history)) { actions.open(Screen.History) }
        SettingRow(stringResource(R.string.settings_diagnostics)) { actions.open(Screen.Diagnostics) }
        SettingRow(stringResource(R.string.settings_privacy)) { actions.open(Screen.Privacy) }
        SettingRow(stringResource(R.string.settings_source), "GitHub", onClick = actions.openSource)
        SettingRow(stringResource(R.string.settings_version), BuildConfig.VERSION_NAME)
        SettingRow(stringResource(R.string.settings_erase)) { sheet = Sheet.Erase }
    }

    when (sheet) {
        Sheet.Phone -> PhoneDialog(actions.savePhone, close)

        Sheet.Network -> NameDialog(state.networkName.orEmpty(), actions.setNetworkName, close)

        Sheet.Portal -> ConfirmDialog(
            R.string.settings_portal_forget,
            R.string.settings_portal_forget_body,
            R.string.action_continue,
            actions.forgetPortal,
            close
        )

        Sheet.Erase -> ConfirmDialog(
            R.string.settings_erase_title,
            R.string.settings_erase_body,
            R.string.settings_erase_confirm,
            actions.erase,
            close
        )

        Sheet.Access -> ChoiceDialog(R.string.settings_access, close) {
            AccessChoices(effectiveAccess(state, device), inset = false) {
                actions.setCodeAccess(it)
                close()
            }
        }

        Sheet.Language -> ChoiceDialog(R.string.settings_language, close) {
            Language.entries.forEach {
                ChoiceRow(stringResource(it.label), null, it == device.language, inset = false) {
                    actions.setLanguage(it)
                    close()
                }
            }
        }

        Sheet.Theme -> ChoiceDialog(R.string.settings_theme, close) {
            ThemeChoice.entries.forEach {
                ChoiceRow(stringResource(themeLabel(it)), null, it == state.theme, inset = false) {
                    actions.setTheme(it)
                    close()
                }
            }
        }

        null -> Unit
    }
}

/** The permission can be revoked in system settings at any time; show what will actually happen. */
private fun effectiveAccess(state: UiState, device: DeviceStatus) =
    if (state.codeAccess == CodeAccess.HandsFree && !device.smsAllowed) CodeAccess.AskEachTime else state.codeAccess

private fun accessLabel(access: CodeAccess) = when (access) {
    CodeAccess.HandsFree -> R.string.access_hands_free
    CodeAccess.AskEachTime -> R.string.access_ask
}

private fun themeLabel(theme: ThemeChoice) = when (theme) {
    ThemeChoice.System -> R.string.theme_system
    ThemeChoice.Light -> R.string.theme_light
    ThemeChoice.Dark -> R.string.theme_dark
}

@Composable
private fun PhoneDialog(save: (String) -> Boolean, close: () -> Unit) {
    val phone = remember { TextFieldState() }
    var invalid by remember { mutableStateOf(false) }
    val submit = { if (save(phone.text.toString())) close() else invalid = true }
    AlertDialog(
        close,
        title = { Text(stringResource(R.string.settings_phone)) },
        text = {
            PhoneField(phone, invalid, { invalid = false }, submit)
        },
        confirmButton = { TextButton(submit) { Text(stringResource(R.string.action_save)) } },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun NameDialog(current: String, save: (String) -> Unit, close: () -> Unit) {
    var name by rememberSaveable { mutableStateOf(current) }
    AlertDialog(
        close,
        title = { Text(stringResource(R.string.settings_network)) },
        text = {
            OutlinedTextField(
                name,
                { name = it.take(32) },
                Modifier.fillMaxWidth(),
                singleLine = true,
                shape = MaterialTheme.shapes.medium,
                supportingText = { Text(stringResource(R.string.settings_network_hint)) }
            )
        },
        confirmButton = {
            TextButton({
                save(name)
                close()
            }) { Text(stringResource(R.string.action_save)) }
        },
        dismissButton = { TextButton(close) { Text(stringResource(R.string.action_cancel)) } }
    )
}

@Composable
private fun ConfirmDialog(title: Int, body: Int, confirm: Int, action: () -> Unit, close: () -> Unit) = AlertDialog(
    close,
    title = { Text(stringResource(title)) },
    text = { Text(stringResource(body)) },
    confirmButton = {
        TextButton({
            action()
            close()
        }) { Text(stringResource(confirm)) }
    },
    dismissButton = { TextButton(close) { Text(stringResource(R.string.action_cancel)) } }
)

@Composable
private fun ChoiceDialog(title: Int, close: () -> Unit, content: @Composable () -> Unit) = AlertDialog(
    close,
    title = { Text(stringResource(title)) },
    text = { Column { content() } },
    confirmButton = { TextButton(close) { Text(stringResource(R.string.action_cancel)) } }
)

@Composable
fun ApprovalDialog(approval: Approval, accept: () -> Unit, decline: () -> Unit) = AlertDialog(
    decline,
    title = { Text(stringResource(R.string.approval_title)) },
    text = {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (approval.domain != null) {
                Text(stringResource(R.string.approval_domain, approval.issuer))
                Text(approval.domain.removePrefix("*."), style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
                Text(stringResource(R.string.approval_domain_note))
            } else {
                Text(stringResource(R.string.approval_unknown))
                Text(
                    stringResource(R.string.approval_fingerprint, approval.fingerprint.take(16).chunked(4).joinToString(" ")),
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    },
    confirmButton = { TextButton(accept) { Text(stringResource(R.string.approval_accept)) } },
    dismissButton = { TextButton(decline) { Text(stringResource(R.string.approval_decline)) } }
)

/** Lies on the floor in front of the door, in the last of its light. */
@Composable
fun HistoryScreen(state: UiState, back: () -> Unit) = Page(stringResource(R.string.settings_history), back, R.drawable.ic_up) {
    val days = remember(state.history) { results(state.history, ZoneId.systemDefault()) }
    if (days.isEmpty()) Paragraph(stringResource(R.string.history_empty))
    days.entries.forEachIndexed { index, (date, entries) ->
        Text(
            dayName(date),
            Modifier.padding(start = Edge, end = Edge, top = if (index == 0) 0.dp else 24.dp).semantics { heading() },
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium
        )
        entries.forEach { Record(it) }
    }
}

@Composable
private fun Record(entry: HistoryEntry) {
    val result = when (entry.kind) {
        HistoryKind.SignedIn -> if (entry.automatic) R.string.history_automatic else R.string.history_manual
        HistoryKind.FoundOnline -> R.string.history_found_online
        else -> R.string.history_failed
    }
    val took = entry.seconds?.let { pluralStringResource(R.plurals.seconds, it, it) }
    Row(
        Modifier.fillMaxWidth().padding(horizontal = Edge).heightIn(min = 54.dp).padding(vertical = 10.dp).semantics(mergeDescendants = true) {},
        Arrangement.spacedBy(20.dp),
        Alignment.CenterVertically
    ) {
        Text(clock(entry.wallMillis), style = MaterialTheme.typography.titleLarge.copy(fontFeatureSettings = "tnum"))
        Column(Modifier.weight(1f)) {
            Text(stringResource(result), style = MaterialTheme.typography.bodyLarge)
            val detail = entry.problem?.let { stringResource(StatusText.explain(it)) } ?: took.takeIf { largeType() }
            detail?.let {
                Text(
                    it,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
        took?.takeUnless { largeType() }?.let {
            Text(
                it,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
    Hairline()
}

@Composable
fun DiagnosticsScreen(state: UiState, lines: List<DiagnosticLine>, back: () -> Unit) = Page(stringResource(R.string.settings_diagnostics), back) {
    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    val time = DateFormat.getTimeInstance(DateFormat.MEDIUM, currentLocale())
    val text = lines.joinToString("\n") { "${time.format(Date(it.wallMillis))}  ${it.step}  ${it.detail}" }
    Paragraph(stringResource(R.string.diagnostics_body))
    SettingRow(
        stringResource(R.string.diagnostics_wifi),
        stringResource(
            when (state.wifi) {
                WifiSummary.Off -> R.string.short_off
                WifiSummary.Disconnected -> R.string.short_waiting
                WifiSummary.Captive -> R.string.diagnostics_wifi_captive
                WifiSummary.Validated -> R.string.diagnostics_wifi_validated
                WifiSummary.Pending -> R.string.diagnostics_wifi_pending
            }
        )
    )
    state.knownGuestNetwork?.let {
        SettingRow(stringResource(R.string.diagnostics_known), stringResource(if (it) R.string.diagnostics_yes else R.string.diagnostics_no))
    }
    if (lines.isEmpty()) {
        Paragraph(stringResource(R.string.diagnostics_empty), Modifier.padding(top = 16.dp))
    } else {
        SelectionContainer {
            Text(
                text,
                Modifier.padding(horizontal = Edge, vertical = 16.dp),
                style = MaterialTheme.typography.bodySmall,
                fontFamily = FontFamily.Monospace
            )
        }
        TextButton(
            {
                scope.launch {
                    clipboard.setClipEntry(
                        ClipEntry(ClipData.newPlainText("Sesame", "${BuildConfig.VERSION_NAME} / Android ${Build.VERSION.SDK_INT}\n$text"))
                    )
                }
            },
            Modifier.padding(horizontal = 12.dp)
        ) { Text(stringResource(R.string.diagnostics_copy)) }
    }
}

@Composable
fun PrivacyScreen(back: () -> Unit) = Page(stringResource(R.string.settings_privacy), back) {
    listOf(
        R.string.privacy_1_title to R.string.privacy_1_body,
        R.string.privacy_2_title to R.string.privacy_2_body,
        R.string.privacy_3_title to R.string.privacy_3_body,
        R.string.privacy_4_title to R.string.privacy_4_body
    ).forEach { (title, body) ->
        Text(
            stringResource(title),
            Modifier.padding(start = Edge, end = Edge, top = 20.dp, bottom = 6.dp).semantics { heading() },
            style = MaterialTheme.typography.titleMedium
        )
        Paragraph(stringResource(body))
    }
}

data class BackgroundActions(val autostart: (() -> Unit)? = null, val battery: () -> Unit = {}, val permissions: () -> Unit = {})

@Composable
fun BackgroundScreen(device: DeviceStatus, handsFree: Boolean, actions: BackgroundActions, back: () -> Unit) =
    Page(stringResource(R.string.background_title), back) {
        Paragraph(stringResource(R.string.background_body), Modifier.padding(bottom = 12.dp))
        actions.autostart?.let {
            ExplainedRow(stringResource(R.string.background_autostart), stringResource(R.string.background_autostart_body), onClick = it)
        }
        ExplainedRow(
            stringResource(R.string.background_battery),
            stringResource(R.string.background_battery_body),
            attention = !device.backgroundUnrestricted,
            onClick = actions.battery
        )
        if (handsFree && actions.autostart != null) {
            ExplainedRow(stringResource(R.string.background_sms), stringResource(R.string.background_sms_body), onClick = actions.permissions)
        }
        Paragraph(stringResource(R.string.background_force_stop), Modifier.padding(top = 16.dp))
    }
