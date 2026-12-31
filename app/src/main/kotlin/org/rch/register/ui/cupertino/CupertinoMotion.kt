package org.rch.register.ui.cupertino

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp

/**
 * Three user-selectable animation levels (Settings -> Animations):
 * - NONE: Disables all animations for lag-free typing/scrolling on low-end phones.
 * - MINIMAL: Lightweight, fast fades & snaps with minimal CPU/GPU work.
 * - COMPLETE: Full Apple iOS-style fluid springs, scroll motion, swipe parallax,
 *             rotating Settings gear, and tactile notification swipe-to-clear.
 */
enum class AnimationLevel {
    NONE,
    MINIMAL,
    COMPLETE,
}

class MotionStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private var _level by mutableStateOf(parseLevel(prefs.getString(KEY_LEVEL, null)))

    var level: AnimationLevel
        get() = _level
        set(value) {
            if (_level != value) {
                _level = value
                prefs.edit().putString(KEY_LEVEL, value.name).apply()
            }
        }

    companion object {
        const val PREFS_NAME = "motion"
        private const val KEY_LEVEL = "animation_level"

        fun parseLevel(raw: String?): AnimationLevel =
            AnimationLevel.entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: AnimationLevel.COMPLETE
    }
}

val LocalMotionLevel = staticCompositionLocalOf { AnimationLevel.COMPLETE }

/** Apple iOS-inspired fluid spring physics & lightweight fallback specs. */
object IosMotion {
    // Smooth, critically balanced fluid springs (zero excessive bounce, crisp settle)
    val FluidFloat = spring<Float>(dampingRatio = 0.84f, stiffness = 420f)
    val FluidDp = spring<Dp>(dampingRatio = 0.84f, stiffness = 420f)
    val FluidOffset = spring<IntOffset>(dampingRatio = 0.88f, stiffness = 410f)
    val DrawerSpring = spring<Float>(dampingRatio = 0.88f, stiffness = 380f)
    val SheetSpring = spring<Float>(dampingRatio = 0.86f, stiffness = 440f)
    val PressSpring = spring<Float>(dampingRatio = 0.72f, stiffness = 560f)
    val SwitchSpring = spring<Dp>(dampingRatio = 0.74f, stiffness = 480f)
    val SwipeReturnSpring = spring<Float>(dampingRatio = 0.78f, stiffness = 450f)
    val GearSpinSpring = spring<Float>(dampingRatio = 0.74f, stiffness = 380f)

    // Minimal mode lightweight tweens
    val MinimalFloat = tween<Float>(durationMillis = 110, easing = FastOutSlowInEasing)
    val MinimalDp = tween<Dp>(durationMillis = 110, easing = FastOutSlowInEasing)
    val MinimalColor = tween<Color>(durationMillis = 100, easing = FastOutSlowInEasing)
    val MinimalDrawer = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
}

/**
 * GPU-only (RenderThread graphicsLayer) scroll entrance motion for LazyColumn cards/rows:
 * - NONE: Zero Animatable, zero LaunchedEffect, zero layer overhead.
 * - MINIMAL: Crisp 100ms opacity fade-in only.
 * - COMPLETE: Fluid iOS scroll glide (gentle 20dp upward settle + 0.975->1.0 scale + alpha).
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
