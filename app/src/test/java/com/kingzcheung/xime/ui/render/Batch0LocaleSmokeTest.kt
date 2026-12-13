package com.kingzcheung.xime.ui.render

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.InstalledCellDictionary
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.settings.DictionaryExportDialog
import com.kingzcheung.xime.ui.settings.OtherSettingsContent
import com.kingzcheung.xime.ui.settings.SentenceModelPromptDialog
import com.kingzcheung.xime.ui.settings.SettingsMainContent
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w420dp-h2600dp-xhdpi")
class Batch0LocaleSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun settingsHomeAndOtherShowEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        rule.mainClock.autoAdvance = false
        rule.setContent {
            XimeTheme {
                SettingsMainContent(
                    onNavigateToSchema = {},
                    onNavigateToTheme = {},
                    onNavigateToKeyEffect = {},
                    onNavigateToLayoutDisplay = {},
                    onNavigateToDictionary = {},
                    onNavigateToPlugins = {},
                    onNavigateToSmartPrediction = {},
                    onNavigateToSpeechToText = {},
                    onNavigateToAbout = {},
                )
            }
        }
        rule.mainClock.advanceTimeBy(600)
        rule.waitForIdle()
        rule.onNodeWithText("CyIME Settings").assertIsDisplayed()
        rule.onNodeWithText("Search settings, e.g. “flick”, “hold”, “text size”").assertIsDisplayed()
        rule.onNodeWithText("Typing stats").assertIsDisplayed()
    }

    @Test fun otherSettingsShowsEnglishResources() {
        rule.setContent {
            XimeTheme {
                OtherSettingsContent(onBack = {}, onNavigateToRoute = {})
            }
        }
        rule.onNodeWithText("More settings").assertIsDisplayed()
        rule.onNodeWithText("Backup and restore").assertIsDisplayed()
        rule.onNodeWithText("Performance and battery").assertIsDisplayed()
        rule.onNodeWithText("Language · 语言").assertIsDisplayed()
    }

    @Test fun dictionaryExportDialogShowsEnglishResourcesWithoutUiTranslations() {
        val pack = InstalledCellDictionary("local_1", "Game Pack", "Local", 2, sha256 = "x")
        rule.setContent {
            XimeTheme {
                DictionaryExportDialog(installed = listOf(pack), onDismiss = {}, onExport = { _, _, _ -> })
            }
        }
        rule.onNodeWithText("Export dictionary").assertIsDisplayed()
        rule.onNodeWithText("Words to export").assertIsDisplayed()
        rule.onNodeWithText("Words I've learned").assertIsDisplayed()
        rule.onNodeWithText("Imported dictionary, 2 words").assertIsDisplayed()
        rule.onNodeWithText("Sogou Pinyin (.txt)").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Export").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun sentenceModelPromptShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        SettingsPreferences.setSetupCompleted(context, true)
        rule.setContent {
            XimeTheme {
                SentenceModelPromptDialog()
            }
        }
        rule.waitUntilExactlyOneExists(hasTestTag("sentence-model-prompt"), timeoutMillis = 5_000)
        rule.onNodeWithTag("sentence-model-prompt").assertIsDisplayed()
        rule.onNodeWithText("Download sentence model").assertIsDisplayed()
        rule.onNodeWithText("Later").assertIsDisplayed()
    }
}
