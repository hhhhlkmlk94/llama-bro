package com.suhel.llamabro.demo.ui.models

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyItemScope
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suhel.llamabro.demo.data.settings.FiltersChange
import com.suhel.llamabro.demo.data.settings.SearchFilters
import com.suhel.llamabro.demo.designsystem.components.DemoFab
import com.suhel.llamabro.demo.designsystem.components.DemoIcons
import com.suhel.llamabro.demo.designsystem.components.FadeThrough
import com.suhel.llamabro.demo.designsystem.components.Gap
import com.suhel.llamabro.demo.designsystem.components.GapAbove
import com.suhel.llamabro.demo.designsystem.components.IconAction
import com.suhel.llamabro.demo.designsystem.components.LazyStack
import com.suhel.llamabro.demo.designsystem.components.ListHomeScreen
import com.suhel.llamabro.demo.designsystem.components.LoadingSlot
import com.suhel.llamabro.demo.designsystem.components.Notice
import com.suhel.llamabro.demo.designsystem.components.SearchField
import com.suhel.llamabro.demo.designsystem.components.SectionLabel
import com.suhel.llamabro.demo.designsystem.components.Stack
import com.suhel.llamabro.demo.designsystem.components.SwipeToRemove
import com.suhel.llamabro.demo.designsystem.components.ThinBar
import com.suhel.llamabro.demo.designsystem.components.TopBar
import com.suhel.llamabro.demo.designsystem.components.TopBarTitle
import com.suhel.llamabro.demo.designsystem.components.Unfold
import com.suhel.llamabro.demo.designsystem.components.listItemMotion
import com.suhel.llamabro.demo.designsystem.theme.DemoShapes
import com.suhel.llamabro.demo.designsystem.theme.DemoSize
import com.suhel.llamabro.demo.designsystem.theme.DemoType
import com.suhel.llamabro.demo.designsystem.theme.LocalDemoColors
import com.suhel.llamabro.demo.models.Format
import com.suhel.llamabro.demo.models.ImportProgress
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.demo.ui.Screens
import com.suhel.llamabro.hub.HfModel
import kotlinx.coroutines.flow.drop

private const val INTRO = "intro"

internal const val MODELS_INTRO = "导入本地 GGUF 模型即可开始对话。模型完全在您的手机本地运行，私密且离线。"
internal const val MODELS_SEARCH = "models_search"
internal const val IMPORT_MODEL_BUTTON = "import_local_model"
internal const val ON_THIS_PHONE = "本机模型"
internal const val EMPTY_LOCAL_MODELS = "手机上还没有本地模型。点击右下角「导入本地模型」选择 .gguf 文件。"
internal const val NO_MATCHING_LOCAL_MODELS = "没有匹配的本地模型。"

/**
 * The Models page: manages locally imported GGUF models, supports searching within imported models, importing new
 * local `.gguf` files, opening model details, and removing models.
 */
@Composable
fun ModelsRoute(
    screens: Screens,
    initialQuery: String,
    onBack: (() -> Unit)?,
    onChatWith: (HfModel) -> Unit,
    onOpenChat: (Long) -> Unit,
    initialIntro: Boolean? = null,
) {
    val viewModel =
        viewModel(key = "models") { screens.modelsViewModel(initialQuery, initialIntro, createSavedStateHandle()) }
    val picker =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            uri?.let(viewModel::importModel)
        }
    ModelsHost(
        viewModel,
        onBack,
        onOpenChat,
        onImport = { picker.launch(arrayOf("*/*")) },
    ) { row ->
        ModelCardStack(
            screens,
            row,
            onStarted = viewModel::started,
            onDismiss = viewModel::dismiss,
            onChatWith = onChatWith,
            onExactFit = viewModel::exactFit,
        )
    }
}

