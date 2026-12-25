package org.rch.register.ui.cupertino

import android.content.Context
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** A soft fill with the crisp ink that is readable on it. */
@Immutable
data class Tone(val ink: Color, val fill: Color)

@Immutable
data class PinkColors(
    val isDark: Boolean,
    val canvas: Color,
    val surface: Color,
    val muted: Color,
    val track: Color,
    val field: Color,
    val hairline: Color,
    val pressed: Color,
    val accent: Color,
    val accentDeep: Color,
    val accentSoft: Color,
    val onAccent: Color,
    val switchOff: Color,
    val scrim: Color,
    val textPrimary: Color,
    val textSecondary: Color,
    val textTertiary: Color,
    val ancDue: Tone,
    val ancMissed: Tone,
    val deliveryDue: Tone,
    val highRisk: Tone,
    val noRisk: Tone,
    val pnc: Tone,
    val hbnc: Tone,
)

val LightPink = PinkColors(
    isDark = false,
    canvas = Color(0xFFFDF4F6),
    surface = Color(0xFFFFFFFF),
    muted = Color(0xFFF6E5EA),
    track = Color(0xFFF5E2E8),
    field = Color(0xFFF9EDF1),
    hairline = Color(0xFFEFDDE3),
    pressed = Color(0xFFF8E9EE),
    accent = Color(0xFFDF6589),
    accentDeep = Color(0xFFB83B64),
    accentSoft = Color(0xFFFCE6ED),
    onAccent = Color(0xFFFFFFFF),
    switchOff = Color(0xFFE6D6DB),
    scrim = Color(0x662E1A20),
    textPrimary = Color(0xFF24171B),
    textSecondary = Color(0xFF6F575F),
    textTertiary = Color(0xFF9E868E),
    ancDue = Tone(Color(0xFFB83B64), Color(0xFFFCE6ED)),
    ancMissed = Tone(Color(0xFFB45309), Color(0xFFFEF0DB)),
    deliveryDue = Tone(Color(0xFF1D4ED8), Color(0xFFE6F0FE)),
    highRisk = Tone(Color(0xFFDC2626), Color(0xFFFDE7E7)),
    noRisk = Tone(Color(0xFF15803D), Color(0xFFE5F7EC)),
    pnc = Tone(Color(0xFF7E22CE), Color(0xFFF3E8FE)),
    hbnc = Tone(Color(0xFF0F766E), Color(0xFFE0F7F4)),
)

val DarkPink = PinkColors(
    isDark = true,
    canvas = Color(0xFF171013),
    surface = Color(0xFF22181C),
    muted = Color(0xFF302228),
    track = Color(0xFF302228),
    field = Color(0xFF2B1F24),
    hairline = Color(0xFF3D2C33),
    pressed = Color(0xFF34242B),
    accent = Color(0xFFF08AA9),
    accentDeep = Color(0xFFFFA8C1),
    accentSoft = Color(0xFF43232F),
    onAccent = Color(0xFF2B0E18),
    switchOff = Color(0xFF4A383F),
    scrim = Color(0x99000000),
    textPrimary = Color(0xFFF7ECEF),
    textSecondary = Color(0xFFCDB4BC),
    textTertiary = Color(0xFF9F868E),
    ancDue = Tone(Color(0xFFFFA8C1), Color(0xFF43232F)),
    ancMissed = Tone(Color(0xFFFBBF6B), Color(0xFF3F2C12)),
    deliveryDue = Tone(Color(0xFF93B4FF), Color(0xFF1B2747)),
    highRisk = Tone(Color(0xFFF87171), Color(0xFF451A1C)),
    noRisk = Tone(Color(0xFF6EDC95), Color(0xFF143522)),
    pnc = Tone(Color(0xFFCFA5FA), Color(0xFF32204A)),
    hbnc = Tone(Color(0xFF5ED6C8), Color(0xFF123634)),
)

/** Only the bundled system sans serif: the app is offline. "tnum" keeps digits the same width. */
object PinkType {
    private fun style(size: Int, line: Int, weight: FontWeight) = TextStyle(
        fontFamily = FontFamily.SansSerif, fontSize = size.sp, lineHeight = line.sp, fontWeight = weight,
    )

    val largeTitle = style(30, 36, FontWeight.Bold)
    val count = style(32, 38, FontWeight.Bold).copy(fontFeatureSettings = "tnum")
    val title = style(20, 26, FontWeight.SemiBold)
    val headline = style(17, 22, FontWeight.SemiBold)
    val body = style(16, 22, FontWeight.Normal)
    val stat = style(15, 20, FontWeight.Medium).copy(fontFeatureSettings = "tnum")
    val subhead = style(14, 19, FontWeight.Normal)
    val footnote = style(13, 17, FontWeight.Normal)
    val caption = style(12, 15, FontWeight.Medium)
}

enum class ThemeMode { LIGHT, DARK, SYSTEM }

/** Saved on this device. Light pink unless the user chooses otherwise. */
class ThemeStore(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private var current by mutableStateOf(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeMode.LIGHT)

    var mode: ThemeMode
        get() = current
        set(value) {
            current = value
            prefs.edit().putString("theme", value.name).apply()
        }
}

val LocalPinkColors = staticCompositionLocalOf { LightPink }
val LocalThemeStore = staticCompositionLocalOf<ThemeStore> { error("ThemeStore is not provided") }

object Pink {
    val colors: PinkColors
        @Composable @ReadOnlyComposable get() = LocalPinkColors.current
}

@Composable
fun isPinkDark(mode: ThemeMode): Boolean = when (mode) {
    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun PinkTheme(store: ThemeStore, content: @Composable () -> Unit) {
    val colors = if (isPinkDark(store.mode)) DarkPink else LightPink
    CompositionLocalProvider(
        LocalPinkColors provides colors,
        LocalThemeStore provides store,
        LocalTextSelectionColors provides TextSelectionColors(colors.accent, colors.accent.copy(alpha = 0.3f)),
        content = content,
    )
}

/** Dark red highlight for missing or invalid form fields when Save is pressed. */
val PinkColors.fieldError: Tone
    get() = if (isDark) Tone(Color(0xFFFCA5A5), Color(0xFF4A171A))
    else Tone(Color(0xFF991B1B), Color(0xFFFEE2E2))
