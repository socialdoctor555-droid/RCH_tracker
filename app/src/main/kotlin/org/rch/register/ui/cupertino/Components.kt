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
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsFocusedAsState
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.invalidateDraw
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Job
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

private data class PressTintElement(
    val interactionSource: MutableInteractionSource,
    val accentColor: Color,
) : ModifierNodeElement<PressTintNode>() {
    override fun create(): PressTintNode = PressTintNode(interactionSource, accentColor)
    override fun update(node: PressTintNode) = node.update(interactionSource, accentColor)
}

private class PressTintNode(
    private var interactionSource: MutableInteractionSource,
    private var accentColor: Color,
) : Modifier.Node(), DrawModifierNode {
    private var pressed = false
    private var collectJob: Job? = null

    fun update(source: MutableInteractionSource, accent: Color) {
        val sourceChanged = source !== interactionSource
        interactionSource = source
        accentColor = accent
        if (sourceChanged && isAttached) {
            restartCollection()
        } else {
            invalidateDraw()
        }
    }

    override fun onAttach() {
        restartCollection()
    }

    override fun onDetach() {
        collectJob?.cancel()
        collectJob = null
        pressed = false
    }

    private fun restartCollection() {
        collectJob?.cancel()
        pressed = false
        collectJob = coroutineScope.launch {
            interactionSource.interactions.collect { interaction ->
                when (interaction) {
                    is PressInteraction.Press -> {
                        pressed = true
                        invalidateDraw()
                    }
                    is PressInteraction.Release,
                    is PressInteraction.Cancel -> {
                        pressed = false
                        invalidateDraw()
                    }
                }
            }
        }
    }

    override fun ContentDrawScope.draw() {
        drawContent()
        if (pressed) {
            drawRect(accentColor.copy(alpha = 0.08f))
        }
    }
}

