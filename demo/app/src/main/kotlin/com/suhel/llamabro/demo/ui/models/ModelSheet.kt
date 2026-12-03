package com.suhel.llamabro.demo.ui.models

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suhel.llamabro.demo.designsystem.components.DemoDialog
import com.suhel.llamabro.demo.designsystem.components.DemoIcons
import com.suhel.llamabro.demo.designsystem.components.DemoSheet
import com.suhel.llamabro.demo.designsystem.components.DemoSheetState
import com.suhel.llamabro.demo.designsystem.components.DownloadPanel
import com.suhel.llamabro.demo.designsystem.components.DownloadStage
import com.suhel.llamabro.demo.designsystem.components.DownloadView
import com.suhel.llamabro.demo.designsystem.components.FadeThrough
import com.suhel.llamabro.demo.designsystem.components.Gap
import com.suhel.llamabro.demo.designsystem.components.GroupedList
import com.suhel.llamabro.demo.designsystem.components.IconAction
import com.suhel.llamabro.demo.designsystem.components.Inline
import com.suhel.llamabro.demo.designsystem.components.ListRow
import com.suhel.llamabro.demo.designsystem.components.LoadingSlot
import com.suhel.llamabro.demo.designsystem.components.ModelFactsLine
import com.suhel.llamabro.demo.designsystem.components.Notice
import com.suhel.llamabro.demo.designsystem.components.OnGutter
import com.suhel.llamabro.demo.designsystem.components.PrimaryButton
import com.suhel.llamabro.demo.designsystem.components.QuietButton
import com.suhel.llamabro.demo.designsystem.components.ReserveTallest
import com.suhel.llamabro.demo.designsystem.components.Section
import com.suhel.llamabro.demo.designsystem.components.Stack
import com.suhel.llamabro.demo.designsystem.components.ThinBar
import com.suhel.llamabro.demo.designsystem.components.Unfold
import com.suhel.llamabro.demo.designsystem.components.isLargeText
import com.suhel.llamabro.demo.designsystem.components.rememberDemoSheetState
import com.suhel.llamabro.demo.designsystem.theme.DemoSize
import com.suhel.llamabro.demo.designsystem.theme.DemoSpacing
import com.suhel.llamabro.demo.designsystem.theme.DemoType
import com.suhel.llamabro.demo.designsystem.theme.LocalDemoColors
import com.suhel.llamabro.demo.models.FitView
import com.suhel.llamabro.demo.models.Format
import com.suhel.llamabro.demo.models.ImportProgress
import com.suhel.llamabro.demo.models.SizeTier
import com.suhel.llamabro.demo.ui.Screens
import com.suhel.llamabro.hub.HfModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Local model card sheet route: shows local files, allows importing/removing `mmproj`, and starting a chat. */
@Composable
internal fun ModelSheetRoute(
    screens: Screens,
    row: ModelEntry,
    place: CardPlace,
    onStarted: (HfModel) -> Unit,
    onDismiss: () -> Unit,
    onChatWith: ((HfModel) -> Unit)?,
    onExactFit: (FitView) -> Unit = {},
    startTier: SizeTier? = null,
) {
    val viewModel =
        viewModel(viewModelStoreOwner = place.owner) {
            screens.modelSheetViewModel(row, onExactFit, startTier)
        }
    val view by viewModel.view.collectAsStateWithLifecycle()
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val asking by viewModel.asking.collectAsStateWithLifecycle()
    val opening by viewModel.opening.collectAsStateWithLifecycle()
    val sheet = rememberDemoSheetState()
    val scope = rememberCoroutineScope()
    val closer = remember(sheet, scope) { CardCloser(sheet, scope) }
    val close = { then: () -> Unit -> closer.close(view, then = then) }
    val leave = { then: () -> Unit ->
        viewModel.leave()
        closer.close(view, onCaught = viewModel::stay, then = then)
    }
    val mmprojPicker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(viewModel::importMmproj)
        }
    LaunchedEffect(viewModel) { viewModel.stay() }
    val actions =
        remember(viewModel, onChatWith, onDismiss, place, onStarted, mmprojPicker) {
            CardActions(
                onMode = viewModel::setMode,
                onSelect = viewModel::select,
                onGet = { viewModel.get()?.let(onStarted) },
                onRetry = viewModel::retry,
                onToggle = viewModel::toggle,
                onCancel = { viewModel.cancel() },
                onConfirmCancel = viewModel::confirmCancel,
                onKeep = viewModel::keepDownload,
                onAnotherSize = viewModel::getAnotherSize,
                onDoneChoosing = viewModel::doneChoosing,
                onDismissProblem = viewModel::dismissProblem,
                onStartChat = {
                    viewModel.onPhone()?.let { key ->
                        close {
                            onChatWith?.invoke(key)
                            onDismiss()
                        }
                    }
                },
                onBack = place.onBack?.let { back -> { leave(back) } },
                onLink = viewModel::openLink,
                onImportMmproj = { mmprojPicker.launch(arrayOf("*/*")) },
                onRemoveMmproj = viewModel::removeMmproj,
            )
        }
    closer.shown(view)?.let {
        ModelCardSheet(
            it,
            actions,
            onDismiss,
            sheet,
            problem,
            asking,
            chatWith = onChatWith != null,
            opening = opening,
        )
    }
}

