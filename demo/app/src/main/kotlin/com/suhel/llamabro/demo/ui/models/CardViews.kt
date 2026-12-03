package com.suhel.llamabro.demo.ui.models

import com.suhel.llamabro.demo.designsystem.components.DownloadStage
import com.suhel.llamabro.demo.designsystem.components.DownloadView
import com.suhel.llamabro.demo.models.Cached
import com.suhel.llamabro.demo.models.Capability
import com.suhel.llamabro.demo.models.DeviceFacts
import com.suhel.llamabro.demo.models.DownloadRecord
import com.suhel.llamabro.demo.models.DownloadStatus
import com.suhel.llamabro.demo.models.FitView
import com.suhel.llamabro.demo.models.Fits
import com.suhel.llamabro.demo.models.Format
import com.suhel.llamabro.demo.models.ImportProgress
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.demo.models.LocalModelMeta
import com.suhel.llamabro.demo.models.Names
import com.suhel.llamabro.demo.models.PageFacts
import com.suhel.llamabro.demo.models.RepoFile
import com.suhel.llamabro.demo.models.SearchModel
import com.suhel.llamabro.demo.models.SizeTier
import com.suhel.llamabro.hub.HfModel

internal data class RepoHere(
    val downloading: HfModel?,
    val onPhone: LibraryModel?,
    val quants: Set<String>,
    val installed: List<LibraryModel> = listOfNotNull(onPhone),
) {
    fun file(quant: String?): LibraryModel? = installed.firstOrNull { it.key.tag.equals(quant, ignoreCase = true) }
}

internal data class RepoDownload(
    val key: HfModel,
    val status: DownloadStatus,
    val record: DownloadRecord?,
    val ahead: String?,
)

internal data class CardInputs(
    val here: RepoHere,
    val download: RepoDownload?,
    val files: Cached<List<RepoFile>>,
    val page: Cached<PageFacts> = Cached(null, false, null),
    val facts: Cached<SearchModel> = Cached(null, false, null),
    val localMeta: LocalModelMeta? = null,
    val mmprojProgress: ImportProgress? = null,
)

internal data class CardChoices(
    val mode: SheetMode = SheetMode.Basic,
    val pick: String? = null,
    val choosing: Boolean = false,
    val device: DeviceFacts? = null,
)

internal data class CardTarget(val quant: String, val bytes: Long, val modelBytes: Long = bytes)

/** Derives [CardView] for a local imported model. */
@Suppress("UnusedPrivateProperty")
internal class CardViews(private val row: ModelEntry, private val startTier: SizeTier?) {
    private sealed interface Situation {
        data object CantChat : Situation

        data class Getting(val download: RepoDownload) : Situation

        data class OnPhone(val key: HfModel, val bytes: Long?) : Situation

        data object Absent : Situation
    }

    fun of(inputs: CardInputs, page: PageView, choices: CardChoices): CardView {
        val situation = situationOf(inputs)
        val localFiles = localFilesOf(inputs)
        val (state, foot) =
            when (situation) {
                Situation.CantChat -> cantChatLine() to CardFoot.CantChat
                is Situation.Getting -> getting(situation.download)
                is Situation.OnPhone -> onPhoneLine(situation) to CardFoot.OnPhone(another = false)
                Situation.Absent -> "未导入本机" to CardFoot.Get("未导入", enabled = false)
            }
        return CardView(
            header = headerOf(inputs, choices, situation),
            state = CardState(state),
            choice = null,
            page = page,
            foot = foot,
            localFiles = localFiles,
        )
    }

    fun target(inputs: CardInputs, choice: ChoiceView?): CardTarget? {
        val files = inputs.files.value ?: return null
        val file = files.firstOrNull { it.quant == choice?.selected } ?: return null
        return CardTarget(file.quant, file.bytes + file.encoderBytes, file.bytes)
    }

    fun fit(file: RepoFile, device: DeviceFacts): FitView =
        Fits.quick(file.bytes + file.encoderBytes, speedBytes(file.bytes), device)

