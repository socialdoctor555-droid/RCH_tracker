package org.rch.register.ui.main

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.snapshots.SnapshotStateMap
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.LocalDate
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
    fun flag(k: String) = text(k) == "true"
    fun maybe(k: String) = optional(k)?.toBoolean()
    inline fun <reified T : Enum<T>> pick(k: String, default: T): T =
        enumValues<T>().firstOrNull { it.name == text(k) } ?: default

    @Composable
    fun Input(k: String, label: Int, type: KeyboardType = KeyboardType.Text) = OutlinedTextField(
        values[k].orEmpty(), { values[k] = it }, Modifier.fillMaxWidth(),
        label = { Text(stringResource(label)) }, keyboardOptions = KeyboardOptions(keyboardType = type))

    @Composable fun Number(k: String, label: Int) = Input(k, label, KeyboardType.Decimal)
    @Composable fun Date(k: String, label: Int) = Input(k, label)

    @Composable
    fun Check(k: String, label: Int) = Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(flag(k), { values[k] = it.toString() })
        Text(stringResource(label))
    }

    @Composable
    fun Choice(k: String, label: Int, items: List<Pair<String, String>>) {
        var open by remember { mutableStateOf(false) }
        Box {
            OutlinedButton({ open = true }, Modifier.fillMaxWidth()) {
                Text(stringResource(label) + ": " + (items.firstOrNull { it.first == text(k) }?.second ?: "—"))
            }
            DropdownMenu(open, { open = false }) {
                for ((value, shown) in listOf("" to "—") + items) {
                    DropdownMenuItem({ Text(shown) }, { values[k] = value; open = false })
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
fun FormColumn(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) = Column(
    modifier.verticalScroll(rememberScrollState()).padding(16.dp),
    verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
