package org.rch.register.ui.cupertino

import androidx.annotation.DrawableRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.rch.register.R

@Composable
fun PinkText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = PinkType.body,
    color: Color = Pink.colors.textPrimary,
    maxLines: Int = Int.MAX_VALUE,
    textAlign: TextAlign = TextAlign.Unspecified,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.copy(color = color, textAlign = textAlign),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
fun PinkIcon(
    @DrawableRes icon: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = Pink.colors.textPrimary,
    size: Dp = 22.dp,
) {
    Image(painterResource(icon), contentDescription, modifier.size(size), colorFilter = ColorFilter.tint(tint))
}

private val PressScaleSpring = spring<Float>(dampingRatio = 0.6f, stiffness = Spring.StiffnessMediumLow)
private val PressTintSpec = tween<Float>(durationMillis = 120)
private val GroupShape = RoundedCornerShape(22.dp)
private val SearchBarShape = RoundedCornerShape(14.dp)
private val SegShape = RoundedCornerShape(12.dp)
private val SegThumbShape = RoundedCornerShape(9.dp)
private val BtnShape = RoundedCornerShape(16.dp)
private val InlineFieldShape = RoundedCornerShape(12.dp)
private val BoxFieldShape = RoundedCornerShape(14.dp)
private val SheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
private val PillTextStyle = PinkType.caption.copy(fontFeatureSettings = "tnum")
private val FootnoteTnumStyle = PinkType.footnote.copy(fontFeatureSettings = "tnum")
private val ChevronSpring = spring<Float>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
private val ExpandEnter = expandVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) + fadeIn()
private val ShrinkExit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)) + fadeOut()
private val SegmentSpring = spring<Dp>(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow)
private val SwitchSpring = spring<Dp>(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium)
private val SheetEnterSpec = tween<Float>(durationMillis = 140, easing = FastOutSlowInEasing)
private val SpinnerSpec = infiniteRepeatable<Float>(tween(900, easing = LinearEasing))

