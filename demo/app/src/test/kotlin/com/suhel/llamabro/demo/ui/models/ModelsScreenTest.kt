package com.suhel.llamabro.demo.ui.models

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.suhel.llamabro.demo.designsystem.theme.DemoTheme
import com.suhel.llamabro.demo.designsystem.theme.LightDemoColors
import com.suhel.llamabro.demo.designsystem.theme.ThemeMode
import com.suhel.llamabro.demo.models.ImportProgress
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.hub.HfModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The Models page with local-model import and Chinese localization: browsing local models, local search,
 * import progress/error banner, FAB, intro dialog, and Remove in danger.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelsScreenTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val swiftKey = HfModel.parse("local/qwen3-5-0-8b:LOCAL")
    private val deepKey = HfModel.parse("local/qwen3-5-4b:LOCAL")
    private val onPhone =
        ModelEntry.of(LibraryModel(swiftKey, "Qwen3.5 0.8B", 700_000_000, null, isDefault = true))
    private val deep =
        ModelEntry.of(LibraryModel(deepKey, "Qwen3.5 4B", 3_400_000_000, null, isDefault = false))

    private fun browse(intro: Boolean = false, onPhone: List<ModelEntry> = emptyList(), storage: StorageInfo? = null) =
        Browse(intro, emptyList(), onPhone, storage)

    private val noSearch = SearchView("", emptyList(), emptyList(), HubAnswer.Idle)
    private var page by mutableStateOf(ModelsPage(browse(onPhone = listOf(onPhone, deep)), noSearch, searching = false))

    private fun show(actions: ModelsActions = ModelsActions(), onBack: (() -> Unit)? = null) {
        rule.setContent {
            DemoTheme(ThemeMode.Light) {
                ModelsScreen(page, actions, onBack) { entry, _, modifier ->
                    EntryRow(
                        entry,
                        fit = null,
                        size = entry.size,
                        state = null,
                        fact = null,
                        onClick = {},
                        onToggle = {},
                        onCancel = {},
                        modifier = modifier,
                    )
                }
            }
        }
        rule.waitForIdle()
    }

    private fun row(name: String): SemanticsNodeInteraction =
        rule.onNode(hasTestTag(MODEL_ROW) and hasText(name, substring = true))

    private fun field() = rule.onNode(hasSetTextAction() and hasAnyAncestor(hasTestTag(MODELS_SEARCH)))

    @Test
    fun leavingSearchReturnsToBrowseAtTheTop() {
        val many =
            (1..8).map { i ->
                ModelEntry.of(LibraryModel(HfModel.parse("local/model-$i:LOCAL"), "本地模型 $i", 700_000_000, null, false))
            }
        page =
            page.copy(
                browse = browse(onPhone = many),
                search = SearchView("", onPhone = many),
                searching = true,
            )
        show()
        rule.onNodeWithTag("model_list").performScrollToIndex(5)
        page = page.copy(searching = false)
        rule.waitForIdle()
        rule.onNodeWithText(ON_THIS_PHONE).assertIsDisplayed()
        val list = rule.onNodeWithTag("model_list").getBoundsInRoot()
        val label = rule.onNodeWithText(ON_THIS_PHONE).getBoundsInRoot()
        assertTrue("the label is at the list's top", label.top >= list.top)
    }

    @Test
    fun aProblemIsALineUnderTheFieldNotARowInTheList() {
        var closed = false
        page = page.copy(problem = "无法移除 Qwen3.5 4B，请重试。")
        show(ModelsActions(onDismissProblem = { closed = true }))
        rule.onNodeWithTag("models_problem").assertIsDisplayed()
        rule.onNode(hasTestTag("models_problem") and hasAnyAncestor(hasTestTag("model_list"))).assertDoesNotExist()
        rule.onNodeWithText("确定").performClick()
        assertTrue(closed)
    }

    @Test
    fun typingFiltersTheLocalRowsAtOnceAndEmptyQueryShowsNotice() {
        val all = listOf(onPhone, deep)
        page = page.copy(searching = true, search = SearchView("", onPhone = all))
        show(
            ModelsActions(
                onQuery = { text ->
                    val local = all.filter { it.name.contains(text, ignoreCase = true) }
                    page = page.copy(search = SearchView(text, onPhone = local))
                },
            ),
        )
        field().performTextInput("4B")
        rule.waitForIdle()
        row("Qwen3.5 4B").assertExists()
        row("Qwen3.5 0.8B").assertDoesNotExist()

        page = page.copy(search = SearchView("zzz", onPhone = emptyList()))
        rule.waitForIdle()
        rule.onNodeWithText(NO_MATCHING_LOCAL_MODELS).assertIsDisplayed()
    }

    @Test
    fun emptyPhoneShowsImportNoticeAndImportFabTriggersAction() {
        var imports = 0
        page = page.copy(browse = browse(onPhone = emptyList()))
        show(ModelsActions(onImport = { imports++ }))
        rule.onNodeWithText(EMPTY_LOCAL_MODELS).assertIsDisplayed()
        rule.onNodeWithTag(IMPORT_MODEL_BUTTON).performClick()
        assertEquals(1, imports)
    }

    @Test
    fun importProgressBannerShowsAndHidesFab() {
        page = page.copy(importing = ImportProgress("Qwen3.5-4B.gguf", 500_000_000, 2_000_000_000))
        show()
        rule.onNodeWithTag("import_progress").assertIsDisplayed()
        rule.onNodeWithText("正在导入 Qwen3.5-4B.gguf", substring = true).assertIsDisplayed()
        rule.onNodeWithTag(IMPORT_MODEL_BUTTON).assertDoesNotExist()
    }

    @Test
    fun aFreshInstallShowsTheIntroAndWhatsAModelTeachesTheFiveSymbols() {
        page = page.copy(browse = browse(intro = true), intro = true)
        show()
        rule.onNodeWithText(MODELS_INTRO).assertIsDisplayed()
        rule.onNodeWithText("什么是模型？").performClick()
        rule.waitForIdle()
        for (words in listOf("运行流畅", "可较好运行", "运行较慢", "超出内存限制", "不可用于对话")) {
            rule.onNodeWithText(words).assertExists()
        }
    }

    @Test
    fun theStorageIsTheOnThisPhoneSectionsNote() {
        page =
            page.copy(
                browse = browse(onPhone = listOf(onPhone), storage = StorageInfo(6_100_000_000, 120_000_000_000)),
            )
        show()
        rule.onNodeWithText(ON_THIS_PHONE).assertIsDisplayed()
        rule.onNodeWithText("已用 6.1 GB · 可用 120 GB").assertIsDisplayed()
        row("Qwen3.5 0.8B").assertExists()
        rule.onNodeWithText("默认", substring = true, useUnmergedTree = true).assertExists()
    }

    @Test
    fun backInSearchModeLeavesSearchAndNoBackWhenNull() {
        var left = 0
        var onBack by mutableStateOf<(() -> Unit)?>(value = {})
        page = page.copy(searching = true, search = SearchView("qwen", onPhone = listOf(onPhone)))
        rule.setContent {
            DemoTheme(ThemeMode.Light) {
                ModelsScreen(page, ModelsActions(onLeaveSearch = { left++ }), onBack) { _, _, _ -> }
            }
        }
        rule.waitForIdle()
        rule.runOnUiThread { rule.activity.onBackPressedDispatcher.onBackPressed() }
        rule.waitForIdle()
        assertEquals(1, left)
        rule.onNode(hasContentDescription("返回")).performClick()
        assertEquals(2, left)

        page = page.copy(searching = false)
        onBack = null
        rule.waitForIdle()
        rule.onNode(hasContentDescription("返回")).assertDoesNotExist()
    }

    @Test
    fun theRemoveDialogsConfirmIsInTheDangerColour() {
        val model = LibraryModel(swiftKey, "Qwen3.5 0.8B", 700_000_000, null, isDefault = false)
        page = page.copy(pendingRemove = model)
        show()
        val remove = rule.onNodeWithText("移除", useUnmergedTree = true)
        remove.assertIsDisplayed()
        val layouts = mutableListOf<TextLayoutResult>()
        remove
            .fetchSemanticsNode()
            .config[SemanticsActions.GetTextLayoutResult]
            .action
            ?.invoke(layouts)
        assertEquals(
            LightDemoColors.danger,
            layouts
                .single()
                .layoutInput.style.color,
        )
    }
}
