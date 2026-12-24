package app.ciranda.android.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RichTooltip
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.rememberTooltipState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.ciranda.android.Engine
import app.ciranda.android.Pictures
import app.ciranda.android.Role as UserRole
import java.text.DateFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** English or Portuguese, as the settings say, or the phone's language. */
fun tr(en: String, pt: String): String {
    // `Engine.language` is Compose state: whatever shows text through here is drawn again when it changes.
    val lang = Engine.language.ifEmpty { Locale.getDefault().language }
    return if (lang.startsWith("pt")) pt else en
}

/** A colour of its own for each name, worked out as the desktop does: someone has the same one on both. */
fun nameColor(name: String): Color {
    val hash = name.encodeToByteArray().fold(7u) { h, b -> h * 31u + b.toUByte().toUInt() }
    return Color.hsl((hash % 360u).toFloat(), 0.45f, 0.42f)
}

@Composable
fun Avatar(name: String, hash: String?, size: Dp = 40.dp, speaking: Boolean = false, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    // The ring comes and goes rather than blinking: someone who pauses between words flickers otherwise.
    val ring by animateColorAsState(if (speaking) p.success else Color.Transparent, tween(140), label = "speaking")
    val pic = Pictures.get(hash)
    Box(
        modifier.size(size).drawWithContent {
            drawContent()
            // Around the picture with a gap; on the small ones, which sit side by side, on its edge.
            val out = if (size < 30.dp) (-1).dp.toPx() else 2.5.dp.toPx()
            if (ring.alpha > 0f) drawCircle(ring, this.size.minDimension / 2 + out, style = Stroke(2.dp.toPx()))
        }.clip(CircleShape).background(nameColor(name)),
        contentAlignment = Alignment.Center,
    ) {
        if (pic != null) {
            Image(pic, null, Modifier.size(size), contentScale = ContentScale.Crop)
        } else {
            Initials(name.filter { it.isLetterOrDigit() }.take(2), Color.White, size * 0.38f)
        }
    }
}

/** A server's picture, or its initials on the accent: a tile, where a person is a circle. */
@Composable
fun ServerTile(name: String, hash: String?, size: Dp, on: Boolean) {
    val p = LocalPalette.current
    val pic = Pictures.get(hash, "server")
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(if (on) p.accent else p.accentSoft), contentAlignment = Alignment.Center) {
        if (pic != null) {
            Image(pic, null, Modifier.size(size), contentScale = ContentScale.Crop)
        } else {
            val words = name.split(' ').mapNotNull { w -> w.firstOrNull { it.isLetterOrDigit() } }
            Initials(words.take(2).joinToString(""), if (on) p.onAccent else p.accentText, size * 0.375f)
        }
    }
}

@Composable
private fun Initials(text: String, color: Color, size: Dp) {
    // Follows the picture, not the phone's font size: the letters have only that much room.
    val sp = with(LocalDensity.current) { size.toSp() }
    Text(text.uppercase().ifEmpty { "?" }, color = color, fontWeight = FontWeight.SemiBold, fontSize = sp, lineHeight = sp, maxLines = 1)
}

/** The Ciranda mark in the accent; [pulsing], its bars rise and fall like a voice, for a wait. */
@Composable
fun BrandMark(size: Dp, modifier: Modifier = Modifier, pulsing: Boolean = false) {
    val p = LocalPalette.current
    val at = if (pulsing) {
        rememberInfiniteTransition(label = "mark").animateFloat(0f, PULSE_MS, infiniteRepeatable(tween(PULSE_MS.toInt(), easing = LinearEasing)), label = "mark")
    } else {
        null
    }
    Canvas(modifier.size(size)) {
        val side = this.size.width
        drawRoundRect(p.accent, cornerRadius = CornerRadius(side * 0.26f))
        BARS.forEachIndexed { i, rest ->
            val off = i - 2
            // The middle bar first, and the pulse spreads outward.
            val x = ((at?.value ?: 0f) - abs(off) * 100f) / 500f
            val lift = if (x in 0f..1f) 0.2f * sin(PI.toFloat() * x).pow(2) else 0f
            val bar = Size(side * 0.085f, side * (rest + lift))
            drawRoundRect(p.onAccent, Offset(side / 2 + off * side * 0.14f - bar.width / 2, (side - bar.height) / 2), bar, CornerRadius(bar.width / 2))
        }
    }
}

/** One pulse of the mark, and the rest after it. */
private const val PULSE_MS = 1700f
private val BARS = listOf(0.18f, 0.36f, 0.52f, 0.36f, 0.18f)

/** The page with a trace of the accent coming from its top corner, behind what stands alone on it. */
@Composable
fun Modifier.glow(): Modifier {
    val p = LocalPalette.current
    return background(p.bg).drawBehind {
        drawRect(Brush.linearGradient(listOf(p.accent.copy(alpha = if (p.dark) 0.14f else 0.09f), p.accent.copy(alpha = 0f)), Offset.Zero, Offset(size.width * 0.7f, size.height * 0.6f)))
    }
}

