package com.suhel.llamabro.demo.ui.models

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suhel.llamabro.demo.data.settings.FiltersChange
import com.suhel.llamabro.demo.data.settings.SearchFilters
import com.suhel.llamabro.demo.designsystem.components.DownloadView
import com.suhel.llamabro.demo.models.DeviceFacts
import com.suhel.llamabro.demo.models.FitView
import com.suhel.llamabro.demo.models.Format
import com.suhel.llamabro.demo.models.HubSearch
import com.suhel.llamabro.demo.models.ImportProgress
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.demo.models.LocalImportException
import com.suhel.llamabro.demo.models.ModelLibrary
import com.suhel.llamabro.demo.models.Names
import com.suhel.llamabro.hub.HfModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import java.time.ZoneId
import kotlin.coroutines.CoroutineContext

/**
 * The Models page in Browse mode: the intro on a fresh install, the imported models on this phone, and storage info.
 */
@Immutable
data class Browse(
    val intro: Boolean,
    val downloading: List<ModelEntry>,
    val onPhone: List<ModelEntry>,
    val storage: StorageInfo?,
    val suggested: List<ModelEntry> = emptyList(),
    val shortOnMemory: ModelEntry? = null,
)

/** Kept for compatibility with model row previews and tests. */
sealed interface HubAnswer {
    data object Idle : HubAnswer

    data class Loading(val rows: Int) : HubAnswer

    data class Rows(val rows: Int, val moreFailed: Boolean = false) : HubAnswer

    data object None : HubAnswer

    data class Failed(val retryable: Boolean) : HubAnswer

    data object Offline : HubAnswer

    data object NothingFits : HubAnswer
}

/** Filtered local models when searching on the Models page. */
@Immutable
data class SearchView(
    val query: String,
    val recent: List<String> = emptyList(),
    val downloading: List<ModelEntry> = emptyList(),
    val onPhone: List<ModelEntry> = emptyList(),
    val suggested: List<ModelEntry> = emptyList(),
    val hub: HubAnswer = HubAnswer.Idle,
) {
    constructor(query: String, recent: List<String>, local: List<ModelEntry>, hub: HubAnswer = HubAnswer.Idle) : this(
        query,
        recent,
        emptyList(),
        local.filter { it.onPhone },
        emptyList(),
        hub,
    )

    val local: List<ModelEntry> get() = onPhone
}

/** What a row's model is doing on this phone. */
sealed interface RowBadge {
    data object OnPhone : RowBadge

    data object Queued : RowBadge

    data class Downloading(val fraction: Float) : RowBadge

    data object Paused : RowBadge

    data class Failed(val line: String) : RowBadge
}

/** A row's state word ([badge]) and optional download progress view. */
data class RowState(val badge: RowBadge, val download: DownloadView?)

/** What the models take and what is left: "已用 6.1 GB · 可用 120 GB". */
data class StorageInfo(val usedBytes: Long, val freeBytes: Long)

/**
 * The Models page view model: displays local models imported on this phone, filters them by query, supports importing
 * local `.gguf` files, and removes models cleanly. All network/Hugging Face model downloads are disabled.
 */
