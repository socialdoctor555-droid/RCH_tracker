package org.rch.register.ui.main

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.annotation.DrawableRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.rch.register.BuildConfig
import org.rch.register.R
import org.rch.register.data.sync.SyncMode
import org.rch.register.ui.cupertino.*
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** Tracks whether the mandatory Disclaimer + Credits + Visual Setup + optional Guide onboarding has completed. */
class OnboardingStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    var completed by mutableStateOf(prefs.getBoolean(KEY_COMPLETED, false))
        private set

    fun markCompleted() {
        completed = true
        prefs.edit().putBoolean(KEY_COMPLETED, true).apply()
    }

    companion object {
        const val PREFS_NAME = "onboarding"
        private const val KEY_COMPLETED = "completed_v1"
    }
}

private enum class OnboardingStep { DISCLAIMER, CREDITS, VISUALS, GUIDE }

private data class GuideZoomItem(
    val title: String,
    @param:DrawableRes val imageRes: Int,
)

/**
 * First-install / post-data-reset onboarding flow:
 * 1. Mandatory scrollable Disclaimer & Legal Terms (cannot be skipped; must scroll to tickbox).
 * 2. Mandatory scrollable Credits & Dedication (cannot be skipped; must scroll to tickbox).
 * 3. Visual Effects Setup — lets users enable/disable Full Animation & Blur right away (ideal for low-end phones).
 * 4. Illustrated User Guide with app screenshots (skippable via Skip, and accessible anytime in Settings).
 */
@Composable
fun OnboardingFlow(
    motionStore: MotionStore? = null,
    onFinished: () -> Unit,
) {
    var stepName by rememberSaveable { mutableStateOf(OnboardingStep.DISCLAIMER.name) }
    val step = OnboardingStep.entries.firstOrNull { it.name == stepName } ?: OnboardingStep.DISCLAIMER

    // Block back navigation during mandatory steps so Disclaimer, Credits, and Visual Setup cannot be bypassed.
    BackHandler(enabled = true) {
        if (step == OnboardingStep.GUIDE) {
            onFinished()
        }
    }

    Box(
        Modifier.fillMaxSize()
            .background(Pink.colors.canvas)
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (step) {
            OnboardingStep.DISCLAIMER -> DisclaimerStepCard(
                mandatory = true,
                onNext = { stepName = OnboardingStep.CREDITS.name },
                onClose = null,
            )
            OnboardingStep.CREDITS -> CreditsStepCard(
                mandatory = true,
                onNext = {
                    stepName = if (motionStore != null) OnboardingStep.VISUALS.name else OnboardingStep.GUIDE.name
                },
                onClose = null,
            )
            OnboardingStep.VISUALS -> if (motionStore != null) {
                VisualSetupStepCard(
                    motionStore = motionStore,
                    onNext = { stepName = OnboardingStep.GUIDE.name },
                )
            } else {
                GuideStepCard(canSkip = true, onDone = onFinished)
            }
            OnboardingStep.GUIDE -> GuideStepCard(
                canSkip = true,
                onDone = onFinished,
            )
        }
    }
}

/** Full-screen modal used from Settings to view Guide, Disclaimer, Credits, or About anytime. */
@Composable
fun InfoModalDialog(
    mode: String, // "guide", "disclaimer", "credits", "about"
    onDismiss: () -> Unit,
    syncMode: SyncMode = SyncMode.OFFLINE_ONLY,
) {
    val blurOn = LocalBlurEnabled.current
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBackdropBlurEffect(radiusDp = 22.dp)
        Box(
            Modifier.fillMaxSize()
                .background(if (blurOn) Pink.colors.canvas.copy(alpha = 0.86f) else Pink.colors.canvas)
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (mode) {
                "disclaimer" -> DisclaimerStepCard(mandatory = false, onNext = null, onClose = onDismiss)
                "credits" -> CreditsStepCard(mandatory = false, onNext = null, onClose = onDismiss)
                "about" -> AboutStepCard(syncMode = syncMode, onClose = onDismiss)
                else -> GuideStepCard(canSkip = false, onDone = onDismiss)
            }
        }
    }
}

