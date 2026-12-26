package org.rch.register.ui.main

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.rch.register.R
import org.rch.register.ui.cupertino.*

/** Tracks whether the mandatory Disclaimer + Credits + optional Guide onboarding has completed. */
class OnboardingStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    var completed by mutableStateOf(prefs.getBoolean(KEY_COMPLETED, false))
        private set

    fun markCompleted() {
        completed = true
        prefs.edit().putBoolean(KEY_COMPLETED, true).commit()
    }

    companion object {
        const val PREFS_NAME = "onboarding"
        private const val KEY_COMPLETED = "completed_v1"
    }
}

private enum class OnboardingStep { DISCLAIMER, CREDITS, GUIDE }

/**
 * First-install / post-data-reset onboarding flow:
 * 1. Mandatory scrollable Disclaimer & Legal Terms (cannot be skipped; must scroll to tickbox).
 * 2. Mandatory scrollable Credits & Dedication (cannot be skipped; must scroll to tickbox).
 * 3. Offline User Guide (can be skipped via top-right Skip button, and accessed anytime in Settings).
 */
@Composable
fun OnboardingFlow(
    onFinished: () -> Unit,
) {
    var stepName by rememberSaveable { mutableStateOf(OnboardingStep.DISCLAIMER.name) }
    val step = OnboardingStep.entries.firstOrNull { it.name == stepName } ?: OnboardingStep.DISCLAIMER

    // Block back navigation during mandatory steps so Disclaimer and Credits cannot be bypassed.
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
                onNext = { stepName = OnboardingStep.GUIDE.name },
                onClose = null,
            )
            OnboardingStep.GUIDE -> GuideStepCard(
                canSkip = true,
                onDone = onFinished,
            )
        }
    }
}

/** Full-screen modal used from Settings to view Guide, Disclaimer, or Credits anytime. */
@Composable
fun InfoModalDialog(
    mode: String, // "guide", "disclaimer", "credits"
    onDismiss: () -> Unit,
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier.fillMaxSize()
                .background(Pink.colors.canvas)
                .safeDrawingPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            contentAlignment = Alignment.Center,
        ) {
            when (mode) {
                "disclaimer" -> DisclaimerStepCard(mandatory = false, onNext = null, onClose = onDismiss)
                "credits" -> CreditsStepCard(mandatory = false, onNext = null, onClose = onDismiss)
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

        // Scrollable legal clauses with the mandatory tickbox placed at the bottom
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

    OnboardingCardFrame {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            IconBadge(R.drawable.ic_guide, colors.hbnc, size = 44.dp)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                if (canSkip) {
                    Pill(stringResource(R.string.ob_step_3), colors.hbnc)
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
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ClauseBlock(
                heading = stringResource(R.string.ob_guide_offline_title),
                body = stringResource(R.string.ob_guide_offline_body),
                tone = colors.noRisk,
            )
            ClauseBlock(stringResource(R.string.ob_guide_s1_title), stringResource(R.string.ob_guide_s1_body))
            ClauseBlock(stringResource(R.string.ob_guide_s2_title), stringResource(R.string.ob_guide_s2_body))
            ClauseBlock(stringResource(R.string.ob_guide_s3_title), stringResource(R.string.ob_guide_s3_body))
            ClauseBlock(stringResource(R.string.ob_guide_s4_title), stringResource(R.string.ob_guide_s4_body))
            ClauseBlock(stringResource(R.string.ob_guide_s5_title), stringResource(R.string.ob_guide_s5_body))
            ClauseBlock(stringResource(R.string.ob_guide_s6_title), stringResource(R.string.ob_guide_s6_body))
            ClauseBlock(stringResource(R.string.ob_guide_s7_title), stringResource(R.string.ob_guide_s7_body))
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
}