/** The page over a view model: [card] draws the open row's card; each row reads its own flows. */
@Composable
internal fun ModelsHost(
    viewModel: ModelsViewModel,
    onBack: (() -> Unit)?,
    onOpenChat: (Long) -> Unit = {},
    onImport: () -> Unit = {},
    card: @Composable (ModelEntry) -> Unit = {},
) {
    val browse by viewModel.browse.collectAsStateWithLifecycle()
    val intro by viewModel.intro.collectAsStateWithLifecycle()
    val search by viewModel.search.collectAsStateWithLifecycle()
    val searching by viewModel.searching.collectAsStateWithLifecycle()
    val importing by viewModel.importing.collectAsStateWithLifecycle()
    val pendingRemove by viewModel.pendingRemove.collectAsStateWithLifecycle()
    val pendingStopServing by viewModel.pendingStopServing.collectAsStateWithLifecycle()
    val problem by viewModel.problem.collectAsStateWithLifecycle()
    val opened by viewModel.opened.collectAsStateWithLifecycle()
    val openChat by rememberUpdatedState(onOpenChat)
    LaunchedEffect(viewModel) { viewModel.chatOpened.collect { openChat(it) } }

    val actions =
        remember(viewModel, onImport) {
            ModelsActions(
                onQuery = viewModel::setQuery,
                onFocus = viewModel::setFocused,
                onSubmit = viewModel::submit,
                onLeaveSearch = viewModel::leaveSearch,
                onImport = onImport,
                onRemove = { entry -> entry.libraryModel()?.let(viewModel::askRemove) },
                onConfirmRemove = viewModel::confirmRemove,
                onDismissRemove = viewModel::dismissRemove,
                onConfirmStopServing = viewModel::confirmStopServing,
                onDismissStopServing = viewModel::dismissStopServing,
                onDismissProblem = viewModel::dismissProblem,
            )
        }
    ModelsScreen(
        ModelsPage(
            browse = browse,
            search = search,
            searching = searching,
            fetching = importing != null,
            problem = problem,
            pendingRemove = pendingRemove,
            intro = intro == true,
            pendingStopServing = pendingStopServing,
            importing = importing,
        ),
        actions,
        onBack,
    ) { entry, _, modifier -> PageRow(viewModel, entry, modifier) }
    opened?.let { card(it) }
}

@Composable
private fun PageRow(viewModel: ModelsViewModel, entry: ModelEntry, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val fit by remember(ModelEntry.listKey(entry)) { viewModel.fit(entry, scope) }.collectAsStateWithLifecycle()
    val sizeKey = entry.key?.toString() ?: entry.repo.lowercase()
    val size by remember(sizeKey) { viewModel.size(entry, scope) }.collectAsStateWithLifecycle()
    val repoState by remember(entry.repo.lowercase()) { viewModel.state(entry, scope) }.collectAsStateWithLifecycle()
    val state = repoState.takeIf { !entry.onPhone }
    EntryRow(
        entry,
        fit,
        size,
        state,
        fact = null,
        onClick = { viewModel.open(entry) },
        onToggle = { viewModel.downloads.toggle(entry) },
        onCancel = { viewModel.downloads.cancel(entry) },
        modifier = modifier,
    )
}

/** What the page draws, read from the view model's flows. */
@Immutable
data class ModelsPage(
    val browse: Browse?,
    val search: SearchView,
    val searching: Boolean,
    val fetching: Boolean = false,
    val problem: String? = null,
    val pendingRemove: LibraryModel? = null,
    val cancelQuestion: CancelQuestion? = null,
    val intro: Boolean = browse?.intro == true,
    val filters: SearchFilters = SearchFilters(),
    val pendingStopServing: LibraryModel? = null,
    val importing: ImportProgress? = null,
)

/** What the page's controls do. */
@Immutable
class ModelsActions(
    val onQuery: (String) -> Unit = {},
    val onFocus: (Boolean) -> Unit = {},
    val onSubmit: () -> Unit = {},
    val onRecent: (String) -> Unit = {},
    val onLeaveSearch: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onImport: () -> Unit = {},
    val onRemove: (ModelEntry) -> Unit = {},
    val onConfirmRemove: () -> Unit = {},
    val onDismissRemove: () -> Unit = {},
    val onConfirmStopServing: () -> Unit = {},
    val onDismissStopServing: () -> Unit = {},
    val onDismissProblem: () -> Unit = {},
    val onConfirmCancel: () -> Unit = {},
    val onKeepDownload: () -> Unit = {},
    val onFilters: (FiltersChange) -> Unit = {},
)