@Composable
private fun OnboardingCardFrame(
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    val colors = Pink.colors
    val shape = RoundedCornerShape(26.dp)
    Column(
        modifier = modifier
            .widthIn(max = 600.dp)
            .fillMaxWidth()
            .fillMaxHeight()
            .shadow(if (colors.isDark) 0.dp else 10.dp, shape, ambientColor = colors.scrim, spotColor = colors.scrim)
            .clip(shape)
            .background(colors.surface)
            .then(if (colors.isDark) Modifier.border(0.5.dp, colors.hairline, shape) else Modifier)
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
        content = content,
    )
}

@Composable
private fun TickboxRow(
    checked: Boolean,
    enabled: Boolean,
    label: String,
    onCheckedChange: (Boolean) -> Unit,
) {
    val colors = Pink.colors
    val boxShape = RoundedCornerShape(8.dp)
    val rowShape = RoundedCornerShape(16.dp)
    Row(
        Modifier.fillMaxWidth()
            .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
            .clip(rowShape)
            .background(if (checked) colors.accentSoft else colors.field)
            .border(
                width = if (checked) 1.dp else 0.5.dp,
                color = if (checked) colors.accent else colors.hairline,
                shape = rowShape,
            )
            .pressScaleClickable(
                enabled = enabled,
                role = Role.Checkbox,
                pressedScale = 0.99f,
                shape = rowShape,
                onClick = { onCheckedChange(!checked) },
            )
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.padding(top = 2.dp)
                .size(24.dp)
                .clip(boxShape)
                .background(if (checked) colors.accent else colors.surface)
                .border(1.5.dp, if (checked) colors.accent else colors.textTertiary, boxShape),
            contentAlignment = Alignment.Center,
        ) {
            if (checked) {
                PinkIcon(R.drawable.ic_check, null, tint = colors.onAccent, size = 15.dp)
            }
        }
        PinkText(
            text = label,
            modifier = Modifier.weight(1f),
            style = PinkType.subhead.copy(fontWeight = if (checked) FontWeight.Medium else FontWeight.Normal),
            color = if (checked) colors.accentDeep else colors.textPrimary,
        )
    }
}

@Composable
private fun ClauseBlock(
    heading: String,
    body: String,
    tone: Tone? = null,
) {
    val colors = Pink.colors
    val shape = RoundedCornerShape(16.dp)
    val fill = tone?.fill ?: colors.field
    val titleColor = tone?.ink ?: colors.textPrimary
    Column(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(fill)
            .then(
                if (tone != null) Modifier.border(0.5.dp, tone.ink.copy(alpha = 0.3f), shape)
                else if (colors.isDark) Modifier.border(0.5.dp, colors.hairline, shape)
                else Modifier,
            )
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        PinkText(heading, style = PinkType.headline, color = titleColor)
        PinkText(body, style = PinkType.subhead, color = colors.textPrimary)
    }
}

