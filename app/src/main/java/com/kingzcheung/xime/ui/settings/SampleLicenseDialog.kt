package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.handwriting.training.HandwritingContribution

@Composable
internal fun SampleLicenseDialog(scope: String, onDismiss: () -> Unit, onAgree: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_smart_handwriting_license_dialog_title)) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text(scope)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.settings_smart_handwriting_license_text))
            TextButton(onClick = { uriHandler.openUri(HandwritingContribution.LICENSE_URL) }) {
                Text(stringResource(R.string.settings_smart_handwriting_license_read_action))
            }
        }
    }, confirmButton = {
        TextButton(onClick = onAgree) { Text(stringResource(R.string.settings_smart_handwriting_license_agree_action)) }
    },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.settings_smart_handwriting_license_decline_action)) }
        })
}
