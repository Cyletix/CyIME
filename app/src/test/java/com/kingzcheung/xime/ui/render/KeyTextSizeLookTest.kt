package com.kingzcheung.xime.ui.render

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.rime.T9InputController
import com.kingzcheung.xime.settings.KeysConfigHelper
import com.kingzcheung.xime.ui.keyboard.*
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.XimeTheme
import com.kingzcheung.xime.ui.theme.resolveKeyboardPalette
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.doReturn
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "w400dp-h400dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class KeyTextSizeLookTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private data class Case(val schema: String, val state: KeyboardLayoutState, val scale: Float, val font: Float)
    @Test fun look() {
        val out = System.getenv("CYIME_RENDER_OUT") ?: return
        File(out).mkdirs()
        val app = ApplicationProvider.getApplicationContext<Application>()
        KeysConfigHelper.loadConfig(app); KeyboardThemes.reload(app)
        AppFonts.initialize(app)
        val vm = KeyboardViewModel(app)
        var case by mutableStateOf(Case("t9_pinyin", KeyboardLayoutState.T9Pinyin, 1.2f, 1f))
        val t9 = org.mockito.kotlin.mock<T9InputController> {
            on { leftPanelState } doReturn T9InputController.LeftPanelState.IDLE
            on { firstOptions } doReturn emptyList()
        }
        rule.setContent {
            val d = LocalDensity.current
            XimeTheme(darkTheme = false, themeId = "soft_blue") {
                CompositionLocalProvider(LocalKeyboardExplicitWidth provides true,
                    LocalDensity provides Density(d.density, case.font),
                    LocalKeyboardInputPreferences provides KeyboardInputPreferences(keyTextScale = case.scale)) {
                    androidx.compose.runtime.key(case) {
                        Box(Modifier.requiredSize(360.dp, 250.dp).testTag("body").background(resolveKeyboardPalette("soft_blue", false).background)) {
                            KeyboardLayoutScreen(keyboardState = case.state,
                                uiState = KeyboardUiState(currentSchemaId = case.schema, themeId = "soft_blue", isDarkTheme = false,
                                    isAsciiMode = case.state is KeyboardLayoutState.English),
                                viewModel = vm, callbacks = KeyboardCallbacks(onKeyPress = { _, _ -> }, onCandidateSelect = {}),
                                onKeyPress = {}, modifier = Modifier.requiredSize(360.dp, 250.dp), t9Controller = t9)
                        }
                    }
                }
            }
        }
        val states = listOf("t9_pinyin" to KeyboardLayoutState.T9Pinyin, "stroke" to KeyboardLayoutState.Stroke,
            "rime_ice" to KeyboardLayoutState.Chinese, "pinyin_14jian" to KeyboardLayoutState.Chinese,
            "double_pinyin_flypy" to KeyboardLayoutState.Chinese, "rime_ice" to KeyboardLayoutState.English,
            "t9_pinyin" to KeyboardLayoutState.Number, "rime_ice" to KeyboardLayoutState.CommonSymbol,
            "rime_ice" to KeyboardLayoutState.Symbol)
        for ((schema, state) in states) for ((scale, font) in listOf(0.8f to 1f, 1.2f to 1f, 1.6f to 1f, 1.2f to 1.5f)) {
            runCatching {
                KeysConfigHelper.setActiveKeyboardSchema(schema)
                rule.runOnIdle { vm.resetKeyboard(state is KeyboardLayoutState.English, schema); case = Case(schema, state, scale, font) }
                rule.waitForIdle()
                val body = rule.onNodeWithTag("body", true).fetchSemanticsNode().boundsInRoot
                val root = rule.activity.window.decorView
                val full = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
                rule.runOnIdle { root.draw(android.graphics.Canvas(full)) }
                val crop = Bitmap.createBitmap(full, body.left.toInt().coerceAtLeast(0), body.top.toInt().coerceAtLeast(0),
                    body.width.toInt().coerceAtMost(full.width), body.height.toInt().coerceAtMost(full.height))
                File(out, "look-${state::class.simpleName}-$schema-$scale-$font.png").outputStream().use { crop.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }.onFailure { println("look $schema $state: $it") }
        }
    }
}