/** Spring press-scale with a faint tint, used instead of a ripple. Respects [LocalMotionLevel]. */
@Composable
fun Modifier.pressScaleClickable(
    enabled: Boolean = true,
    role: Role = Role.Button,
    pressedScale: Float = 0.97f,
    onClickLabel: String? = null,
    shape: Shape = RectangleShape,
    onClick: () -> Unit,
): Modifier {
    val motion = LocalMotionLevel.current
    val needsClip = shape != RectangleShape
    if (motion == AnimationLevel.NONE) {
        val source = remember { MutableInteractionSource() }
        return this
            .then(if (needsClip) Modifier.clip(shape) else Modifier)
            .clickable(source, null, enabled, onClickLabel, role, onClick)
    }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scaleState = if (motion == AnimationLevel.COMPLETE) {
        animateFloatAsState(
            targetValue = if (pressed) pressedScale else 1f,
            animationSpec = IosMotion.PressSpring,
            label = "pressScale",
        )
    } else null
    val tintAlphaState = animateFloatAsState(
        targetValue = if (pressed) 0.08f else 0f,
        animationSpec = PressTintSpec,
        label = "pressTint",
    )
    val accent = Pink.colors.accent
    return this
        .graphicsLayer {
            if (scaleState != null) {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            if (needsClip) {
                this.shape = shape
                clip = true
            }
        }
        .drawWithContent {
            drawContent()
            val alpha = tintAlphaState.value
            if (alpha > 0.001f) drawRect(accent.copy(alpha = alpha))
        }
        .clickable(source, null, enabled, onClickLabel, role, onClick)
}

@Composable
fun Hairline(modifier: Modifier = Modifier, startInset: Dp = 0.dp) {
    Box(modifier.fillMaxWidth().padding(start = startInset).height(0.5.dp).background(Pink.colors.hairline))
}

@Composable
fun Pill(text: String, tone: Tone, modifier: Modifier = Modifier) {
    PinkText(
        text,
        modifier.clip(CircleShape).background(tone.fill).padding(horizontal = 9.dp, vertical = 3.dp),
        PillTextStyle,
        tone.ink,
        maxLines = 1,
    )
}

@Composable
fun IconBadge(@DrawableRes icon: Int, tone: Tone, modifier: Modifier = Modifier, size: Dp = 30.dp) {
    Box(
        modifier.size(size).clip(RoundedCornerShape(size * 0.3f)).background(tone.fill),
        contentAlignment = Alignment.Center,
    ) { PinkIcon(icon, null, tint = tone.ink, size = size * 0.62f) }
}

class GroupScope {
    internal val rows = mutableListOf<Pair<Dp, @Composable () -> Unit>>()

    /** [dividerInset] is where the hairline above this row starts. Use 58.dp for rows with an icon. */
    fun row(dividerInset: Dp = 16.dp, content: @Composable () -> Unit) {
        rows.add(dividerInset to content)
    }
}

/** One rounded white group of rows with indented hairlines, as in iOS Settings. */
@Composable
fun InsetGroupedSection(
    modifier: Modifier = Modifier,
    header: String? = null,
    content: GroupScope.() -> Unit,
) {
    val rows = GroupScope().apply(content).rows
    if (rows.isEmpty()) return
    Column(modifier.fillMaxWidth()) {
        if (header != null) PinkText(
            header.uppercase(),
            Modifier.padding(start = 16.dp, bottom = 6.dp),
            PinkType.caption,
            Pink.colors.textSecondary,
        )
        val groupColors = Pink.colors
        Column(
            Modifier.fillMaxWidth().clip(GroupShape).background(groupColors.surface)
                .then(if (groupColors.isDark) Modifier.border(0.5.dp, groupColors.hairline, GroupShape) else Modifier),
        ) {
            rows.forEachIndexed { index, (inset, row) ->
                if (index > 0) Hairline(startInset = inset)
                row()
            }
        }
    }
}

/** Expandable iOS/Miuix grouped card for optional form sections (collapsed by default). */
@Composable
fun CollapsibleGroupedSection(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier,
    badgeText: String? = null,
    badgeTone: Tone? = null,
    hasError: Boolean = false,
    content: GroupScope.() -> Unit,
) {
    val rows = GroupScope().apply(content).rows
    if (rows.isEmpty()) return
    val colors = Pink.colors
    val motion = LocalMotionLevel.current
    val errTone = colors.fieldError
    val targetAngle = if (expanded) 90f else 0f
    val chevronAngleState: State<Float>? = when (motion) {
        AnimationLevel.NONE -> null
        AnimationLevel.MINIMAL -> animateFloatAsState(targetAngle, IosMotion.MinimalFloat, label = "sectionChevron")
        AnimationLevel.COMPLETE -> animateFloatAsState(targetAngle, ChevronSpring, label = "sectionChevron")
    }
    val borderMod = when {
        hasError -> Modifier.border(1.5.dp, errTone.ink, GroupShape)
        colors.isDark -> Modifier.border(0.5.dp, colors.hairline, GroupShape)
        else -> Modifier
    }

    Column(
        modifier.fillMaxWidth().clip(GroupShape).background(colors.surface).then(borderMod),
    ) {
        Row(
            Modifier.fillMaxWidth()
                .pressScaleClickable(
                    pressedScale = 0.99f,
                    onClickLabel = stringResource(R.string.cd_toggle_section),
                    onClick = onToggle,
                )
                .heightIn(min = 54.dp)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PinkText(
                text = title,
                modifier = Modifier.weight(1f),
                style = PinkType.headline,
                color = if (hasError) errTone.ink else colors.textPrimary,
                maxLines = 2,
            )
            if (badgeText != null) {
                Pill(badgeText, badgeTone ?: Tone(colors.textSecondary, colors.muted))
            }
            PinkIcon(
                icon = R.drawable.ic_chevron_right,
                contentDescription = null,
                modifier = Modifier.graphicsLayer { rotationZ = chevronAngleState?.value ?: targetAngle },
                tint = if (hasError) errTone.ink else colors.textTertiary,
                size = 16.dp,
            )
        }
        if (motion == AnimationLevel.NONE) {
            if (expanded) {
                Column(Modifier.fillMaxWidth()) {
                    Hairline()
                    rows.forEachIndexed { index, (inset, row) ->
                        if (index > 0) Hairline(startInset = inset)
                        row()
                    }
                }
            }
        } else {
            AnimatedVisibility(
                visible = expanded,
                enter = if (motion == AnimationLevel.COMPLETE) ExpandEnter else fadeIn(IosMotion.MinimalFloat),
                exit = if (motion == AnimationLevel.COMPLETE) ShrinkExit else fadeOut(IosMotion.MinimalFloat),
            ) {
                Column(Modifier.fillMaxWidth()) {
                    Hairline()
                    rows.forEachIndexed { index, (inset, row) ->
                        if (index > 0) Hairline(startInset = inset)
                        row()
                    }
                }
            }
        }
    }
}

@Composable
fun GroupedRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    @DrawableRes icon: Int? = null,
    iconTone: Tone = Tone(Pink.colors.accentDeep, Pink.colors.accentSoft),
    value: String? = null,
    trailing: (@Composable () -> Unit)? = null,
    showChevron: Boolean? = null,
    onClick: (() -> Unit)? = null,
) {
    val click = if (onClick != null) Modifier.pressScaleClickable(pressedScale = 0.985f, onClick = onClick) else Modifier
    Row(
        modifier.fillMaxWidth().then(click).heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (icon != null) IconBadge(icon, iconTone)
        Column(Modifier.weight(1f)) {
            PinkText(title)
            if (subtitle != null) PinkText(
                subtitle, style = FootnoteTnumStyle,
                color = Pink.colors.textSecondary,
            )
        }
        if (value != null) PinkText(
            value, Modifier.widthIn(max = 200.dp), PinkType.stat, Pink.colors.textSecondary,
            textAlign = TextAlign.End,
        )
        trailing?.invoke()
        if (showChevron ?: (onClick != null)) {
            PinkIcon(R.drawable.ic_chevron_right, null, tint = Pink.colors.textTertiary, size = 16.dp)
        }
    }
}

