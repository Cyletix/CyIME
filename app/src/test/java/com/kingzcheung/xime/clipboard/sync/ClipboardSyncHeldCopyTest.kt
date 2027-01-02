package com.kingzcheung.xime.clipboard.sync

import android.app.Application
import android.content.ClipData
import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.plugin.core.api.ClipboardProfile
import com.kingzcheung.xime.plugin.core.api.ClipboardSyncPlugin
import com.kingzcheung.xime.plugin.core.model.PluginContext
import com.kingzcheung.xime.settings.IncognitoState
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.time.Duration

/** #1445：同步刚重建、键盘头一次是在密码框里弹出的，回到普通输入框以后自动拉取要接着走。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ClipboardSyncHeldCopyTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val system = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
    private val pushed = mutableListOf<String>()
    private var remote = ClipboardProfile.fromText("电脑原来的")
    private var pulls = 0
    private val plugin = object : ClipboardSyncPlugin {
        override fun onLoad(context: PluginContext) {}
        override fun onUnload() {}
        override suspend fun push(profile: ClipboardProfile): Boolean { pushed += profile.text; return true }  // 电脑那边假装没换
        override suspend fun pull(): ClipboardProfile { pulls++; return remote }
        override suspend fun testConnection(): String? = null
    }
    private val clipboard = mock<ClipboardManager>().also { manager ->
        doAnswer { copy(it.getArgument(0)) }.whenever(manager).copyReceivedToSystemClipboard(any())
    }
    private val bridge = ClipboardSyncBridge(context, clipboard, plugin, "cyime.sync.windows", foregroundPollIntervalMs = 2_000)

    private fun copy(text: String) = system.setPrimaryClip(ClipData.newPlainText("", text))
    private fun text() = system.primaryClip?.getItemAt(0)?.text?.toString()
    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))

    private fun show(password: Boolean) {
        bridge.setKeyboardVisible(false); pass(1)
        IncognitoState.sensitiveEditor = password
        bridge.setKeyboardVisible(true); pass(6)
    }

    @After fun tearDown() { bridge.release(); IncognitoState.sensitiveEditor = false }

    @Test fun pullingGoesOnAfterAPasswordField() {
        copy("手机原来的")
        assertNotEquals("没有复制时间就走不到这条路", 0L, system.primaryClipDescription!!.timestamp)
        bridge.start()
        show(password = true)
        assertEquals("手机原来的", text())
        pulls = 0
        show(password = false)
        assertTrue("回到普通输入框要接着拉", pulls > 0)
        assertEquals("电脑没有新内容，不动手机上的", "手机原来的", text())
        remote = ClipboardProfile.fromText("电脑新复制的")
        pass(6)
        assertEquals("电脑新复制的", text())
        assertTrue("密码框里读到的那条不往外发：$pushed", pushed.isEmpty())
    }

    /** 在密码框里复制的：离开以后不发出去，也不被电脑早就有的那条盖掉。 */
    @Test fun whatWasCopiedInAPasswordFieldStaysHere() {
        copy("平常的")
        bridge.start()
        show(password = false)
        assertEquals("平常的已经和电脑换过了", "电脑原来的", text())
        IncognitoState.sensitiveEditor = true
        copy("刚复制的密码"); pass(6)
        assertEquals("刚复制的密码", text())
        // 键盘收着的时候电脑先复制、手机后复制：手机的更新。
        bridge.setKeyboardVisible(false); pass(1)
        remote = ClipboardProfile.fromText("电脑先复制的")
        copy("又复制的密码"); pass(1)
        show(password = false)
        assertEquals("又复制的密码", text())
        assertTrue("$pushed", pushed.none { "密码" in it })
        // 平常再复制一条，照旧发过去。
        copy("再复制一条"); pass(6)
        assertEquals("再复制一条", pushed.last())
    }
}
