package com.suhel.llamabro.demo.ui.settings

import android.content.Context
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suhel.llamabro.demo.data.AppLayout
import com.suhel.llamabro.demo.designsystem.components.DemoIcons
import com.suhel.llamabro.demo.designsystem.components.Gap
import com.suhel.llamabro.demo.designsystem.components.GroupedList
import com.suhel.llamabro.demo.designsystem.components.IconAction
import com.suhel.llamabro.demo.designsystem.components.Inline
import com.suhel.llamabro.demo.designsystem.components.LayoutKind
import com.suhel.llamabro.demo.designsystem.components.LayoutPreviewCard
import com.suhel.llamabro.demo.designsystem.components.ListRow
import com.suhel.llamabro.demo.designsystem.components.PrimaryButton
import com.suhel.llamabro.demo.designsystem.components.QuietButton
import com.suhel.llamabro.demo.designsystem.components.Screen
import com.suhel.llamabro.demo.designsystem.components.SearchField
import com.suhel.llamabro.demo.designsystem.components.Section
import com.suhel.llamabro.demo.designsystem.components.SegmentedSwitch
import com.suhel.llamabro.demo.designsystem.components.Stack
import com.suhel.llamabro.demo.designsystem.components.TextArea
import com.suhel.llamabro.demo.designsystem.components.TopBar
import com.suhel.llamabro.demo.designsystem.components.TopBarTitle
import com.suhel.llamabro.demo.designsystem.theme.DemoType
import com.suhel.llamabro.demo.designsystem.theme.LocalDemoColors
import com.suhel.llamabro.demo.designsystem.theme.ThemeMode
import com.suhel.llamabro.demo.models.Format
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.demo.ui.mode

@Composable
fun SettingsPage(
    title: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    bottomBar: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    Screen(
        topBar = {
            TopBar(
                title = { TopBarTitle(title) },
                start = { IconAction(DemoIcons.Back, "返回", onClick = onBack) },
            )
        },
        modifier = modifier,
        bottomBar = bottomBar,
        content = content,
    )
}

/** Settings home: the areas in groups, each row opening its page. */
@Composable
fun SettingsHome(onBack: () -> Unit, onOpen: (String) -> Unit, routes: SettingsRoutes) {
    SettingsPage("设置", onBack, Modifier.testTag("settings_home")) {
        Section("通用") {
            GroupedList {
                row {
                    ListRow(
                        "外观",
                        subtitle = "布局、主题与液态玻璃效果",
                        chevron = true,
                        onClick = { onOpen(routes.appearance) },
                    )
                }
                row {
                    ListRow(
                        "自定义指令",
                        subtitle = "告诉每个对话关于您的背景与偏好",
                        chevron = true,
                        onClick = { onOpen(routes.instructions) },
                    )
                }
            }
        }
        Section("模型") {
            GroupedList {
                row {
                    ListRow(
                        "默认模型",
                        subtitle = "新建对话默认使用的模型",
                        chevron = true,
                        onClick = { onOpen(routes.defaultModel) },
                    )
                }
                row {
                    ListRow(
                        "推理参数",
                        subtitle = "上下文长度、回复长度与各模型采样参数",
                        chevron = true,
                        onClick = { onOpen(routes.inference) },
                    )
                }
                row {
                    ListRow(
                        "处理器",
                        subtitle = "运行位置：NPU、GPU 或 CPU",
                        chevron = true,
                        onClick = { onOpen(routes.processor) },
                    )
                }
                row {
                    ListRow(
                        "内存管理",
                        subtitle = "当前加载的模型与自动释放时机",
                        chevron = true,
                        onClick = { onOpen(routes.memory) },
                    )
                }
                row {
                    ListRow(
                        "语音",
                        subtitle = "语音对话模式与语音输入",
                        chevron = true,
                        onClick = { onOpen(routes.voice) },
                    )
                }
            }
        }
        Section("应用") {
            GroupedList {
                row {
                    ListRow(
                        "关于",
                        subtitle = "版本信息与开源许可",
                        chevron = true,
                        onClick = { onOpen(routes.about) },
                    )
                }
            }
        }
    }
}

data class SettingsRoutes(
    val appearance: String,
    val instructions: String,
    val defaultModel: String,
    val token: String,
    val inference: String,
    val processor: String,
    val memory: String,
    val voice: String,
    val about: String,
)

@Composable
fun AppearanceScreen(viewModel: SettingsViewModel, onBack: () -> Unit, onGlass: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    AppearanceContent(state.layout, state.theme.mode(), viewModel::setLayout, viewModel::setTheme, onBack, onGlass)
}

@Composable
fun AppearanceContent(
    layout: AppLayout,
    theme: ThemeMode,
    onLayout: (AppLayout) -> Unit,
    onTheme: (ThemeMode) -> Unit,
    onBack: () -> Unit,
    onGlass: () -> Unit,
) {
    SettingsPage("外观", onBack) {
        Section("界面布局") {
            Inline(Gap.Item, Modifier.fillMaxWidth()) {
                LayoutPreviewCard(
                    LayoutKind.Sidebar,
                    "侧边栏",
                    "类似 ChatGPT",
                    layout == AppLayout.Sidebar,
                    onClick = { onLayout(AppLayout.Sidebar) },
                    modifier = Modifier.weight(1f).testTag("layout_sidebar"),
                )
                LayoutPreviewCard(
                    LayoutKind.ChatList,
                    "对话列表",
                    "类似即时通讯",
                    layout == AppLayout.ChatList,
                    onClick = { onLayout(AppLayout.ChatList) },
                    modifier = Modifier.weight(1f).testTag("layout_chat_list"),
                )
            }
        }
        Section("主题模式") {
            val modes = ThemeMode.entries
            SegmentedSwitch(
                modes.map { it.label() },
                modes.indexOf(theme),
                { onTheme(modes[it]) },
                Modifier.fillMaxWidth().testTag("theme_switch"),
            )
        }
        Section("玻璃质感") {
            GroupedList {
                row {
                    ListRow(
                        "液态玻璃效果",
                        subtitle = "模糊、折射与色散调节",
                        chevron = true,
                        onClick = onGlass,
                        modifier = Modifier.testTag("appearance_glass"),
                    )
                }
            }
        }
    }
}