@Composable
private fun GuideVisualCard(
    heading: String,
    body: String,
    @DrawableRes imageRes: Int,
    onZoom: () -> Unit,
) {
    val colors = Pink.colors
    val cardShape = RoundedCornerShape(18.dp)
    val imgShape = RoundedCornerShape(13.dp)
    Column(
        Modifier.fillMaxWidth()
            .clip(cardShape)
            .background(colors.field)
            .then(if (colors.isDark) Modifier.border(0.5.dp, colors.hairline, cardShape) else Modifier)
            .padding(13.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        PinkText(heading, style = PinkType.headline, color = colors.textPrimary)
        Box(
            Modifier.fillMaxWidth()
                .aspectRatio(720f / 420f)
                .clip(imgShape)
                .border(0.75.dp, colors.hairline, imgShape)
                .pressScaleClickable(pressedScale = 0.985f, shape = imgShape, onClick = onZoom),
        ) {
            Image(
                painter = painterResource(imageRes),
                contentDescription = heading,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                Modifier.align(Alignment.BottomEnd)
                    .padding(7.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            ) {
                PinkText(
                    stringResource(R.string.ob_guide_tap_zoom),
                    style = PinkType.caption,
                    color = Color.White,
                )
            }
        }
        PinkText(body, style = PinkType.subhead, color = colors.textPrimary)
    }
}

@Composable
private fun GuideImageZoomDialog(
    item: GuideZoomItem,
    onDismiss: () -> Unit,
) {
    val colors = Pink.colors
    var scale by remember(item) { mutableFloatStateOf(1f) }
    var offset by remember(item) { mutableStateOf(Offset.Zero) }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBackdropBlurEffect(radiusDp = 24.dp)
        Column(
            Modifier.fillMaxSize()
                .background(Color.Black.copy(alpha = 0.90f))
                .safeDrawingPadding()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                PinkText(
                    item.title,
                    Modifier.weight(1f),
                    PinkType.headline,
                    Color.White,
                    maxLines = 2,
                )
                Box(
                    Modifier.pressScaleClickable(shape = CircleShape, onClick = onDismiss)
                        .background(Color.White.copy(alpha = 0.18f))
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    PinkText(stringResource(R.string.ob_close), style = PinkType.footnote, color = Color.White)
                }
            }
            Box(
                Modifier.weight(1f)
                    .fillMaxWidth()
                    .clipToBounds()
                    .pointerInput(item) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.2f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.2f
                                }
                            },
                        )
                    }
                    .pointerInput(item) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            val next = (scale * zoom).coerceIn(1f, 3.5f)
                            scale = if (next <= 1.02f) 1f else next
                            offset = if (scale == 1f) Offset.Zero else offset + pan
                        }
                    },
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    painter = painterResource(item.imageRes),
                    contentDescription = item.title,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                            translationX = offset.x
                            translationY = offset.y
                        },
                )
            }
            PinkText(
                stringResource(R.string.ob_guide_zoom_hint),
                Modifier.fillMaxWidth(),
                PinkType.caption,
                Color.White.copy(alpha = 0.72f),
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun VisualSetupStepCard(
    motionStore: MotionStore,
    onNext: () -> Unit,
) {
    val colors = Pink.colors
    val scrollState = rememberScrollState()
    val profile = motionStore.deviceProfile
    val recommendLowEnd = profile.recommendLowEnd
    val currentLevel = motionStore.level
    val currentBlur = motionStore.blurEnabled
    val isFullPreset = currentLevel == AnimationLevel.COMPLETE && currentBlur
    val isLowEndPreset = currentLevel == AnimationLevel.NONE && !currentBlur

    OnboardingCardFrame {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(R.drawable.ic_settings, colors.deliveryDue, size = 44.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Pill(stringResource(R.string.ob_step_3_vis), colors.deliveryDue)
                PinkText(stringResource(R.string.ob_vis_title), style = PinkType.title)
            }
        }
        PinkText(
            stringResource(R.string.ob_vis_subtitle),
            style = PinkType.footnote,
            color = colors.textSecondary,
        )
        Hairline()

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val detectedTone = if (recommendLowEnd) colors.noRisk else colors.deliveryDue
            val ramDisplay = if (profile.totalRamGb > 0) "${profile.totalRamGb} GB RAM" else "Device RAM"
            val detectedNote = stringResource(
                if (recommendLowEnd) R.string.ob_vis_detected_low else R.string.ob_vis_detected_high,
                ramDisplay,
                Build.VERSION.RELEASE ?: "${profile.sdkInt}",
            )
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(14.dp))
                    .background(detectedTone.fill)
                    .border(0.5.dp, detectedTone.ink.copy(alpha = 0.35f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp, vertical = 9.dp),
            ) {
                PinkText(detectedNote, style = PinkType.caption, color = detectedTone.ink)
            }

            if (recommendLowEnd) {
                VisualPresetOptionCard(
                    title = stringResource(R.string.ob_vis_preset_fast_title),
                    body = stringResource(R.string.ob_vis_preset_fast_body),
                    badge = stringResource(R.string.ob_vis_preset_full_badge),
                    badgeTone = colors.noRisk,
                    selected = isLowEndPreset,
                    onClick = {
                        motionStore.level = AnimationLevel.NONE
                        motionStore.blurEnabled = false
                    },
                )
                VisualPresetOptionCard(
                    title = stringResource(R.string.ob_vis_preset_full_title),
                    body = stringResource(R.string.ob_vis_preset_full_body),
                    badge = stringResource(R.string.ob_vis_preset_full_alt_badge),
                    badgeTone = colors.deliveryDue,
                    selected = isFullPreset,
                    onClick = {
                        motionStore.level = AnimationLevel.COMPLETE
                        motionStore.blurEnabled = true
                    },
                )
            } else {
                VisualPresetOptionCard(
                    title = stringResource(R.string.ob_vis_preset_full_title),
                    body = stringResource(R.string.ob_vis_preset_full_body),
                    badge = stringResource(R.string.ob_vis_preset_full_badge),
                    badgeTone = colors.deliveryDue,
                    selected = isFullPreset,
                    onClick = {
                        motionStore.level = AnimationLevel.COMPLETE
                        motionStore.blurEnabled = true
                    },
                )
                VisualPresetOptionCard(
                    title = stringResource(R.string.ob_vis_preset_fast_title),
                    body = stringResource(R.string.ob_vis_preset_fast_body),
                    badge = stringResource(R.string.ob_vis_preset_fast_badge),
                    badgeTone = colors.noRisk,
                    selected = isLowEndPreset,
                    onClick = {
                        motionStore.level = AnimationLevel.NONE
                        motionStore.blurEnabled = false
                    },
                )
            }

            // Fine-tune controls (3 categories + blur switch)
            InsetGroupedSection(header = stringResource(R.string.ob_vis_custom_header)) {
                row {
                    Box(Modifier.padding(12.dp)) {
                        val levels = AnimationLevel.entries
                        val aNone = stringResource(R.string.anim_level_none)
                        val aMin = stringResource(R.string.anim_level_minimal)
                        val aFull = stringResource(R.string.anim_level_complete)
                        val animOptions = remember(aNone, aMin, aFull) { listOf(aNone, aMin, aFull) }
                        CupertinoSegmentedControl(
                            options = animOptions,
                            selected = levels.indexOf(currentLevel).coerceAtLeast(0),
                            onSelect = { motionStore.level = levels[it] },
                        )
                    }
                }
                row {
                    GroupedRow(
                        title = stringResource(R.string.blur_toggle_title),
                        subtitle = stringResource(
                            if (currentBlur) R.string.blur_toggle_on_sub else R.string.blur_toggle_off_sub,
                        ),
                        showChevron = false,
                        trailing = {
                            CupertinoSwitch(
                                checked = currentBlur,
                                onCheckedChange = { motionStore.blurEnabled = it },
                            )
                        },
                    )
                }
            }

            PinkText(
                stringResource(R.string.ob_vis_later_note),
                style = PinkType.caption,
                color = colors.textSecondary,
                modifier = Modifier.padding(horizontal = 4.dp),
            )
        }

        Hairline()

        CupertinoButton(
            text = stringResource(R.string.ob_vis_continue),
            onClick = {
                motionStore.markUserConfigured()
                onNext()
            },
            modifier = Modifier.fillMaxWidth(),
            kind = ButtonKind.PRIMARY,
        )
    }
}