/** Draws one model's row. */
typealias RowSlot = @Composable (entry: ModelEntry, fromHub: Boolean, modifier: Modifier) -> Unit

/** The Models page, stateless: top bar, local search field, import progress/errors, list, and Import FAB. */
@Composable
fun ModelsScreen(
    page: ModelsPage,
    actions: ModelsActions,
    onBack: (() -> Unit)?,
    modifier: Modifier = Modifier,
    row: RowSlot,
) {
    val focus = LocalFocusManager.current
    val leaveSearch = {
        focus.clearFocus()
        actions.onLeaveSearch()
    }
    BackHandler(enabled = page.searching, onBack = leaveSearch)
    val back = if (page.searching) leaveSearch else onBack
    var explaining by rememberSaveable { mutableStateOf(false) }
    ListHomeScreen(
        topBar = {
            TopBar(
                title = { TopBarTitle("模型", light = true) },
                start = { BackSlot(back) },
            )
        },
        header = {
            SearchField(
                page.search.query,
                actions.onQuery,
                "搜索本地模型",
                Modifier
                    .fillMaxWidth()
                    .testTag(MODELS_SEARCH)
                    .onFocusChanged { actions.onFocus(it.hasFocus) },
                onSearch = actions.onSubmit,
                loading = page.fetching,
            )
            Unfold(page.importing) { progress -> ImportProgressBanner(progress) }
            Unfold(page.problem) { text ->
                Notice(
                    text,
                    Modifier.testTag("models_problem"),
                    action = "确定",
                    onAction = actions.onDismissProblem,
                    failure = true,
                )
            }
        },
        modifier = modifier.testTag("models"),
        fab = {
            if (page.importing == null) {
                DemoFab(
                    "导入本地模型",
                    DemoIcons.Plus,
                    actions.onImport,
                    Modifier.testTag(IMPORT_MODEL_BUTTON),
                )
            }
        },
        gutter = true,
    ) { bars ->
        val intro = page.intro && !page.searching
        ModelsList(modelsItems(page), page.searching, actions, row, bars, intro) { explaining = true }
    }
    page.pendingRemove?.let { RemoveDialog(it, actions.onConfirmRemove, actions.onDismissRemove) }
    page.pendingStopServing?.let {
        StopServingToRemoveDialog(it, actions.onConfirmStopServing, actions.onDismissStopServing)
    }
    if (explaining) WhatsAModelDialog(onDismiss = { explaining = false })
}

