package com.kingzcheung.xime.ui.menubar

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.clipboard.ClipboardItem
import com.kingzcheung.xime.phrases.QuickPhraseItem
import com.kingzcheung.xime.phrases.QuickPhraseState
import com.kingzcheung.xime.phrases.QuickPhraseStore
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 剪贴板面板点分类标签、顶栏按钮时触发按键反馈（声音/振动）。点记录、点记录下的小块、点常用语会上屏，
 * 那一声由上屏处（onClipboardRecordCommitted）出，面板自己不再出，否则一下响两声（#1429）；多选时点记录不上屏，由面板出。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w420dp-h800dp-hdpi")
class ClipboardFeedbackTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun onlyTapsThatCommitNothingTriggerTheBoardsOwnFeedback() {
        KeyboardThemes.initFromConfig(rule.activity)
        var feedbacks = 0
        var selectedText: String? = null
        val items = listOf(
            ClipboardItem(1L, "测试剪贴板反馈", timestamp = 1000L),
        )
        rule.setContent {
            XimeTheme(darkTheme = false) {
                CompositionLocalProvider(LocalKeyboardInputPreferences provides KeyboardInputPreferences()) {
                    Box(Modifier.width(400.dp).height(300.dp)) {
                        ClipboardBoardView(
                            textItems = items,
                            images = emptyList(),
                            initialImages = false,
                            expanded = false,
                            pins = emptySet(),
                            photoAccess = false,
                            failure = null,
                            onBack = {},
                            onQuickSend = {},
                            onSelectText = { selectedText = it },
                            onSelectImage = {},
                            onSplit = { _, _ -> },
                            onAddQuick = {},
                            onPinsChange = {},
                            onRemove = {},
                            onPhotoAccess = {},
                            onPick = {},
                            onSystemPaste = {},
                            onShare = { _, _ -> },
                            onPullRemote = null,
                            onFeedback = { feedbacks++ },
                        )
                    }
                }
            }
        }
        rule.onNodeWithTag("clipboard-filter:TEXT").performClick()
        assertEquals(1, feedbacks)
        rule.onNodeWithTag("clipboard-card:text:1").performClick()
        assertEquals("测试剪贴板反馈", selectedText)
        assertEquals("上屏的那一声由上屏处出", 1, feedbacks)
        rule.onNodeWithTag("clipboard-more").performClick()
        assertEquals(2, feedbacks)
    }

    @Test fun snippetLeavesTheFeedbackToTheCommit() {
        KeyboardThemes.initFromConfig(rule.activity)
        var feedbacks = 0
        var part: String? = null
        rule.setContent {
            XimeTheme(darkTheme = false) {
                CompositionLocalProvider(LocalKeyboardInputPreferences provides KeyboardInputPreferences()) {
                    Box(Modifier.width(400.dp).height(300.dp)) {
                        ClipboardBoardView(
                            textItems = listOf(ClipboardItem(1L, "验证码 482913，五分钟内有效，电话 13800138000", timestamp = 1000L)),
                            images = emptyList(), initialImages = false, expanded = false, pins = emptySet(),
                            photoAccess = false, failure = null, onBack = {}, onQuickSend = {}, onSelectText = {},
                            onSelectImage = {}, onSplit = { _, _ -> }, onAddQuick = {}, onPinsChange = {}, onRemove = {},
                            onPhotoAccess = {}, onPick = {}, onSystemPaste = {}, onShare = { _, _ -> }, onPullRemote = null,
                            onSelectPart = { text, _ -> part = text },
                            onFeedback = { feedbacks++ },
                        )
                    }
                }
            }
        }
        rule.waitUntil(5_000) {
            rule.onAllNodesWithTag("clipboard-snippet:text:1:0", useUnmergedTree = true).fetchSemanticsNodes().isNotEmpty()
        }
        rule.onNodeWithTag("clipboard-snippet:text:1:0", useUnmergedTree = true).performClick()
        rule.waitForIdle()
        assertTrue("小块应当上屏", !part.isNullOrEmpty())
        assertEquals(0, feedbacks)
    }

    @Test fun phraseLeavesTheFeedbackToTheCommit() {
        KeyboardThemes.initFromConfig(rule.activity)
        var feedbacks = 0
        var selected: String? = null
        rule.setContent {
            XimeTheme(darkTheme = false) {
                Box(Modifier.width(400.dp).height(280.dp)) {
                    QuickPhraseBoardContent(
                        state = QuickPhraseState(groups = listOf(QuickPhraseStore.DEFAULT_GROUP),
                            items = listOf(QuickPhraseItem("p1", "好的，稍后我发您确认一下。"))),
                        onSelectPhrase = { selected = it }, onAddPhrase = {}, onEditPhrase = {}, onDeletePhrase = {},
                        onTogglePin = {}, onMoveToGroup = { _, _ -> }, onReorderGroup = { _, _ -> }, onAddGroup = {},
                        onRenameGroup = {}, onDeleteGroup = {}, onTogglePrefixSuggest = {}, onToggleCloseAfterInsert = {},
                        onImportFromClipboard = {}, onImportFromCustomPhrases = {},
                        onFeedback = { feedbacks++ },
                    )
                }
            }
        }
        rule.onNodeWithText("好的，稍后我发您确认一下。").performClick()
        assertEquals("好的，稍后我发您确认一下。", selected)
        assertEquals(0, feedbacks)
    }
}
