package com.suhel.llamabro.demo.ui.library

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suhel.llamabro.demo.designsystem.components.BottomBar
import com.suhel.llamabro.demo.designsystem.components.DemoDialog
import com.suhel.llamabro.demo.designsystem.components.DemoIcons
import com.suhel.llamabro.demo.designsystem.components.Gap
import com.suhel.llamabro.demo.designsystem.components.GroupedList
import com.suhel.llamabro.demo.designsystem.components.IconAction
import com.suhel.llamabro.demo.designsystem.components.ListRow
import com.suhel.llamabro.demo.designsystem.components.LoadingSlot
import com.suhel.llamabro.demo.designsystem.components.Notice
import com.suhel.llamabro.demo.designsystem.components.PrimaryButton
import com.suhel.llamabro.demo.designsystem.components.Screen
import com.suhel.llamabro.demo.designsystem.components.Section
import com.suhel.llamabro.demo.designsystem.components.SectionNote
import com.suhel.llamabro.demo.designsystem.components.Stack
import com.suhel.llamabro.demo.designsystem.components.ThinBar
import com.suhel.llamabro.demo.designsystem.components.TopBar
import com.suhel.llamabro.demo.designsystem.components.TopBarTitle
import com.suhel.llamabro.demo.designsystem.theme.DemoType
import com.suhel.llamabro.demo.designsystem.theme.LocalDemoColors
import com.suhel.llamabro.demo.library.TextImport
import com.suhel.llamabro.demo.ui.Screens

/** What the Library page's buttons do. */
class LibraryActions(
    val onImport: () -> Unit = {},
    val onRemove: (String) -> Unit = {},
    val onRebuild: () -> Unit = {},
    val onGetEmbedder: () -> Unit = {},
    val onImportEmbedder: () -> Unit = onGetEmbedder,
    val onDismissNotice: () -> Unit = {},
    val onBack: (() -> Unit)? = null,
)

/**
 * The Library page, stateful (docs/design/rag.md): document import and local embedding GGUF import.
 */
@Composable
fun LibraryScreen(screens: Screens, onBack: (() -> Unit)?) {
    val vm = viewModel(key = "library") { screens.libraryViewModel() }
    val page by vm.page.collectAsStateWithLifecycle()
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> uri?.let(vm::import) }
    val embedderPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(vm::importEmbedder)
        }
    var removing by rememberSaveable { mutableStateOf<String?>(null) }
    val actions =
        remember(vm, picker, embedderPicker, onBack) {
            LibraryActions(
                onImport = { picker.launch(TextImport.PICKER_TYPES) },
                onRemove = { removing = it },
                onRebuild = vm::rebuild,
                onGetEmbedder = { embedderPicker.launch(arrayOf("*/*")) },
                onImportEmbedder = { embedderPicker.launch(arrayOf("*/*")) },
                onDismissNotice = vm::dismissNotice,
                onBack = onBack,
            )
        }
    LibraryContent(page, actions)
    page?.documents?.firstOrNull { it.id == removing }?.let { document ->
        RemoveDialog(
            document.title,
            onConfirm = {
                removing = null
                vm.remove(document.id)
            },
            onDismiss = { removing = null },
        )
    }
}

@Composable
fun RemoveDialog(title: String, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DemoDialog(
        removeTitle(title),
        REMOVE_TEXT,
        confirmLabel = "移除",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        dismissLabel = "取消",
        danger = true,
    )
}

internal fun removeTitle(title: String) = "移除 $title？"

internal const val REMOVE_TEXT = "其片段索引将从知识库中移除。原始文件仍保留在您的手机上，可随时重新添加。"

@Composable
fun LibraryContent(page: LibraryPage?, actions: LibraryActions, modifier: Modifier = Modifier) {
    Screen(
        topBar = {
            TopBar(
                title = { TopBarTitle("知识库") },
                start = actions.onBack?.let { back -> { IconAction(DemoIcons.Back, "返回", onClick = back) } },
            )
        },
        modifier = modifier.testTag("library_page"),
        bottomBar = {
            page?.let {
                BottomBar {
                    PrimaryButton(
                        "添加文档",
                        actions.onImport,
                        Modifier.fillMaxWidth().testTag("library_add"),
                        enabled = it.canImport,
                    )
                }
            }
        },
    ) {
        page?.let { LibraryPageContent(it, actions) }
    }
}

@Composable
private fun LibraryPageContent(page: LibraryPage, actions: LibraryActions) {
    Stack(Gap.Block) {
        Text("在本地检索您的文档。", color = LocalDemoColors.current.ink, style = DemoType.body)
        Text(INTRO, color = LocalDemoColors.current.muted, style = DemoType.bodyMedium)
    }
    EmbedderState(page.embedder, actions)
    page.mismatch?.let { Notice(it.text, Modifier.testTag("library_mismatch"), it.action, actions.onRebuild) }
    page.work?.let { Work(it) }
    page.notice?.let { Notice(it, Modifier.testTag("library_notice"), "确定", actions.onDismissNotice) }
    Section("文档") {
        if (page.documents.isEmpty()) {
            Notice("暂无文档。")
        } else {
            Documents(page.documents, actions.onRemove, removable = page.work == null && page.mismatch == null)
        }
    }
}

private const val INTRO =
    "可添加纯文本和 Markdown 文件。系统会在手机本地将其切分为片段并建立索引，数据不会离开您的设备。暂不支持 PDF。"

@Composable
private fun EmbedderState(line: EmbedderLine, actions: LibraryActions) {
    when (line) {
        is EmbedderLine.Missing -> {
            Notice(
                "文档索引需要本地嵌入模型（GGUF 格式）。",
                Modifier.testTag("library_get_embedder"),
                "导入嵌入模型",
                actions.onImportEmbedder,
            )
        }

        is EmbedderLine.Downloading -> {
            Work(WorkLine("正在导入 ${line.name}", line.progress))
        }

        is EmbedderLine.DoesNotFit -> {
            Notice(line.text, Modifier.testTag("library_no_fit"), failure = true)
        }

        EmbedderLine.Checking -> {
            Unit
        }

        is EmbedderLine.Ready -> {
            SectionNote(
                "当前索引模型：${line.name}",
                action = "更换",
                onAction = actions.onImportEmbedder,
            )
        }
    }
}

@Composable
private fun Work(work: WorkLine) {
    Stack(Gap.Inline, Modifier.testTag("library_work")) {
        Text(work.text, color = LocalDemoColors.current.ink, style = DemoType.bodyMedium)
        val progress = work.progress
        if (progress != null) ThinBar(progress, Modifier.fillMaxWidth()) else LoadingSlot(active = true)
    }
}

@Composable
private fun Documents(documents: List<DocumentRow>, onRemove: (String) -> Unit, removable: Boolean) {
    GroupedList(Modifier.testTag("library_documents")) {
        for (document in documents) {
            row(document.id) {
                ListRow(
                    document.title,
                    subtitle = document.detail,
                    end =
                        if (removable) {
                            { IconAction(DemoIcons.Close, "移除 ${document.title}", { onRemove(document.id) }) }
                        } else {
                            null
                        },
                )
            }
        }
    }
}