@Suppress("LongParameterList", "TooManyFunctions", "UnusedPrivateProperty")
@OptIn(ExperimentalCoroutinesApi::class)
class ModelsViewModel(
    private val hub: HubSearch,
    private val models: ModelLibrary,
    facts: suspend () -> DeviceFacts,
    private val freeBytes: suspend () -> Long,
    firstRunSeen: Flow<Boolean>,
    private val markFirstRunSeen: suspend () -> Unit = {},
    private val startChat: (suspend (HfModel) -> Long)? = null,
    initialIntro: Boolean? = null,
    initialQuery: String = "",
    private val debounceMillis: Long = 350,
    private val clock: () -> Long,
    private val zone: ZoneId,
    io: CoroutineContext,
    savedState: SavedStateHandle,
    searchFilters: Flow<SearchFilters> = flowOf(SearchFilters()),
    private val saveSearchFilters: suspend (FiltersChange) -> Unit = {},
    private val served: () -> HfModel? = { null },
    private val stopServing: suspend () -> Unit = {},
) : ViewModel() {
    private val focusInput = MutableStateFlow(false)
    private val queryInput = savedState.getMutableStateFlow(QUERY_KEY, initialQuery)
    private val openInput = MutableStateFlow<ModelEntry?>(null)
    private val firstRunSeenNow = firstRunSeen.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private var firstChatMade = false
    private val chatEvents = Channel<Long>(Channel.BUFFERED)

    val intro: StateFlow<Boolean?> =
        firstRunSeen
            .map<Boolean, Boolean?> { !it }
            .stateIn(viewModelScope, SharingStarted.Eagerly, initialIntro)

    val chatOpened: Flow<Long> = chatEvents.receiveAsFlow()

    val opened: StateFlow<ModelEntry?> = openInput.asStateFlow()

    val query: StateFlow<String> = queryInput

    val searching: StateFlow<Boolean> =
        combine(focusInput, queryInput) { focused, text -> focused || text.isNotBlank() }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), initialQuery.isNotBlank())

    val importing: StateFlow<ImportProgress?> =
        models.importProgress.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    private val deviceFacts: StateFlow<DeviceFacts?> =
        flow { emit(facts()) }.flowOn(io).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val library: StateFlow<List<LibraryModel>?> =
        models.library.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    private val downloading: StateFlow<List<HfModel>?> =
        models.downloading.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    private val libraryMakers: Flow<Map<String, String>> =
        library
            .filterNotNull()
            .map { list -> list.map { it.key.repo.lowercase() }.distinct() }
            .distinctUntilChanged()
            .flatMapLatest { repos ->
                if (repos.isEmpty()) {
                    flowOf(emptyMap())
                } else {
                    combine(repos.map { repo -> hub.repoFacts(repo).map { repo to it.value?.maker } }) { pairs ->
                        pairs.mapNotNull { (repo, maker) -> maker?.let { repo to Names.maker(it) } }.toMap()
                    }
                }
            }.distinctUntilChanged()

    private val onPhoneEntries: Flow<List<ModelEntry>> =
        combine(library.filterNotNull(), libraryMakers) { list, makers ->
            list.map { model ->
                ModelEntry
                    .of(model, models.localMeta(model.key))
                    .let { it.copy(maker = it.maker ?: makers[model.key.repo.lowercase()]) }
            }
        }

    val browse: StateFlow<Browse?> =
        combine(library.filterNotNull(), onPhoneEntries, firstRunSeenNow.filterNotNull()) { raw, entries, seen ->
            Browse(
                intro = !seen,
                downloading = emptyList(),
                onPhone = entries,
                storage =
                    raw
                        .takeIf { it.isNotEmpty() }
                        ?.let { StorageInfo(it.sumOf { m -> m.totalBytes }, freeBytes()) },
                suggested = emptyList(),
                shortOnMemory = null,
            )
        }.flowOn(io)
            .distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), null)

    val search: StateFlow<SearchView> =
        combine(queryInput, onPhoneEntries) { q, entries ->
            val trimmed = q.trim()
            val matches =
                if (trimmed.isEmpty()) {
                    entries
                } else {
                    entries.filter {
                        it.name.contains(trimmed, ignoreCase = true) ||
                            it.repo.contains(trimmed, ignoreCase = true)
                    }
                }
            SearchView(query = q, onPhone = matches)
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT), SearchView(initialQuery))

    private val rows = RowStates(hub, models, deviceFacts, library, downloading, io)

    private val pendingRemoveInput = MutableStateFlow<LibraryModel?>(null)
    val pendingRemove: StateFlow<LibraryModel?> = pendingRemoveInput.asStateFlow()

    private val pendingStopServingInput = MutableStateFlow<LibraryModel?>(null)
    val pendingStopServing: StateFlow<LibraryModel?> = pendingStopServingInput.asStateFlow()

    private val problemInput = MutableStateFlow<String?>(null)
    val problem: StateFlow<String?> = problemInput.asStateFlow()

    val downloads = RowDownloads(models, viewModelScope, { emptyList() }) { problemInput.value = it }

    fun setFocused(focused: Boolean) {
        focusInput.value = focused
    }

    fun setQuery(text: String) {
        queryInput.value = text
    }

    fun submit() = Unit

    fun leaveSearch() {
        queryInput.value = ""
        focusInput.value = false
    }

    fun open(row: ModelEntry) {
        openInput.value = row
    }

    fun dismiss() {
        openInput.value = null
    }

    /** Imports a local `.gguf` model from [uri] and opens a chat automatically on first run. */
    fun importModel(uri: Uri) {
        if (importing.value != null) return
        problemInput.value = null
        viewModelScope.launch {
            try {
                val meta = models.importModel(uri)
                started(meta.hfModel())
            } catch (e: CancellationException) {
                throw e
            } catch (e: LocalImportException) {
                problemInput.value = e.message ?: "导入模型失败，请重试。"
            } catch (e: IOException) {
                problemInput.value = "无法读取所选文件：${e.message ?: "请重试"}"
            }
        }
    }

    /** First local model imported on a fresh install creates and opens its first chat. */
    fun started(key: HfModel) {
        viewModelScope.launch {
            val seen = firstRunSeenNow.filterNotNull().first()
            if (seen || firstChatMade) return@launch
            firstChatMade = true
            val id = startChat?.invoke(key)
            markFirstRunSeen()
            if (id != null) {
                val ignored = chatEvents.trySend(id)
                ignored.isSuccess
            }
        }
    }

    fun fit(row: ModelEntry, scope: CoroutineScope): StateFlow<FitView?> = rows.fit(row, scope)

    fun size(row: ModelEntry, scope: CoroutineScope): StateFlow<SizeText?> = rows.size(row, scope)

    fun exactFit(row: ModelEntry, fit: FitView) = rows.exactFit(row, fit)

    fun state(row: ModelEntry, scope: CoroutineScope): StateFlow<RowState?> = rows.state(row, scope)

    fun lastUsed(entry: ModelEntry): String = Format.usedAgo(entry.lastUsed, clock(), zone)

    fun askRemove(model: LibraryModel) {
        if (served() == model.key) pendingStopServingInput.value = model else pendingRemoveInput.value = model
    }

    fun dismissRemove() {
        pendingRemoveInput.value = null
    }

    fun dismissStopServing() {
        pendingStopServingInput.value = null
    }

    fun confirmStopServing() {
        val model = pendingStopServingInput.value ?: return
        pendingStopServingInput.value = null
        viewModelScope.launch {
            stopServing()
            remove(model)
        }
    }

    fun dismissProblem() {
        problemInput.value = null
    }

    fun confirmRemove() {
        val model = pendingRemoveInput.value ?: return
        pendingRemoveInput.value = null
        if (served() == model.key) {
            pendingStopServingInput.value = model
            return
        }
        viewModelScope.launch { remove(model) }
    }

    private suspend fun remove(model: LibraryModel) {
        if (!models.remove(model.key)) problemInput.value = "无法移除 ${model.name}，请重试。"
    }

    companion object {
        const val MIN_QUERY = 2
        private const val QUERY_KEY = "models_query"
        private const val STOP_TIMEOUT = 5_000L
    }
}
