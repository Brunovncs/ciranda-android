package app.ciranda.android.ui

import android.content.Context
import android.os.Build
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import app.ciranda.android.Prefs
import app.ciranda.android.R
import kotlin.math.roundToInt

/** The desktop's colours (`theme.rs`), by what they are for. */
@Immutable
data class Palette(
    val dark: Boolean,
    /** The page behind the panes. */
    val bg: Color,
    /** A pane: the lists, the chat. */
    val surface: Color,
    /** A control: button, field. */
    val raised: Color,
    val border: Color,
    val strong: Color,
    val text: Color,
    /** Secondary text, and the icons beside it. */
    val muted: Color,
    /** Tertiary text: times, placeholders, small labels. */
    val faint: Color,
    val accent: Color,
    val accentSoft: Color,
    /** The accent as text or a thin line, nudged until it reads. */
    val accentText: Color,
    val onAccent: Color,
    val danger: Color,
    /** Muted or deafened: a state to notice rather than an alarm. */
    val quiet: Color,
    val success: Color,
    val warning: Color,
    /** Something raised inside a pane, and that under a finger or picked. */
    val layer: Color,
    val layerHover: Color,
    /** A sunken track, behind segmented choices and sliders. */
    val well: Color,
    /** What floats: menus, tooltips. */
    val popover: Color,
) {
    /** A status colour as a soft background behind its own text. */
    fun tint(c: Color): Color = c.copy(alpha = if (dark) 0.14f else 0.12f)
}

/** Corners: the larger the surface, the rounder. */
object Radius {
    val Dialog = RoundedCornerShape(20.dp)
    val Pane = RoundedCornerShape(18.dp)
    val Card = RoundedCornerShape(15.dp)
    val Menu = RoundedCornerShape(14.dp)
    val Control = RoundedCornerShape(12.dp)
    val Icon = RoundedCornerShape(10.dp)
    val Inner = RoundedCornerShape(9.dp)
}

/** Every palette and the name people see, in the desktop's order. */
val THEMES get() = listOf(
    "system" to tr("System", "Sistema"),
    "midnight" to tr("Midnight", "Meia-noite"),
    "dark" to tr("Dark", "Escuro"),
    "onyx" to tr("Onyx", "Ônix"),
    "ocean" to tr("Ocean", "Oceano"),
    "forest" to tr("Forest", "Floresta"),
    "ember" to tr("Ember", "Brasa"),
    "lavender" to tr("Lavender", "Lavanda"),
    "daylight" to tr("Daylight", "Dia claro"),
)

/** bg, surface, control, border, strong border, text, muted, accent, danger, success, warning. */
private fun raw(key: String): IntArray = when (key) {
    "system-dark" -> intArrayOf(0x111214, 0x1a1b1f, 0x26282d, 0x2c2e34, 0x3c3f46, 0xf3f4f6, 0x9da3ad, 0x6682ff, 0xff6b78, 0x6ccb5f, 0xfcc419)
    "system-light" -> intArrayOf(0xf2f3f5, 0xffffff, 0xf1f2f4, 0xdfe1e5, 0xc4c7cd, 0x1b1c1f, 0x5f6570, 0x0b2ecb, 0xc42b1c, 0x0f7b0f, 0x9d5d00)
    "dark" -> intArrayOf(0x1e1f22, 0x2b2d31, 0x313338, 0x3f4147, 0x4e5058, 0xdbdee1, 0x949ba4, 0x5865f2, 0xda373c, 0x23a55a, 0xf0b132)
    "onyx" -> intArrayOf(0x000000, 0x0b0b0d, 0x141418, 0x26262c, 0x3a3a42, 0xe8e8ea, 0x8a8a93, 0x7c6cff, 0xe05561, 0x3fd07f, 0xe3a008)
    "forest" -> intArrayOf(0x0e1512, 0x15201b, 0x1c2a23, 0x273a30, 0x35503f, 0xe3ece6, 0x86a295, 0x3fb984, 0xe05561, 0x6ee7a8, 0xe3a008)
    "ember" -> intArrayOf(0x17100e, 0x211714, 0x2c1f1a, 0x3d2a23, 0x553a30, 0xf0e5e0, 0xa89086, 0xff7a4d, 0xe05561, 0x4fd198, 0xf0b132)
    "lavender" -> intArrayOf(0x14111d, 0x1c1829, 0x252036, 0x342c4a, 0x493e66, 0xe9e4f5, 0x998fb5, 0xa78bfa, 0xe05561, 0x5fd3a6, 0xe3a008)
    "ocean" -> intArrayOf(0x0b141c, 0x111e29, 0x172836, 0x22394b, 0x2f4e67, 0xdfeaf2, 0x7f99ac, 0x38bdf8, 0xe05561, 0x3fd07f, 0xe3a008)
    "daylight" -> intArrayOf(0xf2f3f5, 0xffffff, 0xebedef, 0xd4d7dc, 0xb6bbc4, 0x22262b, 0x5c6670, 0x0b2ecb, 0xc4303a, 0x1a9550, 0x9a6a00)
    else -> intArrayOf(0x0f1116, 0x171a21, 0x1f232c, 0x2a2f3a, 0x3b4252, 0xe6e8ee, 0x8b93a7, 0x6682ff, 0xe05561, 0x3fd07f, 0xe3a008)
}

