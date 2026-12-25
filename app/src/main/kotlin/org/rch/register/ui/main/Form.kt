package org.rch.register.ui.main

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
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

/** Field keys match entity property names. [bad] is set when typed text cannot be read. */
class Form(val values: SnapshotStateMap<String, String>) {
    var bad = false
    fun text(k: String) = values[k].orEmpty().trim()
    fun optional(k: String) = text(k).ifEmpty { null }
    private fun <T> parse(k: String, f: (String) -> T?): T? =
        optional(k)?.let { s -> f(s).also { if (it == null) bad = true } }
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
        CupertinoTextField(
            value = values[k].orEmpty(),
            onValueChange = { values[k] = it },
            label = stringResource(label),
            inline = true,
            keyboardOptions = KeyboardOptions(keyboardType = type),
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
        CupertinoDateFieldRow(
            label = stringResource(label),
            value = peekDate(k),
            onValueChange = { picked ->
                if (picked == null) values.remove(k) else values[k] = picked.show()
            },
            optional = optional,
            minDate = minDate,
            maxDate = maxDate,
            defaultMonth = defaultMonth,
            startInMonthYearPicker = startInMonthYearPicker,
            helperText = helperText,
        )
    }

    @Composable
    fun Check(k: String, label: Int) {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            PinkText(stringResource(label), Modifier.weight(1f))
            CupertinoSwitch(flag(k), { values[k] = it.toString() })
        }
    }

    @Composable
    fun Choice(k: String, label: Int, items: List<Pair<String, String>>, optional: Boolean = true) {
        var open by remember { mutableStateOf(false) }
        val title = stringResource(label)
        val current = items.firstOrNull { it.first == text(k) }?.second
        GroupedRow(
            title = title,
            value = current ?: stringResource(R.string.f_none_selected),
            onClick = { open = true },
        )
        CupertinoSheet(visible = open, onDismiss = { open = false }, title = title) {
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
                                onClick = { values[k] = ""; open = false },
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
                                onClick = { values[k] = value; open = false },
                            )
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
fun FormColumn(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
    BoxWithConstraints(modifier.fillMaxSize()) {
        val side = if (maxWidth > 760.dp) (maxWidth - 720.dp) / 2 else 16.dp
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .padding(start = side, end = side, top = 12.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            content = content,
        )
    }
}
