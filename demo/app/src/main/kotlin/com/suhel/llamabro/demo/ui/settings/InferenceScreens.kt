package com.suhel.llamabro.demo.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suhel.llamabro.demo.chat.KnobSource
import com.suhel.llamabro.demo.chat.KnobValue
import com.suhel.llamabro.demo.chat.SamplingLayers
import com.suhel.llamabro.demo.chat.kTokens
import com.suhel.llamabro.demo.data.ContextChoice
import com.suhel.llamabro.demo.data.ReplyLength
import com.suhel.llamabro.demo.data.settings.Knob
import com.suhel.llamabro.demo.designsystem.components.GroupScope
import com.suhel.llamabro.demo.designsystem.components.GroupedList
import com.suhel.llamabro.demo.designsystem.components.ListRow
import com.suhel.llamabro.demo.designsystem.components.QuietButton
import com.suhel.llamabro.demo.designsystem.components.Section
import com.suhel.llamabro.demo.designsystem.components.SectionNote
import com.suhel.llamabro.demo.designsystem.components.SegmentedSwitch
import com.suhel.llamabro.demo.designsystem.components.SliderRow
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.hub.HfModel
import kotlin.math.roundToInt

data class SamplingModelRow(val key: HfModel, val name: String, val changed: Int)

fun samplingRows(library: List<LibraryModel>, changed: Map<String, Int>): List<SamplingModelRow> =
    library.map { SamplingModelRow(it.key, it.name, changed[it.key.toString()] ?: 0) }

@Composable
fun InferenceScreen(viewModel: SettingsViewModel, onBack: () -> Unit, onOpen: (HfModel) -> Unit) {
    val rows by viewModel.samplingRows.collectAsStateWithLifecycle()
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val contextLine by viewModel.contextLine.collectAsStateWithLifecycle()
    InferenceContent(
        InferenceState(settings.context, contextLine, settings.replyLength, rows),
        viewModel::setContext,
        viewModel::setReplyLength,
        onOpen,
        onBack,
    )
}

data class InferenceState(
    val context: ContextChoice,
    val contextLine: String?,
    val length: ReplyLength,
    val rows: List<SamplingModelRow>,
)