@Stable
internal class CardCloser(private val sheet: DemoSheetState, private val scope: CoroutineScope) {
    private var frozen by mutableStateOf<CardView?>(null)

    fun shown(live: CardView?): CardView? = frozen ?: live

    private var closing = false

    fun close(now: CardView?, onCaught: () -> Unit = {}, then: () -> Unit) {
        if (closing) return
        closing = true
        frozen = now
        scope.launch {
            try {
                sheet.hideThenDismiss(then)
            } finally {
                closing = false
                if (sheet.isVisible) {
                    frozen = null
                    onCaught()
                }
            }
        }
    }
}

/** What the card's controls do. */
@Immutable
class CardActions(
    val onMode: (SheetMode) -> Unit = {},
    val onSelect: (String) -> Unit = {},
    val onGet: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onToggle: () -> Unit = {},
    val onCancel: () -> Unit = {},
    val onConfirmCancel: () -> Unit = {},
    val onKeep: () -> Unit = {},
    val onAnotherSize: () -> Unit = {},
    val onDoneChoosing: () -> Unit = {},
    val onDismissProblem: () -> Unit = {},
    val onStartChat: () -> Unit = {},
    val onBack: (() -> Unit)? = null,
    val onOpenInBrowser: () -> Unit = {},
    val onLink: (String) -> Unit = {},
    val onImportMmproj: () -> Unit = {},
    val onRemoveMmproj: () -> Unit = {},
)

@Composable
fun ModelCardSheet(
    view: CardView,
    actions: CardActions,
    onDismiss: () -> Unit,
    state: DemoSheetState = rememberDemoSheetState(),
    problem: String? = null,
    asking: String? = null,
    chatWith: Boolean = true,
    opening: String? = null,
) {
    DemoSheet(
        onDismissRequest = onDismiss,
        expandable = true,
        state = state,
        pinned = { CardFootView(view.foot, actions, chatWith) },
    ) {
        val back = actions.onBack
        BackHandler(enabled = back != null) { back?.invoke() }
        CardBody(view, actions, problem, opening)
    }
    if (asking != null) {
        DemoDialog(
            title = "取消下载？",
            text = asking,
            confirmLabel = "取消下载",
            onConfirm = actions.onConfirmCancel,
            onDismiss = actions.onKeep,
            dismissLabel = "保留",
            danger = true,
        )
    }
}

@Composable
fun ColumnScope.CardBody(view: CardView, actions: CardActions, problem: String? = null, opening: String? = null) {
    HeaderPart(view.header, actions)
    Unfold(view.state.text) { text ->
        FadeThrough(text, Modifier.fillMaxWidth().padding(top = DemoSpacing.block)) { shown ->
            Text(
                shown,
                Modifier.fillMaxWidth().testTag("sheet_state"),
                color = LocalDemoColors.current.muted,
                style = DemoType.bodyMedium,
            )
        }
    }
    if (problem != null) {
        Notice(
            problem,
            Modifier.testTag("sheet_problem"),
            action = "确定",
            onAction = actions.onDismissProblem,
            inset = false,
            failure = true,
        )
    }
    if (opening != null) {
        Notice("正在打开 $opening…", Modifier.testTag("sheet_opening"), inset = false)
    }
    view.localFiles?.let { files -> LocalFilesPart(files, actions) }
}

@Composable
private fun LocalFilesPart(files: LocalFilesView, actions: CardActions) {
    Stack(Gap.Block, Modifier.fillMaxWidth().padding(top = DemoSpacing.item).testTag("local_files")) {
        Section("本地文件") {
            GroupedList {
                row {
                    ListRow(
                        "主模型文件",
                        subtitle = files.modelFileName,
                        trailing = Format.sizeInGb(files.modelBytes),
                    )
                }
                row {
                    val hasMmproj = files.mmprojFileName != null
                    val subtitle =
                        if (hasMmproj) {
                            "${files.mmprojFileName} · ${Format.sizeInGb(files.mmprojBytes)}"
                        } else {
                            "未导入 · 如需视觉或语音理解可导入对应 mmproj.gguf"
                        }
                    ListRow(
                        "多模态投影文件 (mmproj)",
                        subtitle = subtitle,
                        onClick = if (files.mmprojProgress == null) actions.onImportMmproj else null,
                        control = {
                            if (files.mmprojProgress == null) {
                                Inline(Gap.Inline) {
                                    if (hasMmproj) {
                                        QuietButton("移除", actions.onRemoveMmproj, destructive = true)
                                    } else {
                                        QuietButton("导入", actions.onImportMmproj)
                                    }
                                }
                            }
                        },
                    )
                }
            }
        }
        files.mmprojProgress?.let { progress -> MmprojProgressBanner(progress) }
    }
}

