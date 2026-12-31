package com.kingzcheung.xime.service

import android.app.PendingIntent
import android.app.slice.Slice
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.MotionEvent
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import com.kingzcheung.xime.rime.RimeConfigHelper
import com.kingzcheung.xime.settings.SettingsPreferences
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 点候选栏里密码管理器给的建议（#1326：Bitwarden 的那条一点就变黑）：按下、松开、去解锁、解锁回来，建议那一格都不能是黑的。
 * 密码管理器是假的（[FakeFillService]），账号虚构；走的是系统真的内嵌建议，建议画在系统另一个进程的图层上，只有截屏看得见。
 */
@SdkSuppress(minSdkVersion = 30)
class InlineAutofillImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context get() = instrumentation.targetContext
    private val failures = mutableListOf<String>()

    /** [contrast]：胶囊正中间那块，字和底差多少亮度（0～255）；盖成一块时接近 0。 */
    private class Frame(val at: Long, val dark: Int, val light: Int, val contrast: Int, val crop: Bitmap)

    private fun shell(command: String) = ParcelFileDescriptor.AutoCloseInputStream(
        instrumentation.uiAutomation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private fun slice(title: String): Slice = InlineSuggestionUi.newContentBuilder(
        PendingIntent.getBroadcast(context, title.hashCode(), Intent("fake.fill").setPackage(context.packageName), PendingIntent.FLAG_IMMUTABLE))
        .setTitle(title).build().slice

    private fun touch(action: Int, down: Long, x: Float, y: Float) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
        instrumentation.uiAutomation.injectInputEvent(event, true)
        event.recycle()
    }

    private fun tap(x: Float, y: Float, hold: Long = 60) {
        val down = SystemClock.uptimeMillis()
        touch(MotionEvent.ACTION_DOWN, down, x, y); SystemClock.sleep(hold); touch(MotionEvent.ACTION_UP, down, x, y)
    }

    /** 各条建议那一格在屏幕上的位置。 */
    private fun chips(): List<Rect> {
        var found = emptyList<Rect>()
        instrumentation.runOnMainSync {
            found = InlineSuggestionViews.views.values.filterNotNull().filter { it.isAttachedToWindow && it.width > 0 }.map {
                val at = IntArray(2); it.getLocationOnScreen(at); Rect(at[0], at[1], at[0] + it.width, at[1] + it.height)
            }.sortedBy { it.left }
        }
        return found
    }

    private fun waitChips(): List<Rect> {
        val limit = SystemClock.uptimeMillis() + 60_000
        while (chips().isEmpty() && SystemClock.uptimeMillis() < limit) SystemClock.sleep(100)
        SystemClock.sleep(1200)
        return chips()
    }

    private fun frame(start: Long, where: Rect): Frame? {
        val shot = instrumentation.uiAutomation.takeScreenshot() ?: return null
        val at = SystemClock.uptimeMillis() - start
        val soft = shot.copy(Bitmap.Config.ARGB_8888, false)
        val area = Rect(where).apply { if (!intersect(0, 0, soft.width, soft.height)) return null }
        var dark = 0; var light = 0; var all = 0
        for (y in area.top until area.bottom step 3) for (x in area.left until area.right step 3) {
            val c = soft.getPixel(x, y)
            val bright = ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10
            all++; if (bright < 40) dark++; if (bright > 200) light++
        }
        val middle = Rect(area).apply { inset(area.height() / 2, area.height() / 3) }
        val levels = mutableListOf<Int>()
        for (y in middle.top until middle.bottom) for (x in middle.left until middle.right) {
            val c = soft.getPixel(x, y); levels += ((c shr 16 and 255) * 3 + (c shr 8 and 255) * 6 + (c and 255)) / 10
        }
        levels.sort()
        val ground = levels[levels.size / 2]
        val contrast = maxOf(levels[levels.size * 97 / 100] - ground, ground - levels[levels.size * 3 / 100])
        val top = (area.top - 60).coerceAtLeast(0)
        val crop = Bitmap.createBitmap(soft, 0, top, soft.width, (area.height() + 160).coerceAtMost(soft.height - top))
        return Frame(at, dark * 100 / all.coerceAtLeast(1), light * 100 / all.coerceAtLeast(1), contrast, crop)
    }

    /** 日志里带一张小图：仪器测试的附件在有的机器上取不下来。 */
    private fun dump(name: String, picture: Bitmap) {
        val small = Bitmap.createScaledBitmap(picture, picture.width / 3, (picture.height / 3).coerceAtLeast(1), true)
        val text = ByteArrayOutputStream().also { small.compress(Bitmap.CompressFormat.JPEG, 60, it) }.toByteArray()
            .let { Base64.encodeToString(it, Base64.NO_WRAP) }
        text.chunked(600).forEachIndexed { i, part -> Log.i(TAG, "PIC $name $i $part"); SystemClock.sleep(2) }
    }

    private fun watch(name: String, chip: Rect, hold: Long, millis: Long) {
        val start = SystemClock.uptimeMillis()
        val frames = java.util.Collections.synchronizedList(mutableListOf<Frame>())
        val going = AtomicBoolean(true)
        frame(start, chip)?.let { frames += it }
        val camera = Thread { while (going.get()) frame(start, chip)?.let { frames += it } }.apply { start() }
        SystemClock.sleep(150)
        val pressed = SystemClock.uptimeMillis() - start
        tap(chip.exactCenterX(), chip.exactCenterY(), hold)
        SystemClock.sleep(millis)
        going.set(false); camera.join()
        Log.i(TAG, "RESULT $name chip=$chip pressed=$pressed hold=$hold frames=" + frames.joinToString(" ") { "${it.at}:${it.dark}/${it.light}/${it.contrast}" })
        var last: Frame? = null
        var shown = 0
        for (f in frames.toList()) {
            val before = last
            if (before == null || kotlin.math.abs(before.dark - f.dark) + kotlin.math.abs(before.light - f.light) > 8) {
                if (shown++ < 9) dump("$name-${f.at}", f.crop)
                last = f
            }
        }
        // 按着的时候只该淡淡变一点色：整格盖成一块黑（浅色键盘）或一块白（深色键盘），字就看不见了。
        val usual = frames.first().contrast
        val held = frames.filter { it.at in pressed + 60..pressed + hold }
        if (held.any { it.contrast < usual / 2 })
            failures += "$name：按着的时候看不见字（字和底平常差 $usual，按着 ${held.joinToString { it.contrast.toString() }}）"
        if (hold > 200 && held.isEmpty()) failures += "$name：按着的时候一张图也没截到"
    }

    @Test fun suggestionsAreNeverBlackWhenTapped() {
        kotlinx.coroutines.runBlocking { assertTrue(RimeConfigHelper.prepareEngine(context)); assertTrue(RimeConfigHelper.ensureDeployment(context)) }
        val imeId = "${context.packageName}/com.kingzcheung.xime.service.XimeInputMethodService"
        shell("ime enable $imeId"); shell("ime set $imeId")
        val testPackage = instrumentation.context.packageName
        shell("settings put secure autofill_service $testPackage/com.kingzcheung.xime.service.FakeFillService")
        SystemClock.sleep(1500)
        for ((name, locked, hold) in listOf(Triple("nightHeld", false, 500L), Triple("dayHeld", false, 500L), Triple("dayUnlock", true, 60L))) {
            SettingsPreferences.setDarkMode(context, if (name.startsWith("night")) 1 else 0)
            SystemClock.sleep(3000)
            instrumentation.context.startActivity(Intent().setClassName(testPackage, FillFieldActivity::class.java.name)
                .putExtra("locked", locked).putExtra("unlock", slice("Unlock vault"))
                .putParcelableArrayListExtra("accounts", arrayListOf(slice("user0@example.invalid"), slice("user1")))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
            SystemClock.sleep(3000)
            tap(300f, 430f)   // 挖孔屏顶上让出 128 像素，账号框在 330～510
            val chips = waitChips()
            if (chips.isEmpty()) {
                instrumentation.uiAutomation.takeScreenshot()?.copy(Bitmap.Config.ARGB_8888, false)?.let { dump("$name-none", it) }
                failures += "$name：没等到自动填充建议"; continue
            }
            watch(name, chips.first(), hold, if (locked) 5000 else 2500)
            if (locked) {   // 解锁回来，换成账号
                val accounts = waitChips()
                if (accounts.isEmpty()) failures += "解锁以后没有账号" else watch("unlocked", accounts.first(), 60, 2500)
            }
            tap(300f, 620f); SystemClock.sleep(2500)
            chips().firstOrNull()?.let { frame(SystemClock.uptimeMillis(), it)?.let { f ->
                Log.i(TAG, "RESULT $name then the password box: ${f.dark}/${f.light}"); dump("$name-next", f.crop) } }
        }
        assertTrue(failures.joinToString("\n"), failures.isEmpty())
    }

    private companion object { const val TAG = "InlineAutofillImeTest" }
}
