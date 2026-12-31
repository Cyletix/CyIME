package com.kingzcheung.xime.settings

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.BuildConfig
import java.io.IOException
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.runBlocking
import okhttp3.Call
import okhttp3.Callback
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class CellDictionaryNetworkTest {
    private fun contextWithInternet(granted: Boolean): Context {
        val app = ApplicationProvider.getApplicationContext<Application>()
        return object : ContextWrapper(app) {
            override fun getApplicationContext(): Context = this
            override fun checkSelfPermission(permission: String): Int {
                if (permission != Manifest.permission.INTERNET) return super.checkSelfPermission(permission)
                return if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
            }
        }
    }

    @Test fun oldEnabledPreferenceDoesNotStartAnOfflineUpdate() {
        val context = contextWithInternet(false)
        CellWordAutoUpdate.setEnabled(context, true)
        assertFalse(CellWordAutoUpdate.isEnabled(context))
        CellWordAutoUpdate.onKeyboardHidden(context)
        val prefs = SettingsPreferences.getPrefsPublic(context)
        assertFalse(prefs.contains("cell_word_auto_update_checked_at"))
        assertTrue(prefs.getBoolean(CellWordAutoUpdate.KEY_ENABLED, false))
        assertEquals(BuildConfig.BUILD_TYPE != "offline", CellWordAutoUpdate.isEnabled(contextWithInternet(true)))
    }

    @Test fun manualCheckAndOfferBothFailBeforeRequestWithoutPermission() {
        val context = contextWithInternet(false)
        val check = assertThrows(IOException::class.java) { runBlocking { CellDictionaryManager.checkWordUpdates(context) } }
        val download = assertThrows(IOException::class.java) {
            runBlocking { CellDictionaryManager.download(context, CellDictionaryCatalog.offers.first()) }
        }
        assertEquals(CellDictionaryManager.NETWORK_UNAVAILABLE, check.message)
        assertEquals(check.message, download.message)
    }

    @Test fun permissionFailureInDispatcherReachesTheCallbackAsIoFailure() {
        val denied = SecurityException("denied by test transport")
        val client = OkHttpClient.Builder().addInterceptor(CellDictionaryManager.permissionGuard)
            .addInterceptor { throw denied }.build()
        val received = CompletableFuture<IOException>()
        try {
            client.newCall(Request.Builder().url("https://example.invalid/").build()).enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) { received.complete(e) }
                override fun onResponse(call: Call, response: Response) {
                    response.close()
                    received.completeExceptionally(AssertionError("Unexpected response"))
                }
            })
            val failure = received.get(5, TimeUnit.SECONDS)
            assertSame(denied, failure.cause)
            assertEquals(CellDictionaryManager.NETWORK_UNAVAILABLE, failure.message)
        } finally {
            client.dispatcher.executorService.shutdown()
        }
    }

    /** #1407：连不上时说中文、说接下来能做什么；没有联网权限、服务器给了错误码的原话不改。 */
    @Test fun unreachableSogouSaysSoInChinese() {
        fun said(error: IOException) = CellDictionaryManager.readable(error, CellDictionaryManager.SOGOU_UNREACHABLE).message
        for (error in listOf(java.net.UnknownHostException("Unable to resolve host \"pinyin.sogou.com\""),
            java.net.SocketTimeoutException("timeout"), java.io.InterruptedIOException("timeout"),
            java.net.ConnectException("Failed to connect to pinyin.sogou.com/1.2.3.4:443"),
            javax.net.ssl.SSLHandshakeException("connection closed"),
            IOException("unexpected end of stream on https://pinyin.sogou.com/...")))
            assertEquals(CellDictionaryManager.SOGOU_UNREACHABLE, said(error))
        assertEquals("搜狗暂时无法下载，可从来源页下载后导入（404）", said(IOException("搜狗暂时无法下载，可从来源页下载后导入（404）")))
    }
}
