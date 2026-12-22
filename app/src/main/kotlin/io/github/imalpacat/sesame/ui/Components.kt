package io.github.imalpacat.sesame.ui

import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.imalpacat.sesame.R
import io.github.imalpacat.sesame.ui.room.LocalRoom
import io.github.imalpacat.sesame.ui.room.Slot

val Edge = 28.dp

/** Side by side needs space. With large type, values go under their names instead. */
@Composable
fun largeType(): Boolean = LocalDensity.current.fontScale > 1.3f

private val ReadableWidth = 600.dp

/**
 * A screen in front of the door: words above it, controls below it, and the door in whatever space is left.
 * On wide screens the words take the left half and the door the right one.
 */
@Composable
fun Stage(
    header: @Composable ColumnScope.() -> Unit,
    footer: @Composable ColumnScope.() -> Unit,
    modifier: Modifier = Modifier,
    door: @Composable () -> Unit = {}
) {
    val room = LocalRoom.current
    var frame by remember { mutableStateOf<LayoutCoordinates?>(null) }
    BoxWithConstraints(modifier.fillMaxSize().onPlaced { frame = it }.windowInsetsPadding(WindowInsets.safeDrawing)) {
        val wide = maxWidth > maxHeight * 1.15f
        val height = maxHeight
        Row(Modifier.fillMaxSize()) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).heightIn(min = height)) {
                header()
                Box(
                    Modifier.fillMaxWidth().weight(1f).onPlaced { space ->
                        val whole = frame?.takeIf { it.isAttached } ?: return@onPlaced
                        val gap = whole.localBoundingBoxOf(space, clipBounds = false)
                        room.slot = Slot(gap.top / whole.size.height, gap.bottom / whole.size.height, wide)
                    }
                ) { if (!wide) door() }
                Column(
                    Modifier.widthIn(max = ReadableWidth).align(Alignment.CenterHorizontally)
                        .padding(start = Edge, end = Edge, top = 12.dp, bottom = 20.dp),
                    content = footer
                )
            }
            if (wide) Box(Modifier.weight(1f).fillMaxHeight()) { door() }
        }
    }
}

@Composable
fun TopBar(network: String? = null, onBack: (() -> Unit)? = null, actions: @Composable RowScope.() -> Unit = {}) = Row(
    Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(start = if (onBack == null) Edge else 14.dp, end = 14.dp),
    Arrangement.spacedBy(10.dp),
    Alignment.CenterVertically
) {
    if (onBack != null) IconButton(onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.nav_back)) }
    Icon(painterResource(R.drawable.ic_mark), null, Modifier.size(24.dp))
    Text(stringResource(R.string.app_name), style = MaterialTheme.typography.titleMedium)
    Text(
        if (largeType()) "" else network.orEmpty(),
        Modifier.weight(1f),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    actions()
}

@Composable
fun Title(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(horizontal = Edge).semantics { heading() }, style = MaterialTheme.typography.displaySmall)

/** A screen on the wall or the floor. The arrow points to where the door is. */
@Composable
fun Page(title: String, onBack: () -> Unit, arrow: Int = R.drawable.ic_back, content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(Modifier.windowInsetsPadding(WindowInsets.safeDrawing).widthIn(max = ReadableWidth).fillMaxWidth().padding(bottom = 32.dp)) {
            IconButton(onBack, Modifier.padding(start = 14.dp, top = 4.dp)) {
                Icon(painterResource(arrow), stringResource(R.string.nav_back))
            }
            Title(title, Modifier.padding(top = 4.dp, bottom = 16.dp))
            content()
        }
    }
}

