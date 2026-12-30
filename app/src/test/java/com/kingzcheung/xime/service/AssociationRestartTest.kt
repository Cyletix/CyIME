package com.kingzcheung.xime.service

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 上屏引起宿主重启同一个输入框时，联想留不留。 */
class AssociationRestartTest {
    private var asked = 0
    private fun keeps(sameField: Boolean = true, wanted: Boolean = true, secret: Boolean = false, start: Int = 2, end: Int = 2,
        known: String = "我们", live: String? = "我们") =
        AssociationRestart.keeps(sameField, wanted, start, end, known, { !secret }) { asked++; live }

    @Test fun theHostIsAskedOnlyWhenEverythingElseFits() {
        keeps(sameField = false); keeps(wanted = false); keeps(secret = true); keeps(start = 0); keeps(known = "")
        assertTrue("换框、没有联想、密码框都不问宿主", asked == 0)
        keeps()
        assertTrue(asked == 1)
    }

    @Test fun theCommitThatRestartedTheFieldKeepsItsAssociations() {
        assertTrue(keeps())
        assertTrue("框里前面还有草稿，键盘只记得刚上屏的", keeps(live = "明天我们", start = 4, end = 4))
        val long = "这是一段很长很长的虚构文字用来超过二十五个字的窗口后面还有我们"
        assertTrue(keeps(known = long.takeLast(25), live = long, start = long.length, end = long.length))
    }

    @Test fun anythingElseDropsThem() {
        assertFalse("换了输入框", keeps(sameField = false))
        assertFalse("重启前没有联想", keeps(wanted = false))
        assertFalse("密码框、终端、英文", keeps(secret = true))
        assertFalse("选着字", keeps(start = 0))
        assertFalse("发送以后清空了", keeps(live = "", start = 0, end = 0))
        assertFalse("读不出来", keeps(live = null))
        assertFalse("应用改了字", keeps(live = "我们好", start = 3, end = 3))
        assertFalse("前文是空的", keeps(known = "", live = "你好"))
        assertFalse("标点后面不出联想", keeps(known = "我们。", live = "我们。"))
    }
}
