package org.rch.register.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*
import org.rch.register.data.db.*
import org.rch.register.data.repository.*
import org.rch.register.di.AppContainer
import org.rch.register.domain.PwStatus
import java.io.File
import java.time.LocalDate
import java.time.YearMonth

abstract class BaseViewModel : ViewModel() {
    private val _failed = MutableStateFlow(false)
    val failed = _failed.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    fun clearError() { _failed.value = false }

    /** Errors become a flag; details are never logged because they may hold patient data. */
    protected fun action(onDone: () -> Unit = {}, block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        viewModelScope.launch {
            try {
                block()
                onDone()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _failed.value = true
            } finally {
                _busy.value = false
            }
        }
    }

    protected fun <T> Flow<T>.state(initial: T): StateFlow<T> =
        stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), initial)
}

/** Read-only row for the dashboard's "Needs attention" list. */
data class AttentionItem(val summary: PwSummary, val areaName: String)

data class MonthCount(val month: YearMonth, val count: Int)
data class YearCount(val year: Int, val count: Int)

data class DashboardExtras(
    val totalRegistered: Int = 0,
    val registeredThisMonth: Int = 0,
    val registeredThisYear: Int = 0,
    val registeredByMonth: List<MonthCount> = emptyList(),
    val registeredByYear: List<YearCount> = emptyList(),
    val totalDelivered: Int = 0,
    val deliveredThisMonth: Int = 0,
    val deliveredThisYear: Int = 0,
    val deliveredByMonth: List<MonthCount> = emptyList(),
    val deliveredByYear: List<YearCount> = emptyList(),
)

private fun urgency(s: PwSummary): Int {
    val active = s.woman.status == PwStatus.ACTIVE_ANC
    return (if (active && s.highRisk) 8 else 0) + (if (s.ancMissed) 4 else 0) +
        (if (s.deliveryDue) 2 else 0) + (if (s.pncDue || s.hbncDueBabies > 0) 2 else 0) +
        (if (s.ancDue) 1 else 0)
}

