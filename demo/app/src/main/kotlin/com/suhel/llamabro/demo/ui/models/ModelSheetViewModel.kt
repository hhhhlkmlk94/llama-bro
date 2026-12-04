package com.suhel.llamabro.demo.ui.models

import android.net.Uri
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.suhel.llamabro.demo.designsystem.components.DownloadView
import com.suhel.llamabro.demo.designsystem.components.MarkdownBlocks
import com.suhel.llamabro.demo.models.Cached
import com.suhel.llamabro.demo.models.Capability
import com.suhel.llamabro.demo.models.DeviceFacts
import com.suhel.llamabro.demo.models.FitView
import com.suhel.llamabro.demo.models.HubCard
import com.suhel.llamabro.demo.models.ImportProgress
import com.suhel.llamabro.demo.models.LinkTarget
import com.suhel.llamabro.demo.models.LocalImportException
import com.suhel.llamabro.demo.models.ModelLibrary
import com.suhel.llamabro.demo.models.SizeTier
import com.suhel.llamabro.hub.HfModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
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
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.IOException
import kotlin.coroutines.CoroutineContext

enum class SheetMode { Basic, Advanced }

@Immutable
data class CardHeader(
    val name: String,
    val maker: String?,
    val repo: String,
    val capabilities: List<Capability>,
    val fit: FitView?,
    val makerReserved: Boolean = false,
)

@Immutable
data class CardState(val text: String?)

@Immutable
data class TierView(
    val tier: SizeTier,
    val quant: String?,
    val bytes: Long?,
    val fit: FitView?,
    val missing: Boolean = false,
    val onPhone: Boolean = false,
    val note: String? = null,
) {
    val reserved: Boolean get() = quant == null && !missing
}

@Immutable
data class QuantView(
    val quant: String,
    val bytes: Long,
    val fit: FitView?,
    val recommended: Boolean,
    val onPhone: Boolean,
)

@Immutable
sealed interface ChoiceNotice {
    data class Failed(val retryable: Boolean) : ChoiceNotice

    data class OtherSizes(val retryable: Boolean) : ChoiceNotice

    data object NoFile : ChoiceNotice
}

@Immutable
data class ChoiceView(
    val mode: SheetMode,
    val tiers: List<TierView>,
    val quants: List<QuantView>,
    val selected: String?,
    val readerBytes: Long?,
    val notice: ChoiceNotice? = null,
    val alreadyHere: String? = null,
)

@Immutable
sealed interface PageView {
    data object Unknown : PageView

    data class Markdown(val blocks: MarkdownBlocks) : PageView

    data object None : PageView

    data class Failed(val retryable: Boolean) : PageView
}

@Immutable
sealed interface CardFoot {
    data class Get(val lead: String, val enabled: Boolean, val time: String? = null) : CardFoot {
        val label: String get() = listOfNotNull(lead, time).joinToString(" · ")
    }

    data class Download(val view: DownloadView) : CardFoot

    data class OnPhone(val another: Boolean) : CardFoot

    data object CantChat : CardFoot
}

/** Local model file and optional multimodal projector details shown inside [ModelCardSheet]. */
@Immutable
data class LocalFilesView(
    val modelFileName: String,
    val modelBytes: Long,
    val mmprojFileName: String? = null,
    val mmprojBytes: Long = 0L,
    val mmprojProgress: ImportProgress? = null,
)

@Immutable
data class CardView(
    val header: CardHeader,
    val state: CardState,
    val choice: ChoiceView?,
    val page: PageView,
    val foot: CardFoot,
    val localFiles: LocalFilesView? = null,
)

sealed interface CancelAsk {
    data class Confirm(val text: String) : CancelAsk

    data object Done : CancelAsk
}

/**
 * View model for a local model's detail card: displays capabilities, fit, local GGUF file info, and supports
 * importing or removing a multimodal projector (`mmproj`) GGUF file.
 */