@Composable
fun InferenceContent(
    state: InferenceState,
    onContext: (ContextChoice) -> Unit,
    onLength: (ReplyLength) -> Unit,
    onOpen: (HfModel) -> Unit,
    onBack: () -> Unit,
) {
    SettingsPage("推理参数", onBack, Modifier.testTag("inference_settings")) {
        Section("上下文长度") { ContextLength(state, onContext) }
        Section("回复长度") { ReplyLengthList(state.length, onLength) }
        Section("本机模型") {
            GroupedList {
                if (state.rows.isEmpty()) row { ListRow("暂无模型", subtitle = "请先导入本地模型再调整参数") }
                for (r in state.rows) {
                    row(key = r.key) {
                        ListRow(
                            r.name,
                            subtitle = changedLine(r.changed),
                            chevron = true,
                            onClick = { onOpen(r.key) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ContextLength(state: InferenceState, onContext: (ContextChoice) -> Unit) {
    GroupedList(Modifier.testTag("context_length")) {
        for (choice in ContextChoice.entries) {
            row {
                ListRow(
                    choice.title,
                    subtitle = choice.subtitle,
                    selected = state.context == choice,
                    onClick = { onContext(choice) },
                )
            }
        }
    }
    state.contextLine?.let { SectionNote(it, Modifier.testTag("context_line")) }
    SectionNote(CONTEXT_NOTE)
    SectionNote(RELOAD_NOTE)
}

@Composable
private fun ReplyLengthList(chosen: ReplyLength, onLength: (ReplyLength) -> Unit) {
    GroupedList(Modifier.testTag("reply_length")) {
        for (choice in ReplyLength.entries) {
            row {
                ListRow(
                    choice.title,
                    subtitle = choice.subtitle,
                    selected = chosen == choice,
                    onClick = { onLength(choice) },
                )
            }
        }
    }
    SectionNote(LENGTH_NOTE)
}

private val ContextChoice.title: String get() = tokens?.let(::kTokens) ?: "自动"

private const val CONTEXT_NOTE =
    "决定模型单次能记住多少对话内容。数值为上限值：当手机可用内存不足时会自动向下适配，最低为 4k。"

private val ContextChoice.subtitle: String
    get() =
        when (this) {
            ContextChoice.Automatic -> "按可用内存自动取最大值（最高 16k）"
            ContextChoice.UpTo4k -> "约 3,000 词；内存占用最低"
            ContextChoice.UpTo8k -> "约 6,000 词"
            ContextChoice.UpTo16k -> "约 12,000 词"
            ContextChoice.UpTo32k -> "约 24,000 词，适合长文档；内存占用最高"
        }

internal const val RELOAD_NOTE = "更改后将重新加载模型。"

private const val LENGTH_NOTE =
    "对所有模型与对话生效。达到长度上限的回复会暂停，您可以点击「继续」接着生成，除非上下文已满。"

private val ReplyLength.title: String
    get() =
        when (this) {
            ReplyLength.Automatic -> "自动"
            ReplyLength.Short -> "简短"
            ReplyLength.Long -> "较长"
            ReplyLength.NoLimit -> "不限制"
        }

private val ReplyLength.subtitle: String
    get() =
        when (this) {
            ReplyLength.Automatic -> "随思考深度自动调整：思考越深限制越宽"
            ReplyLength.Short -> "约 750 词（含思考过程）"
            ReplyLength.Long -> "约 6,000 词（含思考过程）"
            ReplyLength.NoLimit -> "直到模型主动结束或达到上下文上限"
        }

@Composable
fun InferenceModelScreen(viewModel: SettingsViewModel, key: HfModel, onBack: () -> Unit) {
    val layers by viewModel.samplingOf(key).collectAsStateWithLifecycle(null)
    val name =
        viewModel.library
            .collectAsStateWithLifecycle()
            .value
            .firstOrNull { it.key == key }
            ?.name
            .orEmpty()
    layers?.let { l ->
        InferenceModelContent(
            name,
            l,
            onChange = { knob, value -> viewModel.setSampling(key, knob, value) },
            onReset = { viewModel.resetSampling(key) },
            onBack = onBack,
        )
    }
}

@Composable
fun InferenceModelContent(
    name: String,
    layers: SamplingLayers,
    onChange: (Knob, Float) -> Unit,
    onReset: () -> Unit,
    onBack: () -> Unit,
) {
    val card = layers.card
    var thinks by rememberSaveable { mutableStateOf(true) }
    val twoModes = card != null && card.thinking != card.answering
    SettingsPage(name, onBack, Modifier.testTag("inference_model")) {
        if (twoModes) {
            Section("推荐参数模式") {
                SegmentedSwitch(listOf("开启思考", "关闭思考"), if (thinks) 0 else 1, { thinks = it == 0 })
            }
        }
        Section("参数值") {
            GroupedList { samplingSliders(layers.resolve(thinks), ::modelNote, onChange) }
        }
        if (!layers.model.isEmpty) QuietButton("恢复模型默认值", onReset)
    }
}

fun GroupScope.samplingSliders(
    values: Map<Knob, KnobValue>,
    note: (KnobSource) -> String,
    onChange: (Knob, Float) -> Unit,
) {
    for ((knob, v) in values) {
        row(key = knob) {
            SliderRow(
                knob.label,
                v.value,
                knob::format,
                knob.min..knob.max,
                steps = ((knob.max - knob.min) / knob.step).roundToInt() - 1,
                onValueChange = { onChange(knob, knob.snap(it)) },
                Modifier.testTag("knob_${knob.key}"),
                note = note(v.source),
            )
        }
    }
}

fun modelNote(source: KnobSource): String =
    when (source) {
        KnobSource.Chat, KnobSource.Model -> "已修改"
        KnobSource.Card -> "模型默认值"
        KnobSource.Server -> "llama.cpp 默认值"
    }

private fun changedLine(changed: Int): String =
    when (changed) {
        0 -> "模型默认值"
        else -> "已修改 $changed 项"
    }