@Composable
fun CupertinoSearchBar(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
) {
    val colors = Pink.colors
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = true,
        textStyle = PinkType.body.copy(color = colors.textPrimary),
        cursorBrush = SolidColor(colors.accent),
        decorationBox = { field ->
            Row(
                Modifier.clip(SearchBarShape).background(colors.muted)
                    .heightIn(min = 46.dp).padding(start = 12.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PinkIcon(R.drawable.ic_search, null, tint = colors.textSecondary, size = 18.dp)
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) PinkText(placeholder, color = colors.textSecondary, maxLines = 1)
                    field()
                }
                if (value.isNotEmpty()) {
                    val clear = stringResource(R.string.cd_clear_search)
                    Box(
                        Modifier.size(34.dp).pressScaleClickable(onClickLabel = clear, shape = CircleShape) {
                            onValueChange("")
                        },
                        contentAlignment = Alignment.Center,
                    ) { PinkIcon(R.drawable.ic_clear, clear, tint = colors.textSecondary, size = 20.dp) }
                }
            }
        },
    )
}

@Composable
fun CupertinoSegmentedControl(
    options: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (options.isEmpty()) return
    val colors = Pink.colors
    BoxWithConstraints(
        modifier.fillMaxWidth().height(44.dp).clip(SegShape)
            .background(colors.track)
            .then(if (colors.isDark) Modifier.border(0.5.dp, colors.hairline, SegShape) else Modifier)
            .padding(3.dp),
    ) {
        val width = maxWidth / options.size
        val motion = LocalMotionLevel.current
        val targetOffset = width * selected.coerceIn(0, options.lastIndex)
        val thumbOffsetState: State<Dp>? = when (motion) {
            AnimationLevel.NONE -> null
            AnimationLevel.MINIMAL -> animateDpAsState(targetOffset, IosMotion.MinimalDp, label = "segment")
            AnimationLevel.COMPLETE -> animateDpAsState(targetOffset, IosMotion.FluidDp, label = "segment")
        }
        Box(
            Modifier.offset { IntOffset((thumbOffsetState?.value ?: targetOffset).roundToPx(), 0) }
                .width(width).fillMaxHeight()
                .shadow(2.dp, SegThumbShape).clip(SegThumbShape)
                .background(if (colors.isDark) colors.pressed else colors.surface),
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { index, label ->
                Box(
                    Modifier.weight(1f).fillMaxHeight().selectable(
                        selected = index == selected,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        role = Role.Tab,
                        onClick = { onSelect(index) },
                    ),
                    contentAlignment = Alignment.Center,
                ) {
                    PinkText(
                        label, Modifier.padding(horizontal = 4.dp), PinkType.footnote,
                        if (index == selected) colors.accentDeep else colors.textSecondary,
                        maxLines = 2, textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

@Composable
fun CupertinoSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
) {
    val colors = Pink.colors
    val motion = LocalMotionLevel.current
    val targetTrack = if (checked) colors.accent else colors.switchOff
    val targetThumb = if (checked) 23.dp else 3.dp
    val trackColorState: State<Color>? = when (motion) {
        AnimationLevel.NONE -> null
        AnimationLevel.MINIMAL -> animateColorAsState(targetTrack, IosMotion.MinimalColor, label = "switchTrack")
        AnimationLevel.COMPLETE -> animateColorAsState(targetTrack, label = "switchTrack")
    }
    val thumbOffsetState: State<Dp>? = when (motion) {
        AnimationLevel.NONE -> null
        AnimationLevel.MINIMAL -> animateDpAsState(targetThumb, IosMotion.MinimalDp, label = "switchThumb")
        AnimationLevel.COMPLETE -> animateDpAsState(targetThumb, IosMotion.SwitchSpring, label = "switchThumb")
    }
    Box(
        modifier.graphicsLayer { alpha = if (enabled) 1f else 0.5f }
            .toggleable(
                value = checked,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                enabled = enabled,
                role = Role.Switch,
                onValueChange = onCheckedChange,
            )
            .size(width = 50.dp, height = 30.dp).clip(CircleShape)
            .drawBehind { drawRect(trackColorState?.value ?: targetTrack) },
    ) {
        Box(
            Modifier.offset { IntOffset((thumbOffsetState?.value ?: targetThumb).roundToPx(), 3.dp.roundToPx()) }.size(24.dp)
                .shadow(3.dp, CircleShape).background(Color.White, CircleShape),
        )
    }
}

enum class ButtonKind { PRIMARY, SOFT, DESTRUCTIVE }

@Composable
fun CupertinoButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: ButtonKind = ButtonKind.PRIMARY,
    enabled: Boolean = true,
    @DrawableRes icon: Int? = null,
) {
    val colors = Pink.colors
    val tone = when (kind) {
        ButtonKind.PRIMARY -> Tone(colors.onAccent, colors.accent)
        ButtonKind.SOFT -> Tone(colors.accentDeep, colors.accentSoft)
        ButtonKind.DESTRUCTIVE -> colors.highRisk
    }
    Row(
        modifier.graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .pressScaleClickable(enabled = enabled, shape = BtnShape, onClick = onClick)
            .background(tone.fill)
            .then(if (colors.isDark && kind == ButtonKind.SOFT) Modifier.border(0.5.dp, colors.hairline, BtnShape) else Modifier)
            .heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) PinkIcon(icon, null, tint = tone.ink, size = 18.dp)
        PinkText(text, style = PinkType.headline, color = tone.ink, textAlign = TextAlign.Center)
    }
}

private val PasswordDefaultKeyboard = KeyboardOptions(keyboardType = KeyboardType.Password)

/**
 * [inline] puts the label left and the value right, for rows inside an InsetGroupedSection.
 * Any field using [PasswordVisualTransformation] automatically gets a trailing eye icon
 * to toggle visibility without keeping plaintext across screen/lock resets.
 */
@Composable
fun CupertinoTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    inline: Boolean = false,
    placeholder: String = "",
    enabled: Boolean = true,
    singleLine: Boolean = true,
    error: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    visualTransformation: VisualTransformation = VisualTransformation.None,
) {
    val colors = Pink.colors
    val source = remember { MutableInteractionSource() }
    val focused by source.collectIsFocusedAsState()
    val errTone = colors.fieldError
    val hasError = error != null
    val isPasswordField = visualTransformation is PasswordVisualTransformation
    var passwordVisible by remember(isPasswordField) { mutableStateOf(false) }
    val effectiveTransformation = if (isPasswordField && passwordVisible) {
        VisualTransformation.None
    } else {
        visualTransformation
    }
    val effectiveKeyboard = if (isPasswordField && keyboardOptions == KeyboardOptions.Default) {
        PasswordDefaultKeyboard
    } else {
        keyboardOptions
    }
    val toggleContentDesc = if (isPasswordField) {
        stringResource(if (passwordVisible) R.string.cd_hide_password else R.string.cd_show_password)
    } else null

    val motion = LocalMotionLevel.current
    val targetRing = when {
        hasError -> errTone.ink
        focused -> colors.accent
        else -> Color.Transparent
    }
    val targetRowFill = if (hasError) errTone.fill else Color.Transparent
    val ringState: State<Color>? = if (motion == AnimationLevel.NONE) null else animateColorAsState(
        targetRing,
        animationSpec = IosMotion.MinimalColor,
        label = "focusRing",
    )
    val rowFillState: State<Color>? = if (motion == AnimationLevel.NONE) null else animateColorAsState(
        targetRowFill,
        animationSpec = IosMotion.MinimalColor,
        label = "errorFill",
    )
    val align = if (inline) TextAlign.End else TextAlign.Start
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        enabled = enabled,
        singleLine = singleLine,
        textStyle = PinkType.body.copy(
            color = if (hasError) errTone.ink else colors.textPrimary,
            textAlign = align,
            fontFeatureSettings = "tnum",
        ),
        keyboardOptions = effectiveKeyboard,
        visualTransformation = effectiveTransformation,
        interactionSource = source,
        cursorBrush = SolidColor(if (hasError) errTone.ink else colors.accent),
        decorationBox = { field ->
            val input: @Composable (Modifier) -> Unit = { boxModifier ->
                Box(boxModifier, contentAlignment = if (inline) Alignment.CenterEnd else Alignment.CenterStart) {
                    if (value.isEmpty() && placeholder.isNotEmpty()) {
                        PinkText(
                            placeholder,
                            color = if (hasError) errTone.ink.copy(alpha = 0.7f) else colors.textTertiary,
                            maxLines = 1,
                        )
                    }
                    field()
                }
            }
            val eyeToggle: @Composable () -> Unit = {
                Box(
                    Modifier.size(34.dp)
                        .pressScaleClickable(
                            enabled = enabled,
                            shape = CircleShape,
                            onClickLabel = toggleContentDesc,
                            onClick = { passwordVisible = !passwordVisible },
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    PinkIcon(
                        icon = if (passwordVisible) R.drawable.ic_eye_off else R.drawable.ic_eye,
                        contentDescription = toggleContentDesc,
                        tint = when {
                            !enabled -> colors.textTertiary
                            passwordVisible -> colors.accentDeep
                            else -> colors.textSecondary
                        },
                        size = 20.dp,
                    )
                }
            }
            Column {
                if (inline) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                            .clip(InlineFieldShape)
                            .drawWithContent {
                                val bg = rowFillState?.value ?: targetRowFill
                                if (bg.alpha > 0.001f) drawRect(bg)
                                drawContent()
                                val borderCol = ringState?.value ?: targetRing
                                if (borderCol.alpha > 0.001f) {
                                    val strokePx = 1.5.dp.toPx()
                                    val inset = strokePx / 2f
                                    val radius = 12.dp.toPx()
                                    drawRoundRect(
                                        color = borderCol,
                                        topLeft = Offset(inset, inset),
                                        size = androidx.compose.ui.geometry.Size(
                                            (size.width - strokePx).coerceAtLeast(0f),
                                            (size.height - strokePx).coerceAtLeast(0f),
                                        ),
                                        cornerRadius = CornerRadius(radius, radius),
                                        style = Stroke(width = strokePx),
                                    )
                                }
                            }
                            .heightIn(min = 44.dp).padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PinkText(
                            label,
                            Modifier.widthIn(max = 180.dp),
                            color = if (hasError) errTone.ink else colors.textPrimary,
                        )
                        input(Modifier.weight(1f))
                        if (isPasswordField) eyeToggle()
                    }
                } else {
                    PinkText(
                        label,
                        Modifier.padding(start = 4.dp, bottom = 4.dp),
                        PinkType.footnote,
                        if (hasError) errTone.ink else colors.textSecondary,
                    )
                    val boxFill = if (hasError) errTone.fill else colors.field
                    Row(
                        Modifier.fillMaxWidth().clip(BoxFieldShape)
                            .background(boxFill)
                            .drawWithContent {
                                drawContent()
                                val borderCol = ringState?.value ?: targetRing
                                if (borderCol.alpha > 0.001f) {
                                    val strokePx = 1.5.dp.toPx()
                                    val inset = strokePx / 2f
                                    val radius = 14.dp.toPx()
                                    drawRoundRect(
                                        color = borderCol,
                                        topLeft = Offset(inset, inset),
                                        size = androidx.compose.ui.geometry.Size(
                                            (size.width - strokePx).coerceAtLeast(0f),
                                            (size.height - strokePx).coerceAtLeast(0f),
                                        ),
                                        cornerRadius = CornerRadius(radius, radius),
                                        style = Stroke(width = strokePx),
                                    )
                                }
                            }
                            .heightIn(min = 48.dp)
                            .padding(
                                start = 14.dp,
                                end = if (isPasswordField) 8.dp else 14.dp,
                                top = if (isPasswordField) 6.dp else 12.dp,
                                bottom = if (isPasswordField) 6.dp else 12.dp,
                            ),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        input(Modifier.weight(1f))
                        if (isPasswordField) eyeToggle()
                    }
                }
                if (error != null) PinkText(
                    error, Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                    PinkType.footnote, errTone.ink,
                )
            }
        },
    )
}