/** `a` with `t` of `b` mixed in, channel by channel. */
private fun mix(a: Color, b: Color, t: Float) =
    Color(a.red + (b.red - a.red) * t, a.green + (b.green - a.green) * t, a.blue + (b.blue - a.blue) * t)

private fun contrast(a: Color, b: Color): Float {
    val x = a.luminance() + 0.05f
    val y = b.luminance() + 0.05f
    return maxOf(x, y) / minOf(x, y)
}

/** `fg`, moved toward `toward` in small steps until it reads at 4.5:1 on every colour in `on`. */
private fun readable(fg: Color, toward: Color, on: List<Color>): Color {
    var c = fg
    for (step in 1..25) {
        if (on.all { contrast(c, it) >= 4.5f }) return c
        c = mix(fg, toward, step / 25f)
    }
    return toward
}

/** What reads on a fill of [c]. */
fun onFill(c: Color): Color = if (0.2126f * c.red + 0.7152f * c.green + 0.0722f * c.blue > 0.55f) Color(0xFF0B0C10) else Color.White

/** The palette [key] names, as `Theme::from_palette` works it out; System follows [night] and takes [accent], when there is one. */
fun paletteOf(key: String, night: Boolean, accent: Color?): Palette {
    val system = key == "system"
    val dark = if (system) night else key != "daylight"
    val v = raw(if (system) (if (night) "system-dark" else "system-light") else key).map { Color(0xFF000000 or it.toLong()) }
    val (bg, surface, control, border, strong) = v
    val text = v[5]
    val muted = v[6]
    val fill = accent.takeIf { system } ?: v[7]
    val danger = v[8]
    val ink = if (dark) Color.White else Color.Black
    return Palette(
        dark, bg, surface, control, border, strong, text,
        muted = readable(muted, text, listOf(surface, bg, control)),
        faint = readable(mix(muted, surface, 0.3f), muted, listOf(surface, bg)),
        accent = fill,
        accentSoft = fill.copy(alpha = if (dark) 0.16f else 0.12f),
        accentText = readable(fill, text, listOf(surface, bg)),
        onAccent = onFill(fill),
        danger = danger,
        quiet = if (dark) mix(danger, text, 0.28f) else mix(danger, muted, 0.3f),
        success = v[9], warning = v[10],
        layer = ink.copy(alpha = 0.035f), layerHover = ink.copy(alpha = 0.06f),
        well = if (dark) Color.Black.copy(alpha = 0.25f) else ink.copy(alpha = 0.05f),
        popover = if (dark) mix(control, bg, 0.25f) else Color.White,
    )
}

/**
 * The phone's accent (Android 12 on, taken from the wallpaper or picked by the person), as the
 * desktop takes Windows'. Android's own shades of it are pastel, so only the hue is kept, as vivid
 * as Ciranda's blue, lighter on the dark palette and darker on the light one. None when it is a
 * grey that would not read as an accent: Ciranda's blue stays.
 */
