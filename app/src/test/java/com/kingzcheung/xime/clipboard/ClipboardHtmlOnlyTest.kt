package com.kingzcheung.xime.clipboard

import android.content.ClipData
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 网页「复制」按钮只给了网页格式：文字那份是空串，长按粘贴贴得出来，键盘剪贴板里也要有（#1288）。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class ClipboardHtmlOnlyTest {
    @Test fun aWebPageCopyWithoutPlainTextIsRead() {
        val item = ClipData.newHtmlText("html", "", "<p>第一行<br>第二行</p>").getItemAt(0)
        // 系统自己转文字拿不到东西，所以以前当成没读到。
        assertEquals("", item.coerceToText(ApplicationProvider.getApplicationContext<Context>()).toString())
        assertEquals("第一行\n第二行", ClipboardManager.htmlClipText(item.htmlText))
    }

    @Test fun markupWithNothingToReadStaysEmpty() {
        assertNull(ClipboardManager.htmlClipText(null))
        assertNull(ClipboardManager.htmlClipText(" "))
        assertNull(ClipboardManager.htmlClipText("<p></p>"))
        assertNull(ClipboardManager.htmlClipText("<img src=\"https://example.com/a.png\">"))
    }

    @Test fun plainTextStillWinsOverMarkup() {
        val item = ClipData.newHtmlText("html", "你好", "<b>你好</b>，别的").getItemAt(0)
        assertEquals("你好", ClipboardManager.clipText(listOf(ClipPart(item.text, null, null) { ClipboardManager.htmlClipText(item.htmlText) })))
    }
}
