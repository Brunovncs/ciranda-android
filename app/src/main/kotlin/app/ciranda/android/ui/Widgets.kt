package app.ciranda.android.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.SliderState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

// The desktop's building blocks (`widgets.rs`) at a thumb's size. Those that take the name of a
// Material one stand in for it: no screen uses Material's own.

/** A section's label: small capitals in mono. */
@Composable
fun Label(text: String, modifier: Modifier = Modifier, heading: Boolean = false) {
    Text(
        text.uppercase(), modifier.then(if (heading) Modifier.semantics { heading() } else Modifier),
        style = MonoSmall, fontWeight = FontWeight.SemiBold, color = LocalPalette.current.faint,
    )
}

/** One of the rounded cards a screen is laid out in. */
@Composable
fun Modifier.pane(): Modifier {
    val p = LocalPalette.current
    return clip(Radius.Pane).background(p.surface).border(1.dp, p.border, Radius.Pane)
}

/** A row in a list: its corners, and its fill while picked. */
@Composable
fun Modifier.listRow(selected: Boolean = false): Modifier {
    val p = LocalPalette.current
    return padding(horizontal = 6.dp).fillMaxWidth().clip(Radius.Inner).background(if (selected) p.layerHover else Color.Transparent)
}

enum class Kind { Primary, Standard, Danger }

@Composable
fun Button(onClick: () -> Unit, modifier: Modifier = Modifier, kind: Kind = Kind.Primary, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    val p = LocalPalette.current
    val (fill, edge, ink) = when (kind) {
        Kind.Primary -> Triple(p.accent, p.accent, p.onAccent)
        Kind.Standard -> Triple(p.raised, p.strong, p.text)
        Kind.Danger -> Triple(p.danger, p.danger, Color.White)
    }
    Pressable(onClick, modifier.alpha(if (enabled) 1f else 0.45f), enabled, fill, edge, ink, if (kind == Kind.Standard) FontWeight.Medium else FontWeight.SemiBold, content)
}

/** A button of words alone, in the accent. */
@Composable
fun TextButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, content: @Composable RowScope.() -> Unit) {
    Pressable(
        onClick, modifier.alpha(if (enabled) 1f else 0.45f), enabled, Color.Transparent, Color.Transparent, LocalPalette.current.accentText, FontWeight.Medium, content,
    )
}

@Composable
private fun Pressable(
    onClick: () -> Unit, modifier: Modifier, enabled: Boolean, fill: Color, edge: Color, ink: Color, weight: FontWeight, content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier.heightIn(min = 46.dp).clip(Radius.Control).background(fill).border(1.dp, edge, Radius.Control)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalContentColor provides ink) {
            ProvideTextStyle(MaterialTheme.typography.labelLarge.copy(fontWeight = weight)) { content() }
        }
    }
}

/** A square button holding only an icon, on a [fill] of its own when it has to stand out. */
@Composable
fun IconButton(onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, fill: Color = Color.Transparent, content: @Composable () -> Unit) {
    Box(
        modifier.size(48.dp).padding(4.dp).clip(Radius.Icon).background(fill).clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .alpha(if (enabled) 1f else 0.45f),
        contentAlignment = Alignment.Center,
    ) { content() }
}

/** An icon on a small square of its own. */
@Composable
fun IconTile(icon: ImageVector, size: Dp = 40.dp, color: Color = LocalPalette.current.muted, fill: Color = LocalPalette.current.raised) {
    Box(Modifier.size(size).clip(Radius.Icon).background(fill), contentAlignment = Alignment.Center) {
        Icon(icon, null, Modifier.size(size * 0.48f), tint = color)
    }
}

/** The switch as it stands; its row is what is touched. */
@Composable
fun Switch(on: Boolean, enabled: Boolean = true) {
    val p = LocalPalette.current
    val track by animateColorAsState(if (on) p.accent else p.well, label = "track")
    val edge by animateColorAsState(if (on) p.accent else p.strong, label = "edge")
    val knob by animateColorAsState(if (on) p.onAccent else p.muted, label = "knob")
    val at by animateDpAsState(if (on) 23.dp else 4.dp, spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMedium), label = "at")
    Box(Modifier.alpha(if (enabled) 1f else 0.45f).size(45.dp, 26.dp).clip(CircleShape).background(track).border(1.dp, edge, CircleShape)) {
        Box(Modifier.offset(at, 4.dp).size(18.dp).clip(CircleShape).background(knob))
    }
}

/** The tick box as it stands; its row is what is touched. */
@Composable
fun Checkbox(on: Boolean) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(7.dp)
    Box(
        Modifier.size(22.dp).clip(shape).background(if (on) p.accent else p.well).border(1.dp, if (on) p.accent else p.strong, shape),
        contentAlignment = Alignment.Center,
    ) { if (on) Icon(Glyph.Check, null, Modifier.size(16.dp), tint = p.onAccent) }
}

/** A row of choices, one of them picked. */
@Composable
fun <T> Segmented(choices: List<Pair<T, String>>, picked: T, modifier: Modifier = Modifier, onPick: (T) -> Unit) {
    val p = LocalPalette.current
    Row(
        modifier.fillMaxWidth().clip(Radius.Control).background(p.well).border(1.dp, p.border, Radius.Control).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        for ((value, name) in choices) {
            val on = value == picked
            Box(
                Modifier.weight(1f).heightIn(min = 42.dp).clip(Radius.Inner).background(if (on) p.accentSoft else Color.Transparent)
                    .selectable(on, role = Role.RadioButton) { onPick(value) }.padding(horizontal = 4.dp),
                contentAlignment = Alignment.Center,
            ) { Text(name, color = if (on) p.accentText else p.muted, style = MaterialTheme.typography.labelMedium, maxLines = 1) }
        }
    }
}

