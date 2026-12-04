package com.suhel.llamabro.demo.ui.chat

import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.runtime.Composable
import com.suhel.llamabro.demo.chat.Think
import com.suhel.llamabro.demo.designsystem.components.DemoSheet
import com.suhel.llamabro.demo.designsystem.components.GroupedList
import com.suhel.llamabro.demo.designsystem.components.ListRow
import com.suhel.llamabro.demo.designsystem.components.Section
import com.suhel.llamabro.demo.designsystem.components.ThinkLevel

/** The four ways to think (demo design §4.4): a sheet of rows, the current one ticked. */
@Composable
fun ThinkMenu(current: ThinkLevel, onPick: (ThinkLevel) -> Unit, onDismiss: () -> Unit) {
    DemoSheet(onDismissRequest = onDismiss) { ThinkMenuContent(current, onPick, onDismiss) }
}

/** The sheet's contents, without the window: a row per level, then closes. */
@Composable
fun ColumnScope.ThinkMenuContent(current: ThinkLevel, onPick: (ThinkLevel) -> Unit, onDone: () -> Unit) {
    Section("回答前思考深度") {
        GroupedList {
            for (level in ThinkLevel.entries) {
                row {
                    ListRow(
                        title = level.title(),
                        subtitle = level.hint(),
                        selected = level == current,
                        onClick = {
                            onPick(level)
                            onDone()
                        },
                    )
                }
            }
        }
    }
}

private fun ThinkLevel.title() =
    when (this) {
        ThinkLevel.Off -> "关闭"
        ThinkLevel.Quick -> "快速"
        ThinkLevel.Balanced -> "均衡"
        ThinkLevel.Deep -> "深入"
    }

private fun ThinkLevel.hint() =
    when (this) {
        ThinkLevel.Off -> "直接给出回答"
        ThinkLevel.Quick -> "简短思考后作答"
        ThinkLevel.Balanced -> "充分推敲后作答"
        ThinkLevel.Deep -> "深度思考，不限时长"
    }

/**
 * The engine's level as the design system draws it; each `when` fails to compile when an entry is added to one enum.
 */
internal fun Think.level(): ThinkLevel =
    when (this) {
        Think.Off -> ThinkLevel.Off
        Think.Quick -> ThinkLevel.Quick
        Think.Balanced -> ThinkLevel.Balanced
        Think.Deep -> ThinkLevel.Deep
    }

internal fun ThinkLevel.think(): Think =
    when (this) {
        ThinkLevel.Off -> Think.Off
        ThinkLevel.Quick -> Think.Quick
        ThinkLevel.Balanced -> Think.Balanced
        ThinkLevel.Deep -> Think.Deep
    }