@Composable
private fun VisualPresetOptionCard(
    title: String,
    body: String,
    badge: String,
    badgeTone: Tone,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = Pink.colors
    val shape = RoundedCornerShape(18.dp)
    Row(
        Modifier.fillMaxWidth()
            .clip(shape)
            .background(if (selected) colors.accentSoft else colors.field)
            .border(
                width = if (selected) 1.5.dp else 0.5.dp,
                color = if (selected) colors.accent else colors.hairline,
                shape = shape,
            )
            .pressScaleClickable(role = Role.RadioButton, pressedScale = 0.99f, shape = shape, onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            Modifier.padding(top = 2.dp)
                .size(22.dp)
                .clip(CircleShape)
                .background(if (selected) colors.accent else colors.surface)
                .border(1.5.dp, if (selected) colors.accent else colors.textTertiary, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) {
                PinkIcon(R.drawable.ic_check, null, tint = colors.onAccent, size = 14.dp)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PinkText(
                    title,
                    Modifier.weight(1f),
                    PinkType.headline,
                    if (selected) colors.accentDeep else colors.textPrimary,
                )
                Pill(badge, badgeTone)
            }
            PinkText(body, style = PinkType.footnote, color = colors.textSecondary)
        }
    }
}

@Composable
private fun DisclaimerStepCard(
    mandatory: Boolean,
    onNext: (() -> Unit)?,
    onClose: (() -> Unit)?,
) {
    val colors = Pink.colors
    val scrollState = rememberScrollState()
    var reachedBottom by remember { mutableStateOf(false) }
    var accepted by rememberSaveable { mutableStateOf(false) }

    val atBottomNow by remember {
        derivedStateOf {
            scrollState.maxValue == 0 || scrollState.value >= (scrollState.maxValue - 24).coerceAtLeast(0)
        }
    }
    LaunchedEffect(atBottomNow) {
        if (atBottomNow) reachedBottom = true
    }

    OnboardingCardFrame {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(R.drawable.ic_warning, colors.highRisk, size = 44.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (mandatory) {
                    Pill(stringResource(R.string.ob_step_1), colors.highRisk)
                }
                PinkText(stringResource(R.string.ob_disc_title), style = PinkType.title)
            }
        }
        PinkText(
            stringResource(if (mandatory) R.string.ob_disc_subtitle else R.string.ob_disc_view_subtitle),
            style = PinkType.footnote,
            color = colors.textSecondary,
        )
        Hairline()

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ClauseBlock(
                heading = stringResource(R.string.ob_disc_h1),
                body = stringResource(R.string.ob_disc_b1),
                tone = colors.highRisk,
            )
            ClauseBlock(
                heading = stringResource(R.string.ob_disc_h2),
                body = stringResource(R.string.ob_disc_b2),
            )
            ClauseBlock(
                heading = stringResource(R.string.ob_disc_h3),
                body = stringResource(R.string.ob_disc_b3),
                tone = colors.ancMissed,
            )
            ClauseBlock(
                heading = stringResource(R.string.ob_disc_h4),
                body = stringResource(R.string.ob_disc_b4),
            )
            ClauseBlock(
                heading = stringResource(R.string.ob_disc_h5),
                body = stringResource(R.string.ob_disc_b5),
            )
            if (mandatory) {
                Spacer(Modifier.height(4.dp))
                TickboxRow(
                    checked = accepted,
                    enabled = reachedBottom,
                    label = stringResource(R.string.ob_disc_checkbox),
                    onCheckedChange = { accepted = it },
                )
            }
            Spacer(Modifier.height(4.dp))
        }

        Hairline()

        if (mandatory) {
            if (!reachedBottom) {
                PinkText(
                    stringResource(R.string.ob_scroll_hint),
                    Modifier.fillMaxWidth(),
                    PinkType.caption,
                    colors.accentDeep,
                    textAlign = TextAlign.Center,
                )
            }
            CupertinoButton(
                text = stringResource(R.string.ob_next),
                onClick = { onNext?.invoke() },
                modifier = Modifier.fillMaxWidth(),
                kind = ButtonKind.PRIMARY,
                enabled = reachedBottom && accepted,
            )
        } else {
            CupertinoButton(
                text = stringResource(R.string.ob_close),
                onClick = { onClose?.invoke() },
                modifier = Modifier.fillMaxWidth(),
                kind = ButtonKind.SOFT,
            )
        }
    }
}

