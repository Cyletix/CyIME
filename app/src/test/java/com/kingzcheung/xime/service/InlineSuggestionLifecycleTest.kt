package com.kingzcheung.xime.service

import android.app.Application
import android.util.Size
import android.view.inputmethod.InlineSuggestion
import android.view.inputmethod.InlineSuggestionInfo
import android.widget.inline.InlineContentView
import android.widget.inline.InlinePresentationSpec
import androidx.test.core.app.ApplicationProvider
import java.util.function.Consumer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class InlineSuggestionLifecycleTest {
    @Test fun platformInflateKeepsItsCacheEntryUntilRemoval() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val size = Size(200, 44)
        val spec = InlinePresentationSpec.Builder(size, size).build()
        val info = mock<InlineSuggestionInfo>()
        whenever(info.inlinePresentationSpec).thenReturn(spec)
        // API 34 的框架测试工厂。保留真实 inflate() 修改回调字段的行为。
        val suggestion = InlineSuggestion::class.java
            .getMethod("newInlineSuggestion", InlineSuggestionInfo::class.java)
            .invoke(null, info) as InlineSuggestion
        try {
            InlineSuggestionViews.inflate(suggestion, context, size)
            InlineSuggestionViews.retain(listOf(suggestion))
            assertTrue(InlineSuggestionViews.views.containsKey(InlineSuggestionKey(suggestion)))
            InlineSuggestionViews.inflate(suggestion, context, size)
            InlineSuggestionViews.retain(emptyList())
            assertTrue(InlineSuggestionViews.views.isEmpty())
        } finally {
            InlineSuggestionViews.releaseAll()
        }
    }

    @Test fun dismissedSuggestionCannotAttachAfterEmailSuffixesTakeOver() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val suggestion = mock<InlineSuggestion>()
        val callback = argumentCaptor<Consumer<InlineContentView>>()
        val manager = InlineSuggestionManager(context)
        try {
            repeat(2) { InlineSuggestionViews.inflate(suggestion, context, Size(200, 44)) }
            verify(suggestion).inflate(eq(context), any(), any(), callback.capture())
            assertTrue(InlineSuggestionViews.views.containsKey(InlineSuggestionKey(suggestion)))
            manager.clear()
            callback.firstValue.accept(mock<InlineContentView>())
            assertFalse(InlineSuggestionViews.views.containsKey(InlineSuggestionKey(suggestion)))
        } finally {
            manager.clear()
        }
    }
}