    private fun situationOf(inputs: CardInputs): Situation {
        val download = inputs.download
        val onPhone = inputs.here.onPhone
        val canChat = inputs.localMeta?.let { !it.isEmbedder && it.hasChatTemplate } ?: row.canChat
        return when {
            !canChat -> Situation.CantChat
            download != null && download.status != DownloadStatus.Complete -> Situation.Getting(download)
            onPhone != null -> Situation.OnPhone(onPhone.key, onPhone.totalBytes)
            else -> Situation.Absent
        }
    }

    private fun headerOf(inputs: CardInputs, choices: CardChoices, situation: Situation): CardHeader {
        val meta = inputs.localMeta
        val name = meta?.name ?: row.name
        val canChat = meta?.let { !it.isEmbedder && it.hasChatTemplate } ?: row.canChat
        val capabilities =
            if (!canChat) {
                emptyList()
            } else if (meta != null) {
                buildList {
                    if (meta.thinks) add(Capability.Thinks)
                    if (meta.takesAudio) add(Capability.Talks)
                    if (meta.takesImages) add(Capability.SeesImages)
                }
            } else {
                row.capabilities - Capability.Embeddings
            }
        val quantHere = (situation as? Situation.OnPhone)?.key?.tag
        val fit = headerFit(inputs, choices.device, quantHere)
        return CardHeader(name, maker = null, repo = row.repo, capabilities = capabilities, fit = fit)
    }

    private fun headerFit(inputs: CardInputs, device: DeviceFacts?, quantHere: String?): FitView? {
        if (device == null) return null
        inputs.here.file(quantHere)?.let { return Fits.quick(it, device) }
        inputs.here.onPhone?.let { return Fits.quick(it, device) }
        return row.size?.let { Fits.quick(it.bytes, speedBytes(it.modelBytes), device) }
    }

    private fun localFilesOf(inputs: CardInputs): LocalFilesView? {
        val meta = inputs.localMeta
        val onPhone = inputs.here.onPhone
        val modelBytes = meta?.sizeBytes ?: onPhone?.sizeBytes ?: return null
        val modelName = meta?.fileName ?: "${Names.of(onPhone?.key ?: row.key ?: return null)}.gguf"
        return LocalFilesView(
            modelFileName = modelName,
            modelBytes = modelBytes,
            mmprojFileName = meta?.mmprojFileName,
            mmprojBytes = meta?.mmprojBytes ?: onPhone?.readerBytes ?: 0L,
            mmprojProgress = inputs.mmprojProgress,
        )
    }

    private fun getting(download: RepoDownload): Pair<String?, CardFoot> {
        val chosen = download.record?.totalBytes ?: row.size?.bytes
        val view =
            DownloadViews.of(download.key, download.status, chosen, download.ahead)
                ?: DownloadView(DownloadStage.Downloading, download.key.tag.orEmpty(), 1f, "")
        return null to CardFoot.Download(view)
    }

    private fun onPhoneLine(situation: Situation.OnPhone): String {
        val tag = situation.key.tag?.takeIf { !it.equals(LOCAL_TAG, ignoreCase = true) }
        return listOfNotNull(ON_PHONE, tag, situation.bytes?.takeIf { it > 0 }?.let(Format::sizeInGb))
            .joinToString(" · ")
    }

    private fun cantChatLine(): String =
        if (Capability.Embeddings in row.capabilities || inputsHasEmbedder()) {
            "不可用于对话：这是一个文本嵌入模型"
        } else {
            "不可用于对话：该模型未包含对话模板（chat_template）"
        }

    private fun inputsHasEmbedder(): Boolean = row.repo.contains("embed", ignoreCase = true)

    private fun speedBytes(fileBytes: Long): Long =
        Fits.speedBytes(fileBytes, row.repo, row.parameters, row.activeParameters)

    private companion object {
        const val ON_PHONE = "已导入本机"
        const val LOCAL_TAG = "LOCAL"
    }
}
