package com.suhel.llamabro.demo.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suhel.llamabro.demo.data.VoiceTurns
import com.suhel.llamabro.demo.designsystem.components.GroupedList
import com.suhel.llamabro.demo.designsystem.components.ListRow
import com.suhel.llamabro.demo.designsystem.components.RuledLabel
import com.suhel.llamabro.demo.designsystem.components.Section
import com.suhel.llamabro.demo.designsystem.components.SectionNote
import com.suhel.llamabro.demo.designsystem.components.SwitchRow
import java.util.Locale

data class VoiceSettingsState(
    val voices: List<String>,
    val voice: String?,
    val captionYou: Boolean,
    val dictationLanguage: String? = null,
    val phoneLanguage: PhoneLanguage,
    val turns: VoiceTurns = VoiceTurns.TapToTalk,
    val interruptByTalking: Boolean = false,
)

data class TalkingActions(val onTurns: (VoiceTurns) -> Unit = {}, val onInterrupt: (Boolean) -> Unit = {})

data class PhoneLanguage(val code: String, val name: String) {
    companion object {
        fun of(code: String): PhoneLanguage {
            val locale = Locale.forLanguageTag(code)
            return PhoneLanguage(code, locale.getDisplayLanguage(locale).replaceFirstChar { it.uppercase(locale) })
        }
    }
}

@Composable
fun VoiceScreen(viewModel: SettingsViewModel, onBack: () -> Unit) {
    val settings by viewModel.state.collectAsStateWithLifecycle()
    val voices by viewModel.voices.collectAsStateWithLifecycle()
    VoiceContent(
        VoiceSettingsState(
            voices,
            settings.voice.name,
            settings.voice.captionYou,
            settings.voice.dictationLanguage,
            viewModel.phoneLanguage,
            settings.voice.turns,
            settings.voice.interruptByTalking,
        ),
        onVoice = viewModel::setVoice,
        onCaption = viewModel::setCaptionYou,
        onDictationLanguage = viewModel::setDictationLanguage,
        onBack = onBack,
        talking = TalkingActions(viewModel::setVoiceTurns, viewModel::setInterruptByTalking),
    )
}

@Composable
fun VoiceContent(
    state: VoiceSettingsState,
    onVoice: (String) -> Unit,
    onCaption: (Boolean) -> Unit,
    onBack: () -> Unit,
    onDictationLanguage: (String?) -> Unit = {},
    talking: TalkingActions = TalkingActions(),
) {
    SettingsPage("语音", onBack, Modifier.testTag("voice_settings")) {
        RuledLabel("语音模式")
        Section("音色") {
            if (state.voices.isEmpty()) {
                SectionNote("使用支持语音输出的模型对话一次后，可用音色将显示在这里。")
            } else {
                val chosen = state.voice?.takeIf { it in state.voices } ?: state.voices.first()
                GroupedList {
                    for (voice in state.voices) {
                        row {
                            ListRow(voice.replaceFirstChar { it.uppercase() }, selected = voice == chosen, onClick = {
                                onVoice(voice)
                            })
                        }
                    }
                }
                SectionNote("如果当前模型不包含所选音色，将使用其默认音色。")
            }
        }
        TalkingSection(state.turns, state.interruptByTalking, talking)
        Section("实时字幕") {
            GroupedList {
                row {
                    ListRow(
                        "显示您说的话",
                        subtitle = "说话时实时显示字幕并保留在对话记录中",
                        selected = state.captionYou,
                        onClick = { onCaption(true) },
                    )
                }
                row {
                    ListRow(
                        "不显示字幕",
                        subtitle = "内存占用更低；您的语音保留为语音消息；更改后将重新加载模型",
                        selected = !state.captionYou,
                        onClick = { onCaption(false) },
                    )
                }
            }
        }
        RuledLabel("消息输入栏")
        Section("语音输入") {
            GroupedList {
                row {
                    ListRow(
                        "自动检测",
                        subtitle = "由模型自动判断您说的语言",
                        selected = state.dictationLanguage == null,
                        onClick = { onDictationLanguage(null) },
                    )
                }
                row {
                    ListRow(
                        state.phoneLanguage.name,
                        subtitle = "当前手机系统语言",
                        selected = state.dictationLanguage == state.phoneLanguage.code,
                        onClick = { onDictationLanguage(state.phoneLanguage.code) },
                    )
                }
                val other = state.dictationLanguage?.takeIf { it != state.phoneLanguage.code }
                if (other != null) {
                    row { ListRow(PhoneLanguage.of(other).name, selected = true, onClick = {}) }
                }
            }
            SectionNote("在对话中点击麦克风图标即可语音输入，长按可发送语音消息。")
        }
    }
}

@Composable
private fun TalkingSection(turns: VoiceTurns, interrupt: Boolean, actions: TalkingActions) {
    Section("对话方式") {
        GroupedList {
            row {
                ListRow(
                    "点击说话",
                    subtitle = "点击开始、点击发送，或说话时按住",
                    selected = turns == VoiceTurns.TapToTalk,
                    onClick = { actions.onTurns(VoiceTurns.TapToTalk) },
                )
            }
            row {
                ListRow(
                    "免提模式",
                    subtitle = "停顿约 1 秒自动发送，每次回复后继续自动聆听",
                    selected = turns == VoiceTurns.HandsFree,
                    onClick = { actions.onTurns(VoiceTurns.HandsFree) },
                )
            }
        }
        SectionNote(
            "免提模式：较长时间停顿会结束您的发言，嘈杂环境也可能误触发。点击可立即发送。更改将在下次进入语音模式时生效。",
        )
        GroupedList {
            row {
                SwitchRow(
                    "说话打断回复",
                    interrupt,
                    actions.onInterrupt,
                    subtitle = "在模型播报时开口说话即可打断。使用扬声器时，过大回声可能会触发打断，建议佩戴耳机。",
                )
            }
        }
    }
}