private fun ThemeMode.label(): String =
    when (this) {
        ThemeMode.System -> "跟随系统"
        ThemeMode.Light -> "浅色"
        ThemeMode.Dark -> "深色"
    }

@Composable
fun InstructionsScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    var about by rememberSaveable(state.instructionsAbout) { mutableStateOf(state.instructionsAbout) }
    var style by rememberSaveable(state.instructionsStyle) { mutableStateOf(state.instructionsStyle) }
    InstructionsContent(
        about,
        style,
        { about = it },
        { style = it },
        onSave = {
            viewModel.saveInstructions(about, style)
            onBack()
        },
        onBack = onBack,
    )
}

@Composable
fun InstructionsContent(
    about: String,
    style: String,
    onAbout: (String) -> Unit,
    onStyle: (String) -> Unit,
    onSave: () -> Unit,
    onBack: () -> Unit,
) {
    SettingsPage("自定义指令", onBack) {
        Section("关于我") {
            TextArea(
                about,
                onAbout,
                "希望每次对话都了解您的哪些信息？",
                Modifier.fillMaxWidth().testTag("instructions_about"),
            )
        }
        Section("回答风格") {
            TextArea(style, onStyle, "希望模型以什么语气或方式回答？", Modifier.fillMaxWidth().testTag("instructions_style"))
        }
        PrimaryButton("保存", onSave, Modifier.fillMaxWidth().testTag("instructions_save"))
    }
}

@Composable
fun DefaultModelScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val library by viewModel.library.collectAsStateWithLifecycle()
    DefaultModelContent(state.defaultModel, library, viewModel::pinDefault, onBack)
}

@Composable
fun DefaultModelContent(
    defaultModel: String?,
    library: List<LibraryModel>,
    onPin: (String?) -> Unit,
    onBack: () -> Unit,
) {
    SettingsPage("默认模型", onBack) {
        GroupedList {
            row {
                ListRow(
                    "上次使用的模型",
                    subtitle = "新建对话自动沿用您上次使用的模型",
                    selected = defaultModel == null,
                    onClick = { onPin(null) },
                )
            }
        }
        if (library.isNotEmpty()) {
            Section("本机模型") {
                GroupedList {
                    for (model in library) {
                        row {
                            ListRow(
                                model.name,
                                subtitle = Format.sizeInGb(model.totalBytes),
                                selected = defaultModel == model.key.toString(),
                                onClick = { onPin(model.key.toString()) },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun TokenScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val hasToken by viewModel.hasToken.collectAsStateWithLifecycle()
    var text by rememberSaveable { mutableStateOf("") }
    TokenContent(
        hasToken,
        text,
        { text = it },
        onSave = {
            viewModel.saveToken(text)
            text = ""
        },
        onRemove = viewModel::removeToken,
        onBack = onBack,
    )
}

@Composable
fun TokenContent(
    hasToken: Boolean,
    text: String,
    onText: (String) -> Unit,
    onSave: () -> Unit,
    onRemove: () -> Unit,
    onBack: () -> Unit,
) {
    SettingsPage("Hugging Face 令牌", onBack) {
        Stack(Gap.Item) {
            Text(
                "访问部分受限模型需要登录凭证。当前版本仅支持导入本地模型，无需配置在线令牌。",
                color = LocalDemoColors.current.muted,
                style = DemoType.body,
            )
            SearchField(
                text,
                onText,
                if (hasToken) "已保存令牌" else "粘贴您的令牌",
                Modifier.fillMaxWidth().testTag("token_field"),
                icon = DemoIcons.Key,
                secret = true,
            )
            PrimaryButton("保存", onSave, Modifier.fillMaxWidth().testTag("token_save"), enabled = text.isNotBlank())
        }
        if (hasToken) {
            Stack(Gap.Block) {
                Text(
                    "已私密保存在本机",
                    color = LocalDemoColors.current.muted,
                    style = DemoType.bodyMedium,
                    modifier = Modifier.testTag("token_saved"),
                )
                QuietButton("移除", onRemove, Modifier.testTag("token_remove"), bordered = true, destructive = true)
            }
        }
    }
}

private const val LLAMA_CPP_BUILD = "b12653"

@Composable
fun AboutScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val version = remember { appVersion(context) }
    AboutContent(version, onBack)
}

@Composable
fun AboutContent(version: String, onBack: () -> Unit) {
    SettingsPage("关于", onBack, Modifier.testTag("about")) {
        Section("版本信息") {
            GroupedList {
                row { ListRow("应用版本", trailing = version) }
                row { ListRow("llama.cpp", trailing = LLAMA_CPP_BUILD) }
            }
        }
        Section("开源许可") {
            GroupedList {
                row { ListRow("llama.cpp", subtitle = "MIT 许可证") }
                row { ListRow("Figtree", subtitle = "SIL Open Font Licence 1.1") }
                row { ListRow("Source Serif 4", subtitle = "SIL Open Font Licence 1.1") }
                row { ListRow("Jetpack Compose, Room, WorkManager", subtitle = "Apache 2.0 许可证") }
            }
        }
    }
}

private fun appVersion(context: Context): String =
    runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "dev"
    }.getOrDefault("dev")
