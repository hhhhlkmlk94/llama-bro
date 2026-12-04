package com.suhel.llamabro.demo.ui.shell

import androidx.activity.compose.ReportDrawnWhen
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.suhel.llamabro.demo.data.ChatSummary
import com.suhel.llamabro.demo.designsystem.components.BottomTab
import com.suhel.llamabro.demo.designsystem.components.ChatRow
import com.suhel.llamabro.demo.designsystem.components.DemoFab
import com.suhel.llamabro.demo.designsystem.components.DemoIcons
import com.suhel.llamabro.demo.designsystem.components.ListHomeScreen
import com.suhel.llamabro.demo.designsystem.components.Notice
import com.suhel.llamabro.demo.designsystem.components.SearchField
import com.suhel.llamabro.demo.designsystem.components.TopBar
import com.suhel.llamabro.demo.designsystem.components.TopBarTitle
import java.time.ZoneId

/** Where each of [ChatListTabs] goes, in their order. */
val chatListRoutes = listOf(Routes.CHATS, Routes.models(), Routes.LIBRARY, Routes.SERVER, Routes.SETTINGS)

/** The Chat list layout's bottom tabs. */
val ChatListTabs =
    listOf(
        BottomTab("对话", DemoIcons.Chats),
        BottomTab("模型", DemoIcons.Models),
        BottomTab("知识库", DemoIcons.Library),
        BottomTab("服务", DemoIcons.Serve),
        BottomTab("设置", DemoIcons.Settings),
    )

/**
 * The Chat list layout's home, stateful: the chats and the search text come from [viewModel], and the long-press
 * sheets are its own; [onDelete] deletes a chat. Typing in the search recomposes only the list.
 */
@Composable
fun ChatListHome(
    viewModel: ShellViewModel,
    onOpenChat: (Long) -> Unit,
    onNewChat: () -> Unit,
    onDelete: (Long) -> Unit,
) {
    val chats by viewModel.chats.collectAsStateWithLifecycle()
    val search by viewModel.searchText.collectAsStateWithLifecycle()
    var pressed by remember { mutableStateOf<ChatSummary?>(null) }
    // measured by the startup benchmark: "fully drawn" is the home with its chats on screen
    ReportDrawnWhen { chats.isNotEmpty() }
    val now = remember(chats) { viewModel.now() }
    val zone = remember { viewModel.zone() }
    ChatListContent(
        chats,
        search,
        now,
        zone,
        viewModel::search,
        onOpenChat,
        onNewChat,
        onLongPress = { pressed = it },
    )
    ChatActionsSheets(pressed, { pressed = null }, viewModel::rename, onDelete)
}

/**
 * The Chat list layout's home, stateless (demo design §4.2): the "Chats" title, "Search chats", rows with the model's
 * initial, the title, the time and "<Model>: <last text>" or "You: <last text>", and a "New chat" button. No unread
 * counts, ticks or status.
 */
@Composable
fun ChatListContent(
    chats: List<ChatSummary>,
    search: String,
    now: Long,
    zone: ZoneId,
    onSearch: (String) -> Unit,
    onOpenChat: (Long) -> Unit,
    onNewChat: () -> Unit,
    onLongPress: (ChatSummary) -> Unit,
    modifier: Modifier = Modifier,
) {
    ListHomeScreen(
        topBar = { TopBar(title = { TopBarTitle("对话") }) },
        header = {
            SearchField(search, onSearch, "搜索对话", Modifier.fillMaxWidth())
            if (chats.isEmpty()) {
                Notice(if (search.isBlank()) "还没有对话，开始聊天吧。" else "没有匹配的对话。")
            }
        },
        modifier = modifier,
        fab = { DemoFab("新建对话", DemoIcons.NewChat, onNewChat) },
    ) { bars ->
        LazyColumn(Modifier.fillMaxSize().testTag("chat_list"), contentPadding = bars) {
            items(chats, key = { it.id }, contentType = { "chat" }) { chat ->
                ChatRow(
                    avatar = ChatListFormat.avatarLetter(chat.modelKey),
                    title = chat.title,
                    time = ChatListFormat.rowTime(chat.updatedAt, now, zone),
                    preview = ChatListFormat.preview(chat),
                    fromUser = chat.lastFromUser,
                    onClick = { onOpenChat(chat.id) },
                    onLongClick = { onLongPress(chat) },
                )
            }
        }
    }
}
