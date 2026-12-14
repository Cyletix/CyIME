package com.kingzcheung.xime.ui.render

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.report.ContribUpload
import com.kingzcheung.xime.ui.i18n.LocalUiTranslations
import com.kingzcheung.xime.ui.i18n.UiTexts
import com.kingzcheung.xime.ui.settings.FeedbackScreen
import com.kingzcheung.xime.ui.settings.TypoReportScreen
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "zh-rCN-w800dp-h800dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReportDeliveryRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    @Config(qualifiers = "zh-rCN-w800dp-h800dp-mdpi")
    fun guidanceMatchesTheAvailableActionsInChinese() {
        runGuidanceCheck(english = false)
    }

    @Test
    @Config(qualifiers = "en-rUS-w800dp-h800dp-mdpi")
    fun guidanceMatchesTheAvailableActionsInEnglish() {
        runGuidanceCheck(english = true)
    }

    private fun runGuidanceCheck(english: Boolean) {
        val translations = if (english) UiTexts.english(rule.activity) else null
        rule.setContent {
            XimeTheme(darkTheme = false) {
                CompositionLocalProvider(LocalUiTranslations provides translations) {
                    Row {
                        Box(Modifier.weight(1f).fillMaxHeight()) { FeedbackScreen {} }
                        Box(Modifier.weight(1f).fillMaxHeight()) { TypoReportScreen {} }
                    }
                }
            }
        }
        val uploads = ContribUpload.available()
        rule.onNodeWithText(if (english) "Stop and describe the problem" else "结束，填写问题", substring = true)
            .assertIsDisplayed()
        rule.onNodeWithText(if (english) "“Share”" else "「分享」", substring = true).assertIsDisplayed()
        rule.onNodeWithText(if (english) "Select which ones to" else "勾选后可", substring = true).assertIsDisplayed()
        if (!uploads) rule.onNodeWithText(if (english) "upload" else "上传", substring = true, ignoreCase = true)
            .assertDoesNotExist()
        capture(if (english) "en" else "zh")

        if (english) {
            rule.onNodeWithText("Describe the problem (no logs)").performClick()
            rule.onNodeWithText("Share").assertIsDisplayed()
            val upload = rule.onNodeWithText("Upload")
            if (uploads) upload.assertIsDisplayed() else upload.assertDoesNotExist()
        }
    }

    private fun capture(language: String) {
        val out = System.getenv("CYIME_RENDER_OUT")?.takeIf { it.isNotBlank() } ?: return
        val root = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        rule.runOnIdle { root.draw(Canvas(bitmap)) }
        File(out).mkdirs()
        File(out, "report-delivery-$language.png").outputStream().use {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}
