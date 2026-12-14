package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.twotone.ModelTraining
import androidx.compose.material.icons.twotone.Inventory
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.twotone.VolunteerActivism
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.kingzcheung.xime.R

/**
 * 手写的设置都放在这一页（用户 10-21 要求和语音分开）：停顿识别、公式标记、手写模型。
 * 「改进手写」只留一个写字入口（用户 11-05 合并）：公开包是「贡献手写样本」；「装到我的设备」和调试包是
 * 「手写训练」，贡献题和原「手写数据采集」（自己的文字）都在它的题库菜单里。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HandwritingSettingsContent(
    onBack: () -> Unit,
    onOpenModels: () -> Unit = {},
    onOpenTraining: () -> Unit = {},
    onOpenContribute: () -> Unit = {},
    devTools: Boolean = com.kingzcheung.xime.BuildConfig.DEV_TOOLS || com.kingzcheung.xime.BuildConfig.DEBUG,
) {
    Scaffold(modifier = Modifier.testTag("handwriting-settings"), containerColor = MaterialTheme.colorScheme.surface,
        topBar = {
            TopAppBar(title = { Text(stringResource(R.string.item_handwriting_title)) }, navigationIcon = {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.common_content_desc_back))
                }
            }, colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface))
        }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            HandwritingSettings()
            SettingsSection(R.string.settings_smart_handwriting_models_section,
                searchKey = SettingsAnchors.HandwritingModelsSection) {
                SettingsItem(Icons.TwoTone.Inventory,
                    R.string.settings_smart_handwriting_models_installed_title,
                    R.string.settings_smart_handwriting_models_installed_summary,
                    SettingsAnchors.HandwritingModels, onClick = onOpenModels, showArrow = true)
            }
            SettingsSection(R.string.settings_smart_handwriting_improve_section,
                searchKey = SettingsAnchors.HandwritingImproveSection) {
                if (devTools) {
                    SettingsItem(Icons.TwoTone.ModelTraining,
                        R.string.settings_smart_handwriting_training_title,
                        R.string.settings_smart_handwriting_training_summary,
                        SettingsAnchors.HandwritingTrainingPage, onClick = onOpenTraining, showArrow = true)
                } else {
                    SettingsItem(Icons.TwoTone.VolunteerActivism,
                        R.string.settings_smart_handwriting_contribute_title,
                        R.string.settings_smart_handwriting_contribute_summary,
                        SettingsAnchors.HandwritingContributePage, onClick = onOpenContribute, showArrow = true)
                }
            }
        }
    }
}
