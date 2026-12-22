package io.github.imalpacat.tidepass.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import io.github.imalpacat.tidepass.R

val Edge = 24.dp
private val ReadableWidth = 600.dp

/** A secondary screen: back arrow, large title, one readable column. */
@Composable
fun Page(title: String, onBack: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Scaffold { insets ->
        Box(Modifier.fillMaxSize().padding(insets), contentAlignment = Alignment.TopCenter) {
            Column(Modifier.widthIn(max = ReadableWidth).fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = 32.dp)) {
                IconButton(onBack, Modifier.padding(start = 12.dp, top = 4.dp)) {
                    Icon(painterResource(R.drawable.ic_back), stringResource(R.string.nav_back))
                }
                Text(
                    title,
                    Modifier.padding(horizontal = Edge, vertical = 12.dp).semantics { heading() },
                    style = MaterialTheme.typography.headlineSmall
                )
                content()
            }
        }
    }
}

@Composable
fun SectionTitle(text: String) = Text(
    text,
    Modifier.padding(start = Edge, end = Edge, top = 24.dp, bottom = 4.dp).semantics { heading() },
    style = MaterialTheme.typography.labelMedium,
    color = MaterialTheme.colorScheme.primary
)

@Composable
fun SettingRow(title: String, detail: String? = null, attention: Boolean = false, onClick: (() -> Unit)? = null) {
    val action = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    Column(action.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = Edge, vertical = 12.dp), Arrangement.Center) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        if (detail != null) RowDetail(detail, if (attention) MaterialTheme.tide.attention else MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun SwitchRow(
    title: String,
    detail: String?,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    padding: PaddingValues = PaddingValues(horizontal = Edge, vertical = 12.dp)
) {
    Row(
        modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange).heightIn(min = 56.dp).padding(padding),
        Arrangement.spacedBy(16.dp),
        Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) RowDetail(detail)
        }
        Switch(checked, onCheckedChange = null)
    }
}

@Composable
fun ChoiceRow(title: String, detail: String?, selected: Boolean, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 56.dp).padding(horizontal = Edge, vertical = 12.dp),
        Arrangement.spacedBy(16.dp),
        if (detail == null) Alignment.CenterVertically else Alignment.Top
    ) {
        RadioButton(selected, onClick = null)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) RowDetail(detail)
        }
    }
}

@Composable
private fun RowDetail(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = color)

@Composable
fun Hairline() = HorizontalDivider(Modifier.padding(horizontal = Edge), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun Paragraph(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.padding(horizontal = Edge),
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
fun MainButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, quiet: Boolean = false) {
    Button(
        onClick,
        modifier.fillMaxWidth().heightIn(min = 56.dp),
        enabled,
        shape = MaterialTheme.shapes.large,
        colors = if (quiet) {
            ButtonDefaults.buttonColors(MaterialTheme.colorScheme.surfaceContainerHighest, MaterialTheme.colorScheme.onSurface)
        } else {
            ButtonDefaults.buttonColors()
        }
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun Mark(modifier: Modifier = Modifier) = Icon(painterResource(R.drawable.ic_mark), null, modifier.size(28.dp), MaterialTheme.colorScheme.primary)

@Composable
fun BottomActions(content: @Composable ColumnScope.() -> Unit) = Column(
    Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = Edge, vertical = 16.dp),
    Arrangement.spacedBy(8.dp),
    Alignment.CenterHorizontally,
    content
)
