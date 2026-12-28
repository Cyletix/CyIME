package com.kingzcheung.xime.clipboard

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import android.content.Context
import android.content.SharedPreferences
import org.junit.Test
import org.mockito.kotlin.any
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever

class PrivateClipMemoryTest {
    @Test fun aClipReadInAPasswordFieldIsRecognisedWhenReadAgain() {
        val memory = PrivateClipMemory()
        val password = PrivateClipMemory.key(1_000, "hunter2")
        memory.remember(password)
        // The same clip re-read from a normal field within 30 s stays private.
        assertTrue(password in memory)
        // Copying the same text again later is a new clip (new timestamp): saved normally.
        assertFalse(PrivateClipMemory.key(50_000, "hunter2") in memory)
        assertFalse(PrivateClipMemory.key(1_000, "something else") in memory)
    }

    @Test fun onlyTheLatestClipsAreKept() {
        val memory = PrivateClipMemory(capacity = 2)
        memory.remember(PrivateClipMemory.key(1, "a"))
        memory.remember(PrivateClipMemory.key(2, "b"))
        memory.remember(PrivateClipMemory.key(3, "c"))
        assertFalse(PrivateClipMemory.key(1, "a") in memory)
        assertTrue(PrivateClipMemory.key(3, "c") in memory)
    }

    /** 无痕里复制、关了无痕以后别的设备来取、同步重开、键盘进程被收掉再起来：都还认得是那一条；再复制一次才算新的。 */
    @Test fun aPrivateCopyStaysPrivateForSyncAndAfterARestart() {
        var stored = 0L
        val editor = mock<SharedPreferences.Editor>()
        whenever(editor.putLong(any(), any())).thenAnswer { stored = it.getArgument(1); editor }
        val prefs = mock<SharedPreferences>()
        whenever(prefs.edit()).thenReturn(editor)
        whenever(prefs.getLong(any(), any())).thenAnswer { stored }
        val context = mock<Context>()
        whenever(context.getSharedPreferences(any(), any())).thenReturn(prefs)

        assertFalse(PrivateCopies.contains(context, 7_000, "无痕里的话"))
        PrivateCopies.remember(context, 7_000, "无痕里的话")
        assertTrue(PrivateCopies.contains(context, 7_000, "无痕里的话"))
        assertFalse(PrivateCopies.contains(context, 9_000, "无痕里的话"))
        assertTrue(stored == 7_000L)
        // 进程重启：内存里没有，只剩写下的复制时间。
        stored = 5_000L
        assertTrue(PrivateCopies.contains(context, 5_000, "上次进程里复制的"))
        // 没有复制时间的不拿时间认。
        assertFalse(PrivateCopies.contains(context, 0, "别的"))
    }
}