fun systemAccent(ctx: Context, night: Boolean): Color? {
    if (Build.VERSION.SDK_INT < 31) return null
    val seed = ctx.getColor(android.R.color.system_accent1_500)
    val c = Color(seed)
    val chroma = ((maxOf(c.red, c.green, c.blue) - minOf(c.red, c.green, c.blue)) * 255).roundToInt()
    if (chroma < 48) return null
    val hct = FloatArray(3)
    ColorUtils.colorToM3HCT(seed, hct)
    return Color(ColorUtils.M3HCTToColor(hct[0], maxOf(hct[1], 70f), if (night) 60f else 38f))
}

val LocalPalette = staticCompositionLocalOf { paletteOf("system", night = true, accent = null) }

val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
)

/** For section labels, times, figures, codes. */
val GeistMono = FontFamily(
    Font(R.font.geistmono_regular, FontWeight.Normal),
    Font(R.font.geistmono_semibold, FontWeight.SemiBold),
)

val MonoSmall = TextStyle(fontFamily = GeistMono, fontSize = 12.sp, lineHeight = 16.sp)

private val Type: Typography = Typography().run {
    // Material's own ramp spaces its letters out; the desktop's does not.
    fun TextStyle.f(size: Int, line: Int, weight: FontWeight = FontWeight.Normal) =
        copy(fontFamily = Figtree, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight, letterSpacing = 0.sp)
    Typography(
        displayLarge = displayLarge.f(34, 42, FontWeight.Bold), displayMedium = displayMedium.f(32, 40, FontWeight.Bold), displaySmall = displaySmall.f(30, 38, FontWeight.Bold),
        headlineLarge = headlineLarge.f(28, 36, FontWeight.SemiBold), headlineMedium = headlineMedium.f(26, 34, FontWeight.SemiBold), headlineSmall = headlineSmall.f(20, 26, FontWeight.SemiBold),
        titleLarge = titleLarge.f(20, 26, FontWeight.SemiBold), titleMedium = titleMedium.f(17, 23, FontWeight.SemiBold), titleSmall = titleSmall.f(15, 20, FontWeight.SemiBold),
        bodyLarge = bodyLarge.f(16, 22), bodyMedium = bodyMedium.f(15, 21), bodySmall = bodySmall.f(13, 18),
        labelLarge = labelLarge.f(15, 20, FontWeight.Medium), labelMedium = labelMedium.f(13, 18, FontWeight.Medium), labelSmall = labelSmall.f(12, 16),
    )
}

@Composable
fun CirandaTheme(content: @Composable () -> Unit) {
    val key by Prefs.theme.collectAsState()
    val night = isSystemInDarkTheme()
    val ctx = LocalContext.current
    // A new wallpaper is a new configuration: the accent is read again with it.
    val config = LocalConfiguration.current
    val p = remember(key, night, config) { paletteOf(key, night, systemAccent(ctx, night)) }
    val scheme = remember(p) {
        (if (p.dark) darkColorScheme() else lightColorScheme()).copy(
            primary = p.accent, onPrimary = p.onAccent, primaryContainer = p.accentSoft, onPrimaryContainer = p.accentText,
            secondary = p.accent, onSecondary = p.onAccent, secondaryContainer = p.raised, onSecondaryContainer = p.text,
            background = p.bg, onBackground = p.text, surface = p.surface, onSurface = p.text, surfaceVariant = p.raised, onSurfaceVariant = p.muted,
            surfaceTint = Color.Transparent, outline = p.strong, outlineVariant = p.border, error = p.danger, onError = Color.White,
            surfaceContainerLowest = p.bg, surfaceContainerLow = p.surface, surfaceContainer = p.surface, surfaceContainerHigh = p.surface, surfaceContainerHighest = p.raised,
        )
    }
    // The bars' icons and what shows behind the first frame follow the palette, which may not be the phone's light or dark.
    val window = LocalActivity.current?.window
    LaunchedEffect(window, p) {
        window ?: return@LaunchedEffect
        window.setBackgroundDrawable(p.bg.toArgb().toDrawable())
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !p.dark
            isAppearanceLightNavigationBars = !p.dark
        }
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(
            colorScheme = scheme, typography = Type,
            shapes = Shapes(extraSmall = Radius.Inner, small = Radius.Icon, medium = Radius.Control, large = Radius.Pane, extraLarge = Radius.Dialog),
            content = content,
        )
    }
}
