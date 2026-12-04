package com.suhel.llamabro.demo.ui.models

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.text.TextLayoutResult
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.suhel.llamabro.DeviceKind
import com.suhel.llamabro.demo.designsystem.theme.DemoTheme
import com.suhel.llamabro.demo.designsystem.theme.LightDemoColors
import com.suhel.llamabro.demo.designsystem.theme.ThemeMode
import com.suhel.llamabro.demo.models.DeviceFacts
import com.suhel.llamabro.demo.models.LibraryModel
import com.suhel.llamabro.demo.models.LocalModelStore
import com.suhel.llamabro.hub.HfModel
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.flowOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.ZoneOffset
import kotlin.coroutines.EmptyCoroutineContext

/**
 * The Models page list behavior: stable keys across modes, empty vs filtered items, localized labels,
 * Back arrow visibility without shifting title, and swipe-to-remove on local models.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelsPageListTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val swiftKey = HfModel.parse("local/qwen3-5-0-8b:LOCAL")
    private val onPhone = ModelEntry.of(LibraryModel(swiftKey, "Qwen3.5 0.8B", 700_000_000, null, isDefault = true))
    private val browse = Browse(false, emptyList(), listOf(onPhone), null)
    private val noSearch = SearchView("", onPhone = listOf(onPhone))
    private var page by mutableStateOf(ModelsPage(browse, noSearch, searching = false))

    private fun show(onBack: (() -> Unit)? = null) {
        rule.setContent {
            DemoTheme(ThemeMode.Light) {
                ModelsScreen(page, ModelsActions(), onBack) { entry, _, modifier ->
                    EntryRow(entry, null, entry.size, null, null, {}, {}, {}, modifier)
                }
            }
        }
        rule.waitForIdle()
    }

    private fun rows(name: String) =
        rule.onAllNodes(hasTestTag(MODEL_ROW) and hasText(name, substring = true)).fetchSemanticsNodes().size

    private fun SemanticsNodeInteraction.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        fetchSemanticsNode()
            .config
            .getOrNull(SemanticsActions.GetTextLayoutResult)
            ?.action
            ?.invoke(results)
        return results.single()
    }

    @Test
    fun aModelListedTwiceKeepsItsFirstPlaceAndTheListHasNoKeyTwice() {
        val twice = Browse(false, emptyList(), listOf(onPhone, onPhone), null)
        val items = modelsItems(ModelsPage(twice, noSearch, searching = false))
        assertEquals(items.size, items.map { it.key }.toSet().size)
        assertEquals(1, items.count { it is ModelsItem.Row && it.entry == onPhone })
        page = ModelsPage(twice, noSearch, searching = false)
        show()
        assertEquals(1, rows("Qwen3.5 0.8B"))
    }

    @Test
    fun searchAndBrowseKeepOneLocalGroupLabel() {
        val labels = { searching: Boolean ->
            modelsItems(ModelsPage(browse, noSearch, searching))
                .filterIsInstance<ModelsItem.Label>()
                .map { it.text }
        }
        assertEquals(listOf(ON_THIS_PHONE), labels(false))
        assertEquals(listOf(ON_THIS_PHONE), labels(true))
    }

    @Test
    fun theIntroFoldsAwayInSearchModeAndComesBack() {
        page = page.copy(browse = browse.copy(intro = true), intro = true)
        show()
        rule.onNodeWithText(MODELS_INTRO).assertExists()
        page = page.copy(searching = true)
        rule.waitForIdle()
        rule.onNodeWithText(MODELS_INTRO).assertDoesNotExist()
        page = page.copy(searching = false)
        rule.waitForIdle()
        rule.onNodeWithText(MODELS_INTRO).assertExists()
    }

    @Test
    fun focusingTheFieldOnAFreshInstallFadesBackInWithoutMovingTheTitle() {
        page = page.copy(browse = browse.copy(intro = true), intro = true)
        show(onBack = null)
        val before = rule.onNodeWithText("模型").getBoundsInRoot().left
        page = page.copy(searching = true)
        rule.waitForIdle()
        rule.onNode(hasContentDescription("返回")).assertExists()
        assertEquals(before, rule.onNodeWithText("模型").getBoundsInRoot().left)
    }

    @Test
    fun theFieldSaysSearchLocalModels() {
        show()
        rule.onNodeWithText("搜索本地模型").assertExists()
        rule.onNodeWithText("Search Hugging Face").assertDoesNotExist()
    }

    @Test
    fun aRowOnThePhoneSaysOnlyDefaultAndNoEmbeddingsGlyphWhenCantChat() {
        assertNull(stateWord(onPhone.copy(isDefault = false), null))
        assertEquals("默认", stateWord(onPhone.copy(isDefault = true), null))
        assertEquals("已在本机", stateWord(onPhone.copy(onPhone = false), RowState(RowBadge.OnPhone, null)))

        val embedder =
            ModelEntry.of(
                LibraryModel(LocalModelStore.EMBEDDER_KEY, "BGE Small", 36_000_000, null, isDefault = false),
            )
        assertTrue(capabilities(embedder).isEmpty())
        page = ModelsPage(Browse(false, emptyList(), listOf(embedder), null), SearchView(""), false)
        show()
        val name = rule.onNodeWithText("BGE Small")
        assertEquals(
            LightDemoColors.ink,
            name
                .layout()
                .layoutInput.style.color,
        )
        assertEquals(0, rule.onAllNodes(hasContentDescription("文本嵌入")).fetchSemanticsNodes().size)
    }

    @Test
    fun theLibraryShowsBeforeThePhonesFactsAreRead() {
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        val models = FakeModelLibrary()
        models.shelf.value = listOf(LibraryModel(swiftKey, "Qwen3.5 0.8B", 700_000_000, null, isDefault = true))
        val facts = CompletableDeferred<DeviceFacts>()
        val cache = FakeHubSearch()
        val vm =
            ModelsViewModel(
                hub = cache,
                models = models,
                facts = { facts.await() },
                freeBytes = { 120_000_000_000L },
                firstRunSeen = flowOf(true),
                clock = { 0L },
                zone = ZoneOffset.UTC,
                io = EmptyCoroutineContext,
                savedState = SavedStateHandle(),
            )
        try {
            rule.setContent { DemoTheme(ThemeMode.Light) { ModelsHost(vm, onBack = null, onOpenChat = {}) } }
            rule.waitUntil(WAIT_MILLIS) { rows("Qwen3.5 0.8B") == 1 }
            val top = rule.onNode(hasTestTag(MODEL_ROW) and hasText("Qwen3.5 0.8B", substring = true)).getBoundsInRoot()
            facts.complete(DeviceFacts(budgetBytes = 8L shl 30, chip = DeviceKind.Gpu))
            rule.waitForIdle()
            val after =
                rule.onNode(hasTestTag(MODEL_ROW) and hasText("Qwen3.5 0.8B", substring = true)).getBoundsInRoot()
            assertEquals(top, after)
        } finally {
            vm.viewModelScope.cancel()
            scope.cancel()
        }
    }

    @Test
    fun swipingLocalRowTriggersRemove() {
        var removed: LibraryModel? = null
        val model = LibraryModel(swiftKey, "Qwen3.5 0.8B", 812_000_000, null, isDefault = true)
        page = ModelsPage(Browse(false, emptyList(), listOf(ModelEntry.of(model)), null), SearchView(""), false)
        rule.setContent {
            DemoTheme(ThemeMode.Light) {
                ModelsScreen(page, ModelsActions(onRemove = { removed = it.libraryModel() }), null) { e, _, m ->
                    EntryRow(e, null, e.size, null, null, {}, {}, {}, m)
                }
            }
        }
        rule.waitForIdle()
        rule.onNode(hasTestTag("library_model")).performTouchInput { swipeLeft() }
        rule.waitForIdle()
        assertEquals(model, removed)
    }

    private companion object {
        const val WAIT_MILLIS = 10_000L
    }
}
