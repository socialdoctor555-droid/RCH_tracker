package org.rch.register.ui.main

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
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
    fun Input(k: String, label: Int, type: KeyboardType = KeyboardType.Text) {
        val labelText = stringResource(label)
        labels[k] = labelText
        val kb = remember(type) { KeyboardOptions(keyboardType = type) }
        CupertinoTextField(
            value = values[k].orEmpty(),
            onValueChange = {
                values[k] = it
                errors.remove(k)
            },
            label = labelText,
            inline = true,
            error = errors[k],
            keyboardOptions = kb,
        )
    }

    @Composable
    fun Number(k: String, label: Int) = Input(k, label, KeyboardType.Decimal)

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
