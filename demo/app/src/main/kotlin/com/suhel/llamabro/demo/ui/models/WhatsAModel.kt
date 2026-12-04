package com.suhel.llamabro.demo.ui.models

import androidx.compose.runtime.Composable
import com.suhel.llamabro.demo.designsystem.components.DemoDialog
import com.suhel.llamabro.demo.designsystem.components.DialogCard
import com.suhel.llamabro.demo.designsystem.components.FitKey
import com.suhel.llamabro.demo.designsystem.components.FitLevel
import com.suhel.llamabro.demo.models.FitLabel
import com.suhel.llamabro.demo.ui.preview.DemoPreviews
import com.suhel.llamabro.demo.ui.preview.PreviewFrame

internal const val WHATS_A_MODEL_TITLE = "什么是模型？"
internal const val WHATS_A_MODEL_TEXT =
    "模型就是为您回答问题的大脑。它是一个保存在本机的 GGUF 文件，所有对话都完全留在手机本地。\n\n" +
        "通常参数越大的模型思考能力越强，但也需要更多内存和更长的响应时间。模型旁边的图标表示它在本机上的适配情况："

/** The five fit symbols in their order, each with the words the card's header says (models-page design §6). */
internal val fitKey: List<Pair<FitLevel, String>> =
    FitLabel.entries.map { it.level() to it.text() } + (FitLevel.CantChat to CANT_CHAT)

/**
 * The two plain lines behind "What's a model?", not a tutorial, then the five fit symbols with their words: the rows
 * show the symbols alone (D123), so they are taught where the newcomer asks.
 */
@Composable
fun WhatsAModelDialog(onDismiss: () -> Unit) {
    DemoDialog(
        title = WHATS_A_MODEL_TITLE,
        text = WHATS_A_MODEL_TEXT,
        confirmLabel = "知道了",
        onConfirm = onDismiss,
        onDismiss = onDismiss,
    ) {
        FitKey(fitKey)
    }
}

@DemoPreviews
@Composable
internal fun WhatsAModelPreview() {
    PreviewFrame {
        DialogCard(WHATS_A_MODEL_TITLE, WHATS_A_MODEL_TEXT, "知道了", {}, {}) { FitKey(fitKey) }
    }
}
