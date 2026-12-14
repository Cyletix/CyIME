package com.kingzcheung.xime.ui.render

import android.app.Application
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.CellDictionaryFailure
import com.kingzcheung.xime.settings.CellDictionaryState
import com.kingzcheung.xime.handwriting.training.ContributePromptDeck
import com.kingzcheung.xime.handwriting.training.TrainingBank
import com.kingzcheung.xime.settings.InstalledCellDictionary
import com.kingzcheung.xime.settings.InputLayout
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.LookupCandidate
import com.kingzcheung.xime.settings.LookupKeyboard
import com.kingzcheung.xime.settings.PinGroups
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.settings.WordLookupResult
import com.kingzcheung.xime.ui.settings.CellDictionaryImportGuide
import com.kingzcheung.xime.ui.settings.CellDictionarySettingsContent
import com.kingzcheung.xime.ui.settings.CellDictionarySettingsPanel
import com.kingzcheung.xime.ui.settings.cellDictionaryErrorRes
import com.kingzcheung.xime.ui.settings.DictionarySettingsContent
import com.kingzcheung.xime.ui.settings.GlideChoice
import com.kingzcheung.xime.ui.settings.GlideContributeMode
import com.kingzcheung.xime.ui.settings.GlidePracticeItem
import com.kingzcheung.xime.ui.settings.HandwritingSettingsContent
import com.kingzcheung.xime.ui.settings.LearningDataControls
import com.kingzcheung.xime.ui.settings.PredictionSwitches
import com.kingzcheung.xime.ui.settings.SmartPredictionSettingsContent
import com.kingzcheung.xime.ui.settings.TypoReportScreen
import com.kingzcheung.xime.ui.settings.glideLayoutTitleRes
import com.kingzcheung.xime.ui.settings.keyboardHintRes
import com.kingzcheung.xime.ui.settings.labelRes
import com.kingzcheung.xime.ui.settings.lookupKeyboardLabel
import com.kingzcheung.xime.ui.settings.lookupRankLine
import com.kingzcheung.xime.ui.settings.noteRes
import com.kingzcheung.xime.ui.settings.pinDetail
import com.kingzcheung.xime.ui.settings.pinGroupName
import com.kingzcheung.xime.ui.settings.switchTitleRes
import com.kingzcheung.xime.ui.settings.titleRes
import com.kingzcheung.xime.ui.theme.XimeTheme
import com.kingzcheung.xime.viewmodel.CellDictionaryUiState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Batch 6 的分类词库页（导入的词库 / 词库设置页）英文冒烟：页面上的标题、开关、行说明、导入说明都来自资源，
 * 不再经过 en.tsv。后续 6A2、6B、6C 的用例接在这个类后面。
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class, qualifiers = "en-rUS-w420dp-h2600dp-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class Batch6LocaleSmokeTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    private val state = CellDictionaryUiState(
        dictionaries = CellDictionaryState(
            installed = listOf(
                InstalledCellDictionary("builtin_arknights", "Arknights", "电子游戏", 5645, sha256 = "a"),
                InstalledCellDictionary("local_aaaaaaaaaaaaaaaaaaaaaaaa", "My words", "本地导入", 3200, sha256 = "b"),
            ),
            selected = setOf("builtin_arknights"),
            applied = setOf("builtin_arknights"),
        ),
        busy = false,
    )

    @Test fun dictionaryPageShowsEnglishResources() {
        rule.setContent {
            XimeTheme {
                Box(Modifier.width(420.dp).fillMaxHeight()) {
                    CellDictionarySettingsPanel(state, {}, {}, { _, _ -> }, {}, {}, {}, onRemove = {}, embedded = true)
                }
            }
        }
        rule.onNodeWithText("Import file").assertIsDisplayed()
        rule.onNodeWithText("Export").assertIsDisplayed()
        val list = rule.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("Update dictionaries automatically"))
        rule.onNodeWithText("Settings").assertIsDisplayed()
        rule.onNodeWithText("Update dictionaries automatically").assertIsDisplayed()
        rule.onNodeWithText("Checks for new words once a day; download only, nothing uploaded").assertIsDisplayed()
        list.performScrollToNode(hasText("English candidates from category dictionaries"))
        rule.onNodeWithText("English candidates from category dictionaries").assertIsDisplayed()
        list.performScrollToNode(hasText("Check for built-in dictionary updates"))
        rule.onNodeWithText("Check for built-in dictionary updates").assertIsDisplayed()
        list.performScrollToNode(hasText("Formats & examples"))
        rule.onNodeWithText("Formats & examples").assertIsDisplayed()
        rule.onNodeWithText("设置").assertDoesNotExist()
        rule.onNodeWithText("应用更改").assertDoesNotExist()
    }

    @Test fun dictionaryRowsShowEnglishCategoryAndWordCounts() {
        rule.setContent {
            XimeTheme {
                Box(Modifier.width(420.dp).fillMaxHeight()) {
                    CellDictionarySettingsPanel(state, {}, {}, { _, _ -> }, {}, {}, {}, onRemove = {}, embedded = true)
                }
            }
        }
        val list = rule.onNode(hasScrollToNodeAction())
        rule.onNodeWithText("Games").assertIsDisplayed()
        rule.onNodeWithText("About 5,645 words · up to 1.6% slower").assertIsDisplayed()
        list.performScrollToNode(hasText("Imported by me"))
        rule.onNodeWithText("Imported by me").assertIsDisplayed()
        rule.onNodeWithText("电子游戏").assertDoesNotExist()
        rule.onNodeWithText("约 5,645 词").assertDoesNotExist()
    }

    @Test fun dictionaryContentShowsEnglishTopBar() {
        rule.setContent {
            XimeTheme {
                CellDictionarySettingsContent(onBack = {})
            }
        }
        rule.onNodeWithText("Imported dictionaries").assertIsDisplayed()
        rule.onNodeWithText("导入的词库").assertDoesNotExist()
    }

    @Test fun dictionaryTabsShowEnglishResources() {
        rule.setContent {
            XimeTheme {
                Box(Modifier.width(420.dp).fillMaxHeight()) {
                    DictionarySettingsContent(onBack = {})
                }
            }
        }
        rule.onNodeWithText("My phrases").assertIsDisplayed()
        rule.onNodeWithText("Imported").assertIsDisplayed()
        rule.onNodeWithText("Removed").assertIsDisplayed()
        rule.onNodeWithText("Look up").assertIsDisplayed()
        rule.onNodeWithContentDescription("Add phrase").assertIsDisplayed()
        rule.onNodeWithText("我的短语").assertDoesNotExist()
        rule.onNodeWithText("删掉的候选").assertDoesNotExist()
    }

    @Test fun importGuideShowsEnglishResources() {
        rule.setContent {
            XimeTheme {
                CellDictionaryImportGuide(onDismiss = {}, onImport = {})
            }
        }
        rule.onNodeWithText("Import dictionary").assertIsDisplayed()
        rule.onNodeWithText("How to import").assertIsDisplayed()
        rule.onNodeWithText("Supported formats").assertIsDisplayed()
        rule.onNodeWithText("Rime dictionary (.dict.yaml)").assertIsDisplayed()
        rule.onNodeWithText("Sogou cell dictionary (.scel)").assertIsDisplayed()
        rule.onNodeWithText("选择文件导入").assertDoesNotExist()
    }

    @Test fun typoReportPageShowsEnglishResources() {
        rule.setContent {
            XimeTheme {
                Box(Modifier.width(420.dp).fillMaxHeight()) { TypoReportScreen(onBack = {}) }
            }
        }
        rule.onNodeWithText("Typo reports").assertIsDisplayed()
        rule.onNodeWithContentDescription("Back").assertIsDisplayed()
        rule.onNodeWithText("Recording settings").assertIsDisplayed()
        rule.onNodeWithText("Record wrong words automatically").assertIsDisplayed()
        rule.onNodeWithText("Retyped sentences and incorrect first suggestions are saved locally. Select which ones to share.")
            .assertIsDisplayed()
        rule.onNodeWithText("No records").assertIsDisplayed()
        rule.onNodeWithText("错词反馈").assertDoesNotExist()
        rule.onNodeWithText("记录设置").assertDoesNotExist()
        rule.onNodeWithText("暂无记录").assertDoesNotExist()
    }

    /**
     * 贡献词库页要等键盘引擎起来才会列出词，Robolectric 里不渲染整页（会去点引擎）。
     * 这里直接断言资源：标题、按钮、说明、对话框正文、空状态和复数都是英文。
     */
    @Test fun dictContributeStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Contribute dictionary", res.getString(R.string.settings_smart_dict_contribute_title))
        assertEquals("Can't read the dictionary yet. Open the keyboard once, then come back.",
            res.getString(R.string.settings_smart_dict_contribute_load_error))
        assertEquals("Share dictionary", res.getString(R.string.settings_smart_dict_contribute_share_chooser))
        assertEquals("Upload", res.getString(R.string.settings_smart_dict_contribute_upload_action))
        assertEquals("Uploaded 2 words",
            res.getQuantityString(R.plurals.settings_smart_dict_contribute_uploaded, 2, 2))
        assertEquals("Upload failed. Try again later.", res.getString(R.string.settings_smart_dict_contribute_upload_failed))
        assertEquals("Sharing failed. Try again later.", res.getString(R.string.settings_smart_dict_contribute_share_failed))
        assertEquals("All remaining words were deleted",
            res.getString(R.string.settings_smart_dict_contribute_empty_deleted))
        assertEquals("No words to contribute yet", res.getString(R.string.settings_smart_dict_contribute_empty))
        assertEquals("3 of 5 words selected, 1 removed",
            res.getString(R.string.settings_smart_dict_contribute_selected_title, 3, 5, 1))
        assertEquals("4 times", res.getQuantityString(R.plurals.settings_smart_dict_contribute_word_count, 4, 4))
        assertEquals("Delete 我们", res.getString(R.string.settings_smart_dict_contribute_delete_content_desc, "我们"))
        assertEquals("Restore 2 deleted words",
            res.getQuantityString(R.plurals.settings_smart_dict_contribute_restore_action, 2, 2))
        assertEquals("How the words are used", res.getString(R.string.settings_smart_dict_contribute_consent_dialog_title))
        assertEquals("Agree", res.getString(R.string.settings_smart_dict_contribute_consent_confirm))
        val all = listOf(
            R.string.settings_smart_dict_contribute_title,
            R.string.settings_smart_dict_contribute_load_error,
            R.string.settings_smart_dict_contribute_share_chooser,
            R.string.settings_smart_dict_contribute_upload_action,
            R.string.settings_smart_dict_contribute_upload_failed,
            R.string.settings_smart_dict_contribute_share_failed,
            R.string.settings_smart_dict_contribute_rules_note,
            R.string.settings_smart_dict_contribute_empty_deleted,
            R.string.settings_smart_dict_contribute_empty,
            R.string.settings_smart_dict_contribute_selected_title,
            R.string.settings_smart_dict_contribute_delete_content_desc,
            R.string.settings_smart_dict_contribute_consent_dialog_title,
            R.string.settings_smart_dict_contribute_consent,
            R.string.settings_smart_dict_contribute_consent_confirm,
        ).map { res.getString(it, 3, 5, 1) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /** 错词反馈的对话框和提示同样来自资源，英文界面不留中文。 */
    @Test fun typoReportDialogStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Intended text", res.getString(R.string.settings_smart_dict_typo_edit_dialog_title))
        assertEquals("Optional", res.getString(R.string.settings_smart_dict_typo_edit_placeholder))
        assertEquals("Send to the author", res.getString(R.string.settings_smart_dict_typo_consent_dialog_title))
        assertEquals("Agree", res.getString(R.string.settings_smart_dict_typo_consent_confirm))
        assertEquals("Uploaded 2 records", res.getQuantityString(R.plurals.settings_smart_dict_typo_uploaded, 2, 2))
        assertEquals("Upload 3 items", res.getQuantityString(R.plurals.settings_smart_dict_typo_upload_action, 3, 3))
        assertEquals("2 / 5 selected", res.getString(R.string.settings_smart_dict_typo_selected, 2, 5))
        assertEquals("Retyped · Pinyin · 26 keys · 2026-12-14",
            res.getString(R.string.settings_smart_dict_typo_row_meta, "Retyped", "Pinyin · 26 keys", "2026-12-14"))
        val all = listOf(
            R.string.settings_smart_dict_typo_title,
            R.string.settings_smart_dict_typo_upload_failed,
            R.string.settings_smart_dict_typo_share_failed,
            R.string.settings_smart_dict_typo_share_chooser,
            R.string.settings_smart_dict_typo_record_section,
            R.string.settings_smart_dict_typo_auto_record_title,
            R.string.settings_smart_dict_typo_auto_record_summary_upload,
            R.string.settings_smart_dict_typo_auto_record_summary_share,
            R.string.settings_smart_dict_typo_note,
            R.string.settings_smart_dict_typo_empty,
            R.string.settings_smart_dict_typo_kind_stuck,
            R.string.settings_smart_dict_typo_kind_retyped,
            R.string.settings_smart_dict_typo_kind_picked,
            R.string.settings_smart_dict_typo_choose_hint,
            R.string.settings_smart_dict_typo_edit_invalid,
            R.string.settings_smart_dict_typo_edit_content_desc,
            R.string.settings_smart_dict_typo_delete_content_desc,
            R.string.settings_smart_dict_typo_consent,
        ).map { res.getString(it) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /**
     * 固定的词的分组名、行详情和查词键盘名都是数据层的中文键，显示时换成资源。
     * 自建方案、自建布局的名字是用户数据，照原样留着。
     */    @Test fun pinGroupAndLookupLabelsShowEnglishResources() {
        val pinRow = PinGroups.Row("地方", listOf("dfa"), 0, PinGroups.LETTERS_OLD,
            listOf(PinGroups.Pin("dfa", "地方", 0)))
        val keyboards = listOf(LookupKeyboard("26键", "rime_ice", "difang"), LookupKeyboard("双拼14键", "pinyin_14jian", "DFAG"))
        fun candidateAt(text: String, rank: Int?) =
            LookupCandidate(text, rank, null, false, false, false, false, false, false, false)
        val result = WordLookupResult("地方", "di fang", false, emptyList(), null, false, false, false, keyboards,
            listOf(listOf(candidateAt("地方", 1)), listOf(candidateAt("地方", 2))))
        rule.setContent {
            XimeTheme {
                Column {
                    Text(pinGroupName(PinGroups.LETTERS_OLD))
                    Text(lookupKeyboardLabel(InputScheme.DOUBLE_PINYIN.displayName + InputLayout.MERGED14.displayName))
                    Text(pinDetail(pinRow))
                    Text(lookupRankLine(result))
                }
            }
        }
        rule.onNodeWithText("Letter keyboards (old)").assertIsDisplayed()
        rule.onNodeWithText("14-key double pinyin").assertIsDisplayed()
        rule.onNodeWithText("Code dfa · Letter keyboards (old) · First").assertIsDisplayed()
        rule.onNodeWithText("QWERTY 1 · 14-key double pinyin 2").assertIsDisplayed()
        rule.onNodeWithText("排第一").assertDoesNotExist()
        rule.onNodeWithText("编码 dfa").assertDoesNotExist()
    }

    /**
     * 智能联想页的开关组和学习数据行：标题、说明、统计行都来自资源。
     * 整页要起联想模型（[AssociationManager]），这里只渲染这两段，英文界面不留中文。
     */
    @Test fun predictionControlsShowEnglishResources() {
        rule.setContent {
            XimeTheme {
                Column(Modifier.width(420.dp)) {
                    PredictionSwitches(chineseEnabled = true, loading = false, onChineseChange = {})
                    LearningDataControls(190, 255L, 5000, false, "Saved on this device", {}, {}, {}, {})
                }
            }
        }
        rule.onNodeWithText("Chinese next-word suggestions").assertIsDisplayed()
        rule.onNodeWithText("Suggests Chinese words that often follow what you enter").assertIsDisplayed()
        rule.onNodeWithText("Learned on this device: 190 combinations · 255 times total").assertIsDisplayed()
        rule.onNodeWithText("Personal corpus scheme: 5000 predictions").assertIsDisplayed()
        rule.onNodeWithText("Learned as you type; can be imported and exported.").assertIsDisplayed()
        rule.onNodeWithText("Export file").assertIsDisplayed()
        rule.onNodeWithText("Import learning file").assertIsDisplayed()
        rule.onNodeWithText("中文上屏联想").assertDoesNotExist()
        rule.onNodeWithText("本机学习").assertDoesNotExist()
        rule.onNodeWithText("导出文件").assertDoesNotExist()
    }

    /** 整页：标题、各组标题、联想方式的分段按钮和说明都走资源。 */
    @Test fun predictionPageShowsEnglishResources() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        SettingsPreferences.setSmartPredictionEnabled(app, true)
        SettingsPreferences.setIncognito(app, false)
        rule.setContent {
            XimeTheme {
                Box(Modifier.width(420.dp).fillMaxHeight()) {
                    SmartPredictionSettingsContent(onBack = {})
                }
            }
        }
        rule.onNodeWithText("Smart prediction").assertIsDisplayed()
        rule.onNodeWithText("Features").assertIsDisplayed()
        rule.onNodeWithText("Chinese next-word suggestions").assertIsDisplayed()
        val list = rule.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("Prediction behavior"))
        rule.onNodeWithText("Space commits prediction").assertIsDisplayed()
        rule.onNodeWithText("Prediction mode").assertIsDisplayed()
        rule.onNodeWithText("Single prediction").assertIsDisplayed()
        list.performScrollToNode(hasText("Incognito mode"))
        rule.onNodeWithText("Incognito mode").assertIsDisplayed()
        rule.onNodeWithText("Learned-word mark").assertIsDisplayed()
        list.performScrollToNode(hasText("Export file"))
        rule.onNodeWithText("Export file").assertIsDisplayed()
        rule.onNodeWithText("智能联想").assertDoesNotExist()
        rule.onNodeWithText("无痕").assertDoesNotExist()
        rule.onNodeWithText("联想方式").assertDoesNotExist()
        rule.onNodeWithText("用户学习数据").assertDoesNotExist()
    }

    /** 学习标记三档（笔 / 点 / 关）和导入对话框同样来自资源。 */    @Test fun predictionChoicesShowEnglishResources() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Pen", res.getString(R.string.settings_smart_prediction_mark_pen))
        assertEquals("Dot", res.getString(R.string.settings_smart_prediction_mark_dot))
        assertEquals("Off", res.getString(R.string.settings_smart_prediction_mark_off))
        assertEquals("Import learning file or text",
            res.getString(R.string.settings_smart_prediction_import_dialog_title))
        assertEquals("Add", res.getString(R.string.settings_smart_prediction_import_merge_action))
        assertEquals("Learned 12 pairings from the text (text files are added only, never replaced)",
            res.getString(R.string.settings_smart_prediction_status_learned_from_text_keep, 12))
        assertEquals("Learning file is larger than 32 MB",
            res.getString(R.string.settings_smart_prediction_error_too_large, 32))
        assertEquals("Contacts permission is needed; allow it in system settings",
            res.getString(R.string.settings_smart_contacts_permission_denied))
        val all = listOf(
            R.string.settings_smart_prediction_switches_section,
            R.string.settings_smart_prediction_behavior_section,
            R.string.settings_smart_prediction_space_commit_title,
            R.string.settings_smart_prediction_mode_title,
            R.string.settings_smart_prediction_mode_chain,
            R.string.settings_smart_prediction_mode_single,
            R.string.settings_smart_prediction_mode_chain_summary,
            R.string.settings_smart_prediction_mode_single_summary,
            R.string.settings_smart_prediction_delete_note,
            R.string.settings_smart_prediction_delete_jump,
            R.string.settings_smart_prediction_incognito_section,
            R.string.settings_smart_prediction_incognito_title,
            R.string.settings_smart_prediction_unlearn_title,
            R.string.settings_smart_prediction_lock_order_title,
            R.string.settings_smart_prediction_locked_by_incognito,
            R.string.settings_smart_prediction_learned_mark_title,
            R.string.settings_smart_prediction_learned_mark_summary,
            R.string.settings_smart_prediction_data_section,
            R.string.settings_smart_prediction_data_note,
            R.string.settings_smart_prediction_import_dialog_body,
            R.string.settings_smart_prediction_status_working,
            R.string.settings_smart_prediction_status_failed,
            R.string.settings_smart_prediction_status_exported,
            R.string.settings_smart_prediction_status_merged,
            R.string.settings_smart_prediction_status_replaced,
            R.string.settings_smart_prediction_status_refreshed,
            R.string.settings_smart_prediction_status_learned_from_text,
            R.string.settings_smart_prediction_error_write,
            R.string.settings_smart_prediction_error_read,
            R.string.settings_smart_prediction_error_not_learning,
            R.string.settings_smart_prediction_error_no_text,
            R.string.settings_smart_prediction_load_failed,
        ).map { res.getString(it, 3) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /**
     * 语音转文本页：顶栏、各组标题和开关标题都来自资源。
     * 整页要起插件管理器（[OnlineSpeechApiSection] 读已装的语音插件），Robolectric 里不渲染整页，这里直接断言资源。
     */
    @Test fun speechPageShowsEnglishResources() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Voice to text", res.getString(R.string.item_speech_title))
        assertEquals("Voice input", res.getString(R.string.settings_smart_speech_input_section))
        assertEquals("Mute other audio", res.getString(R.string.settings_smart_speech_other_audio_title))
        assertEquals("Continuous voice", res.getString(R.string.settings_smart_speech_pill_resume_title))
        assertEquals("Bluetooth headset mic", res.getString(R.string.settings_smart_speech_bluetooth_title))
        assertEquals("Remote typing", res.getString(R.string.settings_smart_speech_remote_title))
        assertEquals("Not sure what to choose", res.getString(R.string.settings_smart_speech_choice_section))
        assertEquals("Recommended setup for this device", res.getString(R.string.item_setup_guide_title))
        assertEquals("Voice punctuation", res.getString(R.string.settings_smart_speech_punctuation_section))
        assertEquals("Numbers", res.getString(R.string.settings_smart_speech_numbers_section))
        assertEquals("Correction", res.getString(R.string.settings_smart_speech_correction_section))
        assertEquals("Online text correction", res.getString(R.string.settings_smart_speech_correction_online_section))
        assertEquals("Online correction after recognition", res.getString(R.string.settings_smart_speech_correction_toggle_title))
        assertEquals("Correction wait limit", res.getString(R.string.settings_smart_speech_correction_timeout_title))
        assertEquals("Online voice", res.getString(R.string.settings_smart_speech_online_section))
        assertEquals("Prefer online voice", res.getString(R.string.settings_smart_speech_online_prefer_title))
        assertEquals("Back", res.getString(R.string.common_content_desc_back))
    }

    /** 手写页：「手写模型」「改进手写」两组和两个入口都走资源。 */
    @Test fun handwritingSettingsShowEnglishResources() {
        rule.setContent {
            XimeTheme {
                HandwritingSettingsContent(onBack = {}, devTools = true)
            }
        }
        rule.onAllNodesWithText("Handwriting").onFirst().assertIsDisplayed()
        rule.onNodeWithText("Handwriting models").assertIsDisplayed()
        rule.onNodeWithText("Installed handwriting models").assertIsDisplayed()
        rule.onNodeWithText("Switch or delete handwriting models").assertIsDisplayed()
        rule.onNodeWithText("Improve handwriting").assertIsDisplayed()
        rule.onNodeWithText("Handwriting training").assertIsDisplayed()
        rule.onNodeWithText("已安装的手写模型").assertDoesNotExist()
        rule.onNodeWithText("手写训练").assertDoesNotExist()
    }

    /**
     * 训练页要起手写引擎和几百道题，Robolectric 里不渲染整页；这里直接断言资源，
     * 外加题库名、「写什么」和题型的枚举映射。
     */
    @Test fun handwritingTrainingStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Handwriting training", res.getString(R.string.settings_smart_handwriting_training_title))
        assertEquals("Contribute handwriting samples", res.getString(R.string.settings_smart_handwriting_contribute_title))
        assertEquals("Question 3", res.getString(R.string.settings_smart_handwriting_progress_question, 3))
        assertEquals("120/480 · Saved 5",
            res.getString(R.string.settings_smart_handwriting_progress_line, 120, 480, 5))
        assertEquals("Written 2 times",
            res.getQuantityString(R.plurals.settings_smart_handwriting_written_times, 2, 2))
        assertEquals("Misread 3 times; last time as “好”",
            res.getQuantityString(R.plurals.settings_smart_handwriting_missed_hint, 3, 3, "好"))
        assertEquals("Uploaded 2 samples",
            res.getQuantityString(R.plurals.settings_smart_handwriting_uploaded, 2, 2))
        assertEquals("Upload failed (HTTP 503). Use Share to send the file instead.",
            res.getString(R.string.settings_smart_handwriting_upload_failed_http, 503))
        assertEquals("How the samples are used",
            res.getString(R.string.settings_smart_handwriting_license_dialog_title))
        assertEquals(R.string.settings_smart_handwriting_bank_chinese, TrainingBank.Chinese.labelRes())
        assertEquals(R.string.settings_smart_handwriting_bank_missed, TrainingBank.Missed.labelRes())
        assertEquals(R.string.settings_smart_handwriting_contribute_title, TrainingBank.Contribute.labelRes())
        assertEquals(R.string.settings_smart_handwriting_choice_common, ContributePromptDeck.Choice.Common.labelRes())
        assertEquals(R.string.settings_smart_handwriting_choice_own, ContributePromptDeck.Choice.Own.labelRes())
        assertEquals(0, ContributePromptDeck.Choice.Common.noteRes())
        val all = listOf(
            R.string.settings_smart_handwriting_training_summary,
            R.string.settings_smart_handwriting_contribute_summary,
            R.string.settings_smart_handwriting_bank_empty_note,
            R.string.settings_smart_handwriting_missed_empty,
            R.string.settings_smart_handwriting_contribute_how_to,
            R.string.settings_smart_handwriting_pen_hint,
            R.string.settings_smart_handwriting_pen_only_hint,
            R.string.settings_smart_handwriting_clear_dialog_body,
            R.string.settings_smart_handwriting_check_wrong,
            R.string.settings_smart_handwriting_consent_text,
            R.string.settings_smart_handwriting_license_text,
            R.string.settings_smart_handwriting_save_failed,
            R.string.settings_smart_handwriting_upload_sleeping,
            R.string.settings_smart_handwriting_bank_import_none,
            R.string.settings_smart_handwriting_backup_import_none,
            R.string.settings_smart_handwriting_formula_model_needed,
            R.string.settings_smart_handwriting_round_done_contribute,
            R.string.settings_smart_handwriting_choice_random_note,
            R.string.settings_smart_handwriting_choice_paragraph_note,
        ).map { res.getString(it, 3) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /** 语音页的接口状态、等待上限和下拉选项按资源拼，参数照旧。 */
    @Test fun speechResourcesAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Voice input", res.getString(R.string.settings_smart_speech_input_section))
        assertEquals("Works (tested 12-14 10:20)",
            res.getString(R.string.settings_smart_speech_api_status_available, "12-14 10:20"))
        assertEquals("Test failed: HTTP 500 (tested 12-14 10:20)",
            res.getString(R.string.settings_smart_speech_api_status_unavailable, "HTTP 500", "12-14 10:20"))
        assertEquals("Wrong key or no permission", res.getString(R.string.settings_smart_speech_api_reason_auth))
        assertEquals("Unknown reason", res.getString(R.string.settings_smart_speech_api_reason_unknown))
        assertEquals("Recording stopped", res.getString(R.string.settings_smart_speech_problem_recording_stopped))
        assertEquals("Chinese speech model isn't downloaded yet. Download it to start dictation. Open settings",
            res.getString(R.string.settings_smart_speech_problem_model_missing, "Chinese"))
        assertEquals("Wrong endpoint URL or model name", res.getString(R.string.settings_smart_speech_api_reason_not_found))
        assertEquals("Status: Not tested",
            res.getString(R.string.settings_smart_speech_api_status_line, res.getString(R.string.settings_smart_speech_api_status_untested)))
        assertEquals("600 ms", res.getString(R.string.settings_smart_speech_correction_timeout_ms, 600))
        assertEquals("1 s", res.getString(R.string.settings_smart_speech_correction_timeout_1s))
        assertEquals("Sends the transcript on release to an online model that fixes homophones (provider: OpenAI)",
            res.getString(R.string.settings_smart_speech_correction_toggle_summary, "OpenAI"))
        val all = listOf(
            R.string.settings_smart_speech_other_audio_title,
            R.string.settings_smart_speech_other_audio_summary,
            R.string.settings_smart_speech_other_audio_note,
            R.string.settings_smart_speech_pill_resume_title,
            R.string.settings_smart_speech_bluetooth_summary,
            R.string.settings_smart_speech_remote_need_computer,
            R.string.settings_smart_speech_remote_ready,
            R.string.settings_smart_speech_setup_summary,
            R.string.settings_smart_speech_tuning_title,
            R.string.settings_smart_speech_tuning_summary,
            R.string.settings_smart_speech_correction_locked_online,
            R.string.settings_smart_speech_correction_locked_key,
            R.string.settings_smart_speech_correction_timeout_detail,
            R.string.settings_smart_speech_correction_privacy,
            R.string.settings_smart_speech_api_status_unsupported,
            R.string.settings_smart_speech_api_status_https,
            R.string.settings_smart_speech_api_status_missing_key,
            R.string.settings_smart_speech_api_status_missing_model,
            R.string.settings_smart_speech_api_note,
            R.string.settings_smart_speech_api_note_volcengine,
            R.string.settings_smart_speech_plugin_configure,
            R.string.settings_smart_speech_online_prefer_summary,
            R.string.settings_smart_speech_problem_load_failed,
            R.string.settings_smart_speech_problem_service_unavailable,
            R.string.settings_smart_speech_problem_runtime_missing,
            R.string.settings_smart_speech_problem_engine_busy,
            R.string.settings_smart_speech_problem_online_failed,
            R.string.settings_smart_speech_notice_online_fallback,
            R.string.settings_smart_speech_notice_online_partial,
            R.string.settings_smart_speech_provider_local,
            R.string.settings_smart_speech_provider_unconfigured,
        ).map { res.getString(it, "x") }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /** 词库导入/下载失败的提示：数据层只给原因，英文界面按原因取英文文案，不冒中文。 */
    @Test fun dictionaryFailureReasonsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Download failed; check the network and try again",
            res.getString(R.string.settings_smart_cell_error_download))
        assertEquals("Built-in dictionaries can't be deleted, only turned off",
            res.getString(R.string.settings_smart_cell_error_builtin_protected))
        val all = CellDictionaryFailure.Reason.entries.map { res.getString(cellDictionaryErrorRes(it)) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }

    /** 滑行输入页最底下的入口：标题和说明来自资源。 */
    @Test fun glidePracticeItemShowsEnglishResources() {
        rule.setContent {
            XimeTheme {
                Box(Modifier.width(420.dp).fillMaxHeight()) { GlidePracticeItem {} }
            }
        }
        rule.onNodeWithText("Contribute glide traces").assertIsDisplayed()
        rule.onNodeWithText("Glide the prompts on the keyboard; uploading to the author is voluntary.")
            .assertIsDisplayed()
        rule.onNodeWithText("贡献滑行轨迹").assertDoesNotExist()
    }

    /**
     * 贡献滑行轨迹页要起键盘偏好和输入法环境，Robolectric 里不渲染整页；
     * 这里直接断言三种键盘、两种滑什么和自动贡献说明的资源与映射。
     */
    @Test fun glideContributeStringsAreEnglish() {
        val res = ApplicationProvider.getApplicationContext<Context>().resources
        assertEquals("Contribute glide traces", res.getString(R.string.settings_smart_glide_contribute_title))
        assertEquals("English 26-key", res.getString(GlideContributeMode.English.titleRes()))
        assertEquals("Chinese 26-key", res.getString(GlideContributeMode.Chinese.titleRes()))
        assertEquals("9-key", res.getString(GlideContributeMode.Nine.titleRes()))
        assertEquals(R.string.settings_layout_glide_en_title, GlideContributeMode.English.switchTitleRes())
        assertEquals(R.string.settings_layout_glide_t9_title, GlideContributeMode.Nine.switchTitleRes())
        assertEquals(R.string.settings_smart_glide_tip_nine, GlideContributeMode.Nine.keyboardHintRes())
        assertEquals(R.string.settings_smart_glide_choice_random, GlideChoice.Random.labelRes())
        assertEquals(R.string.settings_smart_glide_choice_own_note, GlideChoice.Own.noteRes())
        assertEquals(R.string.settings_layout_cat_qwerty_title, glideLayoutTitleRes("qwerty"))
        assertEquals(R.string.settings_smart_glide_mode_nine_title, glideLayoutTitleRes("t9"))
        assertEquals("Contribute automatically", res.getString(R.string.settings_smart_glide_auto_title))
        assertEquals("Uploads prompts, layout and traces to improve glide recognition; pending ones are dropped when off",
            res.getString(R.string.settings_smart_glide_auto_summary))
        assertEquals("Question 3 · 9 glided", res.getString(R.string.settings_smart_glide_progress, 3, 9))
        assertEquals("Glide hello", res.getString(R.string.settings_smart_glide_prompt, "hello"))
        assertEquals("Glide hello (你好)", res.getString(R.string.settings_smart_glide_prompt_labeled, "hello", "你好"))
        assertEquals("You're on 9-key; this page needs English 26-key.",
            res.getString(R.string.settings_smart_glide_wrong_layout, "9-key", "English 26-key"))
        assertEquals("Not counted: glide from h to o.",
            res.getString(R.string.settings_smart_glide_missed, "h", "o"))
        assertEquals("2 words not found; type Pinyin or English instead",
            res.getQuantityString(R.plurals.settings_smart_glide_own_unknown, 2, 2))
        assertEquals("2 words are too long and were skipped",
            res.getQuantityString(R.plurals.settings_smart_glide_own_too_long, 2, 2))
        assertEquals("4 uploaded, 1 pending", res.getString(R.string.settings_smart_glide_status, 4, 1))
        val all = listOf(
            R.string.settings_smart_glide_contribute_summary,
            R.string.settings_smart_glide_mode_off_hint,
            R.string.settings_smart_glide_mode_on_required_summary,
            R.string.settings_smart_glide_exit_content_desc,
            R.string.settings_smart_glide_switch_keyboard_content_desc,
            R.string.settings_smart_glide_consent_text,
            R.string.settings_smart_glide_choice_label,
            R.string.settings_smart_glide_choice_content_desc,
            R.string.settings_smart_glide_choice_random,
            R.string.settings_smart_glide_choice_own,
            R.string.settings_smart_glide_choice_random_note,
            R.string.settings_smart_glide_choice_new_batch_action,
            R.string.settings_smart_glide_own_hint_english,
            R.string.settings_smart_glide_own_hint,
            R.string.settings_smart_glide_start_action,
            R.string.settings_smart_glide_own_empty,
            R.string.settings_smart_glide_loading,
            R.string.settings_smart_glide_field_hint,
            R.string.settings_smart_glide_tip_english,
            R.string.settings_smart_glide_tip_chinese,
            R.string.settings_smart_glide_pending_full,
            R.string.settings_smart_glide_upload_failed,
            R.string.settings_smart_glide_upload_unconfirmed,
            R.string.settings_smart_glide_retry_action,
        ).map { res.getString(it, 3) }
        assertFalse(all.joinToString("\n"), all.any { text -> text.any { it in '\u4e00'..'\u9fff' } })
    }
}
