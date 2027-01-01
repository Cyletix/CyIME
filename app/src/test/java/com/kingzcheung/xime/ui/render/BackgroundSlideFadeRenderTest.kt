package com.kingzcheung.xime.ui.render

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.settings.BackgroundConfig
import com.kingzcheung.xime.settings.BackgroundMotionEffect
import com.kingzcheung.xime.settings.FrostedGlassConfig
import com.kingzcheung.xime.settings.SchemaManager
import com.kingzcheung.xime.ui.keyboard.KeyboardBackgroundMotionLayer
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import com.kingzcheung.xime.ui.keyboard.LocalKeyboardInputPreferences
import com.kingzcheung.xime.ui.theme.BackgroundImageSlot
import com.kingzcheung.xime.ui.theme.KeyboardBackdropHost
import com.kingzcheung.xime.ui.theme.KeyboardBackgroundMotion
import com.kingzcheung.xime.ui.theme.LocalKeyboardBackdropBottomExtensionDp
import com.kingzcheung.xime.ui.theme.LocalKeyboardBackgroundMotion
import com.kingzcheung.xime.ui.theme.clearThemeImageCachesForTest
import com.kingzcheung.xime.ui.theme.keyboardBackground
import com.kingzcheung.xime.ui.theme.keyboardBackgroundBelowCard
import com.kingzcheung.xime.ui.theme.keyboardBackgroundBesideCard
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.math.abs

