package org.rch.register.ui.main

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.snapping.rememberSnapFlingBehavior
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.abs
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.rch.register.R
import org.rch.register.ui.cupertino.*
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.ResolverStyle

val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("dd-MM-uuuu").withResolverStyle(ResolverStyle.STRICT)
fun LocalDate.show(): String = format(dateFormat)
fun pretty(value: Any) = value.toString().replace('_', ' ')
inline fun <reified T : Enum<T>> options() = enumValues<T>().map { it.name to pretty(it) }
val yesNo = listOf("true" to "Yes", "false" to "No")
private val ErrorRowShape = RoundedCornerShape(12.dp)
private val ErrorStatStyle = PinkType.stat.copy(fontWeight = FontWeight.SemiBold)

/** Field keys match entity property names. [errors] holds per-field dark-red validation highlights. */
@Stable
class Form(val values: SnapshotStateMap<String, String>) {
    var bad = false
    val errors: SnapshotStateMap<String, String> = mutableStateMapOf()
    val labels: MutableMap<String, String> = mutableMapOf()
    val badKeys: MutableSet<String> = mutableSetOf()

    fun beginValidation() {
        bad = false
        badKeys.clear()
        errors.clear()
    }

    fun markError(k: String, message: String) {
        if (k !in errors) errors[k] = message
    }

    fun clearError(k: String) {
        errors.remove(k)
    }

    fun errorFieldNames(): List<String> = errors.keys.map { labels[it] ?: it }.distinct()

    fun text(k: String) = values[k].orEmpty().trim()
    fun optional(k: String) = text(k).ifEmpty { null }
    private fun <T> parse(k: String, f: (String) -> T?): T? =
        optional(k)?.let { s ->
            f(s).also {
                if (it == null) {
                    bad = true
                    badKeys.add(k)
                }
            }
        }
    fun int(k: String) = parse(k) { s -> s.toIntOrNull()?.takeIf { it >= 0 } }
    fun num(k: String) = parse(k) { s -> s.toDoubleOrNull()?.takeIf { it >= 0 } }
    fun date(k: String) = parse(k) { runCatching { LocalDate.parse(it, dateFormat) }.getOrNull() }
    fun peekDate(k: String): LocalDate? = optional(k)?.let { runCatching { LocalDate.parse(it, dateFormat) }.getOrNull() }
    fun flag(k: String) = text(k) == "true"
    fun maybe(k: String) = optional(k)?.toBoolean()
    inline fun <reified T : Enum<T>> pick(k: String, default: T): T =
        enumValues<T>().firstOrNull { it.name == text(k) } ?: default

    @Composable
    fun Input(
        k: String,
        label: Int,
        type: KeyboardType = KeyboardType.Text,
        placeholder: String = "",
        transform: (String) -> String = { it },
    ) {
        val labelText = stringResource(label)
        labels[k] = labelText
        val kb = remember(type) { KeyboardOptions(keyboardType = type) }
        CupertinoTextField(
            value = values[k].orEmpty(),
            onValueChange = {
                values[k] = transform(it)
                errors.remove(k)
            },
            label = labelText,
            inline = true,
            placeholder = placeholder,
            error = errors[k],
            keyboardOptions = kb,
        )
    }

    @Composable
    fun Number(
        k: String,
        label: Int,
        type: KeyboardType = KeyboardType.Decimal,
        placeholder: String = "",
        transform: (String) -> String = { it },
    ) = Input(k, label, type, placeholder, transform)

