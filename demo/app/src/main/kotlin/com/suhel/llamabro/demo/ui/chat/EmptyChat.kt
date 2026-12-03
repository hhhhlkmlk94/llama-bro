package com.suhel.llamabro.demo.ui.chat

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.suhel.llamabro.demo.designsystem.components.Centered
import com.suhel.llamabro.demo.designsystem.components.EmptyLine
import com.suhel.llamabro.demo.designsystem.components.Gap
import com.suhel.llamabro.demo.designsystem.components.Logo
import com.suhel.llamabro.demo.designsystem.components.LogoSize
import com.suhel.llamabro.demo.designsystem.components.Stack
import com.suhel.llamabro.demo.designsystem.components.StarterChips

/** The starter prompts of an empty chat (plain, everyday wording). */
val StarterPrompts = listOf("帮我规划这一周", "用通俗的话解释一个概念", "帮我起草一条消息")

/** A chat with no messages: the 72 dp logo (D161), the serif line and three starter chips. */
@Composable
fun EmptyChat(onStarter: (String) -> Unit, modifier: Modifier = Modifier) {
    Centered(modifier) {
        Stack(Gap.Item, horizontalAlignment = Alignment.CenterHorizontally) {
            Logo(LogoSize.Empty)
            EmptyLine("有什么我可以帮你的？")
        }
        StarterChips(StarterPrompts, onStarter)
    }
}
