package org.rch.register.ui.cupertino

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import org.rch.register.R
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.Month
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle as JavaTextStyle
import java.util.Locale

private val PillDateFormatter: DateTimeFormatter
    get() = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault())

private val MonthYearFormatter: DateTimeFormatter
    get() = DateTimeFormatter.ofPattern("MMM yyyy", Locale.getDefault())

private val WeekDays = listOf(
    DayOfWeek.MONDAY,
    DayOfWeek.TUESDAY,
    DayOfWeek.WEDNESDAY,
    DayOfWeek.THURSDAY,
    DayOfWeek.FRIDAY,
    DayOfWeek.SATURDAY,
    DayOfWeek.SUNDAY,
)

fun LocalDate.displayDate(): String = format(PillDateFormatter)

/**
 * Classic iOS/Miuix grouped form row for selecting a [LocalDate].
 * Place inside [InsetGroupedSection]. Pass [helperText] on the LMP row to display
 * a live read-only EDD and POG preview chip directly beneath the row.
 */
@Composable
fun CupertinoDateFieldRow(
    label: String,
    value: LocalDate?,
    onValueChange: (LocalDate?) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = stringResource(R.string.cal_select_date),
    optional: Boolean = false,
    minDate: LocalDate? = null,
    maxDate: LocalDate? = null,
    defaultMonth: YearMonth? = null,
    startInMonthYearPicker: Boolean = false,
    helperText: String? = null,
    error: String? = null,
    enabled: Boolean = true,
) {
    val c = Pink.colors
    val errTone = c.fieldError
    val hasError = error != null
    var showPicker by remember { mutableStateOf(false) }
    val formatted = remember(value) { value?.displayDate() }
    val openLabel = stringResource(R.string.cal_open_picker)

    Column(modifier = modifier.fillMaxWidth()) {
        val highlightShape = RoundedCornerShape(12.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (hasError) {
                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            .clip(highlightShape)
                            .background(errTone.fill)
                            .border(1.5.dp, errTone.ink, highlightShape)
                    } else Modifier,
                )
                .pressScaleClickable(
                    enabled = enabled,
                    role = Role.Button,
                    pressedScale = 0.985f,
                    onClickLabel = openLabel,
                    onClick = { showPicker = true },
                )
                .padding(horizontal = if (hasError) 8.dp else 16.dp, vertical = if (hasError) 9.dp else 12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                PinkText(
                    text = label,
                    modifier = Modifier.weight(1f).padding(end = 12.dp),
                    style = PinkType.body,
                    color = when {
                        !enabled -> c.textTertiary
                        hasError -> errTone.ink
                        else -> c.textPrimary
                    },
                    maxLines = 2,
                )

                val pillBg = when {
                    hasError -> c.surface
                    formatted != null -> c.accentSoft
                    else -> c.field
                }
                val pillInk = when {
                    !enabled -> c.textTertiary
                    hasError -> errTone.ink
                    formatted != null -> c.accentDeep
                    else -> c.textTertiary
                }

                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(pillBg)
                        .then(if (hasError) Modifier.border(1.dp, errTone.ink.copy(alpha = 0.7f), RoundedCornerShape(12.dp)) else Modifier)
                        .padding(horizontal = 11.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    PinkIcon(R.drawable.ic_calendar, null, tint = pillInk, size = 15.dp)
                    PinkText(
                        text = formatted ?: placeholder,
                        style = PinkType.stat.copy(
                            fontWeight = if (formatted != null || hasError) FontWeight.SemiBold else FontWeight.Normal,
                        ),
                        color = pillInk,
                        maxLines = 1,
                    )
                }
            }

            if (!helperText.isNullOrBlank()) {
                Spacer(Modifier.height(8.dp))
                Pill(helperText, Tone(c.accentDeep, c.accentSoft))
            }
        }

        if (error != null) {
            PinkText(
                text = error,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                style = PinkType.footnote,
                color = errTone.ink,
            )
        }
    }

    if (showPicker) {
        CupertinoCalendarSheet(
            title = label,
            initialDate = value,
            optional = optional,
            minDate = minDate,
            maxDate = maxDate,
            defaultMonth = defaultMonth,
            startInMonthYearPicker = startInMonthYearPicker,
            onDismiss = { showPicker = false },
            onConfirm = { picked ->
                onValueChange(picked)
                showPicker = false
            },
        )
    }
}