@Suppress("LongParameterList", "TooManyFunctions", "UnusedPrivateProperty")
@OptIn(ExperimentalCoroutinesApi::class)
class ModelSheetViewModel(
    val row: ModelEntry,
    private val hub: HubCard,
    private val models: ModelLibrary,
    private val facts: suspend () -> DeviceFacts,
    private val onExactFit: (FitView) -> Unit = {},
    startTier: SizeTier? = null,
    private val work: CoroutineContext = Dispatchers.Default,
    val asksForNotifications: Boolean = true,
    private val related: suspend (String) -> LinkTarget = { LinkTarget.Browser(it) },
) : ViewModel() {
    private val repo = row.repo.lowercase()
    private val cards = CardViews(row, startTier)

    private val modeInput = MutableStateFlow(SheetMode.Basic)
    private val pickInput = MutableStateFlow<String?>(null)
    private val choosingInput = MutableStateFlow(false)
    private val problemInput = MutableStateFlow<String?>(null)
    private val askingInput = MutableStateFlow<CancelQuestion?>(null)
    private val openingInput = MutableStateFlow<String?>(null)
    private val openedTargets = Channel<LinkTarget>(Channel.BUFFERED)
    private val importingMmprojInput = MutableStateFlow(false)

    private val here: Flow<RepoHere> =
        models.library
            .map { onPhone ->
                val installed = onPhone.filter { it.key.repo.lowercase() == repo }
                val match = installed.firstOrNull { it.key == row.key } ?: installed.firstOrNull()
                RepoHere(
                    downloading = null,
                    onPhone = match,
                    quants = installed.mapNotNull { it.key.tag?.uppercase() }.toSet(),
                    installed = installed,
                )
            }.distinctUntilChanged()

    private val mmprojProgress: Flow<ImportProgress?> =
        combine(importingMmprojInput, models.importProgress) { busy, progress ->
            if (busy) progress else null
        }

    private val local: StateFlow<CardInputs?> =
        combine(here, mmprojProgress) { repoHere, progress ->
            val key = repoHere.onPhone?.key ?: row.key
            CardInputs(
                here = repoHere,
                download = null,
                files = Cached(null, false, null),
                localMeta = key?.let { models.localMeta(it) },
                mmprojProgress = progress,
            )
        }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val device: Flow<DeviceFacts?> = flow<DeviceFacts?> { emit(facts()) }
    private val choices: Flow<CardChoices> = combine(modeInput, pickInput, choosingInput, device, ::CardChoices)

    val view: StateFlow<CardView?> =
        combine(local.filterNotNull(), choices) { inputs, choice ->
            cards.of(inputs, PageView.None, choice)
        }.distinctUntilChanged()
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val problem: StateFlow<String?> = problemInput.asStateFlow()
    val opening: StateFlow<String?> = openingInput.asStateFlow()
    val opened: Flow<LinkTarget> = openedTargets.receiveAsFlow()
    val asking: StateFlow<String?> =
        askingInput.map { it?.text }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    fun setMode(mode: SheetMode) {
        modeInput.value = mode
    }

    fun select(quant: String) {
        pickInput.value = quant
    }

    fun retry() = Unit

    fun getAnotherSize() = Unit

    fun doneChoosing() {
        choosingInput.value = false
    }

    @Suppress("FunctionOnlyReturningConstant")
    fun get(): HfModel? = null

    fun onPhone(): HfModel? =
        local.value
            ?.here
            ?.onPhone
            ?.key ?: row.key

    /** Imports and attaches a multimodal projector (`mmproj`) GGUF file to this model. */
    fun importMmproj(uri: Uri) {
        val key = onPhone() ?: return
        if (importingMmprojInput.value) return
        problemInput.value = null
        importingMmprojInput.value = true
        viewModelScope.launch {
            try {
                models.importMmproj(key, uri)
            } catch (e: CancellationException) {
                throw e
            } catch (e: LocalImportException) {
                problemInput.value = e.message ?: "导入投影文件失败。"
            } catch (e: IOException) {
                problemInput.value = "无法读取所选文件：${e.message ?: "请重试"}"
            } finally {
                importingMmprojInput.value = false
            }
        }
    }

    /** Removes the multimodal projector (`mmproj`) attached to this model. */
    fun removeMmproj() {
        val key = onPhone() ?: return
        if (importingMmprojInput.value) return
        problemInput.value = null
        viewModelScope.launch {
            models.removeMmproj(key)
        }
    }

    fun toggle() = Unit

    fun cancel(): CancelAsk = CancelAsk.Done

    fun confirmCancel() = Unit

    fun keepDownload() {
        askingInput.value = null
    }

    fun dismissProblem() {
        problemInput.value = null
    }

    fun openLink(url: String) {
        val ignored = openedTargets.trySend(LinkTarget.Browser(url))
        ignored.isSuccess
    }

    fun leave() = Unit

    fun stay() = Unit
}
