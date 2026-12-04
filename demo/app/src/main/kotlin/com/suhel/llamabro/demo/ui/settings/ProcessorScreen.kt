package com.suhel.llamabro.demo.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suhel.llamabro.DeviceKind
import com.suhel.llamabro.demo.chat.label
import com.suhel.llamabro.demo.data.ChipChoice
import com.suhel.llamabro.demo.designsystem.components.GroupedList
import com.suhel.llamabro.demo.designsystem.components.ListRow
import com.suhel.llamabro.demo.designsystem.components.Section
import com.suhel.llamabro.demo.designsystem.components.SectionNote

@Composable
fun ProcessorScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val chips by viewModel.chips.collectAsStateWithLifecycle()
    val runsOn by viewModel.runsOn.collectAsStateWithLifecycle()
    ProcessorContent(ProcessorState(settings.chip, chips, runsOn), viewModel::setChip, onBack)
}

data class ProcessorState(val chip: ChipChoice, val chips: Set<DeviceKind>, val runsOn: String?)

@Composable
fun ProcessorContent(state: ProcessorState, onChip: (ChipChoice) -> Unit, onBack: () -> Unit) {
    SettingsPage("处理器", onBack, Modifier.testTag("processor_settings")) {
        Section("运行硬件") { RunsOn(state, onChip) }
    }
}

@Composable
private fun RunsOn(state: ProcessorState, onChip: (ChipChoice) -> Unit) {
    GroupedList(Modifier.testTag("runs_on")) {
        for (choice in ChipChoice.entries) {
            row {
                ListRow(
                    choice.title,
                    subtitle = choice.kind?.takeIf { it !in state.chips }?.let { MISSING } ?: choice.subtitle,
                    selected = state.chip == choice,
                    onClick = { onChip(choice) },
                )
            }
        }
    }
    state.runsOn?.let { SectionNote(it, Modifier.testTag("runs_on_line")) }
    SectionNote(RELOAD_NOTE)
}

private const val MISSING = "本机不支持该硬件，将自动改用最快的可用处理器"

private val ChipChoice.title: String get() = kind?.label ?: "自动"

private val ChipChoice.subtitle: String
    get() =
        when (this) {
            ChipChoice.Automatic -> "自动选择最快的可用处理器"
            ChipChoice.Npu -> "神经网络处理器，专为 AI 推理设计"
            ChipChoice.Gpu -> "图形处理器"
            ChipChoice.Cpu -> "主处理器：速度较慢，但所有设备均支持"
        }
