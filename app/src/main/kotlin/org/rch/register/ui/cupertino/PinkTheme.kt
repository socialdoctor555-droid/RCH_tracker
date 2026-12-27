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

enum class SurfaceTone { LIGHT, GREY_BLACK, PITCH_BLACK }

/** 6 minimal light colour palettes; dark modes stay neutral Grey Black or pure Pitch Black with the chosen accent. */
enum class AppPalette(
    val swatch: Color,
    val swatchSoft: Color,
    private val lightCanvas: Color,
    private val lightMuted: Color,
    private val lightTrack: Color,
    private val lightField: Color,
    private val lightHairline: Color,
    private val lightPressed: Color,
    private val lightAccent: Color,
    private val lightAccentDeep: Color,
    private val lightAccentSoft: Color,
    private val lightSwitchOff: Color,
    private val lightTextPrimary: Color,
    private val lightTextSecondary: Color,
    private val lightTextTertiary: Color,
    private val darkAccent: Color,
    private val darkAccentInk: Color,
    private val darkOnAccent: Color,
) {
    PINK(
        swatch = Color(0xFFDF6589),
        swatchSoft = Color(0xFFFCE6ED),
        lightCanvas = Color(0xFFFDF4F6),
        lightMuted = Color(0xFFF6E5EA),
        lightTrack = Color(0xFFF5E2E8),
        lightField = Color(0xFFF9EDF1),
        lightHairline = Color(0xFFEFDDE3),
        lightPressed = Color(0xFFF8E9EE),
        lightAccent = Color(0xFFDF6589),
        lightAccentDeep = Color(0xFFB83B64),
        lightAccentSoft = Color(0xFFFCE6ED),
        lightSwitchOff = Color(0xFFE6D6DB),
        lightTextPrimary = Color(0xFF24171B),
        lightTextSecondary = Color(0xFF6F575F),
        lightTextTertiary = Color(0xFF9E868E),
        darkAccent = Color(0xFFEC6A91),
        darkAccentInk = Color(0xFFF9A8C4),
        darkOnAccent = Color(0xFFFFFFFF),
    ),
    BLUE(
        swatch = Color(0xFF3B82F6),
        swatchSoft = Color(0xFFE6F0FE),
        lightCanvas = Color(0xFFF3F7FD),
        lightMuted = Color(0xFFE6EFFB),
        lightTrack = Color(0xFFE3EDFA),
        lightField = Color(0xFFEEF4FC),
        lightHairline = Color(0xFFDCE6F5),
        lightPressed = Color(0xFFE8F0FC),
        lightAccent = Color(0xFF3B82F6),
        lightAccentDeep = Color(0xFF1D4ED8),
        lightAccentSoft = Color(0xFFE6F0FE),
        lightSwitchOff = Color(0xFFD4DFEE),
        lightTextPrimary = Color(0xFF141C2B),
        lightTextSecondary = Color(0xFF54647B),
        lightTextTertiary = Color(0xFF8896AA),
        darkAccent = Color(0xFF3B82F6),
        darkAccentInk = Color(0xFF84B8FF),
        darkOnAccent = Color(0xFFFFFFFF),
    ),
    TEAL(
        swatch = Color(0xFF0D9488),
        swatchSoft = Color(0xFFE0F5F2),
        lightCanvas = Color(0xFFF2FAFA),
        lightMuted = Color(0xFFE2F3F2),
        lightTrack = Color(0xFFDFF1F0),
        lightField = Color(0xFFECF7F6),
        lightHairline = Color(0xFFD5EAE8),
        lightPressed = Color(0xFFE5F4F3),
        lightAccent = Color(0xFF0D9488),
        lightAccentDeep = Color(0xFF0F766E),
        lightAccentSoft = Color(0xFFE0F5F2),
        lightSwitchOff = Color(0xFFCFE3E1),
        lightTextPrimary = Color(0xFF132423),
        lightTextSecondary = Color(0xFF526B69),
        lightTextTertiary = Color(0xFF849B99),
        darkAccent = Color(0xFF14B8A6),
        darkAccentInk = Color(0xFF5EEAD4),
        darkOnAccent = Color(0xFF04211E),
    ),
    GREEN(
        swatch = Color(0xFF16A34A),
        swatchSoft = Color(0xFFE4F7EB),
        lightCanvas = Color(0xFFF3FAF5),
        lightMuted = Color(0xFFE4F4E9),
        lightTrack = Color(0xFFE1F2E6),
        lightField = Color(0xFFEDF8F0),
        lightHairline = Color(0xFFD7EBDD),
        lightPressed = Color(0xFFE6F5EB),
        lightAccent = Color(0xFF16A34A),
        lightAccentDeep = Color(0xFF15803D),
        lightAccentSoft = Color(0xFFE4F7EB),
        lightSwitchOff = Color(0xFFD1E3D7),
        lightTextPrimary = Color(0xFF142419),
        lightTextSecondary = Color(0xFF536B5B),
        lightTextTertiary = Color(0xFF859B8C),
        darkAccent = Color(0xFF22C55E),
        darkAccentInk = Color(0xFF6EE79A),
        darkOnAccent = Color(0xFF052210),
    ),
    LAVENDER(
        swatch = Color(0xFF7C3AED),
        swatchSoft = Color(0xFFEFE9FE),
        lightCanvas = Color(0xFFF6F4FD),
        lightMuted = Color(0xFFECE7FA),
        lightTrack = Color(0xFFE9E3F9),
        lightField = Color(0xFFF2EFFC),
        lightHairline = Color(0xFFE1DAF5),
        lightPressed = Color(0xFFEEE9FB),
        lightAccent = Color(0xFF7C3AED),
        lightAccentDeep = Color(0xFF6D28D9),
        lightAccentSoft = Color(0xFFEFE9FE),
        lightSwitchOff = Color(0xFFDDD6EC),
        lightTextPrimary = Color(0xFF1E172B),
        lightTextSecondary = Color(0xFF615578),
        lightTextTertiary = Color(0xFF9287A6),
        darkAccent = Color(0xFF8B5CF6),
        darkAccentInk = Color(0xFFC4B5FD),
        darkOnAccent = Color(0xFFFFFFFF),
    ),
    PEACH(
        swatch = Color(0xFFEA580C),
        swatchSoft = Color(0xFFFDECE2),
        lightCanvas = Color(0xFFFDF6F2),
        lightMuted = Color(0xFFF9EAE1),
        lightTrack = Color(0xFFF7E6DC),
        lightField = Color(0xFFFBF1EB),
        lightHairline = Color(0xFFF2DFD3),
        lightPressed = Color(0xFFFAECE4),
        lightAccent = Color(0xFFEA580C),
        lightAccentDeep = Color(0xFFC2410C),
        lightAccentSoft = Color(0xFFFDECE2),
        lightSwitchOff = Color(0xFFE9D9CF),
        lightTextPrimary = Color(0xFF291B14),
        lightTextSecondary = Color(0xFF745B4E),
        lightTextTertiary = Color(0xFFA38C80),
        darkAccent = Color(0xFFF97316),
        darkAccentInk = Color(0xFFFDBA74),
        darkOnAccent = Color(0xFF240E02),
    );

    private val pitchBlackColors by lazy { buildColors(SurfaceTone.PITCH_BLACK) }
    private val greyBlackColors by lazy { buildColors(SurfaceTone.GREY_BLACK) }
    private val lightColors by lazy { buildColors(SurfaceTone.LIGHT) }

    fun colors(dark: Boolean): PinkColors =
        colors(if (dark) SurfaceTone.PITCH_BLACK else SurfaceTone.LIGHT)

    fun colors(surfaceTone: SurfaceTone): PinkColors = when (surfaceTone) {
        SurfaceTone.PITCH_BLACK -> pitchBlackColors
        SurfaceTone.GREY_BLACK -> greyBlackColors
        SurfaceTone.LIGHT -> lightColors
    }

    private fun buildColors(surfaceTone: SurfaceTone): PinkColors = when (surfaceTone) {
        SurfaceTone.PITCH_BLACK -> PinkColors(
            isDark = true,
            canvas = Color(0xFF000000),
            surface = Color(0xFF0C0C0E),
            muted = Color(0xFF16161A),
            track = Color(0xFF141417),
            field = Color(0xFF151519),
            hairline = Color(0xFF232328),
            pressed = Color(0xFF24242A),
            accent = darkAccent,
            accentDeep = darkAccentInk,
            accentSoft = Color(0xFF18181D),
            onAccent = darkOnAccent,
            switchOff = Color(0xFF2C2C32),
            scrim = Color(0xCC000000),
            textPrimary = Color(0xFFFFFFFF),
            textSecondary = Color(0xFFA1A1AA),
            textTertiary = Color(0xFF71717A),
            ancDue = Tone(Color(0xFFFF7AA2), Color(0xFF2E111D)),
            ancMissed = Tone(Color(0xFFFBBF24), Color(0xFF2B1E08)),
            deliveryDue = Tone(Color(0xFF60A5FA), Color(0xFF0F203B)),
            highRisk = Tone(Color(0xFFF87171), Color(0xFF2E1014)),
            noRisk = Tone(Color(0xFF4ADE80), Color(0xFF0B2515)),
            pnc = Tone(Color(0xFFC084FC), Color(0xFF23123B)),
            hbnc = Tone(Color(0xFF2DD4BF), Color(0xFF0B2825)),
        )
        SurfaceTone.GREY_BLACK -> PinkColors(
            isDark = true,
            canvas = Color(0xFF141416),
            surface = Color(0xFF1F1F23),
            muted = Color(0xFF2A2A30),
            track = Color(0xFF28282E),
            field = Color(0xFF26262C),
            hairline = Color(0xFF35353D),
            pressed = Color(0xFF34343C),
            accent = darkAccent,
            accentDeep = darkAccentInk,
            accentSoft = Color(0xFF292931),
            onAccent = darkOnAccent,
            switchOff = Color(0xFF404048),
            scrim = Color(0xB3000000),
            textPrimary = Color(0xFFF5F5F7),
            textSecondary = Color(0xFFA8A8B3),
            textTertiary = Color(0xFF7C7C88),
            ancDue = Tone(Color(0xFFFF7AA2), Color(0xFF3A1A26)),
            ancMissed = Tone(Color(0xFFFBBF24), Color(0xFF382810)),
            deliveryDue = Tone(Color(0xFF60A5FA), Color(0xFF192B4A)),
            highRisk = Tone(Color(0xFFF87171), Color(0xFF3C1A1F)),
            noRisk = Tone(Color(0xFF4ADE80), Color(0xFF143320)),
            pnc = Tone(Color(0xFFC084FC), Color(0xFF2E1E48)),
            hbnc = Tone(Color(0xFF2DD4BF), Color(0xFF143633)),
        )
        SurfaceTone.LIGHT -> PinkColors(
            isDark = false,
            canvas = lightCanvas,
            surface = Color(0xFFFFFFFF),
            muted = lightMuted,
            track = lightTrack,
            field = lightField,
            hairline = lightHairline,
            pressed = lightPressed,
            accent = lightAccent,
            accentDeep = lightAccentDeep,
            accentSoft = lightAccentSoft,
            onAccent = Color(0xFFFFFFFF),
            switchOff = lightSwitchOff,
            scrim = Color(0x66000000),
            textPrimary = lightTextPrimary,
            textSecondary = lightTextSecondary,
            textTertiary = lightTextTertiary,
            ancDue = Tone(Color(0xFFE11D48), Color(0xFFFFE4E9)),
            ancMissed = Tone(Color(0xFFD97706), Color(0xFFFEF0DB)),
            deliveryDue = Tone(Color(0xFF2563EB), Color(0xFFE4EEFE)),
            highRisk = Tone(Color(0xFFDC2626), Color(0xFFFDE6E6)),
            noRisk = Tone(Color(0xFF15803D), Color(0xFFE5F7EC)),
            pnc = Tone(Color(0xFF7C3AED), Color(0xFFEFE6FE)),
            hbnc = Tone(Color(0xFF0D9488), Color(0xFFDFF7F3)),
        )
    }
}

