package com.kingzcheung.xime.service

import android.app.Application
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], application = Application::class)
class DoubleSpacePeriodTest {
    private val editor = EditText(ApplicationProvider.getApplicationContext<Application>())
    private val ic = TrackedInputConnection(requireNotNull(editor.onCreateInputConnection(EditorInfo())))
    private val period = DoubleSpacePeriod()

    @Test fun englishAndFullWidthChinese() {
        ic.commitText("Like ", 1)
        period.remember(ic, 100, 1)
        assertTrue(DoubleSpacePeriod.replace(period.take(), ic, 300, 1, false))
        assertEquals("Like. ", editor.text.toString())
        assertEquals(6, editor.selectionEnd)
        assertNull(period.take())
        ic.commitText("你好 ", 1)
        period.remember(ic, 650, 1)
        assertTrue(DoubleSpacePeriod.replace(period.take(), ic, 750, 1, true))
        assertEquals("Like. 你好。", editor.text.toString())
    }

    @Test fun noChangesInSensitiveOrSpecializedFields() {
        assertTrue(DoubleSpacePeriod.eligible(InputType.TYPE_CLASS_TEXT))
        assertFalse(DoubleSpacePeriod.eligible(InputType.TYPE_CLASS_NUMBER))
        for (flag in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_URI,
            InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS))
            assertFalse(DoubleSpacePeriod.eligible(InputType.TYPE_CLASS_TEXT or flag))
    }

    @Test fun staleMovedOrSelectedSpaceNeverChanges() {
        ic.commitText("a a ", 1)
        period.remember(ic, 100, 1)
        val first = requireNotNull(period.take())
        assertFalse(DoubleSpacePeriod.replace(first, ic, 501, 1, false))
        assertFalse(DoubleSpacePeriod.replace(first, ic, 300, 2, false))
        assertFalse(DoubleSpacePeriod.replace(first, ic, 90, 1, false))
        ic.setSelection(2, 2)
        assertFalse(DoubleSpacePeriod.replace(first, ic, 300, 1, false))
        ic.setSelection(3, 4)
        assertFalse(DoubleSpacePeriod.replace(first, ic, 300, 1, false))
        assertEquals("a a ", editor.text.toString())
    }

    @Test fun punctuationIndentationAndWordBoundariesArePreserved() {
        for (text in listOf(" ", "foo  ", "foo! ", "你好。 ", "foo. ", "foo, ", "foo bar")) {
            editor.setText(text)
            editor.setSelection(if (text == "foo bar") 4 else text.length)
            period.remember(ic, 100, 1)
            assertNull(text, period.take())
        }
    }

    @Test fun matchingPositionWithChangedTextIsIgnored() {
        ic.commitText("a ", 1)
        period.remember(ic, 100, 1)
        ic.setSelection(0, 2)
        ic.commitText("b ", 1)
        assertFalse(DoubleSpacePeriod.replace(period.take(), ic, 300, 1, false))
        assertEquals("b ", editor.text.toString())
    }
}
