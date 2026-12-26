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
    val query = MutableStateFlow("")
    val results = query
        .debounce { q -> if (q.isBlank()) 0L else 120L }
        .distinctUntilChanged()
        .flatMapLatest { repository.search(it) }
        .state(emptyList())
    val counts = repository.summaries
        .map { list -> Kpi.entries.associateWith { kpi -> list.sumOf(kpi.count) } }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .state(emptyMap())
    val extras = combine(repository.summaries, repository.today) { list, now ->
        val thisMonth = YearMonth.from(now)
        val thisYear = now.year
        val delivered = list.filter { it.isDelivered }
        val deliveredDates = delivered.mapNotNull { it.deliveryDate ?: it.woman.statusChangedDate }
        DashboardExtras(
            totalRegistered = list.size,
            registeredThisMonth = list.count { YearMonth.from(it.woman.registrationDate) == thisMonth },
            registeredThisYear = list.count { it.woman.registrationDate.year == thisYear },
            registeredByMonth = list.groupingBy { YearMonth.from(it.woman.registrationDate) }
                .eachCount()
                .entries
                .sortedByDescending { it.key }
                .map { MonthCount(it.key, it.value) },
            registeredByYear = list.groupingBy { it.woman.registrationDate.year }
                .eachCount()
                .entries
                .sortedByDescending { it.key }
                .map { YearCount(it.key, it.value) },
            totalDelivered = delivered.size,
            deliveredThisMonth = deliveredDates.count { YearMonth.from(it) == thisMonth },
            deliveredThisYear = deliveredDates.count { it.year == thisYear },
            deliveredByMonth = deliveredDates.groupingBy { YearMonth.from(it) }
                .eachCount()
                .entries
                .sortedByDescending { it.key }
                .map { MonthCount(it.key, it.value) },
            deliveredByYear = deliveredDates.groupingBy { it.year }
                .eachCount()
                .entries
                .sortedByDescending { it.key }
                .map { YearCount(it.key, it.value) },
        )
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .state(DashboardExtras())
    val attention = combine(repository.summaries, repository.areas) { list, areas ->
        val names = areas.associate { it.id to it.name }
        list.filter { urgency(it) > 0 }
            .sortedByDescending(::urgency)
            .take(5)
            .map { AttentionItem(it, names[it.woman.areaId].orEmpty()) }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .state(emptyList())
}

class AreaViewModel(private val repository: RegisterRepository) : BaseViewModel() {
    val areas = repository.areas.state(emptyList())
    val womenPerArea = repository.summaries
        .map { list -> list.groupingBy { it.woman.areaId }.eachCount() }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .state(emptyMap())
    fun save(area: AreaEntity, onDone: () -> Unit) = action(onDone) { repository.saveArea(area) }
    fun delete(area: AreaEntity) = action { repository.deleteArea(area) }
}

/** Pass an area id, a KPI, or an extras filter ("reg:all", "reg:month:YYYY-MM", "reg:year:YYYY", "del:all", "del:month:YYYY-MM", "del:year:YYYY"). */
class PwListViewModel(
    repository: RegisterRepository,
    areaId: Long?,
    kpi: Kpi?,
    extraFilter: String? = null,
) : BaseViewModel() {
    val women = repository.summaries.map { list ->
        list.filter { item ->
            (areaId == null || item.woman.areaId == areaId) &&
                (kpi == null || kpi.count(item) > 0) &&
                matchesExtra(item, extraFilter)
        }
    }
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)
        .state(emptyList())

    private fun matchesExtra(item: PwSummary, filter: String?): Boolean {
        if (filter == null) return true
        return when {
            filter == "reg:all" -> true
            filter.startsWith("reg:month:") -> {
                val ym = runCatching { YearMonth.parse(filter.removePrefix("reg:month:")) }.getOrNull()
                ym != null && YearMonth.from(item.woman.registrationDate) == ym
            }
            filter.startsWith("reg:year:") -> {
                val yr = filter.removePrefix("reg:year:").toIntOrNull()
                yr != null && item.woman.registrationDate.year == yr
            }
            filter == "del:all" -> item.isDelivered
            filter.startsWith("del:month:") -> {
                val ym = runCatching { YearMonth.parse(filter.removePrefix("del:month:")) }.getOrNull()
                val d = item.deliveryDate ?: item.woman.statusChangedDate
                item.isDelivered && ym != null && d != null && YearMonth.from(d) == ym
            }
            filter.startsWith("del:year:") -> {
                val yr = filter.removePrefix("del:year:").toIntOrNull()
                val d = item.deliveryDate ?: item.woman.statusChangedDate
                item.isDelivered && yr != null && d != null && d.year == yr
            }
            else -> true
        }
    }
}

class PwFormViewModel(private val repository: RegisterRepository) : BaseViewModel() {
    val areas = repository.areas.state(emptyList())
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
    val detail = repository.detail(pwId).state(null)
    private val _aadhaar = MutableStateFlow<String?>(null)
    val aadhaar = _aadhaar.asStateFlow()
    private val woman get() = checkNotNull(detail.value).woman

    fun reveal() = action { _aadhaar.value = repository.revealAadhaar(woman) }
    fun hide() { _aadhaar.value = null }
    fun changeStatus(status: PwStatus, notes: String, date: LocalDate = LocalDate.now()) = action { repository.changeStatus(woman, status, notes, date) }
    fun saveVisit(visit: AncVisitEntity, onDone: () -> Unit) = action(onDone) { repository.saveVisit(woman, visit) }
    fun recordDelivery(outcome: DeliveryOutcomeEntity, babies: List<NewbornEntity>, onDone: () -> Unit) =
        action(onDone) { repository.recordDelivery(woman, outcome, babies) }
    fun updatePnc(visit: PncVisitEntity) = action { repository.updatePnc(visit) }
    fun updateHbnc(visit: HbncVisitEntity) = action { repository.updateHbnc(visit) }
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