/** Bottom sheet for pickers and confirmations. Dismisses immediately with zero exit-spring lag. */
@Composable
fun CupertinoSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    if (!visible) return
    val colors = Pink.colors
    val motion = LocalMotionLevel.current
    val blurEnabled = LocalBlurEnabled.current
    val enterProgress = remember(motion) { Animatable(if (motion == AnimationLevel.NONE) 1f else 0f) }
    if (motion != AnimationLevel.NONE) {
        LaunchedEffect(motion) {
            enterProgress.animateTo(
                1f,
                if (motion == AnimationLevel.COMPLETE) IosMotion.SheetSpring else IosMotion.MinimalFloat,
            )
        }
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        DialogBackdropBlurEffect(radiusDp = 22.dp)
        val scrimFactor = if (blurEnabled) 0.72f else 1f
        val sheetBg = if (blurEnabled) {
            colors.surface.copy(alpha = if (colors.isDark) 0.91f else 0.93f)
        } else colors.surface
        Box(
            Modifier.fillMaxSize()
                .drawBehind { drawRect(colors.scrim.copy(alpha = colors.scrim.alpha * scrimFactor * enterProgress.value)) }
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        ) {
            Column(
                Modifier.align(Alignment.BottomCenter)
                    .graphicsLayer {
                        val p = enterProgress.value
                        if (motion == AnimationLevel.COMPLETE) {
                            translationY = (1f - p) * 84.dp.toPx()
                            val s = 0.985f + 0.015f * p
                            scaleX = s
                            scaleY = s
                            alpha = p.coerceIn(0f, 1f)
                        } else if (motion == AnimationLevel.MINIMAL) {
                            translationY = (1f - p) * 24.dp.toPx()
                            alpha = p.coerceIn(0f, 1f)
                        }
                    }
                    .statusBarsPadding().widthIn(max = 640.dp).fillMaxWidth()
                    .clip(SheetShape)
                    .background(sheetBg)
                    .then(
                        if (colors.isDark || blurEnabled) {
                            Modifier.border(0.75.dp, colors.hairline.copy(alpha = if (blurEnabled) 0.85f else 1f), SheetShape)
                        } else Modifier,
                    )
                    .pointerInput(Unit) { detectTapGestures { } }
                    .navigationBarsPadding().imePadding()
                    .padding(start = 20.dp, end = 20.dp, bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    Modifier.padding(top = 8.dp).align(Alignment.CenterHorizontally)
                        .size(width = 36.dp, height = 5.dp).clip(CircleShape).background(colors.switchOff),
                )
                if (title != null) PinkText(
                    title, Modifier.fillMaxWidth(), PinkType.title, textAlign = TextAlign.Center,
                )
                content()
            }
        }
    }
}

