package org.rch.register.ui.cupertino

import android.content.Context
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogWindowProvider
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Three user-selectable animation levels (Settings -> Animations & Blur):
 * - NONE: Disables all animations for lag-free typing/scrolling on low-end phones.
 * - MINIMAL: Lightweight, fast fades & snaps with minimal CPU/GPU work.
 * - COMPLETE: Full Apple iOS-style fluid springs, scroll motion, swipe parallax,
 *             rotating Settings gear, and instant swipe-to-clear notifications.
 */
enum class AnimationLevel {
    NONE,
    MINIMAL,
    COMPLETE,
}

class MotionStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var _level by mutableStateOf(parseLevel(prefs.getString(KEY_LEVEL, null)))
    private var _blurEnabled by mutableStateOf(prefs.getBoolean(KEY_BLUR_ENABLED, DEFAULT_BLUR_ENABLED))

    var level: AnimationLevel
        get() = _level
        set(value) {
            if (_level != value) {
                _level = value
                prefs.edit().putString(KEY_LEVEL, value.name).apply()
            }
        }

    var blurEnabled: Boolean
        get() = _blurEnabled
        set(value) {
            if (_blurEnabled != value) {
                _blurEnabled = value
                prefs.edit().putBoolean(KEY_BLUR_ENABLED, value).apply()
            }
        }

    companion object {
        const val PREFS_NAME = "motion"
        const val DEFAULT_BLUR_ENABLED = true
        private const val KEY_LEVEL = "animation_level"
        private const val KEY_BLUR_ENABLED = "blur_enabled"

        fun parseLevel(raw: String?): AnimationLevel =
            AnimationLevel.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: AnimationLevel.COMPLETE

        /**
         * Velocity-aware exit duration (75..135 ms) for swipe-left notification clear,
         * eliminating the long asymptotic settle tail of spring animations.
         */
        fun swipeExitDurationMs(remainingPx: Float, widthPx: Float, velocityPxPerSec: Float): Int {
            val safeW = widthPx.coerceAtLeast(1f)
            val fraction = (abs(remainingPx) / safeW).coerceIn(0.15f, 1f)
            val speedBoost = (abs(velocityPxPerSec) / 2800f).coerceIn(0f, 0.45f)
            val ms = (135f * fraction * (1f - speedBoost)).roundToInt()
            return ms.coerceIn(75, 135)
        }
    }
}

val LocalMotionLevel = staticCompositionLocalOf { AnimationLevel.COMPLETE }
val LocalBlurEnabled = staticCompositionLocalOf { MotionStore.DEFAULT_BLUR_ENABLED }

/** Apple iOS-inspired fluid spring physics & lightweight fallback specs. */
object IosMotion {
    val FluidFloat = spring<Float>(dampingRatio = 0.84f, stiffness = 420f)
    val FluidDp = spring<Dp>(dampingRatio = 0.84f, stiffness = 420f)
    val FluidOffset = spring<IntOffset>(dampingRatio = 0.88f, stiffness = 410f)
    val DrawerSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 380f)
    val SheetSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 440f)
    val PressSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 560f)
    val SwitchSpring = spring<Dp>(dampingRatio = 0.74f, stiffness = 480f)
    val SwipeReturnSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 450f)
    val GearSpinSpring = spring<Float>(dampingRatio = 0.74f, stiffness = 380f)

    val MinimalFloat = tween<Float>(durationMillis = 110, easing = FastOutSlowInEasing)
    val MinimalDp = tween<Dp>(durationMillis = 110, easing = FastOutSlowInEasing)
    val MinimalColor = tween<Color>(durationMillis = 100, easing = FastOutSlowInEasing)
    val MinimalDrawer = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
}

/**
 * Hardware-accelerated GPU blur for underlying content when an overlay (such as the left sidebar)
 * is open. Safely no-ops when Blur is disabled in Settings or on Android 8–11 (API < 31).
 */
@Composable
fun Modifier.iosBackgroundBlur(radius: Dp): Modifier {
    val blurEnabled = LocalBlurEnabled.current
    if (!blurEnabled || radius <= 0.25.dp || Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
        return this
    }
    return this.blur(radius = radius, edgeTreatment = BlurredEdgeTreatment.Rectangle)
}

/**
 * Enables native Android 12+ (API 31+) SurfaceFlinger backdrop blur (`FLAG_BLUR_BEHIND`) behind
 * any Compose `Dialog` / `CupertinoSheet` / `PhotoViewer` / modal. Respects [LocalBlurEnabled]
 * and safely cleans up on dispose or toggle-off with zero crash risk on older or custom ROMs.
 */
@Composable
fun DialogBackdropBlurEffect(radiusDp: Dp = 22.dp) {
    val blurEnabled = LocalBlurEnabled.current
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
    val view = LocalView.current
    val radiusPx = with(LocalDensity.current) { radiusDp.roundToPx() }.coerceIn(0, 120)
    DisposableEffect(view, blurEnabled, radiusPx) {
        val window = (view.parent as? DialogWindowProvider)?.window
        if (window != null) {
            runCatching {
                if (blurEnabled && radiusPx > 0) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    val lp = window.attributes
                    if (lp.blurBehindRadius != radiusPx) {
                        lp.blurBehindRadius = radiusPx
                        window.attributes = lp
                    }
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    val lp = window.attributes
                    if (lp.blurBehindRadius != 0) {
                        lp.blurBehindRadius = 0
                        window.attributes = lp
                    }
                }
            }
        }
        onDispose {
            if (window != null) {
                runCatching {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
                    val lp = window.attributes
                    if (lp.blurBehindRadius != 0) {
                        lp.blurBehindRadius = 0
                        window.attributes = lp
                    }
                }
            }
        }
    }
}

/**
 * GPU-only (RenderThread graphicsLayer) scroll entrance motion for LazyColumn cards/rows:
 * - NONE: Zero Animatable, zero LaunchedEffect, zero layer overhead.
 * - MINIMAL: Crisp 100ms opacity fade-in only.
 * - COMPLETE: Fluid iOS scroll glide (gentle upward settle + 0.975->1.0 scale + alpha).
 */
@Composable
fun Modifier.iosScrollMotion(
    key: Any,
    travelDp: Dp = 18.dp,
): Modifier {
    val level = LocalMotionLevel.current
    if (level == AnimationLevel.NONE) return this
    val progress = remember(key, level) { Animatable(0f) }
    LaunchedEffect(key, level) {
        if (progress.value < 1f) {
            if (level == AnimationLevel.MINIMAL) {
                progress.animateTo(1f, IosMotion.MinimalFloat)
            } else {
                progress.animateTo(1f, IosMotion.FluidFloat)
            }
        }
    }
    return this.graphicsLayer {
        val p = progress.value
        if (level == AnimationLevel.COMPLETE) {
            val inv = (1f - p).coerceIn(0f, 1f)
            alpha = 0.55f + 0.45f * p
            val s = 0.975f + 0.025f * p
            scaleX = s
            scaleY = s
            translationY = inv * travelDp.toPx()
        } else {
            alpha = 0.72f + 0.28f * p
        }
    }
}
