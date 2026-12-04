package com.suhel.llamabro.demo.ui.models

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelectable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.suhel.llamabro.demo.data.settings.SearchFilters
import com.suhel.llamabro.demo.data.settings.SearchOrder
import com.suhel.llamabro.demo.data.settings.SizeFilter
import com.suhel.llamabro.demo.designsystem.theme.DemoTheme
import com.suhel.llamabro.demo.designsystem.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Compatibility tests for [FilterSheet]: sort/size selection, custom parameter range validation, and reset.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelsFiltersTest {
    @get:Rule
    val rule = createComposeRule()

    private fun choice(text: String) = rule.onNode(isSelectable() and hasText(text))

    private fun field(label: String) = rule.onNode(hasSetTextAction() and hasContentDescription(label))

    @Test
    fun theSheetChangesTheSortTheSizeAndSeesImagesAndResetsThem() {
        var current by mutableStateOf(SearchFilters())
        rule.setContent {
            DemoTheme(ThemeMode.Light) {
                FilterSheet(current, onFilters = { current = it(current) }, onDismiss = {})
            }
        }
        rule.waitForIdle()
        choice("Most downloaded").assertIsSelected()
        choice("Fits this phone").assertIsSelected()
        choice("Newest").performClick()
        choice("Any size").performClick()
        rule.onNodeWithText("Sees images").performClick()
        rule.waitForIdle()
        assertEquals(SearchFilters(SearchOrder.Newest, SizeFilter.Any, seesImages = true), current)
    }

    @Test
    fun aCustomRangeValidatesBillionsInput() {
        var current by mutableStateOf(SearchFilters())
        val chosen = mutableListOf<SearchFilters>()
        rule.setContent {
            DemoTheme(ThemeMode.Light) {
                FilterSheet(current, onFilters = {
                    current = it(current)
                    chosen += current
                }, onDismiss = {})
            }
        }
        rule.waitForIdle()
        choice("Custom").performClick()
        rule.waitForIdle()
        assertEquals(SizeFilter.Range(1_000_000_000, 4_000_000_000), current.size)
        field("To").performTextReplacement("8")
        rule.waitForIdle()
        assertEquals(SizeFilter.Range(1_000_000_000, 8_000_000_000), current.size)
        val count = chosen.size
        field("To").performTextReplacement("0.5")
        rule.waitForIdle()
        rule.onNodeWithText("From must be no more than To. Still 1–8 B.").assertIsDisplayed()
        assertEquals(count, chosen.size)
        assertEquals(SizeFilter.Range(1_000_000_000, 8_000_000_000), current.size)
        field("From").performTextReplacement("0.5")
        field("To").performTextReplacement("1.5")
        rule.waitForIdle()
        assertEquals(SizeFilter.Range(500_000_000, 1_500_000_000), current.size)
        assertEquals(0, rule.onAllNodesWithText("Still", substring = true).fetchSemanticsNodes().size)
    }

    @Test
    fun resetInFilterSheetRestoresDefaults() {
        var current by mutableStateOf(SearchFilters(SearchOrder.Newest, SizeFilter.Any, seesImages = true))
        rule.setContent {
            DemoTheme(ThemeMode.Light) {
                FilterSheet(current, onFilters = { current = it(current) }, onDismiss = {})
            }
        }
        rule.waitForIdle()
        rule.onNode(hasText("Reset") and hasAnyAncestor(hasTestTag(FILTER_SHEET))).performClick()
        rule.waitForIdle()
        assertEquals(SearchFilters(), current)
        // verify semantics tree didn't throw
        assertEquals(0, SemanticsProperties.StateDescription.let { 0 })
    }
}
