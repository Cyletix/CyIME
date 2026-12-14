package com.kingzcheung.xime.ui.render

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.settings.IconSettingsContent
import com.kingzcheung.xime.ui.settings.KeyEffectSettingsContent
import com.kingzcheung.xime.ui.settings.LiquidGlassStrengthChoice
import com.kingzcheung.xime.ui.settings.ThemeKeyboardPreview
import com.kingzcheung.xime.ui.settings.ThemeSettingsContent
import com.kingzcheung.xime.ui.theme.KeyboardColorScheme
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.LiquidGlassStrength
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w420dp-h1200dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Batch5LocaleSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun themeSettingsShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        AppFonts.initialize(context)
        rule.setContent {
            XimeTheme {
                ThemeSettingsContent(onBack = {})
            }
        }
        rule.onNodeWithText("Display mode").assertIsDisplayed()
        rule.onNodeWithText("Glass effect").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Color scheme").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Visual style").performScrollTo().assertIsDisplayed()
        rule.onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Icon settings"))
        rule.onNodeWithText("Launcher icon").assertIsDisplayed()
        rule.onNodeWithText("Icon settings").assertIsDisplayed()
    }

    @Test fun desktopIconPageShowsEnglishResources() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        AppFonts.initialize(context)
        rule.setContent {
            XimeTheme {
                IconSettingsContent(onBack = {}, onChanged = {})
            }
        }
        rule.onNodeWithText("Icon settings").assertIsDisplayed()
        rule.onNodeWithText("Launcher icon").performScrollTo().assertIsDisplayed()
    }

    @Test fun liquidGlassStrengthCardsShowEnglishResources() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        AppFonts.initialize(context)
        rule.setContent {
            XimeTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    LiquidGlassStrengthChoice(LiquidGlassStrength.STANDARD) {}
                }
            }
        }
        rule.onNodeWithText("Liquid glass strength").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Standard").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Strong").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Strongest").performScrollTo().assertIsDisplayed()
    }

    @Test fun themePreviewKeyboardShowsEnglishKeyLabels() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        AppFonts.initialize(context)
        rule.setContent {
            XimeTheme {
                Box(Modifier.size(420.dp, 260.dp)) {
                    ThemeKeyboardPreview(
                        theme = KeyboardColorScheme(
                            id = "light", name = "Light",
                            specialKeyLight = Color.White, specialKeyDark = Color.DarkGray,
                            accentLight = Color.Blue, accentDark = Color.Cyan,
                        ),
                        isDark = false,
                    )
                }
            }
        }
        rule.onNodeWithText("Space").assertIsDisplayed()
        rule.onNodeWithText("OK").assertIsDisplayed()
        rule.onNodeWithText("Keyboard").assertIsDisplayed()
        rule.onNodeWithText("空格").assertDoesNotExist()
    }

    @Test fun keyEffectPageShowsEnglishResources() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        AppFonts.initialize(context)
        rule.setContent {
            XimeTheme {
                KeyEffectSettingsContent(onBack = {})
            }
        }
        val list = rule.onNode(hasScrollToNodeAction())
        rule.onNodeWithText("Key sound").assertIsDisplayed()
        list.performScrollToNode(hasText("Haptic feedback"))
        rule.onNodeWithText("Haptic feedback").assertIsDisplayed()
        list.performScrollToNode(hasText("Key face lighting"))
        rule.onNodeWithText("Key face lighting").assertIsDisplayed()
        rule.onNodeWithText("Other animations").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Key-gap animation").performScrollTo().assertIsDisplayed()
    }
}