@Composable
private fun MmprojProgressBanner(progress: ImportProgress) {
    val colors = LocalDemoColors.current
    val label =
        if (progress.totalBytes != null) {
            "正在导入投影文件 ${progress.fileName} (${Format.arrived(progress.bytesCopied, progress.totalBytes)})"
        } else {
            "正在导入投影文件 ${progress.fileName}…"
        }
    Stack(Gap.Inline, Modifier.fillMaxWidth().testTag("mmproj_progress")) {
        Text(label, color = colors.ink, style = DemoType.bodyMedium)
        val fraction = progress.fraction
        if (fraction != null) {
            ThinBar(fraction, Modifier.fillMaxWidth())
        } else {
            LoadingSlot(active = true)
        }
    }
}

@Composable
fun ColumnScope.CardFootView(foot: CardFoot, actions: CardActions, chatWith: Boolean = true) {
    val through = @Composable {
        FadeThrough(foot, Modifier.fillMaxWidth(), contentKey = { it::class }) { shown ->
            FootOf(shown, actions, chatWith)
        }
    }
    if (isLargeText()) {
        ReserveTallest(largeFootKinds(foot, chatWith), Modifier.fillMaxWidth()) { through() }
    } else {
        through()
    }
}

private fun largeFootKinds(foot: CardFoot, chatWith: Boolean): List<@Composable () -> Unit> {
    val none = CardActions()
    val panel = (foot as? CardFoot.Download)?.view ?: RESERVE_PANEL
    return listOf(
        { FootOf(CardFoot.OnPhone(another = false), none, chatWith) },
        { FootOf(CardFoot.Download(panel), none, chatWith) },
        { FootOf(CardFoot.CantChat, none, chatWith) },
    )
}

private val RESERVE_PANEL =
    DownloadView(DownloadStage.Downloading, "Q4_K_M", 0f, "0.9 / 3.4 GB · 剩余 4 分钟")

@Composable
private fun FootOf(foot: CardFoot, actions: CardActions, chatWith: Boolean) {
    when (foot) {
        is CardFoot.Get -> {
            OnGutter {
                PrimaryButton(
                    foot.label,
                    actions.onGet,
                    Modifier.fillMaxWidth().testTag("get_button"),
                    enabled = foot.enabled,
                    maxLines = 1,
                    subtle = true,
                )
            }
        }

        is CardFoot.Download -> {
            DownloadPanel(foot.view, actions.onToggle, actions.onCancel, Modifier.testTag("sheet_download"))
        }

        is CardFoot.OnPhone -> {
            OnGutter { Column { OnPhoneActions(chatWith, actions) } }
        }

        CardFoot.CantChat -> {
            OnGutter { FootLine("该模型不支持对话（仅用于嵌入）", Modifier.testTag("cant_chat")) }
        }
    }
}

@Composable
private fun OnPhoneActions(chatWith: Boolean, actions: CardActions) {
    if (chatWith) {
        PrimaryButton(
            "开始对话",
            actions.onStartChat,
            Modifier.fillMaxWidth().testTag("chat_with"),
            maxLines = 1,
            subtle = true,
        )
    } else {
        FootLine("当前对话已可使用此模型")
    }
}

@Composable
private fun FootLine(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().heightIn(min = DemoSize.button), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = LocalDemoColors.current.muted, style = DemoType.bodyMedium)
    }
}

@Composable
private fun HeaderPart(header: CardHeader, actions: CardActions) {
    val colors = LocalDemoColors.current
    Stack(Gap.Inline, Modifier.fillMaxWidth().testTag("card_header")) {
        CardTopRow(actions)
        Text(header.name, color = colors.ink, style = DemoType.cardTitle)
        ModelFactsLine(
            header.maker,
            header.capabilities.map { it.icon() to it.words() },
            Modifier.heightIn(min = DemoSize.fitSymbol).testTag("card_facts"),
            fit = header.fit?.label?.level(),
            fitDescription =
                header.fit
                    ?.label
                    ?.text()
                    .orEmpty(),
        )
    }
}

@Composable
private fun CardTopRow(actions: CardActions) {
    if (actions.onBack == null) return
    Row(Modifier.fillMaxWidth().testTag("card_top_row"), verticalAlignment = Alignment.CenterVertically) {
        IconAction(DemoIcons.Back, "返回", actions.onBack, Modifier.testTag("card_back"), small = true)
        Spacer(Modifier.weight(1f))
    }
}
