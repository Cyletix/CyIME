package com.kingzcheung.xime.ui.render

import android.content.Context
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.settings.LayoutDisplaySettingsContent
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 中文标点停在半角时，「标点与上屏」里才有「中文标点改回全角」，点一下就改回（#1187、#1329）；全角的人看不到这一行。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w360dp-h760dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PunctuationWidthRestoreTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    @Before @After fun reset() {
        SettingsPreferences.getPrefsPublic(context).edit().remove(SettingsPreferences.KEY_PUNCTUATION_FULL_WIDTH).commit()
    }

    private fun open() {
        KeyboardThemes.initFromConfig(context)
        rule.setContent { XimeTheme(darkTheme = false, themeId = "soft_blue") { LayoutDisplaySettingsContent(onBack = {}) } }
        rule.waitForIdle()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("标点上屏首选"))
    }

    @Test fun halfWidthShowsOneTapRestore() {
        SettingsPreferences.setPunctuationFullWidth(context, false)
        open()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("中文标点改回全角"))
        rule.onNodeWithText("现在打出来是半角的", substring = true).assertExists()
        rule.onNodeWithText("中文标点改回全角").performClick()
        rule.waitForIdle()
        assertTrue(SettingsPreferences.punctuationFullWidth(context, false))
        rule.onNodeWithText("已改回", substring = true).assertExists()
    }

    @Test fun fullWidthHasNoExtraRow() {
        open()
        rule.onNodeWithText("中文标点改回全角").assertDoesNotExist()
        assertFalse(SettingsPreferences.hasPunctuationFullWidth(context))
    }
}