/**
 * 动态背景轮播换图（#1417：「旧图先突然恢复到原图大小再换下一张，过渡中画面跳变、边框割裂」）。
 * 键盘、底下的导航条、两侧留空一起放着，两张宽高比、摆放都不同的图，逐帧走过换图前后：
 * 1. 新图出来之前旧图不往回走；2. 任何相邻两帧、任何一处都不突变；3. 键盘和导航条、键盘和两侧的接缝始终接得上。
 * 两张图的颜色就是位置（旧图红色从左到右变深、新图绿色从上到下变深），挪了多少直接量得出来。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "w420dp-h700dp-mdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BackgroundSlideFadeRenderTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()

    private val step = 50L
    private val shot = 6_000L

    private fun write(context: Context, name: String, width: Int, height: Int, color: (Float, Float) -> Int): String {
        val dir = File(SchemaManager.getRimeDir(context), "themes").apply { mkdirs() }
        val pixels = IntArray(width * height) { color((it % width) / (width - 1f), (it / width) / (height - 1f)) }
        val bitmap = Bitmap.createBitmap(pixels, width, height, Bitmap.Config.ARGB_8888)
        File(dir, name).outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        return "themes/$name"
    }

    private fun capture(): Bitmap {
        lateinit var out: Bitmap
        rule.runOnIdle {
            val view = rule.activity.window.decorView
            out = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
            view.draw(Canvas(out))
        }
        return out
    }

    private fun distance(a: Int, b: Int): Int = maxOf(abs(AndroidColor.red(a) - AndroidColor.red(b)),
        abs(AndroidColor.green(a) - AndroidColor.green(b)), abs(AndroidColor.blue(a) - AndroidColor.blue(b)))

    private fun check(effect: BackgroundMotionEffect, glass: Boolean, secondPlacement: String = "cover,1.6,0.9,0.1") {
        val context = ApplicationProvider.getApplicationContext<Context>()
        clearThemeImageCachesForTest()
        val tag = "$effect-${if (glass) "glass" else "plain"}"
        val first = write(context, "custom-keyboard-bg-fade-$tag.png", 900, 400) { x, _ -> AndroidColor.rgb((40 + 200 * x).toInt(), 30, 30) }
        val second = write(context, "custom-keyboard-bg-slide-fade-$tag.png", 500, 900) { _, y -> AndroidColor.rgb(30, (40 + 200 * y).toInt(), 220) }
        val background = BackgroundConfig(type = "image", src = first, fit = "cover", overlayAlpha = 0.1f, overlayColor = 0xFFFFFFL)
        val config = FrostedGlassConfig(enabled = glass, blurRadiusDp = 12f, backgroundOpacity = 0.25f, keyOpacity = 0.35f)
        val motion = KeyboardBackgroundMotion(effect, shot, listOf(first, second), mapOf(second to secondPlacement))
        val fallback = Color(0xFFF5F6F8)
        rule.setContent {
            var card by remember { mutableStateOf<Rect?>(null) }
            CompositionLocalProvider(LocalKeyboardInputPreferences provides KeyboardInputPreferences(frostedGlass = config),
                LocalKeyboardBackdropBottomExtensionDp provides STRIP.dp) {
                KeyboardBackdropHost(enabled = glass, background = background, isDark = false, fallback = fallback,
                    glass = config, backdropHeight = (CARD + STRIP).dp, modifier = Modifier.fillMaxSize(), motion = motion) {
                    Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                        Box(Modifier.fillMaxWidth().height(CARD.dp)) {
                            // 两侧单独一块，垫在键盘下面，和服务里一样（它只画背景，不画里面的内容）。
                            Box(Modifier.fillMaxSize().keyboardBackgroundBesideCard(background, false, fallback,
                                card = { card }, frostedGlass = config))
                            val clock = LocalKeyboardBackgroundMotion.current!!
                            val slot = remember { BackgroundImageSlot() }
                            Box(Modifier.align(Alignment.Center).width(300.dp).height(CARD.dp)
                                .onGloballyPositioned { card = it.boundsInWindow() }
                                .keyboardBackground(background, false, fallback, config, imageSlot = slot)) {
                                KeyboardBackgroundMotionLayer(slot, clock, null, glass = glass)
                            }
                        }
                        Box(Modifier.fillMaxWidth().height(STRIP.dp).keyboardBackgroundBelowCard(background, false, fallback,
                            card = { card }, frostedGlass = config, filledSides = true))
                    }
                }
            }
        }
        // 第一张图解出来，下一张也提前备好。
        fun probe() = capture().let { it.getPixel(it.width / 2, it.height - STRIP - CARD / 2) }
        fun hex(color: Int) = Integer.toHexString(color)
        var last = 0
        try {
            rule.waitUntil(20_000) {
                rule.mainClock.advanceTimeBy(200)
                last = probe()
                AndroidColor.red(last) in 100..200 && AndroidColor.blue(last) < 90
            }
        } catch (e: Throwable) {
            throw AssertionError("$tag 第一张没出来，中间是 ${hex(last)}，画面 ${capture().let { "${it.width}×${it.height}" }}", e)
        }
        repeat(20) { rule.mainClock.advanceTimeBy(200); Thread.sleep(30); rule.waitForIdle() }

        val problems = mutableListOf<String>()
        var before: Bitmap? = null
        var oldLeft: Int? = null
        var oldBlue: Int? = null
        var seen = 0
        val trail = StringBuilder()
        // 从换图前 1.5 秒走到换完以后 1 秒；放大、缩小、平移、组合一圈长短不同，直接走到第二张完全出来为止。
        val cycle = when (effect) { BackgroundMotionEffect.PAN -> 2; BackgroundMotionEffect.CYCLE -> 3; else -> 1 } * shot
        rule.runOnIdle { repeat(((cycle - 1_500) / step).toInt()) { motion.advance(step) } }
        for (frame in 0..80) {
            val now = capture()
            val mid = now.height - STRIP - CARD / 2
            val center = now.getPixel(now.width / 2, mid)
            val name = "$tag 第 $frame 帧"
            if (frame % 8 == 0) trail.append(" ${hex(center)}")
            System.getenv("CYIME_RENDER_OUT")?.let { dir ->
                File(dir).mkdirs()
                File(dir, "slide-$tag-%02d.png".format(frame)).outputStream().use { now.compress(Bitmap.CompressFormat.PNG, 100, it) }
            }
            // 1. 新图还没出来：放大时画面左边的点越来越深（往里走），不许回头。缩小反过来。
            // 新图只要掺进来一点，左边的红就会变淡，不算往回走。
            if (oldBlue == null) oldBlue = AndroidColor.blue(center)
            if (AndroidColor.blue(center) <= oldBlue!!) {
                val left = AndroidColor.red(now.getPixel(now.width / 2 - 145, mid))
                oldLeft?.let { was ->
                    if (effect == BackgroundMotionEffect.ZOOM_IN && left < was - 1) problems += "$name 旧图往回走 $was → $left"
                    if (effect == BackgroundMotionEffect.ZOOM_OUT && left > was + 1) problems += "$name 旧图往回走 $was → $left"
                }
                oldLeft = left
            } else if (AndroidColor.blue(center) > 150) seen++
            // 2. 相邻两帧处处不突变：淡入 0.8 秒分 16 帧，最快一帧走不到一成。
            before?.let { was ->
                var worst = 0
                var where = ""
                for (y in now.height - STRIP - CARD + 4 until now.height - 2 step 9) for (x in 3 until now.width - 3 step 11) {
                    val d = distance(was.getPixel(x, y), now.getPixel(x, y))
                    if (d > worst) { worst = d; where = "($x,$y) ${hex(was.getPixel(x, y))} → ${hex(now.getPixel(x, y))}" }
                }
                // 留白的图，图边和留白反差大，淡完以后图慢慢放大时边上那一列像素本来就会整个换颜色，只看换图那一段。
                if (worst > 34 && (secondPlacement.startsWith("cover") || frame < 50)) problems += "$name $where 一帧变了 $worst"
            }
            // 3. 键盘底边和导航条顶边、键盘左右边和两侧。
            val seamY = now.height - STRIP
            for (x in 70 until now.width - 70 step 13) {
                val d = distance(now.getPixel(x, seamY - 2), now.getPixel(x, seamY + 1))
                if (d > 14) { problems += "$name 导航条接缝 x=$x 差 $d"; break }
            }
            for (edge in listOf(now.width / 2 - 150, now.width / 2 + 150)) for (y in now.height - STRIP - CARD + 6 until seamY - 6 step 17) {
                val d = distance(now.getPixel(edge - 2, y), now.getPixel(edge + 1, y))
                if (d > 14) { problems += "$name 两侧接缝 x=$edge y=$y 差 $d"; break }
            }
            before = now
            rule.runOnIdle { motion.advance(step) }
            // 后台解码、按显示帧走的淡入也给同样多的时间。
            rule.mainClock.advanceTimeBy(step)
            Thread.sleep(10)
        }
        assertTrue("$tag 第二张没出来：现在轮到 ${motion.slideSource}，中间依次是$trail", seen > 10)
        assertTrue("${problems.size} 处：\n" + problems.take(25).joinToString("\n"), problems.isEmpty())
    }

    @Test fun zoomIn() = check(BackgroundMotionEffect.ZOOM_IN, glass = false)
    @Test fun zoomInGlass() = check(BackgroundMotionEffect.ZOOM_IN, glass = true)
    @Test fun zoomOut() = check(BackgroundMotionEffect.ZOOM_OUT, glass = false)
    @Test fun zoomOutGlass() = check(BackgroundMotionEffect.ZOOM_OUT, glass = true)
    @Test fun pan() = check(BackgroundMotionEffect.PAN, glass = false)
    @Test fun panGlass() = check(BackgroundMotionEffect.PAN, glass = true)
    @Test fun cycle() = check(BackgroundMotionEffect.CYCLE, glass = false)
    @Test fun cycleGlass() = check(BackgroundMotionEffect.CYCLE, glass = true)

    /** 新图左右留白（整张放进来）：留白跟着新图一起淡入，不是最后才跳出来。 */
    @Test fun blankSidesFadeWithTheirPicture() = check(BackgroundMotionEffect.CYCLE, glass = false, secondPlacement = "contain,1.0,0.5,0.5")
    @Test fun blankSidesFadeWithTheirPictureGlass() = check(BackgroundMotionEffect.CYCLE, glass = true, secondPlacement = "contain,1.0,0.5,0.5")

    private companion object {
        const val CARD = 260
        const val STRIP = 48
    }
}
