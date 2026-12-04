package com.suhel.llamabro.demo.ui.models

import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.suhel.llamabro.demo.designsystem.components.DemoSheet
import com.suhel.llamabro.demo.designsystem.components.DemoSheetState
import com.suhel.llamabro.demo.designsystem.components.SheetFrame
import com.suhel.llamabro.demo.designsystem.components.rememberDemoSheetState
import com.suhel.llamabro.demo.designsystem.theme.DemoSize
import com.suhel.llamabro.demo.designsystem.theme.DemoTheme
import com.suhel.llamabro.demo.designsystem.theme.ThemeMode
import com.suhel.llamabro.demo.models.ImportProgress
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The model detail sheet for local GGUF models: fixed foot height across states, capability icons,
 * local GGUF + mmproj attachment UI, Chinese localization, and closing animation behavior.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelCardSheetTest {
    @get:Rule
    val rule = createComposeRule()

    private val onPhone = CardPreviews.states.single { it.first == "On this phone" }.second

    private fun showCard(view: CardView, actions: CardActions = CardActions(), problem: String? = null) {
        rule.setContent {
            DemoTheme(ThemeMode.Light) { ModelCardSheet(view, actions, onDismiss = {}, problem = problem) }
        }
        rule.waitForIdle()
    }

    @Test
    fun theFootIsSixtyFourDpInEveryState() {
        val feet =
            listOf(
                CardFoot.OnPhone(another = true),
                CardFoot.OnPhone(another = false),
                CardFoot.CantChat,
            )
        var view by mutableStateOf(onPhone)
        rule.setContent { DemoTheme(ThemeMode.Light) { ModelCardSheet(view, CardActions(), onDismiss = {}) } }
        for (foot in feet) {
            view = onPhone.copy(foot = foot)
            rule.waitForIdle()
            assertEquals("$foot", DemoSize.sheetFoot, rule.onNodeWithTag(SHEET_FOOT).getBoundsInRoot().height)
        }
    }

    @Test
    fun atTwiceTheFontTheFootKeepsOneHeight() {
        val feet = listOf(CardFoot.OnPhone(another = false), CardFoot.CantChat)
        var view by mutableStateOf(onPhone)
        rule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 2f)) {
                DemoTheme(ThemeMode.Light) {
                    SheetFrame(pinned = { CardFootView(view.foot, CardActions()) }) {
                        Text(view.header.name)
                    }
                }
            }
        }
        val heights =
            feet.map { foot ->
                view = onPhone.copy(foot = foot)
                rule.waitForIdle()
                rule.onNodeWithTag(SHEET_FOOT).getBoundsInRoot().height
            }
        assertTrue("$heights", heights.all { it == heights.first() })
    }

    @Test
    fun localFilesSectionDisplaysModelAndMmprojControls() {
        var imported = 0
        var removed = 0
        var view by mutableStateOf(onPhone)
        val actions = CardActions(onImportMmproj = { imported++ }, onRemoveMmproj = { removed++ })
        rule.setContent { DemoTheme(ThemeMode.Light) { ModelCardSheet(view, actions, onDismiss = {}) } }
        rule.waitForIdle()
        rule.onNodeWithTag("local_files").assertExists()
        rule.onNodeWithText("主模型文件", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("Qwen3.5-4B-Q4_K_M.gguf", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("多模态投影文件 (mmproj)", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("导入", useUnmergedTree = true).performClick()
        assertEquals(1, imported)

        view =
            onPhone.copy(
                localFiles =
                    LocalFilesView(
                        "Qwen3.5-4B-Q4_K_M.gguf",
                        2_740_937_888L,
                        "mmproj-F16.gguf",
                        675_000_000L,
                    ),
            )
        rule.waitForIdle()
        rule.onNodeWithText("mmproj-F16.gguf · 0.7 GB", useUnmergedTree = true).assertExists()
        rule.onNodeWithText("移除", useUnmergedTree = true).performClick()
        assertEquals(1, removed)
    }

    @Test
    fun mmprojProgressBannerDisplaysDuringImport() {
        val withProgress =
            onPhone.copy(
                localFiles =
                    LocalFilesView(
                        "Qwen3.5-4B-Q4_K_M.gguf",
                        2_740_937_888L,
                        mmprojProgress = ImportProgress("mmproj-F16.gguf", 100_000_000L, 500_000_000L),
                    ),
            )
        showCard(withProgress)
        rule.onNodeWithTag("mmproj_progress").assertExists()
        rule.onNodeWithText("正在导入投影文件 mmproj-F16.gguf", substring = true).assertExists()
    }

    @Test
    fun theHeadersOneQuietLineSaysTheIconsAndTheFit() {
        showCard(onPhone)
        rule.onAllNodesWithText("深度思考", substring = true).assertCountEquals(0)
        rule.onAllNodesWithText(onPhone.header.repo).assertCountEquals(0)
        val spoken =
            rule
                .onNodeWithTag("card_facts")
                .fetchSemanticsNode()
                .config[SemanticsProperties.ContentDescription]
                .single()
        val fit =
            onPhone.header.fit!!
                .label
                .text()
        assertTrue(spoken, "深度思考" in spoken && spoken.endsWith(fit))
    }

    @Test
    fun aStartChatActionFiresOnTap() {
        var started = 0
        showCard(onPhone, CardActions(onStartChat = { started++ }))
        rule.onNodeWithText("开始对话").performClick()
        assertEquals(1, started)
    }

    @Test
    fun aProblemNoticeDismisses() {
        var dismissed = 0
        showCard(onPhone, CardActions(onDismissProblem = { dismissed++ }), problem = "导入失败")
        rule.onNodeWithTag("sheet_problem").assertExists()
        rule.onNodeWithText("确定").performClick()
        assertEquals(1, dismissed)
    }

    @Test
    fun aCloseCaughtOnItsWayDownFollowsTheLiveCardAgain() {
        lateinit var closer: CardCloser
        lateinit var sheet: DemoSheetState
        lateinit var scope: CoroutineScope
        var live by mutableStateOf(onPhone)
        rule.setContent {
            DemoTheme(ThemeMode.Light) {
                sheet = rememberDemoSheetState()
                scope = rememberCoroutineScope()
                closer = remember { CardCloser(sheet, scope) }
                DemoSheet(onDismissRequest = {}, state = sheet) { Text(closer.shown(live)!!.header.name) }
            }
        }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnIdle { closer.close(onPhone) {} }
        repeat(3) {
            rule.mainClock.advanceTimeBy(FRAME_MILLIS)
            rule.waitForIdle()
        }
        live = live.copy(header = live.header.copy(name = "Changed while closing"))
        rule.mainClock.advanceTimeBy(FRAME_MILLIS)
        rule.waitForIdle()
        rule.onNodeWithText("Changed while closing").assertDoesNotExist()
        rule.runOnIdle { scope.launch { sheet.expand() } }
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.onNodeWithText("Changed while closing").assertExists()
        rule.onNodeWithContentDescription(DRAG_HANDLE).assertExists()
    }

    private companion object {
        const val SHEET_FOOT = "ds_sheet_foot"
        const val DRAG_HANDLE = "拖动手柄"
        const val FRAME_MILLIS = 16L
    }
}