/**
 * Adaptive Light Pink iOS/Miuix calendar picker built purely on androidx.compose.foundation:
 * - Compact phones (< 600.dp): rounded-top bottom sheet with centered grabber pill.
 * - Landscape tablets (>= 600.dp): centered floating card capped at 400.dp width.
 */
@Composable
fun CupertinoCalendarSheet(
    title: String,
    initialDate: LocalDate?,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate?) -> Unit,
    optional: Boolean = false,
    minDate: LocalDate? = null,
    maxDate: LocalDate? = null,
    defaultMonth: YearMonth? = null,
    startInMonthYearPicker: Boolean = false,
) {
    val c = Pink.colors
    val today = remember { LocalDate.now() }
    val minMonth = remember(minDate) { minDate?.let(YearMonth::from) }
    val maxMonth = remember(maxDate) { maxDate?.let(YearMonth::from) }
    val initialMonth = remember(initialDate, defaultMonth, minMonth, maxMonth, today) {
        (initialDate?.let(YearMonth::from) ?: defaultMonth ?: YearMonth.from(today))
            .coerceBetween(minMonth, maxMonth)
    }

    var selectedDate by remember(initialDate) { mutableStateOf(initialDate) }
    var displayedMonth by remember(initialMonth) { mutableStateOf(initialMonth) }
    var pickingMonthYear by remember(initialDate, startInMonthYearPicker) {
        mutableStateOf(initialDate == null && startInMonthYearPicker)
    }

    val canGoPrev = minMonth == null || displayedMonth.minusMonths(1) >= minMonth
    val canGoNext = maxMonth == null || displayedMonth.plusMonths(1) <= maxMonth
    val todayEnabled = today.isWithin(minDate, maxDate)

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
            securePolicy = SecureFlagPolicy.SecureOn,
        ),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(c.scrim)
                .pointerInput(Unit) { detectTapGestures { onDismiss() } },
        ) {
            val isTablet = maxWidth >= 600.dp
            val shape = if (isTablet) RoundedCornerShape(26.dp)
            else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

            val containerMod = if (isTablet) {
                Modifier
                    .align(Alignment.Center)
                    .padding(24.dp)
                    .widthIn(max = 400.dp)
                    .fillMaxWidth()
                    .shadow(18.dp, shape, ambientColor = c.scrim, spotColor = c.scrim)
                    .clip(shape)
                    .background(c.surface)
                    .border(0.5.dp, c.hairline, shape)
            } else {
                Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .clip(shape)
                    .background(c.surface)
                    .border(0.5.dp, c.hairline, shape)
                    .navigationBarsPadding()
            }

            Column(
                modifier = containerMod
                    .pointerInput(Unit) { detectTapGestures { } }
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 18.dp, vertical = 12.dp),
            ) {
                if (!isTablet) {
                    Box(
                        Modifier.align(Alignment.CenterHorizontally)
                            .padding(bottom = 10.dp)
                            .size(width = 36.dp, height = 5.dp)
                            .clip(CircleShape)
                            .background(c.switchOff),
                    )
                }

                // Field title + selected date preview
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    PinkText(
                        title, Modifier.weight(1f).padding(end = 8.dp),
                        PinkType.footnote.copy(fontWeight = FontWeight.SemiBold), c.textSecondary, maxLines = 1,
                    )
                    PinkText(
                        selectedDate?.displayDate() ?: stringResource(R.string.cal_select_date),
                        style = PinkType.footnote.copy(fontWeight = FontWeight.SemiBold, fontFeatureSettings = "tnum"),
                        color = if (selectedDate != null) c.accentDeep else c.textTertiary,
                        maxLines = 1,
                    )
                }

                Spacer(Modifier.height(10.dp))

                CalendarHeaderRow(
                    displayedMonth = displayedMonth,
                    isMonthYearOpen = pickingMonthYear,
                    canGoPrev = canGoPrev,
                    canGoNext = canGoNext,
                    onToggle = { pickingMonthYear = !pickingMonthYear },
                    onPrev = { if (canGoPrev) displayedMonth = displayedMonth.minusMonths(1) },
                    onNext = { if (canGoNext) displayedMonth = displayedMonth.plusMonths(1) },
                )

                Spacer(Modifier.height(10.dp))
                Hairline()
                Spacer(Modifier.height(10.dp))

                AnimatedContent(
                    targetState = pickingMonthYear,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "calMode",
                ) { showJump ->
                    if (showJump) {
                        MonthYearSwitcher(
                            displayedMonth = displayedMonth,
                            todayYear = today.year,
                            minMonth = minMonth,
                            maxMonth = maxMonth,
                            onSelectYear = { year ->
                                displayedMonth = YearMonth.of(year, displayedMonth.month)
                                    .coerceBetween(minMonth, maxMonth)
                            },
                            onSelectMonth = { month ->
                                displayedMonth = YearMonth.of(displayedMonth.year, month)
                                    .coerceBetween(minMonth, maxMonth)
                                pickingMonthYear = false
                            },
                        )
                    } else {
                        CalendarMonthGrid(
                            displayedMonth = displayedMonth,
                            selectedDate = selectedDate,
                            today = today,
                            minDate = minDate,
                            maxDate = maxDate,
                            canGoPrev = canGoPrev,
                            canGoNext = canGoNext,
                            onSelectDate = { selectedDate = it },
                            onSwipePrev = { if (canGoPrev) displayedMonth = displayedMonth.minusMonths(1) },
                            onSwipeNext = { if (canGoNext) displayedMonth = displayedMonth.plusMonths(1) },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                Hairline()
                Spacer(Modifier.height(12.dp))

                CalendarActionRow(
                    todayEnabled = todayEnabled,
                    showClear = optional,
                    clearEnabled = selectedDate != null,
                    doneEnabled = optional || selectedDate != null,
                    onToday = { if (todayEnabled) onConfirm(today) },
                    onClear = { onConfirm(null) },
                    onCancel = onDismiss,
                    onDone = { onConfirm(selectedDate) },
                )
            }
        }
    }
}