/** Name on the left, current value on the right. */
@Composable
fun SettingRow(title: String, value: String? = null, attention: Boolean = false, onClick: (() -> Unit)? = null) {
    val action = if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier
    val color = if (attention) MaterialTheme.room.attention else MaterialTheme.colorScheme.onSurfaceVariant
    if (largeType()) {
        Column(action.fillMaxWidth().padding(horizontal = Edge, vertical = 14.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (value != null) RowDetail(value, color)
        }
        Hairline()
        return
    }
    Row(
        action.fillMaxWidth().padding(horizontal = Edge).heightIn(min = 56.dp).padding(vertical = 14.dp),
        Arrangement.spacedBy(20.dp),
        Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        if (value != null) {
            Text(
                value,
                Modifier.weight(1.15f),
                color = color,
                textAlign = TextAlign.End,
                style = MaterialTheme.typography.bodyLarge
            )
        }
    }
    Hairline()
}

/** For steps that need a sentence of explanation. */
@Composable
fun ExplainedRow(title: String, detail: String, attention: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.clickable(role = Role.Button, onClick = onClick).fillMaxWidth().padding(horizontal = Edge, vertical = 14.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        RowDetail(detail, if (attention) MaterialTheme.room.attention else MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Hairline()
}

@Composable
fun SwitchRow(title: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(checked, role = Role.Switch, onValueChange = onChange)
            .padding(horizontal = Edge).heightIn(min = 56.dp),
        Arrangement.spacedBy(20.dp),
        Alignment.CenterVertically
    ) {
        Text(title, Modifier.weight(1f).padding(vertical = 14.dp), style = MaterialTheme.typography.bodyLarge)
        Switch(
            checked,
            onCheckedChange = null,
            colors = SwitchDefaults.colors(
                uncheckedThumbColor = Color.White,
                uncheckedTrackColor = MaterialTheme.room.unlit,
                uncheckedBorderColor = Color.Transparent
            )
        )
    }
    Hairline()
}

@Composable
fun ChoiceRow(title: String, detail: String?, selected: Boolean, inset: Boolean = true, onSelect: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().selectable(selected, role = Role.RadioButton, onClick = onSelect)
            .heightIn(min = 56.dp).padding(horizontal = if (inset) Edge else 0.dp, vertical = 12.dp),
        Arrangement.spacedBy(20.dp),
        Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            if (detail != null) RowDetail(detail)
        }
        RadioButton(selected, onClick = null)
    }
}

@Composable
private fun RowDetail(text: String, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) =
    Text(text, Modifier.padding(top = 2.dp), style = MaterialTheme.typography.bodyMedium, color = color)

@Composable
fun Hairline(inset: Boolean = true) =
    HorizontalDivider(Modifier.padding(horizontal = if (inset) Edge else 0.dp), color = MaterialTheme.colorScheme.outlineVariant)

@Composable
fun Paragraph(text: String, modifier: Modifier = Modifier) = Text(
    text,
    modifier.padding(horizontal = Edge),
    style = MaterialTheme.typography.bodyLarge,
    color = MaterialTheme.colorScheme.onSurfaceVariant
)

@Composable
fun MainButton(text: String, onClick: () -> Unit) =
    Button(onClick, Modifier.fillMaxWidth().heightIn(min = 56.dp), shape = MaterialTheme.shapes.large) {
        Text(text, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }

@Composable
fun QuietButton(text: String, onClick: () -> Unit) =
    TextButton(onClick, Modifier.fillMaxWidth().heightIn(min = 48.dp), shape = MaterialTheme.shapes.large) {
        Text(text, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.labelLarge, textAlign = TextAlign.Center)
    }

/** The outline of the door, also half of the app's mark. */
fun archPath(size: Size): Path = Path().apply {
    val radius = size.width / 2
    moveTo(0f, size.height)
    lineTo(0f, radius)
    arcTo(Rect(0f, 0f, size.width, size.width), 180f, 180f, false)
    lineTo(size.width, size.height)
    close()
}

/** A small door: dark, lit, or standing half open. */
@Composable
fun SmallDoor(lit: Float, modifier: Modifier = Modifier, delayMillis: Int = 0, content: @Composable () -> Unit = {}) {
    val colors = MaterialTheme.room
    val light by animateColorAsState(if (lit > 0) colors.lit else colors.lit.copy(alpha = 0f), tween(260, delayMillis), label = "lit")
    Box(modifier.defaultMinSize(28.dp, 38.dp), Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val line = 1.5.dp.toPx()
            inset(line / 2) {
                val arch = archPath(size)
                clipRect(left = size.width * (1 - lit.coerceAtLeast(0.5f)).takeIf { lit < 1f && lit > 0f }.let { it ?: 0f }) { drawPath(arch, light) }
                drawPath(arch, colors.unlit, style = Stroke(line))
            }
        }
        content()
    }
}

/** The recent-apps thumbnail must not show a phone number or a code while it is being typed. */
@Composable
fun HideFromRecents() {
    val activity = LocalActivity.current ?: return
    if (Build.VERSION.SDK_INT < 33) return
    DisposableEffect(activity) {
        activity.setRecentsScreenshotEnabled(false)
        onDispose { activity.setRecentsScreenshotEnabled(true) }
    }
}
