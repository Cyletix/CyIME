package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R
import com.kingzcheung.xime.model.CandidateModelCatalog
import com.kingzcheung.xime.model.SentenceModelPrompt
import com.kingzcheung.xime.model.SetupGuidePlanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** 设置首页：轻量版没装整句模型时问一次下哪一档（[SentenceModelPrompt]），小模型推荐。 */
@Composable
fun SentenceModelPromptDialog() {
    val context = LocalContext.current
    var show by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { show = withContext(Dispatchers.IO) { SentenceModelPrompt.shouldShow(context) } }
    if (!show) return
    fun choose(id: String?) {
        show = false
        SentenceModelPrompt.answer(context, id)
    }
    fun size(id: String) = SentenceModelPrompt.bytes(id).takeIf { it > 0 }?.let { " " + SetupGuidePlanner.mbText(it) }.orEmpty()
    AlertDialog(
        onDismissRequest = { choose(null) },
        modifier = Modifier.testTag("sentence-model-prompt"),
        title = { Text(stringResource(R.string.settings_home_sentence_model_dialog_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    stringResource(R.string.settings_home_sentence_model_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                )
                Button(
                    onClick = { choose(CandidateModelCatalog.NGRAM_LITE) },
                    modifier = Modifier.fillMaxWidth().testTag("sentence-model-prompt:lite"),
                ) {
                    Text(stringResource(R.string.settings_home_sentence_model_lite_action, size(CandidateModelCatalog.NGRAM_LITE)))
                }
                Text(
                    stringResource(R.string.settings_home_sentence_model_lite_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedButton(
                    onClick = { choose(CandidateModelCatalog.NGRAM) },
                    modifier = Modifier.fillMaxWidth().testTag("sentence-model-prompt:full"),
                ) {
                    Text(stringResource(R.string.settings_home_sentence_model_full_action, size(CandidateModelCatalog.NGRAM)))
                }
                Text(
                    stringResource(R.string.settings_home_sentence_model_full_summary),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { choose(null) },
                modifier = Modifier.testTag("sentence-model-prompt:later"),
            ) {
                Text(stringResource(R.string.common_action_later))
            }
        },
    )
}
