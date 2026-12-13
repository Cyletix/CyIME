package com.kingzcheung.xime.security

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.window.DialogProperties
import com.kingzcheung.xime.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 设置每次打开时，装的不是作者签名的包就弹这一框；点哪个按钮都只关这一次。 */
@Composable
fun InstallIntegrityWarning() {
    val context = LocalContext.current.applicationContext
    val result by produceState<InstallIntegrity.Result?>(null) {
        value = withContext(Dispatchers.IO) { InstallIntegrity.check(context) }
    }
    var dismissed by rememberSaveable { mutableStateOf(false) }
    if (result != InstallIntegrity.Result.FOREIGN || dismissed) return
    val uriHandler = LocalUriHandler.current
    AlertDialog(
        onDismissRequest = { dismissed = true },
        properties = DialogProperties(dismissOnClickOutside = false),
        title = { Text(stringResource(R.string.settings_guide_integrity_title)) },
        text = { Text(stringResource(R.string.settings_guide_integrity_body)) },
        confirmButton = {
            TextButton(onClick = {
                dismissed = true
                runCatching { uriHandler.openUri(InstallIntegrity.DOWNLOAD_URL) }
            }) { Text(stringResource(R.string.settings_guide_integrity_download_action)) }
        },
        dismissButton = {
            TextButton(onClick = { dismissed = true }) { Text(stringResource(R.string.common_action_got_it)) }
        },
    )
}