    /**
     * iOS-style scrolling number wheel picker (e.g., Gravida 1..9, Para/Living/Abortions 0..9).
     */
    @OptIn(ExperimentalFoundationApi::class)
    @Composable
    fun WheelNumber(
        k: String,
        label: Int,
        range: IntRange,
        defaultValue: Int = range.first,
    ) {
        var open by remember { mutableStateOf(false) }
        val title = stringResource(label)
        labels[k] = title
        val currentVal = values[k]?.toIntOrNull()?.coerceIn(range.first, range.last) ?: defaultValue
        val err = errors[k]
        val colors = Pink.colors

        if (err != null) {
            val errTone = colors.fieldError
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .clip(ErrorRowShape)
                        .background(errTone.fill)
                        .border(1.5.dp, errTone.ink, ErrorRowShape)
                        .pressScaleClickable(pressedScale = 0.985f, shape = ErrorRowShape, onClick = { open = true })
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PinkText(title, Modifier.weight(1f), color = errTone.ink)
                    PinkText("$currentVal", style = ErrorStatStyle, color = errTone.ink)
                    PinkIcon(R.drawable.ic_chevron_right, null, tint = errTone.ink, size = 16.dp)
                }
                PinkText(
                    err,
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                    PinkType.footnote,
                    errTone.ink,
                )
            }
        } else {
            GroupedRow(
                title = title,
                value = "$currentVal",
                onClick = { open = true },
            )
        }

        if (open) {
            CupertinoNumberWheelSheet(
                title = title,
                range = range,
                initialValue = currentVal,
                onDismiss = { open = false },
                onConfirm = { picked ->
                    values[k] = picked.toString()
                    errors.remove(k)
                    open = false
                },
            )
        }
    }

    @Composable
    fun Date(
        k: String,
        label: Int,
        optional: Boolean = false,
        minDate: LocalDate? = null,
        maxDate: LocalDate? = null,
        defaultMonth: YearMonth? = null,
        startInMonthYearPicker: Boolean = false,
        helperText: String? = null,
    ) {
        val labelText = stringResource(label)
        labels[k] = labelText
        val raw = values[k]
        val parsedDate = remember(raw) { peekDate(k) }
        CupertinoDateFieldRow(
            label = labelText,
            value = parsedDate,
            onValueChange = { picked ->
                if (picked == null) values.remove(k) else values[k] = picked.show()
                errors.remove(k)
            },
            optional = optional,
            minDate = minDate,
            maxDate = maxDate,
            defaultMonth = defaultMonth,
            startInMonthYearPicker = startInMonthYearPicker,
            helperText = helperText,
            error = errors[k],
        )
    }

    @Composable
    fun Check(k: String, label: Int) {
        val labelText = stringResource(label)
        labels[k] = labelText
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PinkText(labelText, Modifier.weight(1f))
            CupertinoSwitch(flag(k), { values[k] = it.toString(); errors.remove(k) })
        }
    }

    @Composable
    fun Choice(k: String, label: Int, items: List<Pair<String, String>>, optional: Boolean = true) {
        var open by remember { mutableStateOf(false) }
        val title = stringResource(label)
        labels[k] = title
        val currentKey = text(k)
        val current = remember(currentKey, items) { items.firstOrNull { it.first == currentKey }?.second }
        val err = errors[k]
        val colors = Pink.colors
        val errTone = colors.fieldError

        if (err != null) {
            Column(Modifier.fillMaxWidth()) {
                Row(
                    Modifier.fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .clip(ErrorRowShape)
                        .background(errTone.fill)
                        .border(1.5.dp, errTone.ink, ErrorRowShape)
                        .pressScaleClickable(pressedScale = 0.985f, shape = ErrorRowShape, onClick = { open = true })
                        .heightIn(min = 48.dp)
                        .padding(horizontal = 8.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    PinkText(title, Modifier.weight(1f), color = errTone.ink)
                    PinkText(
                        current ?: stringResource(R.string.f_none_selected),
                        Modifier.widthIn(max = 200.dp),
                        ErrorStatStyle,
                        errTone.ink,
                        textAlign = TextAlign.End,
                    )
                    PinkIcon(R.drawable.ic_chevron_right, null, tint = errTone.ink, size = 16.dp)
                }
                PinkText(
                    err,
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 6.dp),
                    PinkType.footnote,
                    errTone.ink,
                )
            }
        } else {
            GroupedRow(
                title = title,
                value = current ?: stringResource(R.string.f_none_selected),
                onClick = { open = true },
            )
        }

        if (open) {
            CupertinoSheet(visible = true, onDismiss = { open = false }, title = title) {
                Column(
                    Modifier.heightIn(max = 380.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    InsetGroupedSection {
                        if (optional) {
                            row {
                                val isSelected = text(k).isEmpty()
                                GroupedRow(
                                    title = stringResource(R.string.f_clear_choice),
                                    showChevron = false,
                                    trailing = if (isSelected) {
                                        { PinkIcon(R.drawable.ic_check, null, tint = Pink.colors.accentDeep, size = 18.dp) }
                                    } else null,
                                    onClick = { values[k] = ""; errors.remove(k); open = false },
                                )
                            }
                        }
                        items.forEach { (value, shown) ->
                            row {
                                val isSelected = text(k) == value
                                GroupedRow(
                                    title = shown,
                                    showChevron = false,
                                    trailing = if (isSelected) {
                                        { PinkIcon(R.drawable.ic_check, null, tint = Pink.colors.accentDeep, size = 18.dp) }
                                    } else null,
                                    onClick = { values[k] = value; errors.remove(k); open = false },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Reads an existing record into field text, so editing keeps every value. */
fun fieldsOf(record: Any): Map<String, String> = record.javaClass.declaredFields.mapNotNull { field ->
    field.isAccessible = true
    val value = field.get(record)
    if (value == null) null else field.name to if (value is LocalDate) value.show() else value.toString()
}.toMap()

@Composable
fun rememberForm(initial: () -> Map<String, String>): Form {
    val values = rememberSaveable(saver = listSaver<SnapshotStateMap<String, String>, String>(
        save = { map -> map.entries.flatMap { listOf(it.key, it.value) } },
        restore = { list -> mutableStateMapOf(*list.chunked(2).map { it[0] to it[1] }.toTypedArray()) },
    )) { mutableStateMapOf(*initial().toList().toTypedArray()) }
    return remember(values) { Form(values) }
}

@Composable
fun FormColumn(
    modifier: Modifier,
    scrollState: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val side = if (maxWidth > 760.dp) (maxWidth - 720.dp) / 2 else 16.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(scrollState)
                .padding(start = side, end = side, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun CupertinoNumberWheelSheet(
    title: String,
    range: IntRange,
    initialValue: Int,
    onDismiss: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val c = Pink.colors
    val scope = rememberCoroutineScope()
    val itemsList = remember(range) { range.toList() }
    val initialIndex = (initialValue - range.first).coerceIn(0, itemsList.lastIndex)
    val itemHeightDp = 48.dp
    val visibleSlots = 5
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = initialIndex)
    val fling = rememberSnapFlingBehavior(lazyListState = listState)

    val selectedIndex by remember {
        derivedStateOf {
            val layout = listState.layoutInfo
            val viewportCenter = (layout.viewportStartOffset + layout.viewportEndOffset) / 2
            val closest = layout.visibleItemsInfo.minByOrNull { info ->
                val itemCenter = info.offset + info.size / 2
                abs(itemCenter - viewportCenter)
            }
            (closest?.index ?: initialIndex).coerceIn(0, itemsList.lastIndex)
        }
    }

    CupertinoSheet(visible = true, onDismiss = onDismiss, title = title) {
        PinkText(
            stringResource(R.string.v5_wheel_scroll_hint, range.last),
            Modifier.fillMaxWidth(),
            PinkType.caption,
            c.textSecondary,
            textAlign = TextAlign.Center,
        )
        Box(
            Modifier.fillMaxWidth()
                .height(itemHeightDp * visibleSlots),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                Modifier.fillMaxWidth()
                    .height(itemHeightDp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(c.accentSoft)
                    .border(1.dp, c.accent.copy(alpha = 0.45f), RoundedCornerShape(14.dp)),
            )
            LazyColumn(
                state = listState,
                flingBehavior = fling,
                contentPadding = PaddingValues(vertical = itemHeightDp * 2),
                modifier = Modifier.fillMaxSize(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                items(itemsList.size, key = { itemsList[it] }) { idx ->
                    val number = itemsList[idx]
                    val dist = abs(idx - selectedIndex)
                    val isCenter = dist == 0
                    val itemAlpha = when (dist) {
                        0 -> 1f
                        1 -> 0.58f
                        else -> 0.28f
                    }
                    val itemScale = if (isCenter) 1.15f else 0.92f
                    Box(
                        Modifier.fillMaxWidth()
                            .height(itemHeightDp)
                            .pressScaleClickable(shape = RoundedCornerShape(12.dp)) {
                                scope.launch { listState.animateScrollToItem(idx) }
                            }
                            .graphicsLayer {
                                alpha = itemAlpha
                                scaleX = itemScale
                                scaleY = itemScale
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        PinkText(
                            text = "$number",
                            style = PinkType.title.copy(
                                fontSize = if (isCenter) 24.sp else 20.sp,
                                fontWeight = if (isCenter) FontWeight.Bold else FontWeight.Medium,
                                fontFeatureSettings = "tnum",
                            ),
                            color = if (isCenter) c.accentDeep else c.textPrimary,
                        )
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CupertinoButton(
                stringResource(R.string.action_cancel),
                onDismiss,
                Modifier.weight(1f),
                ButtonKind.SOFT,
            )
            CupertinoButton(
                stringResource(R.string.done),
                { onConfirm(itemsList[selectedIndex]) },
                Modifier.weight(1f),
                ButtonKind.PRIMARY,
            )
        }
    }
}
