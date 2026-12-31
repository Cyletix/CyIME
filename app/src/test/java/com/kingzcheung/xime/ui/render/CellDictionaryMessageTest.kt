package com.kingzcheung.xime.ui.render

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.CellDictionaryState
import com.kingzcheung.xime.ui.settings.CellDictionarySettingsPanel
import com.kingzcheung.xime.ui.theme.XimeTheme
import com.kingzcheung.xime.viewmodel.CellDictionaryUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 往下翻着点「下载」，进度和失败原因要看得见（#1407）：顶上那句滚出去以后写在底部，翻回顶上不写两遍。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w411dp-h891dp-xhdpi")
class CellDictionaryMessageTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Test fun failureIsVisibleWhereverTheListIs() {
        val state = mutableStateOf(CellDictionaryUiState(CellDictionaryState(), busy = false))
        rule.setContent {
            XimeTheme { CellDictionarySettingsPanel(state.value, {}, {}, { _, _ -> }, {}, {}, {}, embedded = true) }
        }
        val list = rule.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasContentDescription("汽车词汇大全的更多操作"))
        rule.runOnIdle { state.value = state.value.copy(message = "连不上", error = true) }
        rule.onNodeWithText("连不上").assertIsDisplayed()
        list.performScrollToIndex(0)
        rule.waitForIdle()
        rule.onNodeWithText("连不上").assertIsDisplayed()
        assertEquals(0, rule.onAllNodesWithTag("cell-dictionary-bottom-message").fetchSemanticsNodes().size)
        assertEquals(1, rule.onAllNodesWithText("连不上").fetchSemanticsNodes().size)
    }
}
