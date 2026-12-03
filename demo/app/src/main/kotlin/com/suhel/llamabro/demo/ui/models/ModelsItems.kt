package com.suhel.llamabro.demo.ui.models

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import com.suhel.llamabro.demo.designsystem.components.DemoDialog
import com.suhel.llamabro.demo.designsystem.components.DemoIcons
import com.suhel.llamabro.demo.designsystem.components.DownloadPanel
import com.suhel.llamabro.demo.designsystem.components.FitLevel
import com.suhel.llamabro.demo.designsystem.components.ModelRow
import com.suhel.llamabro.demo.designsystem.testing.CountRecompositions
import com.suhel.llamabro.demo.models.Capability
import com.suhel.llamabro.demo.models.DownloadStatus
import com.suhel.llamabro.demo.models.FitView
import com.suhel.llamabro.demo.models.Format
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.demo.models.Names

// The Models page's parts that are not the page: one model as a row, its words, and the dialogs the page asks with.

/** Every row of the page is tagged so: models on the phone. */
internal const val MODEL_ROW = "model_row"

/**
 * A model as the page's one row (docs/design/models-page.md §3, D123): [ModelEntry] mapped to [ModelRow]'s typed
 * slots.
 */
@Composable
internal fun EntryRow(
    entry: ModelEntry,
    fit: FitView?,
    size: SizeText?,
    state: RowState?,
    fact: String?,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    onCancel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    CountRecompositions("model-${entry.groupKey}")
    val download = state?.download
    ModelRow(
        name = entry.name,
        fit = if (entry.canChat) fit?.label?.level() else FitLevel.CantChat,
        fitDescription = if (entry.canChat) fit?.label?.text().orEmpty() else CANT_CHAT,
        maker = entry.maker ?: Names.makerOf(entry.repo, entry.repo.substringBefore('/')).takeIf { size == null },
        size = size?.text(),
        state = stateWord(entry, state),
        capabilities = capabilities(entry),
        fact = fact,
        modifier = modifier.testTag(MODEL_ROW),
        onClick = onClick,
        download = download?.let { view -> { DownloadPanel(view, onToggle, onCancel, compact = true) } },
    )
}

/** "3.4 GB", or "约 3.4 GB" for an estimated size. */
internal fun SizeText.text(): String =
    when (this) {
        is SizeText.Exact -> Format.sizeInGb(bytes)
        is SizeText.About -> "约 ${Format.sizeInGb(bytes)}"
    }

/** The state's small mark on line 2 (§3). */
internal fun stateWord(entry: ModelEntry, state: RowState?): String? =
    when {
        entry.onPhone -> "默认".takeIf { entry.isDefault }
        state?.download != null -> null
        state?.badge == RowBadge.OnPhone -> "已在本机"
        else -> null
    }

/** Line 2's quiet last item: null for local models. */
internal fun factOf(entry: ModelEntry, fromHub: Boolean): String? =
    entry.downloads?.takeIf { fromHub && !entry.onPhone }?.let { "${Format.downloads(it)} 次下载" }

/**
 * What the row can do, as icons in the one fixed order, each with its words. A model that can't chat shows none: its
 * fit symbol already says so.
 */
internal fun capabilities(row: ModelEntry): List<Pair<ImageVector, String>> =
    if (!row.canChat) {
        emptyList()
    } else {
        Capability.entries.filter { it in row.capabilities }.map { it.icon() to it.words() }
    }

internal fun Capability.icon(): ImageVector =
    when (this) {
        Capability.Thinks -> DemoIcons.CapabilityThinks
        Capability.Talks -> DemoIcons.CapabilityTalks
        Capability.SeesImages -> DemoIcons.CapabilityImages
        Capability.Coding -> DemoIcons.CapabilityCode
        Capability.Embeddings -> DemoIcons.CapabilityEmbeddings
    }

/** What a screen reader says for each icon; the screen shows the icon alone (D123). */
internal fun Capability.words(): String =
    when (this) {
        Capability.Thinks -> "深度思考"
        Capability.Talks -> "语音对话"
        Capability.SeesImages -> "图像理解"
        Capability.Coding -> "代码能力"
        Capability.Embeddings -> "文本嵌入"
    }

internal const val CANT_CHAT = "不可用于对话"

/** A model on the phone as the remove dialog names it: its name and what removing it frees. */
internal fun ModelEntry.libraryModel(): LibraryModel? =
    key?.let {
        val total = size?.bytes ?: 0L
        val model = size?.modelBytes ?: total
        LibraryModel(it, name, model, lastUsed, isDefault, readerBytes = total - model)
    }

internal fun DownloadStatus.Downloading.fraction(): Float = bytesDone.toFloat() / bytesTotal.coerceAtLeast(1)

/** Asks first: the model named, and what removing it frees. */
@Composable
internal fun RemoveDialog(model: LibraryModel, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DemoDialog(
        title = "移除 ${keepSizeWithName(model.name)}？",
        text = "将释放 ${Format.sizeInGb(model.totalBytes)} 空间。之后可随时从本地重新导入。",
        confirmLabel = "移除",
        onConfirm = onConfirm,
        dismissLabel = "保留",
        onDismiss = onDismiss,
        danger = true,
    )
}

/** A swipe on the model being served: asks to stop serving first. */
@Composable
internal fun StopServingToRemoveDialog(model: LibraryModel, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DemoDialog(
        title = "停止为 ${keepSizeWithName(model.name)} 提供服务并删除？",
        text = "正在通过 Wi-Fi 使用它的设备将会断开连接。删除后将释放 ${Format.sizeInGb(model.totalBytes)} 空间。",
        confirmLabel = "停止并删除",
        onConfirm = onConfirm,
        dismissLabel = "保留",
        onDismiss = onDismiss,
        danger = true,
    )
}

/**
 * [name] with a no-break space before its last word, so a title never breaks the name from its size.
 */
internal fun keepSizeWithName(name: String): String {
    val at = name.lastIndexOf(' ')
    return if (at <= 0) name else name.substring(0, at) + NO_BREAK_SPACE + name.substring(at + 1)
}

private const val NO_BREAK_SPACE = '\u00A0'

/** Cancel download confirmation dialog (kept for compatibility). */
@Composable
internal fun CancelDialog(question: CancelQuestion, onConfirm: () -> Unit, onKeep: () -> Unit) {
    DemoDialog(
        title = "取消下载？",
        text = question.text,
        confirmLabel = "取消下载",
        onConfirm = onConfirm,
        dismissLabel = "保留",
        onDismiss = onKeep,
        danger = true,
    )
}