/** A level to drag: a thin track filled in the accent, with a tick at [mark] when it goes past the usual. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Slider(
    value: Float, onValueChange: (Float) -> Unit, modifier: Modifier = Modifier, valueRange: ClosedFloatingPointRange<Float> = 0f..1f, mark: Float? = null,
    onValueChangeFinished: () -> Unit,
) {
    val p = LocalPalette.current
    val color = if (mark != null && value > mark) p.warning else p.accent
    fun at(v: Float) = ((v - valueRange.start) / (valueRange.endInclusive - valueRange.start)).coerceIn(0f, 1f)
    val state = remember(valueRange) { SliderState(value, trackRange = valueRange) }
    // The value is the caller's; the slider's own copy follows it.
    SideEffect { if (state.value != value) state.value = value }
    androidx.compose.material3.Slider(
        state,
        {
            state.value = it
            onValueChange(it)
        },
        modifier, onValueChangeFinished = onValueChangeFinished,
        thumb = { Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White).border(3.dp, color, CircleShape)) },
        track = {
            Box(Modifier.fillMaxWidth().height(14.dp), contentAlignment = Alignment.CenterStart) {
                Box(Modifier.fillMaxWidth().height(5.dp).clip(CircleShape).background(if (p.dark) p.well else p.border))
                Box(Modifier.fillMaxWidth(at(value)).height(5.dp).clip(CircleShape).background(color))
                mark?.let { Row(Modifier.fillMaxWidth(at(it)), horizontalArrangement = Arrangement.End) { Box(Modifier.width(2.dp).fillMaxHeight().background(p.faint)) } }
            }
        },
    )
}

/** A field with its label over it. */
@Composable
fun Field(
    value: String, onValueChange: (String) -> Unit, label: String?, modifier: Modifier = Modifier, placeholder: String = "", enabled: Boolean = true, isError: Boolean = false,
    leading: (@Composable () -> Unit)? = null, trailing: (@Composable () -> Unit)? = null, textStyle: TextStyle = MaterialTheme.typography.bodyLarge,
    visualTransformation: VisualTransformation = VisualTransformation.None, keyboardOptions: KeyboardOptions = KeyboardOptions.Default, keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    val p = LocalPalette.current
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    BasicTextField(
        value, onValueChange, modifier, enabled = enabled, singleLine = true, textStyle = textStyle.copy(color = p.text), cursorBrush = SolidColor(p.accent),
        visualTransformation = visualTransformation, keyboardOptions = keyboardOptions, keyboardActions = keyboardActions, interactionSource = touches,
    ) { inner ->
        Column {
            label?.let { Label(it, Modifier.padding(bottom = 6.dp)) }
            Row(
                Modifier.fillMaxWidth().height(50.dp).clip(Radius.Control).background(p.raised)
                    .border(1.dp, if (isError) p.danger else if (focused) p.accent else p.border, Radius.Control),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                leading?.let {
                    Spacer(Modifier.width(14.dp))
                    it()
                }
                Box(Modifier.weight(1f).padding(start = if (leading == null) 14.dp else 10.dp, end = if (trailing == null) 14.dp else 0.dp)) {
                    if (value.isEmpty()) Text(placeholder, color = p.faint, style = textStyle, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    inner()
                }
                trailing?.invoke()
            }
        }
    }
}

@Composable
fun AlertDialog(
    onDismissRequest: () -> Unit, title: @Composable () -> Unit, text: @Composable () -> Unit, confirmButton: @Composable () -> Unit, dismissButton: @Composable (() -> Unit)? = null,
) {
    val p = LocalPalette.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest, confirmButton, Modifier.border(1.dp, p.strong, Radius.Dialog), dismissButton, title = title, text = text,
        shape = Radius.Dialog, containerColor = p.surface, titleContentColor = p.text, textContentColor = p.muted, tonalElevation = 0.dp,
    )
}

@Composable
fun DropdownMenu(open: Boolean, onDismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    androidx.compose.material3.DropdownMenu(
        open, onDismiss, shape = Radius.Menu, containerColor = p.popover, tonalElevation = 0.dp, border = BorderStroke(1.dp, p.strong), content = content,
    )
}

@Composable
fun MenuItem(icon: ImageVector, text: String, danger: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.padding(horizontal = 6.dp).fillMaxWidth().clip(Radius.Inner).clickable(role = Role.Button, onClick = onClick).heightIn(min = 46.dp).padding(start = 12.dp, end = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, null, Modifier.size(20.dp), tint = if (danger) p.danger else p.muted)
        Spacer(Modifier.width(12.dp))
        Text(text, color = if (danger) p.danger else p.text, style = MaterialTheme.typography.bodyMedium)
    }
}

/** A sheet from the bottom. Without a [handle] its content reaches the top edge. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun BottomSheet(onDismiss: () -> Unit, handle: Boolean = true, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPalette.current
    androidx.compose.material3.ModalBottomSheet(
        onDismiss, shape = RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp), containerColor = p.surface, contentColor = p.text,
        dragHandle = if (handle) ({ SheetHandle(p.strong) }) else null, content = content,
    )
}

@Composable
fun SheetHandle(color: Color, modifier: Modifier = Modifier) {
    Box(modifier.padding(vertical = 12.dp).size(36.dp, 4.dp).clip(CircleShape).background(color))
}
