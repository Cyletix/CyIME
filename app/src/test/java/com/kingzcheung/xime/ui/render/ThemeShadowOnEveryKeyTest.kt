package com.kingzcheung.xime.ui.render

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.AppFonts
import com.kingzcheung.xime.ui.keyboard.KeyboardCallbacks
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardLayoutScreen
import com.kingzcheung.xime.ui.keyboard.KeyboardLayoutState
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardExplicitWidth
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.theme.FlatThemes
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.ThemeLooks
import com.kingzcheung.xime.ui.theme.XimeTheme
import com.kingzcheung.xime.ui.theme.resolveKeyboardPalette
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * #1405：鼠尾草主题里只有 Shift 键没有柔光投影。它自己画一道底边，没走主题的阴影；
 * 九键的左侧整列、重输键也是这样。设了 CYIME_RENDER_OUT 时出图 sage-shadow-*.png。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeShadowOnEveryKeyTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private val palette = resolveKeyboardPalette(FlatThemes.SAGE_ID, false)

    @After fun plainTheme() {
        SettingsPreferences.getPrefsPublic(app).edit().remove("keyboard_theme").commit()
        ThemeLooks.select("soft_blue")
    }

    private fun shot(name: String, state: KeyboardLayoutState, schema: String): Bitmap {
        SettingsPreferences.getPrefsPublic(app).edit().putString("keyboard_theme", FlatThemes.SAGE_ID).commit()
        KeysConfigHelper.loadConfig(app)
        KeyboardThemes.reload(app)
        KeysConfigHelper.setActiveKeyboardSchema(schema)
        ThemeLooks.select(FlatThemes.SAGE_ID)
        AppFonts.initialize(app)
        val vm = KeyboardViewModel(app)
        vm.resetKeyboard(false, schema)
        val t9 = org.mockito.kotlin.mock<T9InputController> {
            on { leftPanelState } doReturn T9InputController.LeftPanelState.IDLE
            on { firstOptions } doReturn emptyList()
        }
        rule.setContent {
            XimeTheme(darkTheme = false, themeId = FlatThemes.SAGE_ID) {
                CompositionLocalProvider(LocalKeyboardExplicitWidth provides true,
                    LocalKeyboardInputPreferences provides KeyboardInputPreferences(
                        frostedGlass = FrostedGlassConfig.defaults(false, enabled = false))) {
                    Box(Modifier.requiredSize(411.dp, 260.dp).background(palette.background)) {
                        KeyboardLayoutScreen(keyboardState = state,
                            uiState = KeyboardUiState(currentSchemaId = schema, themeId = FlatThemes.SAGE_ID),
                            viewModel = vm, callbacks = KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {}),
                            onKeyPress = {}, modifier = Modifier.requiredSize(411.dp, 260.dp), t9Controller = t9)
                    }
                }
            }
        }
        rule.waitForIdle()
        val root = rule.activity.window.decorView
        val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        rule.runOnIdle { root.draw(android.graphics.Canvas(full)) }
        System.getenv("CYIME_RENDER_OUT")?.let { dir ->
            java.io.File(dir).mkdirs()
            java.io.File(dir, "sage-shadow-$name.png").outputStream().use { full.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        return full
    }

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode().boundsInWindow

    private fun grey(pixel: Int) = ((pixel shr 16) and 255) + ((pixel shr 8) and 255) + (pixel and 255)

    /** 键的外框底边往上三行（键帽下面那条键缝的上半截）比键盘底色暗多少，按三个通道加起来算。 */
    private fun shade(full: Bitmap, x: Float, bottom: Float): Int {
        val surface = ((palette.background.red + palette.background.green + palette.background.blue) * 255f).roundToInt()
        return surface - (1..3).map { grey(full.getPixel(x.roundToInt(), bottom.roundToInt() - it)) }.average().roundToInt()
    }

    @Test fun shiftCastsTheSameSoftShadowAsDelete() {
        val full = shot("qwerty", KeyboardLayoutState.Chinese, "")
        val shift = bounds("shift-key").let { shade(full, it.center.x, it.bottom) }
        val delete = bounds("qwerty-delete-key").let { shade(full, it.center.x, it.bottom) }
        println("sage shadow shift=$shift delete=$delete")
        assertTrue("删除键下面先要有投影（$delete），否则这张图说明不了什么", delete >= 6)
        assertTrue("Shift 键的投影和删除键不一样：Shift $shift，删除键 $delete（#1405）", abs(shift - delete) <= 2)
    }

    @Test fun nineKeyRailAndResetCastItToo() {
        val full = shot("nine", KeyboardLayoutState.T9Pinyin, "t9_pinyin")
        val deleteBounds = bounds("t9-delete-key")
        val delete = shade(full, deleteBounds.center.x, deleteBounds.bottom)
        // 重输键在删除键正下方、一样高。
        val reset = shade(full, deleteBounds.center.x, deleteBounds.bottom + deleteBounds.height)
        // 左侧整列的键帽就是符号列的外框，键缝和删除键一样宽，所以外框底边在键帽下面同样远的地方。
        val rail = bounds("t9-pinyin-options")
        val gap = with(rule.density) { 2.5.dp.toPx() }
        val side = shade(full, rail.center.x, rail.bottom + gap)
        println("sage shadow delete=$delete reset=$reset rail=$side")
        assertTrue("删除键下面先要有投影（$delete）", delete >= 6)
        assertTrue("重输键的投影和删除键不一样：$reset / $delete", abs(reset - delete) <= 2)
        assertTrue("左侧整列没有投影：$side，删除键 $delete", side >= 6)
    }
}
