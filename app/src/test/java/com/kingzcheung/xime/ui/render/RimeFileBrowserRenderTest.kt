package com.kingzcheung.xime.ui.render

import android.app.Application
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.ui.settings.RimeFileBrowserContent
import com.kingzcheung.xime.ui.theme.XimeTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Batch 8F2：Rime 配置文件页整页资源化。标题、返回/上级/根目录、刷新、导出和图标的无障碍名字都是英文，
 * 文件名与相对路径是数据，照原样显示。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w420dp-h2600dp-xhdpi")
class RimeFileBrowserRenderTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun browserChromeIsEnglish() {
        rule.setContent { XimeTheme { RimeFileBrowserContent(onBack = {}) } }
        rule.onNodeWithText("Rime config files").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        rule.onNodeWithContentDescription("Root folder").assertIsDisplayed()
        rule.onNodeWithContentDescription("Refresh").assertIsDisplayed()
        rule.onNodeWithContentDescription("Export").assertIsDisplayed()
        rule.onNodeWithText("Rime 配置文件").assertDoesNotExist()
        rule.onNodeWithContentDescription("根目录").assertDoesNotExist()
    }
}
