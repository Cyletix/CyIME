package com.kingzcheung.xime.ui.keyboard

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.clipboard.ClipboardItem
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.clipboard.ClipboardTestReset
import com.kingzcheung.xime.clipboard.ImportedClip
import com.kingzcheung.xime.service.CandidateState
import com.kingzcheung.xime.service.InputUIState
import com.kingzcheung.xime.ui.theme.XimeTheme
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w800dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ClipboardSearchSplitTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @Before fun reset() = ClipboardTestReset.reset()
    @After fun cleanup() = ClipboardTestReset.reset()

    private val text = "orchard123river"
    private val splits = mutableListOf<String>()

    private fun show(query: String, items: List<ClipboardItem>) {
        val clipboard = ClipboardManager.getInstance(rule.activity)
        clipboard.boardQuery.value = query
        val callbacks = KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {},
            clipboard = ClipboardCallbacks(onClipboardSearchSplit = { splits += it }))
        val candidates = mutableStateOf(CandidateState())
        rule.setContent {
            XimeTheme(darkTheme = false) {
                ClipboardSearchResults(clipboard, candidates, false, InputUIState().inputProfile,
                    items, callbacks, {}, Modifier.size(360.dp, 400.dp))
            }
        }
    }

    @Test fun longPressFilteredResultSplitsEntireRecord() {
        val clipboard = ClipboardManager.getInstance(rule.activity)
        runBlocking { clipboard.importItems(listOf(ImportedClip(text))) }
        // No initial cards: the item must come from the live query.
        show("123", emptyList())
        rule.waitUntil(5_000) { rule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText(text).performTouchInput { longClick() }
        rule.onNodeWithText("分词").performClick()
        rule.runOnIdle { assertEquals(listOf(text), splits) }
    }

    @Test fun moreMenuSplitsRecordBeforeTyping() {
        show("", listOf(ClipboardItem(1L, text, timestamp = 1)))
        rule.onNodeWithTag("clipboard-card-more:text:1").performClick()
        rule.onNodeWithText("分词").performClick()
        rule.runOnIdle { assertEquals(listOf(text), splits) }
    }
}
