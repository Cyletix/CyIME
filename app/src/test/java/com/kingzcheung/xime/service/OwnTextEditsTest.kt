package com.kingzcheung.xime.service

import android.content.Context
import android.widget.EditText
import androidx.compose.runtime.mutableStateOf
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.clipboard.ClipboardManager
import com.kingzcheung.xime.data.RecentUsageStore
import com.kingzcheung.xime.settings.IncognitoState
import com.kingzcheung.xime.viewmodel.KeyboardViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.kotlin.any
import org.mockito.kotlin.doCallRealMethod
import org.mockito.kotlin.mock
import org.mockito.kotlin.whenever
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = android.app.Application::class)
class OwnTextEditsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @After fun restore() { IncognitoState.clipboardSearch = false }

    /** #1396：搜到的表情点选以后进「最近」。搜索开着算无痕，要关了搜索再记。 */
    @Test fun anEmojiPickedFromSearchIsRemembered() {
        IncognitoState.manual = false; IncognitoState.sensitiveEditor = false
        val service = mock<XimeInputMethodService>()
        val clipboard = mock<ClipboardManager>()
        whenever(clipboard.boardQuery).thenReturn(MutableStateFlow(""))
        val state = mutableStateOf(InputUIState())
        mapOf("uiState" to state, "clipboardManager" to clipboard, "candidateState" to mutableStateOf(CandidateState()),
            "privacy" to InputPrivacy {}, "keyRouter" to mock<ImeKeyRouter>()).forEach { (name, value) ->
            XimeInputMethodService::class.java.getDeclaredField(name).apply { isAccessible = true; set(service, value) }
        }
        whenever(service.clipboardManager).thenReturn(clipboard)
        whenever(service.uiState).thenReturn(state)
        whenever(service.keyboardViewModel).thenReturn(mock<KeyboardViewModel>())
        whenever(service.editorEnterKeyText()).thenReturn("发送")
        whenever(service.getSharedPreferences(any(), any())).thenAnswer {
            context.getSharedPreferences(it.getArgument<String>(0), it.getArgument(1))
        }
        whenever(service.isDeviceProtectedStorage).thenReturn(true)
        doCallRealMethod().whenever(service).openClipboardSearch(any())
        doCallRealMethod().whenever(service).closeClipboardSearch(any(), any())
        doCallRealMethod().whenever(service).selectEmojiSearchResult(any())

        service.openClipboardSearch(emoji = true)
        service.selectEmojiSearchResult("🦔")
        assertFalse(state.value.clipboardSearchVisible)
        assertEquals("🦔", RecentUsageStore.get(context, RecentUsageStore.KEY_RECENT_EMOJIS).firstOrNull())
    }

    /** 键盘自己的框里选着一段再打字：换掉选中的，反着选也一样。 */
    @Test fun typingReplacesTheSelectionInOurOwnFields() {
        val box = EditText(context)
        box.setText("明天abc开会")
        box.setSelection(5, 2)
        assertEquals(2, box.replaceSelected("x"))
        assertEquals("明天x开会", box.text.toString())
        box.setSelection(5)
        assertEquals(5, box.replaceSelected("1"))
        assertEquals("明天x开会1", box.text.toString())
    }

    /** 光标在编码最前面按删除，按看到的一个字算长度。 */
    @Test fun oneSeenCharacterIsMeasuredWhole() {
        assertEquals(0, lastCharacterLength(""))
        assertEquals(1, lastCharacterLength("你好"))
        assertEquals("😀".length, lastCharacterLength("好😀"))
        assertEquals("👍🏽".length, lastCharacterLength("好👍🏽"))
    }

    /** 撤销语音：前面的字读满一千个时按最后一段对位置，不再一个都不删；中途改过前面就不删。 */
    @Test fun undoingSpeechMeasuresWhatWasSaid() {
        assertEquals(3, spokenLength("你好", "你好说的话"))
        assertEquals(0, spokenLength("你好", "你"))
        val long = (0 until 1500).joinToString("") { ('一' + it % 700).toString() }
        assertEquals(4, spokenLength(long.takeLast(1000), long + "说的四字"))
        assertEquals(0, spokenLength(long.takeLast(1000), "全改过了"))
    }
}
