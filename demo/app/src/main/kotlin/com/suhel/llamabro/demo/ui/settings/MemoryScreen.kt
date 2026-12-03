package com.suhel.llamabro.demo.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suhel.llamabro.demo.chat.InMemory
import com.suhel.llamabro.demo.data.KeepLoaded
import com.suhel.llamabro.demo.designsystem.components.GroupedList
import com.suhel.llamabro.demo.designsystem.components.ListRow
import com.suhel.llamabro.demo.designsystem.components.QuietButton
import com.suhel.llamabro.demo.designsystem.components.Section

@Composable
fun MemoryScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val inMemory by viewModel.inMemory.collectAsStateWithLifecycle()
    val replying by viewModel.replying.collectAsStateWithLifecycle()
    MemoryContent(
        MemoryState(inMemory, replying, settings.keepLoaded),
        viewModel::unload,
        viewModel::setKeepLoaded,
        onBack,
    )
}

data class MemoryState(val inMemory: InMemory?, val replying: Boolean, val keep: KeepLoaded)

@Composable
fun MemoryContent(state: MemoryState, onUnload: () -> Unit, onKeep: (KeepLoaded) -> Unit, onBack: () -> Unit) {
    SettingsPage("内存管理", onBack, Modifier.testTag("memory_settings")) {
        Section("当前已加载") { InMemoryList(state.inMemory, state.replying, onUnload) }
        Section("离开应用后") {
            GroupedList {
                for (choice in KeepLoaded.entries) {
                    row {
                        ListRow(
                            choice.title,
                            subtitle = choice.subtitle,
                            selected = state.keep == choice,
                            onClick = { onKeep(choice) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun InMemoryList(inMemory: InMemory?, replying: Boolean, onUnload: () -> Unit) {
    GroupedList(Modifier.testTag("in_memory")) {
        row {
            when {
                inMemory == null -> {
                    ListRow("暂无已加载的模型", subtitle = "发送消息时会自动加载模型")
                }

                replying -> {
                    ListRow(inMemory.name, subtitle = "${inMemory.detail} · 正在生成回复")
                }

                else -> {
                    ListRow(inMemory.name, subtitle = inMemory.detail, control = { QuietButton("卸载", onUnload) })
                }
            }
        }
    }
}

private val KeepLoaded.title: String
    get() =
        when (this) {
            KeepLoaded.OneMinute -> "1 分钟后释放"
            KeepLoaded.FiveMinutes -> "5 分钟后释放"
            KeepLoaded.UntilNeeded -> "一直保留，直到系统需要内存"
        }

private val KeepLoaded.subtitle: String
    get() =
        when (this) {
            KeepLoaded.OneMinute -> "短暂切换到其他应用时保持就绪"
            KeepLoaded.FiveMinutes -> "保留更长时间；其他应用可用内存会减少"
            KeepLoaded.UntilNeeded -> "随时返回即可使用，除非系统自动清理后台"
        }