@Composable
private fun CreditsStepCard(
    mandatory: Boolean,
    onNext: (() -> Unit)?,
    onClose: (() -> Unit)?,
) {
    val colors = Pink.colors
    val scrollState = rememberScrollState()
    var reachedBottom by remember { mutableStateOf(false) }
    var acknowledged by rememberSaveable { mutableStateOf(false) }

    val atBottomNow by remember {
        derivedStateOf {
            scrollState.maxValue == 0 || scrollState.value >= (scrollState.maxValue - 24).coerceAtLeast(0)
        }
    }
    LaunchedEffect(atBottomNow) {
        if (atBottomNow) reachedBottom = true
    }

    OnboardingCardFrame {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val logoShape = RoundedCornerShape(14.dp)
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(48.dp)
                    .clip(logoShape)
                    .border(0.5.dp, colors.hairline, logoShape),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (mandatory) {
                    Pill(stringResource(R.string.ob_step_2), Tone(colors.accentDeep, colors.accentSoft))
                }
                PinkText(stringResource(R.string.ob_cred_title), style = PinkType.title)
            }
        }
        PinkText(
            stringResource(if (mandatory) R.string.ob_cred_subtitle else R.string.ob_cred_view_subtitle),
            style = PinkType.footnote,
            color = colors.textSecondary,
        )
        Hairline()

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ClauseBlock(
                heading = stringResource(R.string.ob_cred_h1),
                body = stringResource(R.string.ob_cred_b1),
                tone = Tone(colors.accentDeep, colors.accentSoft),
            )
            ClauseBlock(
                heading = stringResource(R.string.ob_cred_h2),
                body = stringResource(R.string.ob_cred_b2),
                tone = colors.pnc,
            )
            ClauseBlock(
                heading = stringResource(R.string.ob_cred_h3),
                body = stringResource(R.string.ob_cred_b3),
                tone = colors.deliveryDue,
            )
            if (mandatory) {
                Spacer(Modifier.height(4.dp))
                TickboxRow(
                    checked = acknowledged,
                    enabled = reachedBottom,
                    label = stringResource(R.string.ob_cred_checkbox),
                    onCheckedChange = { acknowledged = it },
                )
            }
            Spacer(Modifier.height(4.dp))
        }

        Hairline()

        if (mandatory) {
            if (!reachedBottom) {
                PinkText(
                    stringResource(R.string.ob_scroll_hint),
                    Modifier.fillMaxWidth(),
                    PinkType.caption,
                    colors.accentDeep,
                    textAlign = TextAlign.Center,
                )
            }
            CupertinoButton(
                text = stringResource(R.string.ob_next),
                onClick = { onNext?.invoke() },
                modifier = Modifier.fillMaxWidth(),
                kind = ButtonKind.PRIMARY,
                enabled = reachedBottom && acknowledged,
            )
        } else {
            CupertinoButton(
                text = stringResource(R.string.ob_close),
                onClick = { onClose?.invoke() },
                modifier = Modifier.fillMaxWidth(),
                kind = ButtonKind.SOFT,
            )
        }
    }
}

