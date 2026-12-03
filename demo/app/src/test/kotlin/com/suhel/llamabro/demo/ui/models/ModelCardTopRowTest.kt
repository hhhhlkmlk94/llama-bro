package com.suhel.llamabro.demo.ui.models

import androidx.activity.ComponentDialog
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.suhel.llamabro.demo.designsystem.components.DemoSheet
import com.suhel.llamabro.demo.designsystem.components.rememberDemoSheetState
import com.suhel.llamabro.demo.designsystem.theme.DemoTheme
import com.suhel.llamabro.demo.designsystem.theme.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** The card sheet's top row navigation and closing animation guard. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ModelCardTopRowTest {
    @get:Rule
    val rule = createComposeRule()

    private val base = CardPreviews.states.single { it.first == "On this phone" }.second

    private fun show(actions: CardActions, view: CardView = base, opening: String? = null) {
        rule.setContent {
            DemoTheme(ThemeMode.Light) { ModelCardSheet(view, actions, onDismiss = {}, opening = opening) }
        }
        rule.waitForIdle()
    }

    @Test fun theRootCardHasNoBack() {
        show(CardActions())
        rule.onNodeWithTag("card_back").assertDoesNotExist()
    }

    @Test fun aStackedCardsBackGoesBack() {
        var back = 0
        show(CardActions(onBack = { back++ }))
        rule.onNodeWithContentDescription("返回").performClick()
        assertEquals(1, back)
    }

    @Test fun theSystemBackGoesBackACardBeforeItCloses() {
        var back = 0
        var dismissed = 0
        rule.setContent {
            DemoTheme(ThemeMode.Light) {
                ModelCardSheet(base, CardActions(onBack = { back++ }), onDismiss = { dismissed++ })
            }
        }
        rule.waitForIdle()
        rule.runOnUiThread {
            (ShadowDialog.getLatestDialog() as ComponentDialog).onBackPressedDispatcher.onBackPressed()
        }
        rule.waitForIdle()
        assertEquals(1, back)
        assertEquals(0, dismissed)
    }

    @Test fun openingNoticeDisplaysLocalizedText() {
        show(CardActions(), opening = "Qwen/Qwen3.5-4B")
        rule.onNodeWithTag("sheet_opening").assertExists()
        rule.onNodeWithText("正在打开 Qwen/Qwen3.5-4B…").assertExists()
    }

    @Test fun aSecondCloseDuringTheSlideDoesNothing() {
        lateinit var closer: CardCloser
        val ran = mutableListOf<String>()
        rule.setContent {
            DemoTheme(ThemeMode.Light) {
                val sheet = rememberDemoSheetState()
                val scope = rememberCoroutineScope()
                closer = remember { CardCloser(sheet, scope) }
                DemoSheet(onDismissRequest = {}, state = sheet) { Text(base.header.name) }
            }
        }
        rule.waitForIdle()
        rule.runOnIdle {
            closer.close(base) { ran += "first" }
            closer.close(base) { ran += "second" }
        }
        rule.waitForIdle()
        assertEquals(listOf("first"), ran)
    }
}