/** Lightweight press tint via Modifier.Node without per-row composition animators or forced offscreen clips. */
@Composable
fun Modifier.pressScaleClickable(
    enabled: Boolean = true,
    role: Role = Role.Button,
    pressedScale: Float = 0.97f,
    onClickLabel: String? = null,
    shape: Shape = RectangleShape,
    onClick: () -> Unit,
): Modifier {
    val source = remember { MutableInteractionSource() }
    val accent = Pink.colors.accent
    return this
        .then(PressTintElement(source, accent))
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
        PinkType.caption.copy(fontFeatureSettings = "tnum"),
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
        val groupShape = RoundedCornerShape(22.dp)
        Column(
            Modifier.fillMaxWidth().clip(groupShape).background(groupColors.surface)
                .then(if (groupColors.isDark) Modifier.border(0.5.dp, groupColors.hairline, groupShape) else Modifier),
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
    val errTone = colors.fieldError
    val shape = RoundedCornerShape(22.dp)
    val chevronAngle by animateFloatAsState(
        targetValue = if (expanded) 90f else 0f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
        label = "sectionChevron",
    )
    val borderMod = when {
        hasError -> Modifier.border(1.5.dp, errTone.ink, shape)
        colors.isDark -> Modifier.border(0.5.dp, colors.hairline, shape)
        else -> Modifier
    }

    Column(
        modifier.fillMaxWidth().clip(shape).background(colors.surface).then(borderMod),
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
                modifier = Modifier.graphicsLayer { rotationZ = chevronAngle },
                tint = if (hasError) errTone.ink else colors.textTertiary,
                size = 16.dp,
            )
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically(spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)) + fadeIn(),
            exit = shrinkVertically(spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)) + fadeOut(),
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
                subtitle, style = PinkType.footnote.copy(fontFeatureSettings = "tnum"),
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
                Modifier.clip(RoundedCornerShape(14.dp)).background(colors.muted)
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
    val segShape = RoundedCornerShape(12.dp)
    BoxWithConstraints(
        modifier.fillMaxWidth().height(44.dp).clip(segShape)
            .background(colors.track)
            .then(if (colors.isDark) Modifier.border(0.5.dp, colors.hairline, segShape) else Modifier)
            .padding(3.dp),
    ) {
        val width = maxWidth / options.size
        val offset by animateDpAsState(
            width * selected.coerceIn(0, options.lastIndex),
            spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow),
            label = "segment",
        )
        Box(
            Modifier.offset(x = offset).width(width).fillMaxHeight()
                .shadow(2.dp, RoundedCornerShape(9.dp)).clip(RoundedCornerShape(9.dp))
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
    val track by animateColorAsState(if (checked) colors.accent else colors.switchOff, label = "switchTrack")
    val thumb by animateDpAsState(
        if (checked) 23.dp else 3.dp,
        spring(dampingRatio = 0.75f, stiffness = Spring.StiffnessMedium),
        label = "switchThumb",
    )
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
            .size(width = 50.dp, height = 30.dp).clip(CircleShape).background(track),
    ) {
        Box(
            Modifier.offset(x = thumb, y = 3.dp).size(24.dp)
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
    val btnShape = RoundedCornerShape(16.dp)
    Row(
        modifier.graphicsLayer { alpha = if (enabled) 1f else 0.45f }
            .pressScaleClickable(enabled = enabled, shape = btnShape, onClick = onClick)
            .background(tone.fill)
            .then(if (colors.isDark && kind == ButtonKind.SOFT) Modifier.border(0.5.dp, colors.hairline, btnShape) else Modifier)
            .heightIn(min = 48.dp).padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
    ) {
        if (icon != null) PinkIcon(icon, null, tint = tone.ink, size = 18.dp)
        PinkText(text, style = PinkType.headline, color = tone.ink, textAlign = TextAlign.Center)
    }
}

/** [inline] puts the label left and the value right, for rows inside an InsetGroupedSection. */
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
    val ring by animateColorAsState(
        when {
            hasError -> errTone.ink
            focused -> colors.accent
            else -> Color.Transparent
        },
        label = "focusRing",
    )
    val rowFill by animateColorAsState(
        if (hasError) errTone.fill else Color.Transparent,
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
        keyboardOptions = keyboardOptions,
        visualTransformation = visualTransformation,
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
            Column {
                if (inline) {
                    val shape = RoundedCornerShape(12.dp)
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp)
                            .clip(shape).background(rowFill)
                            .border(1.5.dp, ring, shape)
                            .heightIn(min = 44.dp).padding(horizontal = 8.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        PinkText(
                            label,
                            Modifier.widthIn(max = 180.dp),
                            color = if (hasError) errTone.ink else colors.textPrimary,
                        )
                        input(Modifier.weight(1f))
                    }
                } else {
                    PinkText(
                        label,
                        Modifier.padding(start = 4.dp, bottom = 4.dp),
                        PinkType.footnote,
                        if (hasError) errTone.ink else colors.textSecondary,
                    )
                    Box(
                        Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp))
                            .background(if (hasError) errTone.fill else colors.field)
                            .border(1.5.dp, ring, RoundedCornerShape(14.dp))
                            .heightIn(min = 48.dp).padding(horizontal = 14.dp, vertical = 12.dp),
                        contentAlignment = Alignment.CenterStart,
                    ) { input(Modifier.fillMaxWidth()) }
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
    val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val enterProgress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        enterProgress.animateTo(1f, tween(durationMillis = 140, easing = FastOutSlowInEasing))
    }
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Box(
            Modifier.fillMaxSize()
                .background(colors.scrim.copy(alpha = colors.scrim.alpha * enterProgress.value))
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        ) {
            Column(
                Modifier.align(Alignment.BottomCenter)
                    .graphicsLayer {
                        translationY = (1f - enterProgress.value) * 96.dp.toPx()
                        alpha = enterProgress.value
                    }
                    .statusBarsPadding().widthIn(max = 640.dp).fillMaxWidth()
                    .clip(sheetShape)
                    .background(colors.surface)
                    .then(if (colors.isDark) Modifier.border(0.5.dp, colors.hairline, sheetShape) else Modifier)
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
    val fill by animateColorAsState(
        if (collapsed) colors.surface.copy(alpha = 0.94f) else colors.canvas.copy(alpha = 0f),
        label = "barFill",
    )
    val titleAlpha by animateFloatAsState(if (collapsed) 1f else 0f, label = "barTitle")
    Column(modifier.fillMaxWidth().background(fill).statusBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(52.dp).padding(horizontal = 12.dp)) {
            Box(Modifier.align(Alignment.CenterStart)) { leading() }
            PinkText(
                title,
                Modifier.align(Alignment.Center).padding(horizontal = 96.dp).graphicsLayer { alpha = titleAlpha },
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
    Box(
        modifier.size(44.dp).pressScaleClickable(shape = CircleShape, onClick = onClick)
            .background(c.surface)
            .then(if (c.isDark) Modifier.border(0.5.dp, c.hairline, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) { PinkIcon(icon, contentDescription, tint = c.accentDeep) }
}

@Composable
fun CupertinoSpinner(modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val step by rememberInfiniteTransition(label = "spinner").animateFloat(
        0f, 8f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "spinnerStep",
    )
    val color = Pink.colors.accent
    Canvas(modifier.size(size)) {
        val radius = this.size.minDimension / 2
        repeat(8) { i ->
            rotate(i * 45f) {
                drawLine(
                    color.copy(alpha = 0.2f + 0.1f * ((i - step.toInt() + 8) % 8)),
                    Offset(center.x, center.y - radius * 0.9f),
                    Offset(center.x, center.y - radius * 0.45f),
                    strokeWidth = radius * 0.17f,
                    cap = StrokeCap.Round,
                )
            }
        }
    }
}
