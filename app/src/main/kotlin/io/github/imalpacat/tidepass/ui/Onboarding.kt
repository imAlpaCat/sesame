package io.github.imalpacat.tidepass.ui

import android.Manifest
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.autofill.ContentType
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentType
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.imalpacat.tidepass.R
import io.github.imalpacat.tidepass.core.privacy.PhoneNumbers
import io.github.imalpacat.tidepass.data.CodeAccess

data class OnboardingActions(val savePhone: (String) -> Boolean = { true }, val setCodeAccess: (CodeAccess) -> Unit = {}, val finish: () -> Unit = {})

/** Four short steps. Permissions are asked for at the step that explains them, and refusing is always fine. */
@Composable
fun OnboardingScreen(actions: OnboardingActions) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    var access by rememberSaveable { mutableStateOf(CodeAccess.HandsFree) }
    var denied by rememberSaveable { mutableStateOf(false) }
    // The number is personal data, so it is not kept in saved instance state either.
    var phone by remember { mutableStateOf("") }
    var phoneInvalid by remember { mutableStateOf(false) }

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
            1 -> if (PhoneNumbers.normalize(phone) != null && actions.savePhone(phone)) step = 2 else phoneInvalid = true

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
    Scaffold(
        Modifier.imePadding(),
        bottomBar = {
            BottomActions {
                val label = when (step) {
                    0 -> R.string.action_setup
                    3 -> R.string.onboarding_start
                    else -> R.string.action_continue
                }
                MainButton(stringResource(label), ::next, Modifier.widthIn(max = 552.dp))
            }
        }
    ) { insets ->
        BoxWithConstraints(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            val room = maxHeight
            AnimatedContent(step, label = "step") { shown ->
                Column(Modifier.widthIn(max = 600.dp).fillMaxWidth().verticalScroll(rememberScrollState()).heightIn(min = room)) {
                    if (shown > 0) {
                        IconButton({ step-- }, Modifier.padding(start = 12.dp, top = 4.dp)) {
                            Icon(painterResource(R.drawable.ic_back), stringResource(R.string.nav_back))
                        }
                    }
                    when (shown) {
                        0 -> Welcome()

                        1 -> PhoneStep(phone, phoneInvalid, {
                            phone = it
                            phoneInvalid = false
                        }, ::next)

                        2 -> AccessStep(access, denied) { access = it }

                        else -> StepText(R.string.onboarding_ready_title, R.string.onboarding_ready_body) {
                            Paragraph(stringResource(R.string.onboarding_terms))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ColumnScope.Welcome() {
    Mark(Modifier.padding(start = Edge, top = 48.dp).size(56.dp))
    Text(
        stringResource(R.string.onboarding_welcome_title),
        Modifier.padding(horizontal = Edge, vertical = 24.dp).semantics { heading() },
        style = MaterialTheme.typography.displaySmall
    )
    Paragraph(stringResource(R.string.onboarding_welcome_body))
    Spacer(Modifier.height(12.dp))
    Paragraph(stringResource(R.string.onboarding_welcome_local))
    TideGauge(0.62f, moving = false, description = null, modifier = Modifier.fillMaxWidth().padding(top = 32.dp).weight(1f))
}

@Composable
private fun ColumnScope.StepText(title: Int, body: Int, content: @Composable ColumnScope.() -> Unit) {
    Text(
        stringResource(title),
        Modifier.padding(horizontal = Edge, vertical = 12.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineSmall
    )
    Paragraph(stringResource(body))
    Column(Modifier.padding(top = 16.dp), Arrangement.spacedBy(4.dp), content = content)
}

@Composable
private fun ColumnScope.PhoneStep(phone: String, invalid: Boolean, onChange: (String) -> Unit, onDone: () -> Unit) =
    StepText(R.string.onboarding_phone_title, R.string.onboarding_phone_body) {
        PhoneField(phone, invalid, onChange, onDone, Modifier.padding(horizontal = Edge))
    }

@Composable
fun PhoneField(phone: String, invalid: Boolean, onChange: (String) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) = OutlinedTextField(
    phone, { onChange(it.filter { c -> c.isDigit() || c == '+' || c == ' ' || c == '-' }.take(18)) },
    modifier.fillMaxWidth().semantics { contentType = ContentType.PhoneNumber },
    label = { Text(stringResource(R.string.phone_label)) }, prefix = { Text("+86 ") }, singleLine = true, isError = invalid,
    supportingText = if (invalid) ({ Text(stringResource(R.string.phone_invalid)) }) else null,
    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone, imeAction = ImeAction.Done),
    keyboardActions = KeyboardActions(onDone = { onDone() }), shape = MaterialTheme.shapes.medium
)

@Composable
private fun AccessStep(access: CodeAccess, denied: Boolean, onChange: (CodeAccess) -> Unit) {
    Text(
        stringResource(R.string.onboarding_access_title),
        Modifier.padding(horizontal = Edge, vertical = 12.dp).semantics { heading() },
        style = MaterialTheme.typography.headlineSmall
    )
    AccessChoices(access, onChange)
    if (denied) {
        Text(
            stringResource(R.string.access_denied),
            Modifier.padding(horizontal = Edge, vertical = 12.dp),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.tide.attention
        )
    }
}

@Composable
fun AccessChoices(access: CodeAccess, onChange: (CodeAccess) -> Unit) {
    ChoiceRow(
        stringResource(R.string.access_hands_free),
        stringResource(R.string.access_hands_free_body),
        access == CodeAccess.HandsFree,
        { onChange(CodeAccess.HandsFree) }
    )
    ChoiceRow(
        stringResource(R.string.access_ask),
        stringResource(R.string.access_ask_body),
        access == CodeAccess.AskEachTime,
        { onChange(CodeAccess.AskEachTime) }
    )
}