@Composable
private fun CalendarHeaderRow(
    displayedMonth: YearMonth,
    isMonthYearOpen: Boolean,
    canGoPrev: Boolean,
    canGoNext: Boolean,
    onToggle: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
) {
    val c = Pink.colors
    val label = remember(displayedMonth) { displayedMonth.format(MonthYearFormatter) }
    val caret = if (isMonthYearOpen) "▴" else "▾"

    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            Modifier.pressScaleClickable(
                shape = RoundedCornerShape(12.dp),
                onClickLabel = stringResource(R.string.cal_toggle_month_year),
                onClick = onToggle,
            ).background(c.accentSoft).padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PinkText(
                "$label $caret",
                style = PinkType.stat.copy(fontWeight = FontWeight.Bold),
                color = c.accentDeep,
                maxLines = 1,
            )
        }

        if (!isMonthYearOpen) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                CalendarStepButton(
                    icon = R.drawable.ic_back,
                    desc = stringResource(R.string.cal_prev_month),
                    enabled = canGoPrev,
                    onClick = onPrev,
                )
                CalendarStepButton(
                    icon = R.drawable.ic_chevron_right,
                    desc = stringResource(R.string.cal_next_month),
                    enabled = canGoNext,
                    onClick = onNext,
                )
            }
        }
    }
}

@Composable
private fun CalendarStepButton(icon: Int, desc: String, enabled: Boolean, onClick: () -> Unit) {
    val c = Pink.colors
    Box(
        Modifier.size(34.dp)
            .pressScaleClickable(enabled = enabled, shape = CircleShape, onClickLabel = desc, onClick = onClick)
            .background(if (enabled) c.muted else c.muted.copy(alpha = 0.4f)),
        contentAlignment = Alignment.Center,
    ) {
        PinkIcon(icon, desc, tint = if (enabled) c.accentDeep else c.textTertiary.copy(alpha = 0.4f), size = 16.dp)
    }
}

