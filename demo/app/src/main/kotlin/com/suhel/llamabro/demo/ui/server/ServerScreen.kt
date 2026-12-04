package com.suhel.llamabro.demo.ui.server

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.PersistableBundle
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.suhel.llamabro.demo.designsystem.components.BottomBar
import com.suhel.llamabro.demo.designsystem.components.ChoiceChips
import com.suhel.llamabro.demo.designsystem.components.CodeBlock
import com.suhel.llamabro.demo.designsystem.components.DemoDialog
import com.suhel.llamabro.demo.designsystem.components.DemoIcons
import com.suhel.llamabro.demo.designsystem.components.Gap
import com.suhel.llamabro.demo.designsystem.components.GroupedList
import com.suhel.llamabro.demo.designsystem.components.IconAction
import com.suhel.llamabro.demo.designsystem.components.Inline
import com.suhel.llamabro.demo.designsystem.components.ListRow
import com.suhel.llamabro.demo.designsystem.components.Notice
import com.suhel.llamabro.demo.designsystem.components.PrimaryButton
import com.suhel.llamabro.demo.designsystem.components.QuietButton
import com.suhel.llamabro.demo.designsystem.components.Screen
import com.suhel.llamabro.demo.designsystem.components.Section
import com.suhel.llamabro.demo.designsystem.components.SectionNote
import com.suhel.llamabro.demo.designsystem.components.SegmentedSwitch
import com.suhel.llamabro.demo.designsystem.components.Stack
import com.suhel.llamabro.demo.designsystem.components.TopBar
import com.suhel.llamabro.demo.designsystem.components.TopBarTitle
import com.suhel.llamabro.demo.designsystem.components.WakeHairline
import com.suhel.llamabro.demo.designsystem.theme.DemoType
import com.suhel.llamabro.demo.designsystem.theme.LocalDemoColors
import com.suhel.llamabro.demo.ui.Screens
import com.suhel.llamabro.hub.HfModel

/** What the Server page's buttons do. */
class ServerActions(
    val onChoose: (HfModel) -> Unit = {},
    val onSlots: (Int) -> Unit = {},
    val onStart: () -> Unit = {},
    val onStop: () -> Unit = {},
    val onRetry: () -> Unit = {},
    val onReveal: (Boolean) -> Unit = {},
    /** Asks first: a new key drops the computers connected with the old one. */
    val onNewKey: () -> Unit = {},
    /** Puts the text on the clipboard, marked sensitive: most of what the page copies holds the key. */
    val onCopy: (String) -> Unit = {},
    val onGetModels: () -> Unit = {},
    val onDock: () -> Unit = {},
    val onBack: (() -> Unit)? = null,
)

/**
 * The Server page, stateful (docs/design/server.md §3): server mode's state through its view model, the clipboard,
 * the connect tab shown and the question a new key asks. [onBack] is null where the page is a tab.
 */
@Composable
fun ServerScreen(screens: Screens, onBack: (() -> Unit)?, onGetModels: () -> Unit, onDock: () -> Unit) {
    val vm = viewModel(key = "server") { screens.serverViewModel() }
    val page by vm.page.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var askingNewKey by rememberSaveable { mutableStateOf(false) }
    val actions =
        remember(vm, context, onBack, onGetModels, onDock) {
            ServerActions(
                onChoose = vm::choose,
                onSlots = vm::setSlots,
                onStart = vm::start,
                onStop = vm::stop,
                onRetry = vm::retry,
                onReveal = vm::reveal,
                onNewKey = { askingNewKey = true },
                onCopy = { copySecret(context, it) },
                onGetModels = onGetModels,
                onDock = onDock,
                onBack = onBack,
            )
        }
    ServerContent(page, actions, tab, { tab = it })
    PairingQuestion(vm)
    if (askingNewKey) {
        NewKeyDialog(
            onConfirm = {
                askingNewKey = false
                vm.renewKey()
            },
            onDismiss = { askingNewKey = false },
        )
    }
}

/** The pairing a computer asks for, over whichever page shows: the Server page or the docked view. */
@Composable
internal fun PairingQuestion(vm: ServerViewModel) {
    val approval by vm.approval.collectAsStateWithLifecycle()
    approval?.let { asked ->
        PairingDialog(asked, { vm.approvePairing(asked.request) }, { vm.denyPairing(asked.request) })
    }
}

