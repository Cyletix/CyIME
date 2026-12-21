package com.kingzcheung.xime.ui.render

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.ui.keyboard.KeyboardCallbacks
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardLayout
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardExplicitWidth
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.LocalKeyboardPalette
import com.kingzcheung.xime.ui.theme.resolveKeyboardPalette
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 维吾尔语键盘渲染检查（只在 CYIME_RENDER_OUT 设了时出图）：普通 / 按住 Shift 两列。
 * 主要看阿拉伯字母有没有字形、10/9/8 行、上滑 Shift 层和键帽对不对。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w1000dp-h1200dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UyghurKeyboardRenderTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    @After fun restore() {
        KeysConfigHelper.setActiveKeyboardSchema("rime_ice")
    }

    @Test fun renderUyghurKeyboard() {
        val out = System.getenv("CYIME_RENDER_OUT")
        assumeTrue(!out.isNullOrEmpty())
        val app = ApplicationProvider.getApplicationContext<Application>()
        KeysConfigHelper.loadConfig(app)
        KeyboardThemes.reload(app)
        com.kingzcheung.xime.ui.keyboard.AppFonts.initialize(app)
        val normal = KeyboardViewModel(app)
        val shifted = KeyboardViewModel(app)
        var revision by mutableStateOf(0)
        val theme = "soft_blue"
        rule.setContent {
            @Suppress("UNUSED_EXPRESSION") revision
            val palette = resolveKeyboardPalette(theme, false)
            CompositionLocalProvider(LocalKeyboardExplicitWidth provides true, LocalKeyboardPalette provides palette) {
                MaterialTheme {
                    Column(Modifier.testTag("ug-body").background(Color(0xFF808080)).padding(8.dp)) {
                        Row {
                            Box(Modifier.width(72.dp))
                            Text("维吾尔语", Modifier.width(376.dp).padding(start = 4.dp), fontSize = 14.sp, color = Color.White)
                            Text("维吾尔语 Shift", Modifier.width(376.dp).padding(start = 4.dp), fontSize = 14.sp, color = Color.White)
                        }
                        Row(Modifier.padding(top = 8.dp)) {
                            Text("uyghur", Modifier.width(72.dp), fontSize = 13.sp, color = Color.White)
                            listOf(false, true).forEach { shift ->
                                CompositionLocalProvider(LocalKeyboardInputPreferences provides KeyboardInputPreferences()) {
                                    Box(Modifier.padding(horizontal = 8.dp).requiredSize(360.dp, 230.dp)) {
                                        KeyboardLayout({}, if (shift) shifted else normal,
                                            KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {}),
                                            KeyboardUiState(currentSchemaId = "uyghur", themeId = theme, isDarkTheme = false,
                                                isAsciiMode = false),
                                            false, Modifier.requiredSize(360.dp, 230.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        KeysConfigHelper.setActiveKeyboardSchema("uyghur")
        rule.runOnIdle {
            normal.resetKeyboard(false, "uyghur")
            shifted.resetKeyboard(false, "uyghur")
            shifted.setShifted(true)
            revision++
        }
        rule.waitForIdle()
        val bounds = rule.onNodeWithTag("ug-body", true).fetchSemanticsNode().boundsInRoot
        val root = rule.activity.window.decorView
        val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        rule.runOnIdle { root.draw(android.graphics.Canvas(full)) }
        val crop = Bitmap.createBitmap(full, bounds.left.toInt().coerceAtLeast(0), bounds.top.toInt().coerceAtLeast(0),
            bounds.width.toInt().coerceAtMost(full.width), bounds.height.toInt().coerceAtMost(full.height))
        val dir = File(out!!).apply { mkdirs() }
        File(dir, "uyghur-keyboard.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
        if (crop !== full) crop.recycle()
        full.recycle()
    }
}
