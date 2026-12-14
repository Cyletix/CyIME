package com.kingzcheung.xime.ui.settings

import android.content.Context
import com.kingzcheung.xime.R
import com.kingzcheung.xime.clipboard.sync.RemoteTypingError

/**
 * 隔空输入没发出去的原因（Batch 8F2）：数据层只给 [RemoteTypingError]，这里按资源拼。
 * 电脑名、状态码是参数；电脑名不知道时用不带名字的说法。
 */
internal fun airInputErrorText(context: Context, error: RemoteTypingError, computer: String?): String =
    when (error) {
        RemoteTypingError.NoTarget -> context.getString(R.string.settings_misc_air_input_error_no_target)
        RemoteTypingError.PairingRevoked -> context.getString(R.string.settings_misc_air_input_error_pairing_revoked,
            computer.orEmpty())
        RemoteTypingError.ReceivingOff -> context.getString(R.string.settings_misc_air_input_error_receiving_off,
            computer.orEmpty())
        RemoteTypingError.Outdated -> context.getString(R.string.settings_misc_air_input_error_outdated,
            computer.orEmpty())
        RemoteTypingError.TooLong -> context.getString(R.string.settings_misc_air_input_error_too_long)
        RemoteTypingError.VersionMismatch -> context.getString(R.string.settings_misc_air_input_error_version_mismatch)
        is RemoteTypingError.Refused -> context.getString(R.string.settings_misc_air_input_error_refused,
            computer.orEmpty(), error.code)
        RemoteTypingError.Unreachable -> if (computer != null)
            context.getString(R.string.settings_misc_air_input_error_unreachable, computer)
        else context.getString(R.string.settings_misc_air_input_unreachable)
    }
