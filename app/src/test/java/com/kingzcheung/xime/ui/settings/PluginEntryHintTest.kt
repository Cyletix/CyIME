package com.kingzcheung.xime.ui.settings

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 入口提示按按钮所在的位置取资源，插件名是数据，原样带进占位。 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "zh-rCN")
class PluginEntryHintTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()

    @Test fun hintNamesWhereTheButtonIs() {
        assertEquals("入口：键盘菜单 › AI 改写", pluginEntryHintText(context, "AI 改写", "menu"))
        assertEquals("入口：键盘工具栏 › AI 改写", pluginEntryHintText(context, "AI 改写", "toolbar"))
        assertEquals("入口：键盘底部按钮 › AI 改写", pluginEntryHintText(context, "AI 改写", "bottom"))
        assertEquals("入口：键盘菜单 › 排列，把「AI 改写」拖进工具栏或菜单",
            pluginEntryHintText(context, "AI 改写", "unused"))
        assertEquals("入口：打开开关后，键盘菜单 › AI 改写", pluginEntryHintText(context, "AI 改写", null))
    }
}
