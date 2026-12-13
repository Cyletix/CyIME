package com.kingzcheung.xime.ui.render

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.model.FeedbackChoice
import com.kingzcheung.xime.model.SetupMoreChoices
import com.kingzcheung.xime.model.SetupMoreFacts
import com.kingzcheung.xime.model.TextSizeChoice
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.SpaceHoldAction
import com.kingzcheung.xime.ui.settings.ModelLocalContent
import com.kingzcheung.xime.ui.settings.ReleaseNotesContent
import com.kingzcheung.xime.ui.settings.SetupMoreContent
import com.kingzcheung.xime.ui.settings.SetupStatus
import com.kingzcheung.xime.ui.settings.SetupWizardContent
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
class Batch2LocaleSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun releaseNotesShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        rule.setContent {
            XimeTheme {
                ReleaseNotesContent(onBack = {})
            }
        }
        rule.onNodeWithText("What's new").assertIsDisplayed()
        rule.onNodeWithText("Notification settings").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Post-update prompt").performScrollTo().assertIsDisplayed()
    }

    @Test fun modelLocalShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        rule.setContent {
            XimeTheme {
                ModelLocalContent(onBack = {})
            }
        }
        rule.onNodeWithText("Model management").assertIsDisplayed()
        rule.onNodeWithText("Auto update").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Download route").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Import from device").performScrollTo().assertIsDisplayed()
    }

    @Test fun setupWizardShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        rule.setContent {
            XimeTheme {
                SetupWizardContent(
                    status = SetupStatus(imeEnabled = false, imeSelected = false, preparing = false),
                    onEnable = {},
                    onSchemas = {},
                    onRetry = {},
                    onSwitch = {},
                    onFinish = {},
                )
            }
        }
        rule.onNodeWithText("Setup wizard").assertIsDisplayed()
        rule.onNodeWithText("Enable CyIME").assertIsDisplayed()
        rule.onNodeWithText("Prepare input schemes").assertIsDisplayed()
        rule.onNodeWithText("Switch to CyIME").assertIsDisplayed()
    }

    @Test fun setupMoreShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        AppFonts.initialize(context)
        val current = SetupMoreChoices(
            SpaceHoldAction.CURSOR,
            deleteSkipsAssociation = false,
            clearBeforeCursorOnly = false,
            textSize = TextSizeChoice.STANDARD,
            feedback = FeedbackChoice.SOUND_AND_VIBRATION,
            glass = false,
            autoPunctuation = false,
        )
        rule.setContent {
            XimeTheme {
                SetupMoreContent(
                    facts = SetupMoreFacts(current),
                    answers = current,
                    result = null,
                    onAnswers = {},
                    onBack = {},
                    onSkip = {},
                    onApply = {},
                    onDone = {},
                )
            }
        }
        rule.onNodeWithText("More settings").assertIsDisplayed()
        rule.onNodeWithText("Hold Space").performScrollTo().assertIsDisplayed()
    }
}
