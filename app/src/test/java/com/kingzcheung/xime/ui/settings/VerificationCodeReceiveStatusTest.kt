package com.kingzcheung.xime.ui.settings

import com.kingzcheung.xime.R
import com.kingzcheung.xime.clipboard.SmsCodeInbox
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 设置页告诉用户短信到没到 CyIME：收不到时提示系统的验证码保护（12-08「不太稳定」）。 */
class VerificationCodeReceiveStatusTest {
    private val fmt: (Long) -> String = { "T$it" }

    private fun line(res: Int, vararg args: Any) = ClipboardStatusLine(res, args.toList())

    @Test fun offShowsNothing() {
        assertTrue(verificationCodeReceiveStatus(false, SmsCodeInbox.Status(5, 5), fmt).isEmpty())
    }

    @Test fun neverReceivedPointsAtSystemProtection() {
        assertEquals(
            listOf(line(R.string.settings_clipboard_sms_not_received), line(R.string.settings_clipboard_sms_blocked_hint)),
            verificationCodeReceiveStatus(true, SmsCodeInbox.Status(0, 0), fmt),
        )
    }

    @Test fun lastSmsSaysWhetherACodeWasRecognized() {
        assertEquals(listOf(line(R.string.settings_clipboard_sms_receive_recognized, "T9")),
            verificationCodeReceiveStatus(true, SmsCodeInbox.Status(9, 9), fmt))
        assertEquals(listOf(line(R.string.settings_clipboard_sms_receive_unrecognized, "T9")),
            verificationCodeReceiveStatus(true, SmsCodeInbox.Status(9, 0), fmt))
        assertEquals(
            listOf(line(R.string.settings_clipboard_sms_receive_unrecognized, "T9"),
                line(R.string.settings_clipboard_sms_code_recognized, "T4")),
            verificationCodeReceiveStatus(true, SmsCodeInbox.Status(9, 4), fmt),
        )
    }

    @Test fun sendStatusShowsDeliveryResultOrReason() {
        val relay = com.kingzcheung.xime.clipboard.sync.VerificationCodeRelay.DeliveryStatus(9, false, "不在同一网段")
        assertTrue(verificationCodeSendStatus(false, true, true, relay, fmt).isEmpty())
        assertTrue(verificationCodeSendStatus(true, false, true, relay, fmt).isEmpty())
        assertTrue(verificationCodeSendStatus(true, true, false, relay, fmt).isEmpty())
        assertEquals(
            listOf(line(R.string.settings_clipboard_sms_send_none)),
            verificationCodeSendStatus(true, true, true, com.kingzcheung.xime.clipboard.sync.VerificationCodeRelay.DeliveryStatus(), fmt),
        )
        assertEquals(
            listOf(line(R.string.settings_clipboard_sms_send_delivered, "T9")),
            verificationCodeSendStatus(true, true, true, com.kingzcheung.xime.clipboard.sync.VerificationCodeRelay.DeliveryStatus(9, true), fmt),
        )
        assertEquals(
            listOf(line(R.string.settings_clipboard_sms_send_failed, "T9", "不在同一网段").copy(error = true)),
            verificationCodeSendStatus(true, true, true, relay, fmt),
        )
        // 对端没给原因时用固定的那句，同样按失败显示。
        assertEquals(
            listOf(line(R.string.settings_clipboard_sms_send_failed_fallback, "T9").copy(error = true)),
            verificationCodeSendStatus(true, true, true,
                com.kingzcheung.xime.clipboard.sync.VerificationCodeRelay.DeliveryStatus(9, false, ""), fmt),
        )
    }
}
