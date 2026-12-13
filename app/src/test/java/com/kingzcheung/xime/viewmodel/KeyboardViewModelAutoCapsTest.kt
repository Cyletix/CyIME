package com.kingzcheung.xime.viewmodel

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.keyboard.PanelType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * 句首自动大写预按（#682）：面板 abc 回来、语音退出这些不走 setKeyboardState 的换键盘路，
 * 句首预按的重估回调（[KeyboardViewModel.reevaluateAutoCaps]）也要触发——否则在面板上打了
 * 句首开头符号被 onUpdateSelection 撤防后，回来只剩兜底转换把字母换成大写，Shift 键和键帽仍小写。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class KeyboardViewModelAutoCapsTest {
    private lateinit var vm: KeyboardViewModel

    @Before fun setUp() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        com.kingzcheung.xime.settings.KeysConfigHelper.loadConfig(app)
        vm = KeyboardViewModel(app)
    }

    /** 面板的 abc 回来（returnToTextKeyboard 不走 setKeyboardState）：重估照常触发。 */
    @Test fun panelReturnReevaluatesAutoCaps() {
        var calls = 0
        vm.reevaluateAutoCaps = { calls++ }
        vm.enterPanel(PanelType.COMMON_SYMBOL)
        assertEquals(0, calls)
        vm.returnToTextKeyboard()
        assertTrue(calls > 0)
    }

    /** 语音退出换回文字键盘：重估同样触发。 */
    @Test fun voiceExitReevaluatesAutoCaps() {
        var calls = 0
        vm.reevaluateAutoCaps = { calls++ }
        vm.enterVoice()
        assertEquals(0, calls)
        vm.exitVoice()
        assertTrue(calls > 0)
    }
}
