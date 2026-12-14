package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class BlurOffReasonTest {
    @Test
    fun powerSaveIsNamedFirst() {
        assertEquals(BlurOffCause.POWER_SAVE, blurOffCause(powerSave = true, developerOff = true))
    }

    @Test
    fun developerOptionIsNamed() {
        assertEquals(BlurOffCause.DEVELOPER_OPTION, blurOffCause(powerSave = false, developerOff = true))
    }

    @Test
    fun otherCasesSayItComesBack() {
        assertEquals(BlurOffCause.UNAVAILABLE, blurOffCause(powerSave = false, developerOff = false))
    }
}
