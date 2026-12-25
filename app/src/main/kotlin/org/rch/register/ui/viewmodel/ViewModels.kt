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

private fun urgency(s: PwSummary): Int {
    val active = s.woman.status == PwStatus.ACTIVE_ANC
    return (if (active && s.highRisk) 8 else 0) + (if (s.ancMissed) 4 else 0) +
        (if (s.deliveryDue) 2 else 0) + (if (s.pncDue || s.hbncDueBabies > 0) 2 else 0) +
        (if (s.ancDue) 1 else 0)
}

@OptIn(ExperimentalCoroutinesApi::class)
class DashboardViewModel(repository: RegisterRepository) : BaseViewModel() {
    val query = MutableStateFlow("")
    val results = query.flatMapLatest { repository.search(it) }.state(emptyList())
    val counts = repository.summaries
        .map { list -> Kpi.entries.associateWith { kpi -> list.sumOf(kpi.count) } }
        .state(emptyMap())
    val attention = combine(repository.summaries, repository.areas) { list, areas ->
        val names = areas.associate { it.id to it.name }
        list.filter { urgency(it) > 0 }
            .sortedByDescending(::urgency)
            .take(5)
            .map { AttentionItem(it, names[it.woman.areaId].orEmpty()) }
    }.state(emptyList())
}

class AreaViewModel(private val repository: RegisterRepository) : BaseViewModel() {
    val areas = repository.areas.state(emptyList())
    val womenPerArea = repository.summaries
        .map { list -> list.groupingBy { it.woman.areaId }.eachCount() }
        .state(emptyMap())
    fun save(area: AreaEntity, onDone: () -> Unit) = action(onDone) { repository.saveArea(area) }
    fun delete(area: AreaEntity) = action { repository.deleteArea(area) }
}

/** Pass an area id or a KPI. */
class PwListViewModel(repository: RegisterRepository, areaId: Long?, kpi: Kpi?) : BaseViewModel() {
    val women = repository.summaries.map { list ->
        list.filter { (areaId == null || it.woman.areaId == areaId) && (kpi == null || kpi.count(it) > 0) }
    }.state(emptyList())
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

    private fun secret(password: CharArray, onDone: () -> Unit, block: () -> Unit) = action(onDone) {
        try { withContext(Dispatchers.IO) { block() } } finally { password.fill('\u0000') }
    }
}

object ViewModels {
    fun dashboard(c: AppContainer) = factory { DashboardViewModel(c.repository) }
    fun areas(c: AppContainer) = factory { AreaViewModel(c.repository) }
    fun list(c: AppContainer, areaId: Long?, kpi: Kpi?) = factory { PwListViewModel(c.repository, areaId, kpi) }
    fun form(c: AppContainer) = factory { PwFormViewModel(c.repository) }
    fun detail(c: AppContainer, pwId: Long) = factory { PwDetailViewModel(c.repository, pwId) }
    fun backup(c: AppContainer) = factory { BackupViewModel(c) }

    private inline fun <reified T : ViewModel> factory(crossinline create: () -> T): ViewModelProvider.Factory =
        viewModelFactory { initializer { create() } }
}