/** "Make a new key?": renewing drops every computer connected with the current key, so it asks first. */
@Composable
fun NewKeyDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    DemoDialog(
        NEW_KEY_TITLE,
        NEW_KEY_TEXT,
        confirmLabel = "生成新密钥",
        onConfirm = onConfirm,
        onDismiss = onDismiss,
        dismissLabel = "取消",
    )
}

internal const val NEW_KEY_TITLE = "生成新密钥？"
internal const val NEW_KEY_TEXT = "正在使用当前密钥的电脑将断开连接，需要输入新密钥才能重新连接。"

/**
 * The Server page, stateless: the top bar and the page in its state, with Start or Stop in the bar at its foot. Nothing
 * shows before the state is read ([page] null), so no state flashes by on the way to the real one. [tab] is the
 * connect snippet shown.
 */
@Composable
fun ServerContent(
    page: ServerPage?,
    actions: ServerActions,
    tab: Int,
    onTab: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    Screen(
        topBar = {
            TopBar(
                title = { TopBarTitle("局域网服务") },
                start = actions.onBack?.let { back -> { IconAction(DemoIcons.Back, "返回", onClick = back) } },
            )
        },
        modifier = modifier.testTag("server_page"),
        bottomBar = { page?.let { Foot(it, actions) } },
    ) {
        when (page) {
            is ServerPage.Off -> OffPage(page, actions)
            is ServerPage.Starting -> StartingPage(page)
            is ServerPage.Serving -> ServingPage(page, actions, tab, onTab)
            is ServerPage.Failed -> FailedPage(page, actions)
            null -> Unit
        }
    }
}

/** The page's one strong action, in the bar at its foot: Start serving, or Stop serving once it has begun. */
@Composable
private fun Foot(page: ServerPage, actions: ServerActions) {
    when (page) {
        is ServerPage.Off -> {
            BottomBar {
                PrimaryButton(
                    "开启服务",
                    actions.onStart,
                    Modifier.fillMaxWidth().testTag("server_start"),
                    enabled = page.chosen != null,
                )
            }
        }

        is ServerPage.Starting, is ServerPage.Serving -> {
            BottomBar {
                PrimaryButton("停止服务", actions.onStop, Modifier.fillMaxWidth().testTag("server_stop"))
            }
        }

        is ServerPage.Failed -> {
            Unit
        }
    }
}

@Composable
private fun OffPage(page: ServerPage.Off, actions: ServerActions) {
    Stack(Gap.Block) {
        Text(
            "向同一 Wi-Fi 下的电脑提供模型服务。",
            color = LocalDemoColors.current.ink,
            style = DemoType.body,
        )
        Text(OFF_EXPLAINER, color = LocalDemoColors.current.muted, style = DemoType.bodyMedium)
    }
    Section("模型") {
        if (page.models.isEmpty()) {
            Notice("手机上还没有本地模型。", action = "导入模型", onAction = actions.onGetModels)
        } else {
            GroupedList(Modifier.testTag("server_models")) {
                for (model in page.models) {
                    row(model.key) {
                        ListRow(
                            model.name,
                            subtitle = model.detail,
                            selected = model.key == page.chosen,
                            onClick = { actions.onChoose(model.key) },
                        )
                    }
                }
            }
        }
    }
    Section("最大并发请求数") {
        SegmentedSwitch(
            page.slotChoices.map(Int::toString),
            page.slotChoices.indexOf(page.slots),
            { actions.onSlots(page.slotChoices[it]) },
            Modifier.fillMaxWidth(),
        )
        SectionNote("并发数越高，上下文会被拆分给各个请求，单个请求可容纳的对话长度会相应减少。")
    }
}

private const val OFF_EXPLAINER =
    "其他设备可像连接 llama-server 一样通过局域网 HTTP 访问它，需使用本页显示的密钥。建议在提供服务时连接电源。"

@Composable
private fun StartingPage(page: ServerPage.Starting) {
    Stack(Gap.Block, Modifier.testTag("server_starting")) {
        Text("正在加载 ${page.name}", color = LocalDemoColors.current.ink, style = DemoType.body)
        WakeHairline(active = true, progress = page.progress)
    }
}

@Composable
private fun FailedPage(page: ServerPage.Failed, actions: ServerActions) {
    Stack(Gap.Block, Modifier.testTag("server_failed")) {
        Notice(
            "无法启动服务：${page.reason.trimEnd('.')}。",
            action = "重试",
            onAction = actions.onRetry,
            failure = true,
        )
        QuietButton("选择其他模型", actions.onStop)
    }
}