/**
 * Compact 52 dp bar. Put [CupertinoLargeTitle] as the first item of the scrolling content and pass
 * collapsed = true once that item has scrolled away.
 */
@Composable
fun CupertinoTopBar(
    title: String,
    collapsed: Boolean,
    modifier: Modifier = Modifier,
    leading: @Composable () -> Unit = {},
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val colors = Pink.colors
    val motion = LocalMotionLevel.current
    val blurEnabled = LocalBlurEnabled.current
    val barAlpha = when {
        !blurEnabled -> 0.98f
        colors.isDark -> 0.80f
        else -> 0.84f
    }
    val targetFill = if (collapsed) colors.surface.copy(alpha = barAlpha) else colors.canvas.copy(alpha = 0f)
    val targetTitleAlpha = if (collapsed) 1f else 0f
    val barFillState: State<Color>? = if (motion == AnimationLevel.NONE) null else animateColorAsState(
        targetFill, IosMotion.MinimalColor, label = "barFill",
    )
    val titleAlphaState: State<Float>? = if (motion == AnimationLevel.NONE) null else animateFloatAsState(
        targetTitleAlpha, IosMotion.MinimalFloat, label = "barTitle",
    )
    Column(modifier.fillMaxWidth().drawBehind { drawRect(barFillState?.value ?: targetFill) }.statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 12.dp)) {
            Box(Modifier.align(Alignment.CenterStart)) { leading() }
            PinkText(
                title,
                Modifier.align(Alignment.Center).padding(horizontal = 96.dp)
                    .graphicsLayer { alpha = titleAlphaState?.value ?: targetTitleAlpha },
                PinkType.headline,
                maxLines = 1,
            )
            Row(
                Modifier.align(Alignment.CenterEnd),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                content = trailing,
            )
        }
        if (collapsed) Hairline()
    }
}