/** What the server says someone is, beside their name: the owner's crown, an admin's shield. */
@Composable
fun RoleMark(role: UserRole?, size: Dp = 15.dp) {
    val p = LocalPalette.current
    when (role) {
        UserRole.Owner -> Icon(Glyph.Crown, tr("Owner", "Dono"), Modifier.padding(start = 6.dp).size(size), tint = p.warning)
        UserRole.Admin -> Icon(Glyph.Shield, tr("Admin", "Admin"), Modifier.padding(start = 6.dp).size(size), tint = p.accentText)
        else -> {}
    }
}

/**
 * A spinner for a wait that may be nothing: it comes up only if it lasts. One that flashes for
 * a tenth of a second reads as a stutter, not as progress.
 */
@Composable
fun LoadingIndicator(modifier: Modifier = Modifier, delayMs: Long = 250) {
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(delayMs)
        show = true
    }
    AnimatedVisibility(show, modifier, enter = fadeIn(tween(160))) { CircularProgressIndicator() }
}

/** Its content coming in over a moment, rather than all at once. */
@Composable
fun FadeIn(content: @Composable () -> Unit) {
    val alpha = remember { Animatable(0f) }
    LaunchedEffect(Unit) { alpha.animateTo(1f, tween(140)) }
    Box(Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha.value }) { content() }
}

/**
 * A password field with an eye to see what was typed. Hidden again whenever the field is drawn
 * anew (a turned screen, a reopened dialog): a password left showing is not what anyone expects.
 */
@Composable
fun PasswordField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    isError: Boolean = false,
    imeAction: ImeAction = ImeAction.Next,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
) {
    var shown by remember { mutableStateOf(false) }
    Field(
        value, onValueChange, label, modifier, enabled = enabled, isError = isError,
        visualTransformation = if (shown) VisualTransformation.None else PasswordVisualTransformation(),
        trailing = {
            IconButton({ shown = !shown }, enabled = enabled) {
                Icon(
                    if (shown) Glyph.EyeOff else Glyph.Eye,
                    tr(if (shown) "Hide password" else "Show password", if (shown) "Ocultar senha" else "Mostrar senha"),
                    Modifier.size(20.dp), tint = LocalPalette.current.muted,
                )
            }
        },
        keyboardOptions = KeyboardOptions(
            // Password either way: the keyboard neither suggests nor learns from what is typed.
            keyboardType = KeyboardType.Password,
            autoCorrectEnabled = false,
            imeAction = imeAction,
        ),
        keyboardActions = keyboardActions,
    )
}

/** An ⓘ beside a setting: what it does, for whoever asks. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InfoTip(about: String, text: String) {
    val p = LocalPalette.current
    val state = rememberTooltipState(isPersistent = true)
    val scope = rememberCoroutineScope()
    TooltipBox(
        TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = {
            RichTooltip(
                Modifier.border(1.dp, p.strong, Radius.Menu), shape = Radius.Menu,
                colors = TooltipDefaults.richTooltipColors(containerColor = p.popover, contentColor = p.text),
            ) {
                Text(text, style = MaterialTheme.typography.bodyMedium)
            }
        },
        state = state,
    ) {
        IconButton({ scope.launch { state.show() } }) {
            Icon(Glyph.Info, tr("About: $about", "Sobre: $about"), tint = p.faint, modifier = Modifier.size(17.dp))
        }
    }
}

/** A one-pixel line along an edge, drawn rather than laid out: no extra node, no extra height. */
fun Modifier.bottomBorder(color: Color): Modifier = drawBehind {
    val h = 1.dp.toPx()
    drawLine(color, Offset(0f, size.height - h / 2), Offset(size.width, size.height - h / 2), h)
}

/** A bar along the start edge: the message is about you. */
fun Modifier.startBorder(color: Color): Modifier = drawBehind { drawRect(color, size = Size(3.dp.toPx(), size.height)) }

fun Modifier.topBorder(color: Color): Modifier = drawBehind {
    val h = 1.dp.toPx()
    drawLine(color, Offset(0f, h / 2), Offset(size.width, h / 2), h)
}

/** The hour, for today; the day, for before. */
fun shortTime(at: Long): String {
    val today = LocalDate.now()
    val day = Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).toLocalDate()
    return when (day) {
        today -> DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(at))
        today.minusDays(1) -> tr("yesterday", "ontem")
        else -> DateFormat.getDateInstance(DateFormat.SHORT).format(Date(at))
    }
}

fun formatBytes(n: Long): String = when {
    n >= 1L shl 30 -> "%.1f GB".format(n / (1L shl 30).toDouble())
    n >= 1L shl 20 -> "%.1f MB".format(n / (1L shl 20).toDouble())
    n >= 1L shl 10 -> "%.0f KB".format(n / (1L shl 10).toDouble())
    else -> "$n B"
}
