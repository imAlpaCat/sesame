package io.github.imalpacat.sesame.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldBuffer
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.imalpacat.sesame.R
import io.github.imalpacat.sesame.core.privacy.PhoneNumbers
import io.github.imalpacat.sesame.data.CodeAccess
import io.github.imalpacat.sesame.ui.room.Doorway
import io.github.imalpacat.sesame.ui.room.LocalRoom
import kotlinx.coroutines.flow.drop

data class OnboardingActions(val savePhone: (String) -> Boolean = { true }, val setCodeAccess: (CodeAccess) -> Unit = {}, val finish: () -> Unit = {})

/** How far the door stands open at each step. It opens fully once the first sign-in succeeds. */
private val opening = listOf(0f, 0.05f, 0.12f, 0.2f)

/** Four short steps. Permissions are asked for at the step that explains them, and refusing is always fine. */
@Composable
fun OnboardingScreen(actions: OnboardingActions) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var access by rememberSaveable { mutableStateOf(CodeAccess.HandsFree) }
    var denied by rememberSaveable { mutableStateOf(false) }
    // The number is personal data, so it is not kept in saved instance state either.
    val phone = remember { TextFieldState() }
    var phoneInvalid by remember { mutableStateOf(false) }
    val room = LocalRoom.current
    LaunchedEffect(step) { room.door = Doorway(opening[step], pace = 12f) }

    val permissions = rememberLauncherForActivityResult(RequestMultiplePermissions()) { granted ->
        if (granted[Manifest.permission.RECEIVE_SMS] == false) {
            access = CodeAccess.AskEachTime
            denied = true
        } else {
            actions.setCodeAccess(CodeAccess.HandsFree)
            step = 3
        }
    }
    val notifications = rememberLauncherForActivityResult(RequestMultiplePermissions()) { actions.finish() }

    fun next() {
        when (step) {
            1 -> {
                val number = phone.text.toString()
                if (PhoneNumbers.normalize(number) != null && actions.savePhone(number)) step = 2 else phoneInvalid = true
            }

            2 -> if (access == CodeAccess.HandsFree) {
                permissions.launch(arrayOf(Manifest.permission.RECEIVE_SMS))
            } else {
                actions.setCodeAccess(access)
                step = 3
            }

            3 -> if (Build.VERSION.SDK_INT >= 33) notifications.launch(arrayOf(Manifest.permission.POST_NOTIFICATIONS)) else actions.finish()

            else -> step++
        }
    }

    BackHandler(step > 0) { step-- }
    Stage(
        header = {
            TopBar(onBack = if (step > 0) ({ step-- }) else null)
            Words(step)
        },
        footer = {
            when (step) {
                1 -> PhoneField(phone, phoneInvalid, { phoneInvalid = false }, ::next, Modifier.padding(bottom = 20.dp))

                2 -> Column(Modifier.padding(bottom = 16.dp)) {
                    AccessChoices(access, inset = false) { access = it }
                    if (denied) Remark(R.string.access_denied)
                }

                3 -> Text(
                    stringResource(R.string.onboarding_terms),
                    Modifier.padding(bottom = 16.dp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
            val label = when (step) {
                0 -> R.string.action_setup
                3 -> R.string.onboarding_start
                else -> R.string.action_continue
            }
            MainButton(stringResource(label), ::next)
        }
    )
}

@Composable
private fun ColumnScope.Words(step: Int) {
    val (title, body) = when (step) {
        0 -> R.string.onboarding_welcome_title to R.string.onboarding_welcome_body
        1 -> R.string.onboarding_phone_title to R.string.onboarding_phone_body
        2 -> R.string.onboarding_access_title to R.string.onboarding_access_text
        else -> R.string.onboarding_ready_title to R.string.onboarding_ready_body
    }
    Title(stringResource(title), Modifier.padding(top = 4.dp))
    Paragraph(stringResource(body), Modifier.padding(top = 6.dp, bottom = 8.dp))
}

@Composable
private fun Remark(text: Int) = Text(
    stringResource(text),
    Modifier.padding(top = 8.dp),
    color = MaterialTheme.room.attention,
    style = MaterialTheme.typography.bodyMedium
)

/** Drops everything a field cannot use, so pasting "code: 123456" still works. */
fun TextFieldBuffer.keep(limit: Int, wanted: (Char) -> Boolean) {
    val text = asCharSequence()
    val kept = text.filter(wanted).take(limit)
    if (kept.length != text.length) replace(0, length, kept)
}

/** One big line to write on. The number is what this step is about, so it gets the size. */
@Composable
fun PhoneField(phone: TextFieldState, invalid: Boolean, onEdit: () -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    HideFromRecents()
    LaunchedEffect(phone) { snapshotFlow { phone.text.toString() }.drop(1).collect { onEdit() } }
    val label = stringResource(R.string.phone_label)
    val ink = MaterialTheme.colorScheme.onSurface
    val large = MaterialTheme.typography.headlineSmall
    Column(modifier.fillMaxWidth()) {
        BasicTextField(
            phone,
            Modifier.fillMaxWidth().semantics {
                contentDescription = label
                contentType = ContentType.PhoneNumber
            },
            inputTransformation = { keep(18) { it.isDigit() || it in "+ -" } },
            textStyle = large.copy(color = ink), lineLimits = TextFieldLineLimits.SingleLine, cursorBrush = SolidColor(ink),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
            onKeyboardAction = { onDone() },
            decorator = { field ->
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp), Arrangement.spacedBy(12.dp), Alignment.CenterVertically) {
                    Text("+86", color = MaterialTheme.colorScheme.onSurfaceVariant, style = large)
                    field()
                }
            }
        )
        HorizontalDivider(thickness = 1.5.dp, color = if (invalid) MaterialTheme.room.attention else MaterialTheme.room.unlit)
        if (invalid) Remark(R.string.phone_invalid)
    }
}

@Composable
fun AccessChoices(access: CodeAccess, inset: Boolean = true, onChange: (CodeAccess) -> Unit) {
    ChoiceRow(stringResource(R.string.access_hands_free), stringResource(R.string.access_hands_free_body), access == CodeAccess.HandsFree, inset) {
        onChange(CodeAccess.HandsFree)
    }
    Hairline(inset)
    ChoiceRow(stringResource(R.string.access_ask), stringResource(R.string.access_ask_body), access == CodeAccess.AskEachTime, inset) {
        onChange(CodeAccess.AskEachTime)
    }
}
