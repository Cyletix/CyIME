package com.kingzcheung.xime.ui.render

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.settings.AuxCodeSettingsContent
import com.kingzcheung.xime.ui.settings.ChineseInputSettingsContent
import com.kingzcheung.xime.ui.settings.DoublePinyinSettingsContent
import com.kingzcheung.xime.ui.settings.EnglishInputSettingsContent
import com.kingzcheung.xime.ui.settings.InputExperiencePart
import com.kingzcheung.xime.ui.settings.InputExperienceSettings
import com.kingzcheung.xime.ui.settings.KeySlideModeSection
import com.kingzcheung.xime.ui.settings.LanguageSettingsContent
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w420dp-h2600dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Batch3LocaleSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun languageSettingsShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        rule.setContent {
            XimeTheme {
                LanguageSettingsContent(onBack = {})
            }
        }
        rule.onNodeWithText("Double pinyin schemes").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Auxiliary code").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Chinese input").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("English input").performScrollTo().assertIsDisplayed()
    }

    @Test fun chineseAndEnglishInputPagesShowEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        rule.setContent {
            XimeTheme {
                Column {
                    ChineseInputSettingsContent(onBack = {})
                }
            }
        }
        rule.onNodeWithText("Chinese input").assertIsDisplayed()
        rule.onNodeWithText("Traditional output").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Rare characters").performScrollTo().assertIsDisplayed()
    }

    @Test fun englishInputPageShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        rule.setContent {
            XimeTheme {
                EnglishInputSettingsContent(onBack = {})
            }
        }
        rule.onNodeWithText("Auto English in URLs").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("English word completion").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Space after picking word").performScrollTo().assertIsDisplayed()
    }

    @Test fun doublePinyinAndAuxCodeShowEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        AppFonts.initialize(context)
        rule.setContent {
            XimeTheme {
                DoublePinyinSettingsContent(onBack = {})
            }
        }
        rule.onNodeWithText("Double pinyin schemes").assertIsDisplayed()
        rule.onNodeWithText("General").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Double pinyin initials").performScrollTo().assertIsDisplayed()
    }

    @Test fun auxCodeShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        AppFonts.initialize(context)
        rule.setContent {
            XimeTheme {
                AuxCodeSettingsContent(back = {})
            }
        }
        rule.onNodeWithText("Auxiliary code").assertIsDisplayed()
        rule.onNodeWithText("Shape assist").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Stroke assist").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Tone assist").performScrollTo().assertIsDisplayed()
    }

    @Test fun inputExperienceAndKeySlideShowEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        AppFonts.initialize(context)
        rule.setContent {
            XimeTheme {
                Column {
                    KeySlideModeSection()
                    InputExperienceSettings(setOf(InputExperiencePart.SYMBOLS, InputExperiencePart.KEY_TEXT))
                }
            }
        }
        rule.onNodeWithText("Keyboard slide").assertIsDisplayed()
        rule.onNodeWithText("Corner symbols").assertIsDisplayed()
        rule.onNodeWithText("Swipe up/down for symbols").assertIsDisplayed()
        rule.onNodeWithText("Touch typing mode").assertIsDisplayed()
    }
}
