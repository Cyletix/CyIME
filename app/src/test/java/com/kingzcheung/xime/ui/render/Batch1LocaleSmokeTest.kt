package com.kingzcheung.xime.ui.render

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilExactlyOneExists
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.ui.settings.AboutContent
import com.kingzcheung.xime.ui.settings.CreditsContent
import com.kingzcheung.xime.ui.settings.FeedbackScreen
import com.kingzcheung.xime.ui.settings.LicensesContent
import com.kingzcheung.xime.ui.settings.LogViewerScreen
import com.kingzcheung.xime.ui.settings.PrivacyPolicyContent
import com.kingzcheung.xime.ui.settings.StorageSpaceScreen
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w420dp-h2600dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Batch1LocaleSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun aboutShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        rule.setContent {
            XimeTheme {
                AboutContent(onBack = {}, onNavigateToPrivacy = {}, onNavigateToLicenses = {})
            }
        }
        rule.onNodeWithText("About").assertIsDisplayed()
        rule.onNodeWithText("Source repository").assertIsDisplayed()
        rule.onNodeWithText("Report a problem").assertIsDisplayed()
        rule.onNodeWithText("Storage").assertIsDisplayed()
        rule.onNodeWithText("Log viewer").assertIsDisplayed()
        rule.onNodeWithText("Privacy policy").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Open source licenses").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Credits").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Device info").performScrollTo().assertIsDisplayed()
        capture("batch1-about-en.png")
    }

    @Test fun privacyShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        rule.setContent {
            XimeTheme {
                PrivacyPolicyContent(onBack = {})
            }
        }
        rule.onNodeWithText("Privacy policy").assertIsDisplayed()
        rule.onNodeWithText("CyIME Privacy Policy").assertIsDisplayed()
        rule.onNodeWithText("On-device processing and storage").assertIsDisplayed()
        rule.onNodeWithText("Optional online services").assertIsDisplayed()
        rule.onNodeWithText("Open source and auditable").assertIsDisplayed()
        capture("batch1-privacy-en.png")
    }

    @Test fun licensesShowsEnglishResourcesWithoutUiTranslations() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        rule.setContent {
            XimeTheme {
                LicensesContent(onBack = {})
            }
        }
        rule.onNodeWithText("Open source licenses").assertIsDisplayed()
        rule.onNodeWithText("CyIME (maintained by Cyletix)").assertIsDisplayed()
        rule.onNodeWithText("Xime (CyIME is built on it)").performScrollTo().assertIsDisplayed()
    }

    @Test fun creditsShowsEnglishResourcesWithoutUiTranslations() {
        rule.setContent {
            XimeTheme {
                CreditsContent(onBack = {})
            }
        }
        rule.onNodeWithText("Credits").assertIsDisplayed()
        rule.onNodeWithText("Input engine").assertIsDisplayed()
        rule.onNodeWithText("Dictionaries & data").assertIsDisplayed()
        rule.onNodeWithText("rime-ice").assertIsDisplayed()
        rule.onNodeWithText("Xiaohe Double Pinyin").performScrollTo().assertIsDisplayed()
        capture("batch1-credits-en.png")
    }

    @Test fun feedbackShowsEnglishResourcesWithoutUiTranslations() {
        rule.setContent {
            XimeTheme {
                FeedbackScreen(onBack = {})
            }
        }
        rule.onNodeWithText("Report a problem").assertIsDisplayed()
        rule.onNodeWithText("Record diagnostic logs").assertIsDisplayed()
        rule.onNodeWithText("Start logging").assertIsDisplayed()
        rule.onNodeWithText("Public issue tracker").assertIsDisplayed()
        rule.onNodeWithText("Describe the problem (no logs)").assertIsDisplayed()
        capture("batch1-feedback-en.png")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun logViewerShowsEnglishResourcesWithoutUiTranslations() {
        rule.setContent {
            XimeTheme {
                LogViewerScreen(onBack = {})
            }
        }
        rule.waitUntilExactlyOneExists(hasText("No log files"), timeoutMillis = 5_000)
        rule.onNodeWithText("Log viewer").assertIsDisplayed()
        rule.onNodeWithText("No log files").assertIsDisplayed()
        capture("batch1-logviewer-en.png")
    }

    @OptIn(ExperimentalTestApi::class)
    @Test fun storageSpaceShowsEnglishResourcesWithoutUiTranslations() {
        rule.setContent {
            XimeTheme {
                StorageSpaceScreen(onBack = {})
            }
        }
        rule.waitUntilExactlyOneExists(hasText("Excludes the app itself"), timeoutMillis = 10_000)
        rule.onNodeWithText("Storage").assertIsDisplayed()
        rule.onNodeWithText("Runtime memory").assertIsDisplayed()
        rule.onNodeWithText("Local storage").assertIsDisplayed()
        rule.onNodeWithText("Excludes the app itself").assertIsDisplayed()
        capture("batch1-storage-en.png")
    }

    private fun capture(name: String) {
        val out = System.getenv("CYIME_RENDER_OUT")?.takeIf { it.isNotBlank() } ?: return
        val root = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        rule.runOnIdle { root.draw(Canvas(bitmap)) }
        File(out).mkdirs()
        File(out, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }
}