@Composable
private fun CalendarMonthGrid(
    displayedMonth: YearMonth,
    selectedDate: LocalDate?,
    today: LocalDate,
    minDate: LocalDate?,
    maxDate: LocalDate?,
    canGoPrev: Boolean,
    canGoNext: Boolean,
    onSelectDate: (LocalDate) -> Unit,
    onSwipePrev: () -> Unit,
    onSwipeNext: () -> Unit,
) {
    val c = Pink.colors
    val locale = remember { Locale.getDefault() }
    val weekdayLabels = remember(locale) {
        WeekDays.map { it.getDisplayName(JavaTextStyle.SHORT, locale) }
    }
    val leadingBlanks = remember(displayedMonth) { displayedMonth.atDay(1).dayOfWeek.value - 1 }
    val daysInMonth = remember(displayedMonth) { displayedMonth.lengthOfMonth() }
    val rows = remember(leadingBlanks, daysInMonth) { (leadingBlanks + daysInMonth + 6) / 7 }

    Column(
        Modifier.fillMaxWidth().pointerInput(displayedMonth, canGoPrev, canGoNext) {
            var drag = 0f
            detectHorizontalDragGestures(
                onDragStart = { drag = 0f },
                onDragCancel = { drag = 0f },
                onHorizontalDrag = { _, delta -> drag += delta },
                onDragEnd = {
                    when {
                        drag <= -64f && canGoNext -> onSwipeNext()
                        drag >= 64f && canGoPrev -> onSwipePrev()
                    }
                    drag = 0f
                },
            )
        },
    ) {
        Row(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            weekdayLabels.forEach { day ->
                PinkText(day, Modifier.weight(1f), PinkType.caption, c.textTertiary, textAlign = TextAlign.Center)
            }
        }
        for (row in 0 until rows) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                for (col in 0 until 7) {
                    val dayNum = row * 7 + col - leadingBlanks + 1
                    if (dayNum in 1..daysInMonth) {
                        val date = displayedMonth.atDay(dayNum)
                        CalendarDayCell(
                            dayNumber = dayNum,
                            selected = date == selectedDate,
                            isToday = date == today,
                            enabled = date.isWithin(minDate, maxDate),
                            modifier = Modifier.weight(1f),
                            onClick = { onSelectDate(date) },
                        )
                    } else {
                        Spacer(Modifier.weight(1f).height(42.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarDayCell(
    dayNumber: Int,
    selected: Boolean,
    isToday: Boolean,
    enabled: Boolean,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = Pink.colors
    Box(
        modifier.height(42.dp).pressScaleClickable(
            enabled = enabled, shape = CircleShape, pressedScale = 0.92f, onClick = onClick,
        ),
        contentAlignment = Alignment.Center,
    ) {
        val circle = when {
            selected -> Modifier.size(38.dp)
                .shadow(6.dp, CircleShape, ambientColor = c.accent, spotColor = c.accent)
                .clip(CircleShape).background(c.accent)
            isToday -> Modifier.size(38.dp)
                .clip(CircleShape).background(c.accentSoft.copy(alpha = 0.7f))
                .border(1.dp, c.accent.copy(alpha = 0.45f), CircleShape)
            else -> Modifier.size(38.dp)
        }
        Box(circle, contentAlignment = Alignment.Center) {
            PinkText(
                dayNumber.toString(),
                style = PinkType.subhead.copy(
                    fontFeatureSettings = "tnum",
                    fontWeight = if (selected || isToday) FontWeight.Bold else FontWeight.Medium,
                ),
                color = when {
                    selected -> c.onAccent
                    !enabled -> c.textTertiary.copy(alpha = 0.42f)
                    isToday -> c.accentDeep
                    else -> c.textPrimary
                },
                textAlign = TextAlign.Center,
            )
            if (isToday && !selected) {
                Box(
                    Modifier.align(Alignment.BottomCenter).padding(bottom = 3.dp)
                        .size(4.dp).clip(CircleShape).background(c.accentDeep),
                )
            }
        }
    }
}

@Composable
private fun MonthYearSwitcher(
    displayedMonth: YearMonth,
    todayYear: Int,
    minMonth: YearMonth?,
    maxMonth: YearMonth?,
    onSelectYear: (Int) -> Unit,
    onSelectMonth: (Month) -> Unit,
) {
    val c = Pink.colors
    val locale = remember { Locale.getDefault() }
    val years = remember(minMonth, maxMonth, todayYear) {
        ((minMonth?.year ?: (todayYear - 50))..(maxMonth?.year ?: (todayYear + 5))).toList()
    }
    val yearState = rememberLazyListState()
    LaunchedEffect(displayedMonth.year, years) {
        val idx = years.indexOf(displayedMonth.year)
        if (idx >= 0) yearState.scrollToItem((idx - 2).coerceAtLeast(0))
    }
    val months = remember { (1..12).map(Month::of) }

    Column(Modifier.fillMaxWidth()) {
        PinkText(stringResource(R.string.cal_year_label).uppercase(), style = PinkType.caption, color = c.textTertiary)
        Spacer(Modifier.height(6.dp))
        LazyRow(
            state = yearState,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(years, key = { it }) { year ->
                val active = year == displayedMonth.year
                Box(
                    Modifier.pressScaleClickable(shape = RoundedCornerShape(12.dp)) { onSelectYear(year) }
                        .background(if (active) c.accent else c.muted)
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    PinkText(
                        year.toString(),
                        style = PinkType.stat.copy(fontWeight = if (active) FontWeight.Bold else FontWeight.Medium),
                        color = if (active) c.onAccent else c.textPrimary,
                    )
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        PinkText(stringResource(R.string.cal_month_label).uppercase(), style = PinkType.caption, color = c.textTertiary)
        Spacer(Modifier.height(6.dp))
        for (row in 0 until 3) {
            Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (col in 0 until 4) {
                    val month = months[row * 4 + col]
                    val ym = YearMonth.of(displayedMonth.year, month)
                    val enabled = ym.isWithin(minMonth, maxMonth)
                    val selected = month == displayedMonth.month
                    Box(
                        Modifier.weight(1f).height(40.dp)
                            .pressScaleClickable(enabled = enabled, shape = RoundedCornerShape(12.dp)) {
                                onSelectMonth(month)
                            }
                            .background(if (selected) c.accentSoft else c.field)
                            .then(if (selected) Modifier.border(1.dp, c.accent, RoundedCornerShape(12.dp)) else Modifier),
                        contentAlignment = Alignment.Center,
                    ) {
                        PinkText(
                            month.getDisplayName(JavaTextStyle.SHORT, locale),
                            style = PinkType.footnote.copy(fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium),
                            color = when {
                                !enabled -> c.textTertiary.copy(alpha = 0.42f)
                                selected -> c.accentDeep
                                else -> c.textPrimary
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CalendarActionRow(
    todayEnabled: Boolean,
    showClear: Boolean,
    clearEnabled: Boolean,
    doneEnabled: Boolean,
    onToday: () -> Unit,
    onClear: () -> Unit,
    onCancel: () -> Unit,
    onDone: () -> Unit,
) {
    val c = Pink.colors
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (todayEnabled) {
                Box(
                    Modifier.pressScaleClickable(shape = CircleShape, onClick = onToday)
                        .background(c.accentSoft)
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    PinkText(
                        stringResource(R.string.cal_today),
                        style = PinkType.footnote.copy(fontWeight = FontWeight.SemiBold),
                        color = c.accentDeep,
                    )
                }
            }
            if (showClear) {
                Box(
                    Modifier.pressScaleClickable(enabled = clearEnabled, shape = CircleShape, onClick = onClear)
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                ) {
                    PinkText(
                        stringResource(R.string.cal_clear),
                        style = PinkType.footnote,
                        color = if (clearEnabled) c.textSecondary else c.textTertiary.copy(alpha = 0.45f),
                    )
                }
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.pressScaleClickable(shape = CircleShape, onClick = onCancel)
                    .padding(horizontal = 10.dp, vertical = 8.dp),
            ) {
                PinkText(stringResource(R.string.action_cancel), style = PinkType.footnote, color = c.textSecondary)
            }
            Box(
                Modifier.pressScaleClickable(enabled = doneEnabled, shape = CircleShape, onClick = onDone)
                    .background(if (doneEnabled) c.accent else c.muted)
                    .padding(horizontal = 18.dp, vertical = 9.dp),
            ) {
                PinkText(
                    stringResource(R.string.cal_done),
                    style = PinkType.footnote.copy(fontWeight = FontWeight.Bold),
                    color = if (doneEnabled) c.onAccent else c.textTertiary,
                )
            }
        }
    }
}

private fun LocalDate.isWithin(minDate: LocalDate?, maxDate: LocalDate?): Boolean {
    if (minDate != null && isBefore(minDate)) return false
    if (maxDate != null && isAfter(maxDate)) return false
    return true
}

private fun YearMonth.isWithin(minMonth: YearMonth?, maxMonth: YearMonth?): Boolean {
    if (minMonth != null && isBefore(minMonth)) return false
    if (maxMonth != null && isAfter(maxMonth)) return false
    return true
}

private fun YearMonth.coerceBetween(minMonth: YearMonth?, maxMonth: YearMonth?): YearMonth = when {
    minMonth != null && isBefore(minMonth) -> minMonth
    maxMonth != null && isAfter(maxMonth) -> maxMonth
    else -> this
}
