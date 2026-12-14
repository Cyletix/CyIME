package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.model.ModelDownloadState
import com.kingzcheung.xime.model.ModelFailureReason
import com.kingzcheung.xime.plugin.core.lua.OfflineTranslateHostApi
import com.kingzcheung.xime.plugin.core.lua.OfflineTranslateStatus
import com.kingzcheung.xime.translate.offlineTranslateUnsupportedReason
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 翻译插件设置页「下载离线模型」下面每个模型的一行：进度就在这页看，不再指去「扩展 › 模型」。 */
@RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class, qualifiers = "zh-rCN")
class OfflineTranslateModelRowsTest {
    private fun status(state: String, size: Int = 52) = OfflineTranslateStatus(state, sizeMb = size)

    @Test fun downloadingShowsPercentEvenBeforeStatusIsKnown() {
        assertEquals(TranslateModelLine.Downloading("中译英", 37),
            translateModelLine("中译英", ModelDownloadState.Downloading(0.374f, 1, 2), null))
    }

    @Test fun eachStateHasItsOwnLine() {
        assertNull(translateModelLine("中译英", null, null))
        assertEquals(TranslateModelLine.Ready("中译英"),
            translateModelLine("中译英", ModelDownloadState.Complete, status(OfflineTranslateHostApi.STATE_READY)))
        assertEquals(TranslateModelLine.Missing("中译英", 52),
            translateModelLine("中译英", null, status(OfflineTranslateHostApi.STATE_MISSING)))
        assertEquals(TranslateModelLine.Unsupported("中译英", ""),
            translateModelLine("中译英", null, status(OfflineTranslateHostApi.STATE_UNSUPPORTED)))
        assertEquals(TranslateModelLine.Unsupported("中译英", "装的是 32 位安装包，请装 arm64-v8a 安装包"),
            translateModelLine("中译英", null, OfflineTranslateStatus(OfflineTranslateHostApi.STATE_UNSUPPORTED,
                reason = "装的是 32 位安装包，请装 arm64-v8a 安装包")))
        assertEquals(TranslateModelLine.Failed("英译中", "网络断了"),
            translateModelLine("英译中", ModelDownloadState.Error(ModelFailureReason.NETWORK),
                status(OfflineTranslateHostApi.STATE_MISSING), "网络断了"))
    }

    /** 11-26 用户截图只有「这台手机用不了离线翻译」：说出是 32 位、缺文件，还是系统加载报了什么错。 */
    @Test fun unsupportedSaysWhy() {
        val missing = UnsatisfiedLinkError("dlopen failed: library \"libcytranslate.so\" not found")
        assertEquals("这台手机是 32 位系统，离线翻译只有 64 位的",
            offlineTranslateUnsupportedReason(false, false, false, missing))
        assertEquals("装的是 32 位安装包，请装 arm64-v8a 安装包",
            offlineTranslateUnsupportedReason(true, false, false, missing))
        assertEquals("安装后缺少离线翻译引擎文件，请重装安装包",
            offlineTranslateUnsupportedReason(true, true, false,
                UnsatisfiedLinkError("dalvik.system.PathClassLoader couldn't find \"libcytranslate.so\"")))
        assertEquals("引擎加载失败（dlopen failed: cannot locate symbol \"x\"）",
            offlineTranslateUnsupportedReason(true, true, true,
                UnsatisfiedLinkError("dlopen failed: cannot locate symbol \"x\"\nmore")))
        assertEquals("引擎加载失败（原因不明）", offlineTranslateUnsupportedReason(true, true, true, null))
    }

    @Test fun noLineSendsTheUserToAnotherPage() {
        val context = org.robolectric.RuntimeEnvironment.getApplication()
        val lines = listOfNotNull(
            translateModelLine("中译英", ModelDownloadState.Downloading(0.5f, 1, 2), null),
            translateModelLine("中译英", null, status(OfflineTranslateHostApi.STATE_MISSING)),
            translateModelLine("中译英", ModelDownloadState.Error(ModelFailureReason.DOWNLOAD),
                status(OfflineTranslateHostApi.STATE_MISSING), "下载中断"),
        )
        lines.forEach { assertFalse(translateModelLineText(context, it).contains("扩展")) }
    }

    @Test fun onlyTheTranslatePluginsDownloadButtonGetsRows() {
        assertTrue(pluginButtonShowsTranslateModels(TRANSLATE_PLUGIN_ID, "downloadOffline"))
        assertFalse(pluginButtonShowsTranslateModels(TRANSLATE_PLUGIN_ID, "testConnection"))
        assertFalse(pluginButtonShowsTranslateModels("com.kingzcheung.xime.plugin.ai_rewrite", "downloadOffline"))
    }
}