@OptIn(ExperimentalCoroutinesApi::class, FlowPreview::class)
class DashboardViewModel(repository: RegisterRepository) : BaseViewModel() {
    val today: StateFlow<LocalDate> = repository.today
    val query = MutableStateFlow("")
    val results = query
        .debounce { if (it.isBlank()) 0L else 120L }
        .distinctUntilChanged()
        .flatMapLatest { repository.search(it) }
        .distinctUntilChanged()
        .state(emptyList())
    val counts = repository.summaries
        .map { list -> Kpi.entries.associateWith { kpi -> list.sumOf(kpi.count) } }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .state(emptyMap())
    val extras = combine(repository.summaries, repository.today) { list, now ->
        val thisMonth = YearMonth.from(now)
        val thisYear = now.year
        var regThisMonth = 0
        var regThisYear = 0
        var totalDel = 0
        var delThisMonth = 0
        var delThisYear = 0
        val regByMonth = HashMap<YearMonth, Int>()
        val regByYear = HashMap<Int, Int>()
        val delByMonth = HashMap<YearMonth, Int>()
        val delByYear = HashMap<Int, Int>()

        for (item in list) {
            val regDate = item.woman.registrationDate
            val regYm = YearMonth.from(regDate)
            val regY = regDate.year
            if (regYm == thisMonth) regThisMonth++
            if (regY == thisYear) regThisYear++
            regByMonth[regYm] = (regByMonth[regYm] ?: 0) + 1
            regByYear[regY] = (regByYear[regY] ?: 0) + 1

            if (item.isDelivered) {
                totalDel++
                val d = item.deliveryDate ?: item.woman.statusChangedDate
                if (d != null) {
                    val delYm = YearMonth.from(d)
                    val delY = d.year
                    if (delYm == thisMonth) delThisMonth++
                    if (delY == thisYear) delThisYear++
                    delByMonth[delYm] = (delByMonth[delYm] ?: 0) + 1
                    delByYear[delY] = (delByYear[delY] ?: 0) + 1
                }
            }
        }
        DashboardExtras(
            totalRegistered = list.size,
            registeredThisMonth = regThisMonth,
            registeredThisYear = regThisYear,
            registeredByMonth = regByMonth.entries.sortedByDescending { it.key }.map { MonthCount(it.key, it.value) },
            registeredByYear = regByYear.entries.sortedByDescending { it.key }.map { YearCount(it.key, it.value) },
            totalDelivered = totalDel,
            deliveredThisMonth = delThisMonth,
            deliveredThisYear = delThisYear,
            deliveredByMonth = delByMonth.entries.sortedByDescending { it.key }.map { MonthCount(it.key, it.value) },
            deliveredByYear = delByYear.entries.sortedByDescending { it.key }.map { YearCount(it.key, it.value) },
        )
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .state(DashboardExtras())
    val attention = combine(repository.summaries, repository.areas) { list, areas ->
        val names = HashMap<Long, String>(areas.size * 2).apply {
            for (a in areas) put(a.id, a.name)
        }
        list.filter { urgency(it) > 0 }
            .sortedByDescending(::urgency)
            .take(5)
            .map { AttentionItem(it, names[it.woman.areaId].orEmpty()) }
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .state(emptyList())
}

class AreaViewModel(private val repository: RegisterRepository) : BaseViewModel() {
    val areas: StateFlow<List<AreaEntity>> = repository.areas
    val womenPerArea = repository.summaries
        .map { list -> list.groupingBy { it.woman.areaId }.eachCount() }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .state(emptyMap())
    fun save(area: AreaEntity, onDone: () -> Unit) = action(onDone) { repository.saveArea(area) }
    fun delete(area: AreaEntity) = action { repository.deleteArea(area) }
}

private sealed interface ExtraFilterMatcher {
    fun matches(item: PwSummary): Boolean
    data object All : ExtraFilterMatcher { override fun matches(item: PwSummary) = true }
    data object DeliveredAll : ExtraFilterMatcher { override fun matches(item: PwSummary) = item.isDelivered }
    data class RegMonth(val ym: YearMonth?) : ExtraFilterMatcher {
        override fun matches(item: PwSummary) = ym != null && YearMonth.from(item.woman.registrationDate) == ym
    }
    data class RegYear(val year: Int?) : ExtraFilterMatcher {
        override fun matches(item: PwSummary) = year != null && item.woman.registrationDate.year == year
    }
    data class DelMonth(val ym: YearMonth?) : ExtraFilterMatcher {
        override fun matches(item: PwSummary): Boolean {
            if (!item.isDelivered || ym == null) return false
            val d = item.deliveryDate ?: item.woman.statusChangedDate
            return d != null && YearMonth.from(d) == ym
        }
    }
    data class DelYear(val year: Int?) : ExtraFilterMatcher {
        override fun matches(item: PwSummary): Boolean {
            if (!item.isDelivered || year == null) return false
            val d = item.deliveryDate ?: item.woman.statusChangedDate
            return d != null && d.year == year
        }
    }
}

private fun parseExtraFilter(filter: String?): ExtraFilterMatcher = when {
    filter == null || filter == "reg:all" -> ExtraFilterMatcher.All
    filter.startsWith("reg:month:") -> ExtraFilterMatcher.RegMonth(
        runCatching { YearMonth.parse(filter.removePrefix("reg:month:")) }.getOrNull(),
    )
    filter.startsWith("reg:year:") -> ExtraFilterMatcher.RegYear(filter.removePrefix("reg:year:").toIntOrNull())
    filter == "del:all" -> ExtraFilterMatcher.DeliveredAll
    filter.startsWith("del:month:") -> ExtraFilterMatcher.DelMonth(
        runCatching { YearMonth.parse(filter.removePrefix("del:month:")) }.getOrNull(),
    )
    filter.startsWith("del:year:") -> ExtraFilterMatcher.DelYear(filter.removePrefix("del:year:").toIntOrNull())
    else -> ExtraFilterMatcher.All
}

/** Pass an area id, a KPI, or an extras filter ("reg:all", "reg:month:YYYY-MM", "reg:year:YYYY", "del:all", "del:month:YYYY-MM", "del:year:YYYY"). */
class PwListViewModel(
    repository: RegisterRepository,
    areaId: Long?,
    kpi: Kpi?,
    extraFilter: String? = null,
) : BaseViewModel() {
    private val matcher = parseExtraFilter(extraFilter)
    val women = repository.summaries
        .map { list ->
            list.filter { item ->
                (areaId == null || item.woman.areaId == areaId) &&
                    (kpi == null || kpi.count(item) > 0) &&
                    matcher.matches(item)
            }
        }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .state(emptyList())
}

class PwFormViewModel(private val repository: RegisterRepository) : BaseViewModel() {
    val areas: StateFlow<List<AreaEntity>> = repository.areas
    fun save(
        woman: PregnantWomanEntity,
        aadhaar: String?,
        replacedPhotos: List<String> = emptyList(),
        onDone: () -> Unit,
    ) = action(onDone) { repository.saveWoman(woman, aadhaar, replacedPhotos) }

    fun importCapture(temp: File, onImported: (String) -> Unit) {
        if (busy.value) temp.delete() else action { onImported(repository.importPhoto(temp)) }
    }

    fun importPicked(uri: Uri, onImported: (String) -> Unit) =
        action { onImported(repository.importPhoto(uri)) }

    fun deleteUnusedPhoto(name: String) =
        action { repository.deletePhotoFile(name) }
}

class PwDetailViewModel(private val repository: RegisterRepository, pwId: Long) : BaseViewModel() {
    val today: StateFlow<LocalDate> = repository.today
    val detail = repository.detail(pwId).distinctUntilChanged().state(null)
    private val _aadhaar = MutableStateFlow<String?>(null)
    val aadhaar = _aadhaar.asStateFlow()
    private val woman get() = checkNotNull(detail.value).woman

    fun reveal() = action { _aadhaar.value = repository.revealAadhaar(woman) }
    fun hide() { _aadhaar.value = null }
    fun changeStatus(status: PwStatus, notes: String, date: LocalDate = LocalDate.now()) = action { repository.changeStatus(woman, status, notes, date) }
    fun saveVisit(visit: AncVisitEntity, replacedPhotos: List<String> = emptyList(), onDone: () -> Unit) =
        action(onDone) { repository.saveVisit(woman, visit, replacedPhotos) }
    fun recordDelivery(outcome: DeliveryOutcomeEntity, babies: List<NewbornEntity>, onDone: () -> Unit) =
        action(onDone) { repository.recordDelivery(woman, outcome, babies) }
    fun updatePnc(visit: PncVisitEntity, replacedPhotos: List<String> = emptyList(), onDone: () -> Unit = {}) =
        action(onDone) { repository.updatePnc(visit, replacedPhotos) }
    fun updateHbnc(visit: HbncVisitEntity, replacedPhotos: List<String> = emptyList(), onDone: () -> Unit = {}) =
        action(onDone) { repository.updateHbnc(visit, replacedPhotos) }
    fun importVisitCapture(temp: File, onImported: (String) -> Unit) {
        if (busy.value) temp.delete() else action { onImported(repository.importPhoto(temp)) }
    }
    fun importVisitPicked(uri: Uri, onImported: (String) -> Unit) =
        action { onImported(repository.importPhoto(uri)) }
    fun importVisitPickedMultiple(uris: List<Uri>, onImported: (List<String>) -> Unit) =
        action {
            val saved = repository.importPhotos(uris)
            if (saved.isNotEmpty()) onImported(saved)
        }
    fun deleteUnusedPhotos(names: List<String>) {
        if (names.isEmpty()) return
        viewModelScope.launch { repository.deletePhotoFiles(names) }
    }
    fun setConsent(noted: Boolean) =
        action { repository.saveWoman(woman.copy(aadhaarConsentRecorded = noted), null) }
    fun attachCapture(slot: PhotoSlot, temp: File) {
        if (busy.value) temp.delete() else action { repository.attachPhoto(woman, slot, temp) }
    }
    fun attachPicked(slot: PhotoSlot, uri: Uri) = action { repository.attachPhoto(woman, slot, uri) }
    fun deletePhoto(slot: PhotoSlot) = action { repository.setPhoto(woman, slot, null) }
}

class BackupViewModel(private val container: AppContainer) : BaseViewModel() {
    fun backup(target: Uri, password: CharArray, onDone: () -> Unit) = secret(password, onDone) {
        container.backup.backup(target, password)
    }
    fun restore(source: Uri, password: CharArray, onDone: () -> Unit) = secret(password, onDone) {
        container.backup.restore(source, password)
    }
    fun exportCsv(target: Uri, onDone: () -> Unit) =
        action(onDone) { withContext(Dispatchers.IO) { container.csv.export(target) } }
    fun runAutoBackup(onResult: (Boolean) -> Unit) = action {
        val ok = container.autoBackup.runBackupNow(postAlertNotification = true)
        onResult(ok)
    }

    private fun secret(password: CharArray, onDone: () -> Unit, block: () -> Unit) = action(onDone) {
        try { withContext(Dispatchers.IO) { block() } } finally { password.fill('\u0000') }
    }
}

object ViewModels {
    fun dashboard(c: AppContainer) = factory { DashboardViewModel(c.repository) }
    fun areas(c: AppContainer) = factory { AreaViewModel(c.repository) }
    fun list(c: AppContainer, areaId: Long?, kpi: Kpi?, extraFilter: String? = null) = factory { PwListViewModel(c.repository, areaId, kpi, extraFilter) }
    fun form(c: AppContainer) = factory { PwFormViewModel(c.repository) }
    fun detail(c: AppContainer, pwId: Long) = factory { PwDetailViewModel(c.repository, pwId) }
    fun backup(c: AppContainer) = factory { BackupViewModel(c) }

    private inline fun <reified T : ViewModel> factory(crossinline create: () -> T): ViewModelProvider.Factory =
        viewModelFactory { initializer { create() } }
}