@Composable
private fun ServingPage(page: ServerPage.Serving, actions: ServerActions, tab: Int, onTab: (Int) -> Unit) {
    if (page.urls.isEmpty()) {
        Notice(
            "未检测到 Wi-Fi 地址。访客网络通常会阻止设备之间互相访问。",
            Modifier.testTag("server_no_address"),
        )
    }
    if (!page.charging) {
        Notice("建议连接充电器，以稳定长时间提供服务。", Modifier.testTag("server_not_charging"))
    }
    if (page.urls.isNotEmpty()) Address(page, actions)
    Key(page.key, actions)
    Now(page, actions)
    if (page.snippets.isNotEmpty()) Connect(page.snippets, tab, onTab, actions)
    Log(page.log)
}

/** Each address the server answers on, with Copy. */
@Composable
private fun Address(page: ServerPage.Serving, actions: ServerActions) {
    Section("服务地址") {
        GroupedList(Modifier.testTag("server_urls")) {
            for (url in page.urls) {
                row(url) {
                    ListRow(
                        url,
                        titleStyle = DemoType.code,
                        control = { IconAction(DemoIcons.Copy, "复制 $url", { actions.onCopy(url) }, muted = true) },
                    )
                }
            }
        }
    }
}

@Composable
private fun Key(key: KeyView, actions: ServerActions) {
    Section("访问密钥") {
        GroupedList(Modifier.testTag("server_key")) {
            row {
                ListRow(
                    key.shown,
                    titleStyle = DemoType.code,
                    control = {
                        Inline(Gap.Inline) {
                            QuietButton(if (key.revealed) "隐藏" else "显示", { actions.onReveal(!key.revealed) })
                            IconAction(DemoIcons.Copy, "复制密钥", { actions.onCopy(key.copy) }, muted = true)
                        }
                    },
                )
            }
            row {
                ListRow(
                    "生成新密钥",
                    subtitle = "将会断开当前已连接的电脑",
                    onClick = actions.onNewKey,
                )
            }
        }
    }
}

/** Live status: the model, its slots, the last request's speed and the phone's heat. */
@Composable
private fun Now(page: ServerPage.Serving, actions: ServerActions) {
    Section("当前状态") {
        GroupedList(Modifier.testTag("server_now")) {
            row { ListRow("服务模型", trailing = page.name) }
            row { ListRow("并发请求", trailing = ServerFormat.busy(page.busy, page.slots)) }
            row { ListRow("生成速度", trailing = page.speed ?: "暂无请求") }
            page.heat?.let { heat -> row { ListRow("设备温度", subtitle = heat) } }
            row {
                ListRow(
                    "息屏待机视图",
                    subtitle = "全屏暗光显示，适合边充电边提供服务",
                    chevron = true,
                    onClick = actions.onDock,
                    modifier = Modifier.testTag("server_dock"),
                )
            }
        }
    }
}

/** The connect snippets, one tool at a time; Copy copies the snippet with the key in it. */
@Composable
private fun Connect(snippets: List<SnippetView>, tab: Int, onTab: (Int) -> Unit, actions: ServerActions) {
    val shown = snippets[tab.coerceIn(snippets.indices)]
    Section("连接方式") {
        ChoiceChips(snippets.map { it.tool.label }, snippets.indexOf(shown), onTab)
        CodeBlock(
            shown.shown,
            onCopy = { actions.onCopy(shown.copy) },
            modifier = Modifier.testTag("server_snippet"),
            language = shown.tool.label,
        )
    }
}

@Composable
private fun Log(rows: List<LogRow>) {
    Section("请求日志") {
        if (rows.isEmpty()) {
            Notice("暂无请求记录。")
        } else {
            GroupedList(Modifier.testTag("server_log")) {
                for (line in rows) row { ListRow(line.title, subtitle = line.line, trailing = line.status) }
            }
        }
    }
}

/** On the clipboard, marked sensitive (Android 13 and up) so the system's preview doesn't show the key. */
private fun copySecret(context: Context, text: String) {
    val clip = ClipData.newPlainText("Llama Bro", text)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        clip.description.extras = PersistableBundle().apply { putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true) }
    }
    context.getSystemService(ClipboardManager::class.java).setPrimaryClip(clip)
}