@Composable
fun CupertinoLargeTitle(title: String, modifier: Modifier = Modifier) {
    PinkText(title, modifier.padding(horizontal = 4.dp), PinkType.largeTitle)
}

/** Round white button for top bars. */
@Composable
fun CircleIconButton(
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Pink.colors
    val blurEnabled = LocalBlurEnabled.current
    val bg = if (blurEnabled) c.surface.copy(alpha = if (c.isDark) 0.84f else 0.88f) else c.surface
    Box(
        modifier.size(44.dp).pressScaleClickable(shape = CircleShape, onClick = onClick)
            .background(bg)
            .then(
                if (c.isDark || blurEnabled) Modifier.border(0.6.dp, c.hairline.copy(alpha = 0.8f), CircleShape)
                else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) { PinkIcon(icon, contentDescription, tint = c.accentDeep) }
}

/**
 * Settings gear button with Apple iOS-style tactile rotation + pop on tap before opening Settings.
 * - COMPLETE: 120-degree fluid spring rotation + subtle pop (~90ms cue) as Settings slides in.
 * - MINIMAL: Crisp 45-degree micro-turn then opens immediately.
 * - NONE: Zero rotation, instant open.
 */
@Composable
fun AnimatedSettingsIconButton(
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Pink.colors
    val motion = LocalMotionLevel.current
    if (motion == AnimationLevel.NONE) {
        CircleIconButton(R.drawable.ic_settings, contentDescription, onClick, modifier)
        return
    }
    val scope = rememberCoroutineScope()
    val rotation = remember { Animatable(0f) }
    val popScale = remember { Animatable(1f) }
    var opening by remember { mutableStateOf(false) }

    Box(
        modifier.size(44.dp)
            .pressScaleClickable(
                enabled = !opening,
                shape = CircleShape,
                onClickLabel = contentDescription,
            ) {
                if (opening) return@pressScaleClickable
                opening = true
                scope.launch {
                    if (motion == AnimationLevel.COMPLETE) {
                        val spinJob = launch {
                            rotation.animateTo(rotation.value + 120f, IosMotion.GearSpinSpring)
                        }
                        val scaleJob = launch {
                            popScale.animateTo(0.88f, tween(45))
                            popScale.animateTo(1.06f, IosMotion.PressSpring)
                            popScale.animateTo(1f, IosMotion.PressSpring)
                        }
                        delay(85L)
                        onClick()
                        spinJob.join()
                        scaleJob.join()
                    } else {
                        rotation.animateTo(rotation.value + 45f, tween(65, easing = FastOutSlowInEasing))
                        onClick()
                    }
                    opening = false
                }
            }
            .background(if (LocalBlurEnabled.current) c.surface.copy(alpha = if (c.isDark) 0.84f else 0.88f) else c.surface)
            .then(
                if (c.isDark || LocalBlurEnabled.current) Modifier.border(0.6.dp, c.hairline.copy(alpha = 0.8f), CircleShape)
                else Modifier,
            ),
        contentAlignment = Alignment.Center,
    ) {
        PinkIcon(
            icon = R.drawable.ic_settings,
            contentDescription = contentDescription,
            tint = c.accentDeep,
            modifier = Modifier.graphicsLayer {
                rotationZ = rotation.value
                scaleX = popScale.value
                scaleY = popScale.value
            },
        )
    }
}

@Composable
fun CupertinoSpinner(modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val motion = LocalMotionLevel.current
    val color = Pink.colors.accent
    val stepInt = if (motion == AnimationLevel.NONE) {
        0
    } else {
        rememberInfiniteTransition(label = "spinner").animateFloat(
            0f, 8f, SpinnerSpec, label = "spinnerStep",
        ).value.toInt()
    }
    Canvas(modifier.size(size)) {
        val radius = this.size.minDimension / 2
        repeat(8) { i ->
            rotate(i * 45f) {
                drawLine(
                    color.copy(alpha = 0.2f + 0.1f * ((i - stepInt + 8) % 8)),
                    Offset(center.x, center.y - radius * 0.9f),
                    Offset(center.x, center.y - radius * 0.45f),
                    strokeWidth = radius * 0.17f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