@Composable
private fun GuideStepCard(
    canSkip: Boolean,
    onDone: () -> Unit,
) {
    val colors = Pink.colors
    val scrollState = rememberScrollState()
    var zoomedImage by remember { mutableStateOf<GuideZoomItem?>(null) }

    val s1Title = stringResource(R.string.ob_guide_s1_title)
    val s2Title = stringResource(R.string.ob_guide_s2_title)
    val s3Title = stringResource(R.string.ob_guide_s3_title)
    val s4Title = stringResource(R.string.ob_guide_s4_title)
    val s5Title = stringResource(R.string.ob_guide_s5_title)
    val s6Title = stringResource(R.string.ob_guide_s6_title)
    val s7Title = stringResource(R.string.ob_guide_s7_title)

    OnboardingCardFrame {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(R.drawable.ic_guide, colors.hbnc, size = 44.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (canSkip) {
                    Pill(stringResource(R.string.ob_step_4_guide), colors.hbnc)
                }
                PinkText(stringResource(R.string.ob_guide_title), style = PinkType.title)
            }
            if (canSkip) {
                Box(
                    Modifier.pressScaleClickable(shape = CircleShape, onClick = onDone)
                        .background(colors.accentSoft)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    PinkText(
                        stringResource(R.string.ob_skip),
                        style = PinkType.footnote.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.accentDeep,
                    )
                }
            }
        }
        PinkText(
            stringResource(if (canSkip) R.string.ob_guide_subtitle else R.string.ob_guide_view_subtitle),
            style = PinkType.footnote,
            color = colors.textSecondary,
        )
        Hairline()

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ClauseBlock(
                heading = stringResource(R.string.ob_guide_offline_title),
                body = stringResource(R.string.ob_guide_offline_body),
                tone = colors.noRisk,
            )
            GuideVisualCard(
                heading = s1Title,
                body = stringResource(R.string.ob_guide_s1_body),
                imageRes = R.drawable.guide_sync_modes,
                onZoom = { zoomedImage = GuideZoomItem(s1Title, R.drawable.guide_sync_modes) },
            )
            GuideVisualCard(
                heading = s2Title,
                body = stringResource(R.string.ob_guide_s2_body),
                imageRes = R.drawable.guide_dashboard,
                onZoom = { zoomedImage = GuideZoomItem(s2Title, R.drawable.guide_dashboard) },
            )
            GuideVisualCard(
                heading = s3Title,
                body = stringResource(R.string.ob_guide_s3_body),
                imageRes = R.drawable.guide_sidebar,
                onZoom = { zoomedImage = GuideZoomItem(s3Title, R.drawable.guide_sidebar) },
            )
            GuideVisualCard(
                heading = s4Title,
                body = stringResource(R.string.ob_guide_s4_body),
                imageRes = R.drawable.guide_register_reports,
                onZoom = { zoomedImage = GuideZoomItem(s4Title, R.drawable.guide_register_reports) },
            )
            GuideVisualCard(
                heading = s5Title,
                body = stringResource(R.string.ob_guide_s5_body),
                imageRes = R.drawable.guide_child_nis,
                onZoom = { zoomedImage = GuideZoomItem(s5Title, R.drawable.guide_child_nis) },
            )
            GuideVisualCard(
                heading = s6Title,
                body = stringResource(R.string.ob_guide_s6_body),
                imageRes = R.drawable.guide_notifications,
                onZoom = { zoomedImage = GuideZoomItem(s6Title, R.drawable.guide_notifications) },
            )
            GuideVisualCard(
                heading = s7Title,
                body = stringResource(R.string.ob_guide_s7_body),
                imageRes = R.drawable.guide_security_settings,
                onZoom = { zoomedImage = GuideZoomItem(s7Title, R.drawable.guide_security_settings) },
            )
            Spacer(Modifier.height(4.dp))
        }

        Hairline()

        CupertinoButton(
            text = stringResource(if (canSkip) R.string.ob_get_started else R.string.ob_close),
            onClick = onDone,
            modifier = Modifier.fillMaxWidth(),
            kind = ButtonKind.PRIMARY,
        )
    }

    zoomedImage?.let { item ->
        GuideImageZoomDialog(
            item = item,
            onDismiss = { zoomedImage = null },
        )
    }
}

