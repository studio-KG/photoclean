package com.photoclean.app

import android.app.Activity
import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.photoclean.app.billing.BillingManager
import com.photoclean.app.data.MediaScanner
import com.photoclean.app.data.PhotoAnalyzer
import com.photoclean.app.data.SafeDeleteManager
import com.photoclean.app.data.SessionStore
import com.photoclean.app.export.ReportExporter
import com.photoclean.app.model.AnalysisResult
import com.photoclean.app.model.CleanCategory
import com.photoclean.app.model.Decision
import com.photoclean.app.model.MediaCandidate
import com.photoclean.app.model.Stage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/**
 * 화면 전체가 공유하는 상태.
 * 모든 결정(보관/휴지통 담기)은 여기서 즉시 SessionStore 에 기록된다.
 */
data class AppState(
    val stage: Stage = Stage.SCAN,
    val scanning: Boolean = false,
    val scanProgressDone: Int = 0,
    val scanProgressTotal: Int = 0,
    val analysis: AnalysisResult? = null,
    val candidateById: Map<String, MediaCandidate> = emptyMap(),
    val decisions: Map<String, Decision> = emptyMap(),
    val history: List<String> = emptyList(),
    val queueIds: List<String> = emptyList(),
    val queueIndex: Int = 0,
    val filterCategory: CleanCategory? = null,
    val done: Boolean = false,
    val emptied: Boolean = false,
    val startedAtMillis: Long = 0L,
    val isPro: Boolean = false,
    val imported: Boolean = false
) {
    val queue: List<MediaCandidate> get() = queueIds.mapNotNull { candidateById[it] }
    val current: MediaCandidate? get() = queueIds.getOrNull(queueIndex)?.let { candidateById[it] }
    val trashed: List<MediaCandidate> get() = candidateById.values.filter { decisions[it.item.id] == Decision.TRASH }
    val trashedBytes: Long get() = trashed.sumOf { it.item.sizeBytes }
    val keptCount: Int get() = decisions.count { it.value == Decision.KEEP }
    val reviewedCount: Int get() = queueIds.count { id -> decisions[id] != null }
    val remainingCount: Int get() = queueIds.count { id -> decisions[id] == null }
    val hasProgress: Boolean get() = decisions.isNotEmpty()
}

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val scanner = MediaScanner(appContext)
    private val store = SessionStore(appContext)
    private val analyzer = PhotoAnalyzer(appContext.contentResolver)
    private val billing = BillingManager(appContext)

    val safeDelete = SafeDeleteManager(appContext)

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val events: SharedFlow<String> = _events.asSharedFlow()

    init {
        restoreFromStore()
        billing.start()
        viewModelScope.launch {
            billing.isPro.collect { pro ->
                if (pro) store.isPro = true
                _state.update { it.copy(isPro = pro || store.isPro) }
            }
        }
        viewModelScope.launch {
            billing.message.collect { msg ->
                if (msg != null) {
                    _events.tryEmit(msg)
                    billing.clearMessage()
                }
            }
        }
    }

    // -------------------------------------------------------------------------
    // 복원
    // -------------------------------------------------------------------------
    private fun restoreFromStore() {
        val snapshot = store.loadScanSnapshot()
        val storedPro = store.isPro
        if (snapshot == null) {
            _state.value = AppState(isPro = storedPro)
            return
        }
        val candidateIds = snapshot.candidates.map { it.item.id }.toSet()
        val validDecisions = store.loadDecisions().filterKeys { it in candidateIds }
        val history = store.loadHistory().filter { it in candidateIds }

        val filter = store.filterCategory
        val storedQueue = store.loadQueueIds().filter { it in candidateIds }
        val queueIds = if (storedQueue.isNotEmpty() || filter != null) {
            storedQueue.ifEmpty { buildQueueIds(snapshot, filter) }
        } else {
            buildQueueIds(snapshot, null)
        }

        var idx = store.queueIndex.coerceIn(0, queueIds.size)
        while (idx < queueIds.size && validDecisions[queueIds[idx]] != null) idx++

        val hasTrashed = validDecisions.any { it.value == Decision.TRASH }
        val storedStage = store.stage
        val storedDone = store.done
        val stage = when (storedStage) {
            Stage.SCAN -> Stage.SCAN
            Stage.SWIPE -> if (snapshot.candidates.isEmpty()) Stage.SCAN else Stage.SWIPE
            Stage.TRASH -> when {
                hasTrashed -> Stage.TRASH
                snapshot.candidates.isEmpty() -> Stage.SCAN
                else -> Stage.SWIPE
            }
            Stage.RECEIPT -> if (storedDone) Stage.RECEIPT else if (hasTrashed) Stage.TRASH else Stage.SWIPE
        }

        _state.value = AppState(
            stage = stage,
            analysis = snapshot,
            candidateById = snapshot.candidates.associateBy { it.item.id },
            decisions = validDecisions,
            history = history,
            queueIds = queueIds,
            queueIndex = idx,
            filterCategory = filter,
            done = storedDone,
            emptied = store.emptied,
            startedAtMillis = store.startedAtMillis,
            isPro = storedPro
        )
    }

    // -------------------------------------------------------------------------
    // 스캔
    // -------------------------------------------------------------------------
    /** 처음부터 새로 스캔한다. 이전 세션의 결정·진행은 초기화된다. (Pro 상태는 유지) */
    fun scan() {
        if (_state.value.scanning) return
        viewModelScope.launch {
            _state.update { it.copy(scanning = true, scanProgressDone = 0, scanProgressTotal = 0) }
            try {
                // 이전 세션의 결정을 지운다 (Pro 구매 여부는 유지)
                val pro = _state.value.isPro
                clearSessionKeepingPro(pro)

                val items = scanner.scanAll()
                val result = analyzer.analyze(items) { done, total ->
                    _state.update { it.copy(scanProgressDone = done, scanProgressTotal = total) }
                }
                val queueIds = buildQueueIds(result, null)

                _state.update {
                    it.copy(
                        stage = Stage.SCAN,
                        scanning = false,
                        analysis = result,
                        candidateById = result.candidates.associateBy { c -> c.item.id },
                        decisions = emptyMap(),
                        history = emptyList(),
                        queueIds = queueIds,
                        queueIndex = 0,
                        filterCategory = null,
                        done = false,
                        emptied = false,
                        startedAtMillis = 0L,
                        imported = false
                    )
                }
                store.saveScanSnapshot(result)
                store.saveQueueIds(queueIds)
                store.saveHistory(emptyList())
                store.queueIndex = 0
                store.filterCategory = null
                store.stage = Stage.SCAN
                store.done = false
                store.emptied = false
                store.startedAtMillis = 0L
            } catch (e: Exception) {
                _state.update { it.copy(scanning = false) }
                _events.tryEmit("사진을 살펴보지 못했어요: ${e.message ?: "알 수 없는 오류"}")
            }
        }
    }

    /** 사진 선택(Photo Picker)으로 고른 URI 만 분석한다. */
    fun importUris(uris: List<Uri>) {
        if (uris.isEmpty() || _state.value.scanning) return
        viewModelScope.launch {
            _state.update { it.copy(scanning = true, scanProgressDone = 0, scanProgressTotal = uris.size) }
            try {
                val items = scanner.importUris(uris)
                if (items.isEmpty()) {
                    _state.update { it.copy(scanning = false) }
                    _events.tryEmit("선택한 사진을 읽지 못했어요. 다른 사진으로 다시 시도해 주세요.")
                    return@launch
                }
                val result = analyzer.analyze(items) { done, total ->
                    _state.update { it.copy(scanProgressDone = done, scanProgressTotal = total) }
                }
                val queueIds = buildQueueIds(result, null)

                val pro = _state.value.isPro
                clearSessionKeepingPro(pro)

                _state.update {
                    it.copy(
                        stage = Stage.SCAN,
                        scanning = false,
                        analysis = result,
                        candidateById = result.candidates.associateBy { c -> c.item.id },
                        decisions = emptyMap(),
                        history = emptyList(),
                        queueIds = queueIds,
                        queueIndex = 0,
                        filterCategory = null,
                        done = false,
                        emptied = false,
                        startedAtMillis = 0L,
                        imported = true
                    )
                }
                store.saveScanSnapshot(result)
                store.saveQueueIds(queueIds)
                store.saveHistory(emptyList())
                store.queueIndex = 0
                store.filterCategory = null
                store.stage = Stage.SCAN
                store.done = false
                store.emptied = false
                store.startedAtMillis = 0L
            } catch (e: Exception) {
                _state.update { it.copy(scanning = false) }
                _events.tryEmit("선택한 사진을 살펴보지 못했어요: ${e.message ?: "알 수 없는 오류"}")
            }
        }
    }

    private fun clearSessionKeepingPro(pro: Boolean) {
        store.clearSession()
        if (pro) store.isPro = true
    }

    private fun buildQueueIds(analysis: AnalysisResult, filter: CleanCategory?): List<String> {
        val order = CleanCategory.displayOrder.withIndex().associate { it.value to it.index }
        return analysis.candidates
            .filter { filter == null || it.category == filter }
            .sortedWith(
                compareBy<MediaCandidate> { order.getValue(it.category) }
                    .thenByDescending { it.item.sizeBytes }
                    .thenBy { it.item.dateTakenMillis }
                    .thenBy { it.item.id }
            )
            .map { it.item.id }
    }

    // -------------------------------------------------------------------------
    // 스와이프 결정
    // -------------------------------------------------------------------------
    /**
     * 카드에 대한 결정(보관/버리기)을 즉시 저장하고 다음 카드로 넘어간다.
     * @param targetId 스와이프 애니메이션이 끝난 뒤 호출된 경우처럼 "그 카드"를 지정한다.
     *                 버튼으로 먼저 결정된 뒤라면 아무 것도 하지 않는다(다른 카드에 잘못 적용 방지).
     */
    fun decide(decision: Decision, targetId: String? = null) {
        val s = _state.value
        val id = targetId ?: s.current?.item?.id ?: return
        if (!s.candidateById.containsKey(id)) return
        if (s.queueIds.indexOf(id) < 0) return
        if (s.decisions[id] != null) return

        val newDecisions = s.decisions + (id to decision)
        val newHistory = s.history + id
        var idx = s.queueIds.indexOf(id)
        while (idx < s.queueIds.size && newDecisions[s.queueIds[idx]] != null) idx++

        _state.update {
            it.copy(decisions = newDecisions, history = newHistory, queueIndex = idx)
        }
        store.saveDecision(id, decision)
        store.saveHistory(newHistory)
        store.queueIndex = idx
    }

    /** 직전 결정 되돌리기. */
    fun undo() {
        val s = _state.value
        val lastId = s.history.lastOrNull() ?: return
        val newHistory = s.history.dropLast(1)
        val newDecisions = s.decisions - lastId
        val pos = s.queueIds.indexOf(lastId)
        val idx = if (pos >= 0) pos else s.queueIndex

        _state.update {
            it.copy(decisions = newDecisions, history = newHistory, queueIndex = idx)
        }
        store.removeDecision(lastId)
        store.saveHistory(newHistory)
        store.queueIndex = idx
    }

    /** Pro 일괄 선택 모드: 사용자가 직접 체크한 항목만 휴지통 검토 목록에 담는다 (사전 체크 0개). */
    fun trashItems(ids: List<String>) {
        val s = _state.value
        val valid = ids.filter { id -> s.queueIds.contains(id) && s.decisions[id] == null && s.candidateById.containsKey(id) }
        if (valid.isEmpty()) return

        val newDecisions = s.decisions.toMutableMap()
        val newHistory = s.history.toMutableList()
        for (id in valid) {
            newDecisions[id] = Decision.TRASH
            newHistory.add(id)
            store.saveDecision(id, Decision.TRASH)
        }
        var idx = s.queueIndex
        while (idx < s.queueIds.size && newDecisions[s.queueIds[idx]] != null) idx++

        _state.update {
            it.copy(decisions = newDecisions, history = newHistory, queueIndex = idx)
        }
        store.saveHistory(newHistory)
        store.queueIndex = idx
    }

    // -------------------------------------------------------------------------
    // 휴지통 검토
    // -------------------------------------------------------------------------
    /** 휴지통 검토 화면에서 개별 "살리기" */
    fun restoreItem(id: String) {
        val s = _state.value
        if (s.decisions[id] == null) return
        val newDecisions = s.decisions + (id to Decision.KEEP)
        val newHistory = s.history.filterNot { it == id }
        _state.update { it.copy(decisions = newDecisions, history = newHistory) }
        store.saveDecision(id, Decision.KEEP)
        store.saveHistory(newHistory)
    }

    /** "모두 살리기" */
    fun restoreAll() {
        val s = _state.value
        val trashedIds = s.decisions.filter { it.value == Decision.TRASH }.keys
        if (trashedIds.isEmpty()) return

        val newDecisions = s.decisions.mapValues { (_, v) ->
            if (v == Decision.TRASH) Decision.KEEP else v
        }
        val newHistory = s.history.filterNot { it in trashedIds }
        var idx = 0
        while (idx < s.queueIds.size && newDecisions[s.queueIds[idx]] != null) idx++

        _state.update {
            it.copy(decisions = newDecisions, history = newHistory, queueIndex = idx)
        }
        for (id in trashedIds) store.saveDecision(id, Decision.KEEP)
        store.saveHistory(newHistory)
        store.queueIndex = idx
    }

    // -------------------------------------------------------------------------
    // 화면 이동
    // -------------------------------------------------------------------------
    fun startReview(filter: CleanCategory?) {
        val s = _state.value
        val analysis = s.analysis ?: return
        val q = buildQueueIds(analysis, filter)
        if (q.isEmpty()) return
        var idx = 0
        while (idx < q.size && s.decisions[q[idx]] != null) idx++
        val started = if (s.startedAtMillis == 0L) System.currentTimeMillis() else s.startedAtMillis

        _state.update {
            it.copy(
                stage = Stage.SWIPE,
                filterCategory = filter,
                queueIds = q,
                queueIndex = idx,
                startedAtMillis = started
            )
        }
        store.filterCategory = filter
        store.saveQueueIds(q)
        store.queueIndex = idx
        store.startedAtMillis = started
        store.stage = Stage.SWIPE
    }

    fun clearFilter() = startReview(null)

    fun goToStage(stage: Stage) {
        val s = _state.value
        when (stage) {
            Stage.SCAN -> {
                _state.update { it.copy(stage = Stage.SCAN) }
                store.stage = Stage.SCAN
            }
            Stage.SWIPE -> {
                if (s.queueIds.isEmpty()) startReview(null)
                else {
                    _state.update { it.copy(stage = Stage.SWIPE) }
                    store.stage = Stage.SWIPE
                }
            }
            Stage.TRASH -> goTrash()
            Stage.RECEIPT -> if (s.done) {
                _state.update { it.copy(stage = Stage.RECEIPT) }
                store.stage = Stage.RECEIPT
            }
        }
    }

    fun goTrash() {
        val s = _state.value
        if (s.trashed.isEmpty() || s.emptied) return
        _state.update { it.copy(stage = Stage.TRASH) }
        store.stage = Stage.TRASH
    }

    fun goSwipe() {
        _state.update { it.copy(stage = Stage.SWIPE) }
        store.stage = Stage.SWIPE
    }

    /**
     * OS 휴지통 보내기(또는 Android 10 이하 영구 삭제)가 성공했을 때 호출.
     * @param permanentlyDeleted Android 10 이하에서 휴지통 없이 바로 지운 경우 true
     */
    fun onTrashConfirmed(permanentlyDeleted: Boolean = false) {
        val s = _state.value
        if (s.trashed.isEmpty()) return
        val started = if (s.startedAtMillis == 0L) System.currentTimeMillis() else s.startedAtMillis
        _state.update {
            it.copy(
                stage = Stage.RECEIPT,
                done = true,
                emptied = permanentlyDeleted,
                startedAtMillis = started
            )
        }
        store.stage = Stage.RECEIPT
        store.done = true
        store.emptied = permanentlyDeleted
        store.startedAtMillis = started
    }

    /** OS 영구 삭제 요청("지금 바로 공간 비우기")이 성공했을 때 */
    fun onEmptyConfirmed() {
        _state.update { it.copy(emptied = true) }
        store.emptied = true
    }

    /** "처음부터 다시 정리": 세션을 지우고 스캔 화면으로 돌아간다. */
    fun resetSession() {
        val pro = _state.value.isPro
        store.clearSession()
        if (pro) store.isPro = true
        _state.value = AppState(isPro = pro)
    }

    // -------------------------------------------------------------------------
    // Pro / 결제 / 리포트
    // -------------------------------------------------------------------------
    fun launchPurchase(activity: Activity) = billing.launchPurchase(activity)

    fun refreshPurchases() = billing.refreshPurchases()

    fun exportReport(context: Context) {
        val s = _state.value
        val analysis = s.analysis ?: return
        val trashed = s.trashed
        if (trashed.isEmpty()) {
            _events.tryEmit("내보낼 정리 결과가 없어요.")
            return
        }
        val remaining = analysis.items.count { s.decisions[it.id] != Decision.TRASH }
        val result = ReportExporter.exportPdf(context, analysis, trashed, remaining, s.emptied)
        _events.tryEmit(result.message)
    }

    fun emitEvent(message: String) {
        _events.tryEmit(message)
    }

    override fun onCleared() {
        billing.close()
        super.onCleared()
    }
}