@Composable
private fun ImportProgressBanner(progress: ImportProgress) {
    val colors = LocalDemoColors.current
    val label =
        if (progress.totalBytes != null) {
            "正在导入 ${progress.fileName} (${Format.arrived(progress.bytesCopied, progress.totalBytes)})"
        } else {
            "正在导入 ${progress.fileName}…"
        }
    Stack(Gap.Inline, Modifier.fillMaxWidth().testTag("import_progress")) {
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
private fun BackSlot(back: (() -> Unit)?) {
    val go by rememberUpdatedState(back)
    FadeThrough(back != null, Modifier.size(DemoSize.target)) { shown ->
        if (shown) IconAction(DemoIcons.Back, "返回", onClick = { go?.invoke() })
    }
}

/** One item of the page's list, keyed so it keeps its place and motion across both modes. */
@Immutable
internal sealed interface ModelsItem {
    val key: String

    sealed interface Single : ModelsItem

    data class Label(val text: String, val note: String? = null) : Single {
        override val key get() = "label:$text"
    }

    data class Row(val entry: ModelEntry) : Single {
        override val key get() = ModelEntry.listKey(entry)
    }

    data class Line(
        override val key: String,
        val text: String,
        val action: String? = null,
        val does: LineAction = LineAction.None,
    ) : Single
}

/** What a [ModelsItem.Line]'s action does. */
internal enum class LineAction {
    None,
    Import,
}

/** The page's list in order, a pure function of [page]. */
internal fun modelsItems(page: ModelsPage): List<ModelsItem> {
    val items = mutableListOf<ModelsItem>()
    val browse = page.browse
    if (page.searching) {
        val search = page.search
        if (search.onPhone.isEmpty()) {
            val message = if (search.query.isBlank()) EMPTY_LOCAL_MODELS else NO_MATCHING_LOCAL_MODELS
            val action = if (search.query.isBlank()) "导入本地模型" else null
            val does = if (search.query.isBlank()) LineAction.Import else LineAction.None
            items += ModelsItem.Line("empty_search", message, action, does)
        } else {
            items.group(ON_THIS_PHONE, browse?.storage?.let(::storageNote), search.onPhone)
        }
    } else if (browse != null) {
        if (browse.onPhone.isEmpty()) {
            items += ModelsItem.Line("empty", EMPTY_LOCAL_MODELS, "导入本地模型", LineAction.Import)
        } else {
            items.group(ON_THIS_PHONE, browse.storage?.let(::storageNote), browse.onPhone)
        }
    }
    return items.distinctBy { it.key }
}

private fun MutableList<ModelsItem>.group(label: String, note: String?, entries: List<ModelEntry>) {
    if (entries.isEmpty()) return
    add(ModelsItem.Label(label, note))
    entries.forEach { add(ModelsItem.Row(it)) }
}

@Composable
private fun ModelsList(
    items: List<ModelsItem>,
    searching: Boolean,
    actions: ModelsActions,
    row: RowSlot,
    bars: PaddingValues,
    intro: Boolean,
    onWhatsAModel: () -> Unit,
) {
    val state = rememberLazyListState()
    val mode by rememberUpdatedState(searching)
    LaunchedEffect(state) { snapshotFlow { mode }.drop(1).collect { state.requestScrollToItem(0) } }
    LazyStack(Gap.Compact, Modifier.fillMaxSize().testTag("model_list"), state = state, padding = bars) {
        if (intro) {
            item(key = INTRO, contentType = INTRO) {
                Notice(
                    MODELS_INTRO,
                    Modifier.listItemMotion(this),
                    action = "什么是模型？",
                    onAction = onWhatsAModel,
                )
            }
        }
        for (entry in items) {
            when (entry) {
                is ModelsItem.Single -> {
                    item(key = entry.key, contentType = entry::class) {
                        ListItem(entry, actions, row)
                    }
                }
            }
        }
    }
}

@Composable
private fun LazyItemScope.ListItem(item: ModelsItem.Single, actions: ModelsActions, row: RowSlot) {
    when (item) {
        is ModelsItem.Label -> {
            Column(Modifier.listItemMotion(this, label = true)) {
                GapAbove(Gap.Item)
                SectionLabel(item.text, note = item.note, quiet = true)
            }
        }

        is ModelsItem.Line -> {
            Notice(
                item.text,
                Modifier.listItemMotion(this).testTag(item.key),
                action = item.action,
                onAction =
                    when (item.does) {
                        LineAction.Import -> actions.onImport
                        LineAction.None -> ({})
                    },
            )
        }

        is ModelsItem.Row -> {
            RowItem(item.entry, actions, row)
        }
    }
}

/** "已用 6.1 GB · 可用 120 GB". */
internal fun storageNote(storage: StorageInfo): String =
    "已用 ${Format.storageGb(storage.usedBytes)} · 可用 ${Format.storageGb(storage.freeBytes)}"

@Composable
private fun LazyItemScope.RowItem(entry: ModelEntry, actions: ModelsActions, row: RowSlot) {
    val tag = if (entry.onPhone) Modifier.testTag("library_model") else Modifier
    SwipeToRemove(
        "移除",
        { actions.onRemove(entry) },
        Modifier.listItemMotion(this).then(tag),
        enabled = entry.onPhone,
        shape = DemoShapes.row,
    ) { row(entry, false, Modifier) }
}