private val AboutTimeFmt: DateTimeFormatter =
    DateTimeFormatter.ofPattern("dd MMM yyyy, hh:mm a", Locale.getDefault())

private fun GroupScope.aboutDetailRow(labelRes: Int, value: String, subtitle: String? = null) {
    if (value.isBlank() && subtitle.isNullOrBlank()) return
    row {
        GroupedRow(
            title = stringResource(labelRes),
            subtitle = subtitle,
            value = value.takeIf { it.isNotBlank() },
            showChevron = false,
        )
    }
}

private fun formatPkgTimestamp(epochMs: Long): String {
    if (epochMs <= 0L) return ""
    return runCatching {
        Instant.ofEpochMilli(epochMs).atZone(ZoneId.systemDefault()).format(AboutTimeFmt)
    }.getOrDefault("")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AboutStepCard(
    syncMode: SyncMode,
    onClose: () -> Unit,
) {
    val colors = Pink.colors
    val context = LocalContext.current
    val scrollState = rememberScrollState()
    var copied by remember { mutableStateOf(false) }

    val pkgTimes = remember(context) {
        runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    context.packageName,
                    PackageManager.PackageInfoFlags.of(0L),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(context.packageName, 0)
            }
            formatPkgTimestamp(info.firstInstallTime) to formatPkgTimestamp(info.lastUpdateTime)
        }.getOrDefault("" to "")
    }
    val (installedOn, updatedOn) = pkgTimes

    val syncModeLabel = stringResource(
        when (syncMode) {
            SyncMode.OFFLINE_ONLY -> R.string.about_mode_offline
            SyncMode.WHATSAPP_SYNC -> R.string.about_mode_whatsapp
            SyncMode.SUPABASE_SYNC -> R.string.about_mode_supabase
        },
    )
    val buildTypeLabel = BuildConfig.BUILD_TYPE.replaceFirstChar { it.uppercase() }
    val branchCommit = "${BuildConfig.GIT_BRANCH} · ${BuildConfig.GIT_COMMIT}"
    val deviceLabel = remember {
        val mfg = Build.MANUFACTURER.orEmpty().trim()
        val model = Build.MODEL.orEmpty().trim()
        if (model.startsWith(mfg, ignoreCase = true)) model
        else listOf(mfg.replaceFirstChar { it.uppercase() }, model).filter { it.isNotBlank() }.joinToString(" ")
    }
    val androidLabel = "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})"
    val abiLabel = remember { Build.SUPPORTED_ABIS.firstOrNull().orEmpty().ifBlank { "ARM" } }
    val dbLabel = stringResource(R.string.about_database_val)
    val encLabel = stringResource(R.string.about_encryption_val)
    val clinicalLabel = stringResource(R.string.about_clinical_val)
    val compatLabel = stringResource(R.string.about_compat_val)
    val devLabel = stringResource(R.string.about_developer_val)
    val githubLabel = stringResource(R.string.about_github_val)

    OnboardingCardFrame {
        // Hero Header
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val logoShape = RoundedCornerShape(15.dp)
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.size(52.dp)
                    .clip(logoShape)
                    .border(0.5.dp, colors.hairline, logoShape),
            )
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                PinkText(stringResource(R.string.app_short_name), style = PinkType.title)
                PinkText(
                    stringResource(R.string.app_full_name),
                    style = PinkType.footnote,
                    color = colors.accentDeep,
                    maxLines = 2,
                )
            }
        }
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Pill("v${BuildConfig.VERSION_NAME}", Tone(colors.accentDeep, colors.accentSoft))
            Pill("Build #${BuildConfig.VERSION_CODE}", colors.deliveryDue)
            Pill(buildTypeLabel, if (BuildConfig.BUILD_TYPE == "release") colors.noRisk else colors.ancMissed)
        }
        Hairline()

        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(scrollState),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            // 1. Version & Build Timestamp
            InsetGroupedSection(header = stringResource(R.string.about_sec_build)) {
                aboutDetailRow(R.string.about_version, "v${BuildConfig.VERSION_NAME}")
                aboutDetailRow(R.string.about_build_number, "#${BuildConfig.VERSION_CODE}")
                aboutDetailRow(R.string.about_build_date, BuildConfig.BUILD_DATE)
                aboutDetailRow(R.string.about_build_time, BuildConfig.BUILD_TIME)
                aboutDetailRow(R.string.about_build_type, buildTypeLabel)
                aboutDetailRow(R.string.about_branch_commit, branchCommit)
                aboutDetailRow(R.string.about_package_id, BuildConfig.APPLICATION_ID)
                if (installedOn.isNotBlank()) aboutDetailRow(R.string.about_installed_on, installedOn)
                if (updatedOn.isNotBlank()) aboutDetailRow(R.string.about_updated_on, updatedOn)
            }

            // 2. Security, Sync & Clinical Engine
            InsetGroupedSection(header = stringResource(R.string.about_sec_tech)) {
                aboutDetailRow(R.string.about_sync_mode, "", subtitle = syncModeLabel)
                aboutDetailRow(R.string.about_database, "", subtitle = dbLabel)
                aboutDetailRow(R.string.about_encryption, "", subtitle = encLabel)
                aboutDetailRow(R.string.about_clinical, "", subtitle = clinicalLabel)
                aboutDetailRow(R.string.about_compat, "", subtitle = compatLabel)
            }

            // 3. Device & Runtime
            InsetGroupedSection(header = stringResource(R.string.about_sec_device)) {
                aboutDetailRow(R.string.about_device_model, deviceLabel)
                aboutDetailRow(R.string.about_android_os, androidLabel)
                aboutDetailRow(R.string.about_cpu_abi, abiLabel)
            }

            // 4. Project & Releases
            InsetGroupedSection(header = stringResource(R.string.about_sec_project)) {
                aboutDetailRow(R.string.about_developer, "", subtitle = devLabel)
                row {
                    GroupedRow(
                        title = stringResource(R.string.about_github),
                        subtitle = githubLabel,
                        onClick = {
                            try {
                                context.startActivity(
                                    Intent(
                                        Intent.ACTION_VIEW,
                                        Uri.parse("https://github.com/socialdoctor555-droid/Maatrini/releases/latest"),
                                    ),
                                )
                            } catch (_: ActivityNotFoundException) { }
                        },
                    )
                }
            }
            if (copied) {
                Box(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(colors.noRisk.fill)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) {
                    PinkText(
                        stringResource(R.string.about_copied_msg),
                        style = PinkType.footnote,
                        color = colors.noRisk.ink,
                    )
                }
            }
            Spacer(Modifier.height(4.dp))
        }

        Hairline()

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(
                text = stringResource(R.string.about_copy_btn),
                onClick = {
                    val summary = buildString {
                        appendLine("Maatrini v${BuildConfig.VERSION_NAME} (Build #${BuildConfig.VERSION_CODE}, $buildTypeLabel)")
                        appendLine("Built: ${BuildConfig.BUILD_DATE} at ${BuildConfig.BUILD_TIME}")
                        appendLine("Source: $branchCommit")
                        appendLine("Package: ${BuildConfig.APPLICATION_ID}")
                        appendLine("Sync Mode: $syncModeLabel")
                        appendLine("Device: $deviceLabel · $androidLabel · $abiLabel")
                    }.trim()
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("Maatrini Build Info", summary))
                    copied = true
                },
                modifier = Modifier.weight(1f),
                kind = ButtonKind.SOFT,
            )
            CupertinoButton(
                text = stringResource(R.string.ob_close),
                onClick = onClose,
                modifier = Modifier.weight(1f),
                kind = ButtonKind.PRIMARY,
            )
        }
    }
}
