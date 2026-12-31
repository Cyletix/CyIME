package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.settings.InputLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 关掉语音的「自动选择」、改「二次校正」时，不能落到没下载过的模型上（1.16.14 起会，说中文就没有字）。 */
class DictationPlanChoiceTest {
    private val chinese = listOf("xstream:sensevoice", "xstream:sensevoice,xasr", "xstream:", "paraformer:sensevoice", "paraformer:sensevoice,xasr",
        "paraformer:", "zipformer:sensevoice", "zipformer:", ":sensevoice")

    private fun off(current: String, vararg packs: String, last: String? = null): String? {
        val (first, second) = splitDictationPlanId(current, InputLanguage.CHINESE)
        return planWhenAutoIsTurnedOff(last, current, composeDictationPlanId(InputLanguage.CHINESE, first, second, chinese), chinese,
            autoWorks = packs.isNotEmpty()) { id -> id.split(':', ',').filter(String::isNotEmpty).all { it in packs } }
    }

    @Test fun turningAutoOffKeepsWhatIsInstalled() {
        // 自动用的「Paraformer → X-ASR 整句」不在单子里：取装着的、最接近的。
        assertEquals("paraformer:sensevoice,xasr", off("paraformer:xasr", "paraformer", "sensevoice", "xasr"))
        assertEquals("paraformer:", off("paraformer:xasr", "paraformer", "xasr"))
        assertEquals(":sensevoice", off(":xasr", "sensevoice", "xasr"))
        assertEquals("paraformer:sensevoice", off("paraformer:sensevoice", "paraformer", "sensevoice"))
        assertEquals("xstream:", off("xstream:", "xstream"))
    }

    @Test fun autoStaysOnWhenNothingInstalledCanBePicked() = assertNull(off(":xasr", "xasr"))

    @Test fun theLastManualChoiceComesBackIfItIsStillInstalled() {
        assertEquals("zipformer:", off("paraformer:sensevoice", "paraformer", "sensevoice", "zipformer", last = "zipformer:"))
        assertEquals("paraformer:sensevoice", off("paraformer:sensevoice", "paraformer", "sensevoice", last = "zipformer:"))
        assertEquals("xstream:sensevoice", off("xstream:sensevoice"))
    }

    @Test fun noSecondPassAfterAWholeSentenceModelStaysOnOne() =
        assertEquals(":sensevoice", composeDictationPlanId(InputLanguage.CHINESE, "xasr", SECOND_PASS_NONE, chinese))

    /** #1406：说明写的是这台手机真的会做的事。内存只够一个整句模型时，不说 SenseVoice 也一起听。 */
    @Test fun wholeSentenceOptionSaysWhichModelsActuallyListen() {
        fun detail(twice: Boolean) = secondPassOptionsFor(InputLanguage.CHINESE, "xstream", chinese, twice).single { it.id == "xasr" }.detail
        assertTrue(detail(true), "和 SenseVoice 各听一遍" in detail(true))
        assertTrue(detail(false), "SenseVoice 不参与" in detail(false))
    }
}