val LightPink: PinkColors = AppPalette.PINK.colors(SurfaceTone.LIGHT)
val DarkPink: PinkColors = AppPalette.PINK.colors(SurfaceTone.PITCH_BLACK)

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

enum class ThemeMode { LIGHT, GREY_BLACK, DARK, SYSTEM }

/** Saved on this device. Defaults to Light mode with the Pink palette unless changed. */
class ThemeStore(context: Context) {
    private val prefs = context.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private var currentMode by mutableStateOf(
        ThemeMode.entries.firstOrNull { it.name == prefs.getString("theme", null) } ?: ThemeMode.LIGHT,
    )
    private var currentPalette by mutableStateOf(
        AppPalette.entries.firstOrNull { it.name == prefs.getString("palette", null) } ?: AppPalette.PINK,
    )

    var mode: ThemeMode
        get() = currentMode
        set(value) {
            currentMode = value
            prefs.edit().putString("theme", value.name).apply()
        }

    var palette: AppPalette
        get() = currentPalette
        set(value) {
            currentPalette = value
            prefs.edit().putString("palette", value.name).apply()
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
    ThemeMode.GREY_BLACK, ThemeMode.DARK -> true
    ThemeMode.SYSTEM -> isSystemInDarkTheme()
}

@Composable
fun PinkTheme(store: ThemeStore, content: @Composable () -> Unit) {
    val surfaceTone = when (store.mode) {
        ThemeMode.LIGHT -> SurfaceTone.LIGHT
        ThemeMode.GREY_BLACK -> SurfaceTone.GREY_BLACK
        ThemeMode.DARK -> SurfaceTone.PITCH_BLACK
        ThemeMode.SYSTEM -> if (isSystemInDarkTheme()) SurfaceTone.GREY_BLACK else SurfaceTone.LIGHT
    }
    val colors = store.palette.colors(surfaceTone)
    val selectionColors = remember(colors) {
        TextSelectionColors(colors.accent, colors.accent.copy(alpha = 0.3f))
    }
    CompositionLocalProvider(
        LocalPinkColors provides colors,
        LocalThemeStore provides store,
        LocalTextSelectionColors provides selectionColors,
        content = content,
    )
}

private val DarkFieldError = Tone(Color(0xFFFCA5A5), Color(0xFF2B0B0E))
private val LightFieldError = Tone(Color(0xFF991B1B), Color(0xFFFEE2E2))

/** Dark red highlight for missing or invalid form fields when Save is pressed. */
val PinkColors.fieldError: Tone
    get() = if (isDark) DarkFieldError else LightFieldError
