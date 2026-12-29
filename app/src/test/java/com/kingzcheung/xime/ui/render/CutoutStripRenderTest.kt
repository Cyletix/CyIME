package com.kingzcheung.xime.ui.render

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.ui.keyboard.FloatingKeyboardContainer
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalUnifiedSideBackdropActive
import com.kingzcheung.xime.ui.theme.KeyboardBackdropHost
import com.kingzcheung.xime.ui.theme.KeyboardThemes
import com.kingzcheung.xime.ui.theme.keyboardBackground
import com.kingzcheung.xime.ui.theme.resolveKeyboardPalette
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 手机横过来、开着玻璃（#1325）：按键让开摄像头挖孔，让开的那一条、按键区、键盘底下系统导航那条要是同一个颜色。
 * 以前那一条的底色铺满整张卡片，按键区自己又铺一层，玻璃是半透明的，叠两层就比两边深，挖孔旁边和键盘底下各露出一条硬边。
 * 单手模式带侧边按钮时外框已经整宽铺过底色，卡片里更不能再铺。
 * 宿主是一块均匀的灰。设了 CYIME_RENDER_OUT=<目录> 时另出图 cutout-strip.png。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w1300dp-h1400dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CutoutStripRenderTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private class Case(val themeId: String, val dark: Boolean, val label: String,
                       val left: Int = 0, val right: Int = 0, val oneHanded: Boolean = false) {
        /** 按键区（让开挖孔以后）、整张卡片下面那条导航条，窗口坐标。 */
        val keys = mutableStateOf<Rect?>(null)
        val strip = mutableStateOf<Rect?>(null)
    }

    @Test fun cutoutStripKeysAndNavigationStripShareOneTint() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        KeyboardThemes.initFromConfig(context)
        val rows = listOf("soft_blue" to false, "pure_black" to true, "sunset_gradient" to false).map { (id, dark) ->
            listOf(Case(id, dark, "左挖孔", left = CUT), Case(id, dark, "右挖孔", right = CUT),
                Case(id, dark, "左挖孔 单手靠左", left = CUT, oneHanded = true))
        }
        rule.setContent {
            Column(Modifier.background(Color(0xFF303030)).padding(6.dp)) {
                for (cases in rows) Row(Modifier.padding(bottom = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (case in cases) Column {
                        Text("${case.themeId} ${case.label}", fontSize = 10.sp, color = Color.White)
                        Sample(case)
                    }
                }
            }
        }
        // 单手侧边按钮有渐显动画，图片在后台解码。
        rule.waitForIdle()
        Thread.sleep(1000)
        rule.waitForIdle()
        val root = rule.activity.window.decorView
        val bitmap = Bitmap.createBitmap(root.width, root.height, Bitmap.Config.ARGB_8888)
        rule.runOnIdle { root.draw(android.graphics.Canvas(bitmap)) }
        System.getenv("CYIME_RENDER_OUT")?.takeIf { it.isNotEmpty() }?.let { out ->
            File(out).mkdirs()
            File(out, "cutout-strip.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }

        val failures = mutableListOf<String>()
        for (case in rows.flatten()) {
            val name = "${case.themeId} ${case.label}"
            val keys = case.keys.value!!
            val nav = case.strip.value!!
            // 顶角可能是圆的，取中间高度；紧挨着接缝左右各一点。
            val y = keys.center.y
            // own：渐变主题在同样间距上自己就有的变化，不算接缝；纯色主题是 0。
            fun check(what: String, a: Int, b: Int, own: Int = 0) {
                diff(a, b).let { if (it > 3 + own) failures += "$name：$what 差 $it（底色自己变 $own）" }
            }
            if (case.left > 0) check("挖孔那条和按键区", bitmap.px(keys.left - 2f, y), bitmap.px(keys.left + 1f, y))
            if (case.right > 0) check("挖孔那条和按键区", bitmap.px(keys.right + 1f, y), bitmap.px(keys.right - 2f, y))
            val x = keys.left + 1f
            check("按键区底边和导航条", bitmap.px(x, nav.top - 2f), bitmap.px(x, nav.top + 1f),
                own = diff(bitmap.px(x, nav.top - 5f), bitmap.px(x, nav.top - 2f)))
            if (failures.any { it.startsWith("$name：") }) failures += "$name：从上到下 " +
                (-8..6).joinToString(" ") { "%06x".format(bitmap.px(x, nav.top + it) and 0xFFFFFF) }
            // 底色确实画了，不是三处都透出宿主。
            assertTrue("$name：按键区应有底色", diff(bitmap.px(x, y), HOST_ARGB) > 3)
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    /** 和服务里一样：一份共用玻璃底色，上面固定键盘卡片（按键区自己铺底色），下面系统导航那条。 */
    @Composable
    private fun Sample(case: Case) {
        val background = KeyboardThemes.getRenderingScheme(case.themeId).keyboardBackground
        val palette = resolveKeyboardPalette(case.themeId, case.dark)
        val glass = FrostedGlassConfig.defaults(case.dark, enabled = true)
        val cardWidth = if (case.oneHanded) HOST_W - 80 else HOST_W
        Box(Modifier.width(HOST_W.dp).height(HOST_H.dp).background(Color(HOST_ARGB))) {
            KeyboardBackdropHost(enabled = true, background = background, isDark = case.dark,
                fallback = palette.background, glass = glass, backdropHeight = (KB_H + NAV_H).dp,
                modifier = Modifier.fillMaxWidth().height((KB_H + NAV_H).dp).align(Alignment.BottomCenter)) {
                // 和服务里一样在共用底色里面建、每处各建一份：在外面建拿不到共用的那张图；几处用同一份，
                // 只记得住一个位置，渐变会画错段。
                val sides = Modifier.keyboardBackgroundOf(case, glass)
                Column(Modifier.fillMaxSize()) {
                    Box(Modifier.fillMaxWidth().height(KB_H.dp)) {
                        CompositionLocalProvider(LocalKeyboardInputPreferences provides KeyboardInputPreferences(frostedGlass = glass)) {
                            FloatingKeyboardContainer(isFloatingMode = false, scaleFactor = 1f, contentHeightDp = KB_H,
                                offsetX = 0, offsetY = 0, onDrag = { _, _ -> }, onDragEnd = {},
                                fixedWidthDp = cardWidth, resolvedWidthDp = cardWidth,
                                fixedOffsetX = if (case.oneHanded) -40 else 0,
                                backgroundColor = palette.background,
                                onOneHandedSwitchSide = {}.takeIf { case.oneHanded },
                                onOneHandedExpand = {}.takeIf { case.oneHanded },
                                unifiedSideBackdrop = sides,
                                fixedCutout = WindowInsets(case.left, 0, case.right, 0)) {
                                Box(Modifier.fillMaxSize().onGloballyPositioned { case.keys.value = it.boundsInWindow() }
                                    .then(if (LocalUnifiedSideBackdropActive.current) Modifier else Modifier.keyboardBackgroundOf(case, glass)))
                            }
                        }
                    }
                    Box(Modifier.fillMaxWidth().height(NAV_H.dp)
                        .onGloballyPositioned { case.strip.value = it.boundsInWindow() }.then(Modifier.keyboardBackgroundOf(case, glass)))
                }
            }
        }
    }

    @Composable
    private fun Modifier.keyboardBackgroundOf(case: Case, glass: FrostedGlassConfig): Modifier = keyboardBackground(
        KeyboardThemes.getRenderingScheme(case.themeId).keyboardBackground, case.dark,
        resolveKeyboardPalette(case.themeId, case.dark).background, glass)

    private fun Bitmap.px(x: Float, y: Float): Int = getPixel(x.roundToInt(), y.roundToInt())

    private fun diff(a: Int, b: Int): Int =
        listOf(16, 8, 0).maxOf { abs((a shr it and 255) - (b shr it and 255)) }

    private companion object {
        const val HOST_W = 400
        const val HOST_H = 200
        const val KB_H = 120
        const val NAV_H = 24
        const val CUT = 32
        const val HOST_ARGB = 0xFF8A9290.toInt()
    }
}
