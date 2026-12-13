package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R

private data class CreditUiSpec(
    @StringRes val nameRes: Int = 0,
    @StringRes val authorRes: Int = 0,
    @StringRes val useRes: Int = 0,
    @StringRes val licenseRes: Int = 0,
)

private val CREDIT_UI_BY_URL: Map<String, CreditUiSpec> = mapOf(
    "https://github.com/rime/librime" to CreditUiSpec(
        authorRes = R.string.settings_about_credits_author_rime,
        useRes = R.string.settings_about_credits_engine,
    ),
    "https://github.com/BYVoid/OpenCC" to CreditUiSpec(useRes = R.string.settings_about_credits_use_opencc),
    "https://github.com/k2-fsa/sherpa-onnx" to CreditUiSpec(useRes = R.string.settings_about_credits_use_sherpa),
    "https://github.com/microsoft/onnxruntime" to CreditUiSpec(useRes = R.string.settings_about_credits_use_onnx),
    "https://github.com/azooKey/AzooKeyKanaKanjiConverter" to CreditUiSpec(useRes = R.string.settings_about_credits_use_azookey),
    "https://github.com/jerinphilip/slimt" to CreditUiSpec(useRes = R.string.settings_about_credits_use_slimt),
    "https://github.com/iDvel/rime-ice" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_rime_ice,
        useRes = R.string.settings_about_credits_use_rime_ice,
    ),
    "https://github.com/amzxyz/RIME-LMDG" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_wanxiang,
        useRes = R.string.settings_about_credits_use_wanxiang,
    ),
    "https://github.com/thu-coai/CDial-GPT" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_lccc,
        authorRes = R.string.settings_about_credits_author_lccc,
        useRes = R.string.settings_about_credits_use_lccc,
    ),
    "https://github.com/azooKey/azooKey_dictionary_storage" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_azookey_dict,
        useRes = R.string.settings_about_credits_use_azookey_dict,
    ),
    "https://github.com/google/mozc" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_mozc_dict,
        authorRes = R.string.settings_about_credits_author_mozc,
        useRes = R.string.settings_about_credits_use_mozc,
    ),
    "https://github.com/lazyfoxchan/rime-jaroomaji" to CreditUiSpec(useRes = R.string.settings_about_credits_use_jaroomaji),
    "https://github.com/Jackchows/Cangjie5" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_cangjie5,
        useRes = R.string.settings_about_credits_use_cangjie5,
    ),
    "https://github.com/rime/rime-stroke" to CreditUiSpec(useRes = R.string.settings_about_credits_use_stroke),
    "https://github.com/openvanilla/McBopomofo" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_mcbopomofo,
        useRes = R.string.settings_about_credits_use_mcbopomofo,
    ),
    "https://github.com/skywind3000/ECDICT" to CreditUiSpec(useRes = R.string.settings_about_credits_use_ecdict),
    "https://github.com/FunAudioLLM/SenseVoice" to CreditUiSpec(
        authorRes = R.string.settings_about_credits_author_sensevoice,
        useRes = R.string.settings_about_credits_use_sensevoice,
        licenseRes = R.string.settings_about_credits_license_funasr,
    ),
    "https://github.com/modelscope/FunASR" to CreditUiSpec(
        authorRes = R.string.settings_about_credits_author_paraformer,
        useRes = R.string.settings_about_credits_use_paraformer,
    ),
    "https://github.com/modelscope/3D-Speaker" to CreditUiSpec(
        authorRes = R.string.settings_about_credits_author_speaker,
        useRes = R.string.settings_about_credits_use_speaker,
    ),
    "https://github.com/PaddlePaddle/PaddleOCR" to CreditUiSpec(useRes = R.string.settings_about_credits_use_ocr),
    "https://www.modelscope.cn/models/bikeand/ochwpro" to CreditUiSpec(useRes = R.string.settings_about_credits_use_ochwpro),
    "https://github.com/mozilla/translations" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_firefox_mt,
        useRes = R.string.settings_about_credits_use_firefox_mt,
    ),
    "https://www.samsung.com/" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_samsung,
        useRes = R.string.settings_about_credits_use_keyboard_ux,
    ),
    "https://play.google.com/store/apps/details?id=com.google.android.inputmethod.latin" to CreditUiSpec(
        useRes = R.string.settings_about_credits_use_keyboard_ux,
    ),
    "https://www.typewise.app/" to CreditUiSpec(useRes = R.string.settings_about_credits_use_typewise),
    "https://sspai.com/post/108949" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_shoudao,
        useRes = R.string.settings_about_credits_use_shoudao,
    ),
    "https://flypy.cc/" to CreditUiSpec(
        nameRes = R.string.settings_about_credits_name_xiaohe,
        authorRes = R.string.settings_about_credits_author_xiaohe,
        useRes = R.string.settings_about_credits_use_xiaohe,
    ),
    "https://github.com/ximeiorg/Xime" to CreditUiSpec(useRes = R.string.settings_about_credits_use_xime),
)

private val CREDIT_GROUP_TITLE_RES: List<Int> = listOf(
    R.string.settings_about_credits_engine,
    R.string.settings_about_credits_dictionaries_section,
    R.string.settings_about_credits_models_section,
    R.string.settings_about_credits_design_section,
    R.string.settings_about_credits_foundation_section,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreditsContent(onBack: () -> Unit) {
    val uriHandler = LocalUriHandler.current
    Scaffold(
        containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_about_credits_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_content_desc_back),
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface
                ),
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(horizontal = 16.dp).settingsVerticalScroll(),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Credits.groups.forEachIndexed { groupIdx, (title, items) ->
                val groupTitle = CREDIT_GROUP_TITLE_RES.getOrNull(groupIdx)?.let { stringResource(it) } ?: title
                SettingsSection(title = groupTitle, searchKey = "settings_about_credits_group_$groupIdx") {
                    items.forEachIndexed { index, item ->
                        if (index > 0) SettingsRowDivider()
                        val spec = CREDIT_UI_BY_URL[item.url]
                        val name = spec?.nameRes?.takeIf { it != 0 }?.let { stringResource(it) } ?: item.name
                        val author = spec?.authorRes?.takeIf { it != 0 }?.let { stringResource(it) } ?: item.author
                        val use = spec?.useRes?.takeIf { it != 0 }?.let { stringResource(it) } ?: item.use
                        val license = spec?.licenseRes?.takeIf { it != 0 }?.let { stringResource(it) } ?: item.license
                        val detail = listOfNotNull(author, use, license).filter { it.isNotBlank() }.joinToString(" · ")
                        SettingsListRow(name, detail, Modifier.clickable { uriHandler.openUri(item.url) }) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(end = 12.dp).size(18.dp))
                        }
                    }
                }
            }
            Column {
                SettingsSection(titleRes = R.string.settings_about_credits_full_list_section, searchKey = "settings_about_credits_full_list") {
                    SettingsListRow(
                        titleRes = R.string.settings_about_credits_readme_title,
                        detailRes = R.string.settings_about_credits_readme_summary,
                        modifier = Modifier.clickable { uriHandler.openUri(Credits.README_URL) },
                    ) {
                        Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 12.dp).size(18.dp))
                    }
                }
                SettingsNote(R.string.settings_about_credits_note)
            }
        }
    }
}
