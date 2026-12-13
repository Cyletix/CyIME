package com.kingzcheung.xime.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.twotone.AlternateEmail
import androidx.compose.material.icons.twotone.EmojiEmotions
import androidx.compose.material.icons.twotone.FontDownload
import androidx.compose.material.icons.twotone.Functions
import androidx.compose.material.icons.twotone.Link
import androidx.compose.material.icons.twotone.Schedule
import androidx.compose.material.icons.twotone.Science
import androidx.compose.material.icons.twotone.SpaceBar
import androidx.compose.material.icons.twotone.Spellcheck
import androidx.compose.material.icons.twotone.Translate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.runtime.Composable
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
import com.kingzcheung.xime.settings.SettingsPreferences

/*
 * 语言与方案 › 中文输入 / 英文输入（11-02 整理设置）：原来都排在「语言与方案」一页里，约 30 行，模糊音 13 行夹在中间；
 * 现在各占一页，语言与方案只留两行入口。各组、各开关原样搬来，名字、说明、存的值和行为都不变。
 */

/** 中文输入：中文输出、拼音纠错、模糊音。 */
@Composable
fun ChineseInputSettingsContent(onBack: () -> Unit) {
    val list = rememberLazyListState()
    KeyboardSettingsScaffold(stringResource(R.string.settings_language_chinese_input_title), onBack, preview = true, modifier = Modifier.testTag("chinese-input-settings")) { modifier ->
        SettingsSearchAutoScroll(list)
        LazyColumn(modifier = modifier.settingsGutterScroll(list).testTag("chinese-input-settings-list")
            .padding(horizontal = 16.dp, vertical = 8.dp),
            state = list, verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = keyboardPreviewContentPadding()) {
            item(key = "chinese-output") { ChineseOutputSection() }
            item(key = "neighbor-correction") { NeighborCorrectionSection() }
            item(key = "fuzzy-pinyin") { FuzzyPinyinSection() }
        }
    }
}

/** 英文输入：网址邮箱切英文、自动加空格、邮箱后缀。 */
@Composable
fun EnglishInputSettingsContent(onBack: () -> Unit) {
    val list = rememberLazyListState()
    KeyboardSettingsScaffold(stringResource(R.string.settings_language_english_input_title), onBack, preview = true, modifier = Modifier.testTag("english-input-settings")) { modifier ->
        SettingsSearchAutoScroll(list)
        LazyColumn(modifier = modifier.settingsGutterScroll(list).testTag("english-input-settings-list")
            .padding(horizontal = 16.dp, vertical = 8.dp),
            state = list, verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = keyboardPreviewContentPadding()) {
            item(key = "english-input") { EnglishInputSection() }
        }
    }
}

@Composable
private fun ChineseOutputSection() {
    val context = LocalContext.current
    val input = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
    val hasCylm = remember(context) {
        val dir = com.kingzcheung.xime.settings.SchemaManager.getRimeDir(context)
        dir.resolve("cylm_model.lm").isFile && dir.resolve("cylm_lexicon.cylx").isFile
    }
    SettingsSection(
        titleRes = R.string.settings_language_zh_output_section,
        searchKey = SettingsAnchors.LanguageZhOutputSection,
    ) {
        if (hasCylm) {
            SettingsToggleItem(Icons.TwoTone.Translate, R.string.settings_language_cylm_long_title,
                R.string.settings_language_cylm_long_summary, SettingsAnchors.LanguageCylmLong,
                checked = input.cylmLongAlternative, onCheckedChange = { input.copy(cylmLongAlternative = it).save(context) })
            HorizontalDivider()
        }
        SettingsToggleItem(Icons.TwoTone.Translate, R.string.settings_guide_plan_extra_trad_title,
            R.string.settings_language_traditional_summary, SettingsAnchors.LanguageTraditionalOutput,
            checked = input.traditionalOutput, onCheckedChange = { input.copy(traditionalOutput = it).save(context) },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.TRADITIONAL)
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.FontDownload, R.string.settings_guide_plan_extra_rare_title,
            R.string.settings_language_rare_summary, SettingsAnchors.LanguageRareCharacters,
            checked = input.rareCharacters, onCheckedChange = { input.copy(rareCharacters = it).save(context) },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.RARE_CHARACTERS)
        CandidateExtraLegend(
            "rare-characters-legend",
            stringResource(R.string.settings_language_legend_rare_code),
            listOf(
                stringResource(R.string.settings_language_legend_rare_w1),
                stringResource(R.string.settings_language_legend_rare_w2),
                stringResource(R.string.settings_language_legend_rare_w3),
            ),
            stringResource(R.string.settings_language_legend_rare_extra),
            input.rareCharacters,
            skipped = true,
        )
        HorizontalDivider()
        // 11-20 从生僻字分出来（他：是日语的字就叫日语的字，是什么就叫什么），各自默认关，候选后面注「日」「韩」「粤」。
        SettingsToggleItem(Icons.TwoTone.FontDownload, R.string.settings_language_ja_kanji_title,
            R.string.settings_language_ja_kanji_summary, SettingsAnchors.LanguageJapaneseKanji,
            checked = input.japaneseKanji, onCheckedChange = { input.copy(japaneseKanji = it).save(context) },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.JAPANESE_KANJI)
        CandidateExtraLegend(
            "japanese-kanji-legend",
            stringResource(R.string.settings_language_legend_ja_code),
            listOf(
                stringResource(R.string.settings_language_legend_ja_w1),
                stringResource(R.string.settings_language_legend_ja_w2),
                stringResource(R.string.settings_language_legend_ja_w3),
            ),
            stringResource(R.string.settings_language_legend_ja_extra),
            input.japaneseKanji,
            skipped = true,
        )
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.FontDownload, R.string.settings_language_ko_hanja_title,
            R.string.settings_language_ko_hanja_summary, SettingsAnchors.LanguageKoreanHanja,
            checked = input.koreanHanja, onCheckedChange = { input.copy(koreanHanja = it).save(context) },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.KOREAN_HANJA)
        CandidateExtraLegend(
            "korean-hanja-legend",
            stringResource(R.string.settings_language_legend_ko_code),
            listOf(
                stringResource(R.string.settings_language_legend_ko_w1),
                stringResource(R.string.settings_language_legend_ko_w2),
                stringResource(R.string.settings_language_legend_ko_w3),
            ),
            stringResource(R.string.settings_language_legend_ko_extra),
            input.koreanHanja,
            skipped = true,
        )
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.FontDownload, R.string.settings_language_yue_chars_title,
            R.string.settings_language_yue_chars_summary, SettingsAnchors.LanguageCantoneseChars,
            checked = input.cantoneseCharacters, onCheckedChange = { input.copy(cantoneseCharacters = it).save(context) },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.CANTONESE_CHARACTERS)
        CandidateExtraLegend(
            "cantonese-characters-legend",
            stringResource(R.string.settings_language_legend_yue_code),
            listOf(
                stringResource(R.string.settings_language_legend_yue_w1),
                stringResource(R.string.settings_language_legend_yue_w2),
                stringResource(R.string.settings_language_legend_yue_w3),
            ),
            stringResource(R.string.settings_language_legend_yue_extra),
            input.cantoneseCharacters,
            skipped = true,
        )
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.Schedule, R.string.settings_language_datetime_title,
            R.string.settings_language_datetime_summary, SettingsAnchors.LanguageDatetime,
            checked = input.datetimeCandidates, onCheckedChange = { input.copy(datetimeCandidates = it).save(context) },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.DATETIME)
        val now = remember { java.text.SimpleDateFormat("HH:mm", java.util.Locale.ROOT).format(java.util.Date()) }
        CandidateExtraLegend(
            "datetime-candidates-legend",
            stringResource(R.string.settings_language_legend_time_code),
            listOf(stringResource(R.string.settings_language_legend_time_word)),
            now,
            input.datetimeCandidates,
        )
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.EmojiEmotions, R.string.settings_guide_plan_extra_emoji_title,
            R.string.settings_language_emoji_summary, SettingsAnchors.LanguageCandidateEmoji,
            checked = input.candidateEmoji, onCheckedChange = { input.copy(candidateEmoji = it).save(context) },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.EMOJI)
        CandidateExtraLegend(
            "candidate-emoji-legend",
            stringResource(R.string.settings_language_legend_emoji_code),
            listOf(
                stringResource(R.string.settings_language_legend_emoji_w1),
                stringResource(R.string.settings_language_legend_emoji_w2),
            ),
            "😄",
            input.candidateEmoji,
        )
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.Functions, R.string.settings_language_symbol_names_title,
            R.string.settings_language_symbol_names_summary, SettingsAnchors.LanguageSymbolNames,
            checked = input.symbolNames, onCheckedChange = { input.copy(symbolNames = it).save(context) },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.SYMBOL_NAMES)
        CandidateExtraLegend(
            "symbol-names-legend",
            stringResource(R.string.settings_language_legend_symbol_code),
            listOf(stringResource(R.string.settings_language_legend_symbol_word)),
            "℃",
            input.symbolNames,
        )
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.Science, R.string.settings_language_chemical_title,
            R.string.settings_language_chemical_summary, SettingsAnchors.LanguageChemicalFormulas,
            checked = input.chemicalFormulas, onCheckedChange = { input.copy(chemicalFormulas = it).save(context) },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.CHEMICAL_FORMULAS)
        CandidateExtraLegend(
            "chemical-formulas-legend",
            stringResource(R.string.settings_language_legend_chem_code),
            listOf(stringResource(R.string.settings_language_legend_chem_word)),
            "FeSO₄",
            input.chemicalFormulas,
        )
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.Functions, R.string.settings_language_greek_title,
            R.string.settings_language_greek_summary, SettingsAnchors.LanguageGreekLetters,
            checked = input.greekLetters, onCheckedChange = { input.copy(greekLetters = it).save(context) },
            costItem = com.kingzcheung.xime.settings.PerformanceCosts.Item.GREEK_LETTERS)
        CandidateExtraLegend(
            "greek-letters-legend",
            stringResource(R.string.settings_language_legend_greek_code),
            listOf(
                stringResource(R.string.settings_language_legend_greek_w1),
                stringResource(R.string.settings_language_legend_greek_w2),
            ),
            "π",
            input.greekLetters,
        )
    }
}

/** 「英文输入」和「智能联想」共用两项设置，打字补全与空格后联想互不依赖。 */
@Composable
internal fun EnglishSuggestionToggles() {
    val context = LocalContext.current
    var completion by remember { mutableStateOf(SettingsPreferences.isDirectWordCompletionEnabled(context)) }
    SettingsToggleItem(Icons.TwoTone.Translate, R.string.settings_language_en_completion_title,
        R.string.settings_language_en_completion_summary, SettingsAnchors.LanguageEnCompletion,
        checked = completion, onCheckedChange = {
            completion = it
            SettingsPreferences.setDirectWordCompletionEnabled(context, it)
        })
    HorizontalDivider()
    EnglishNextWordToggle()
}

/** #101 英文下一词（默认关）；输入法每次按空格时读这个开关，改了马上生效。 */
@Composable
private fun EnglishNextWordToggle() {
    val context = LocalContext.current
    val prefs = remember { com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context) }
    var on by remember { mutableStateOf(prefs.getBoolean(com.kingzcheung.xime.service.EnglishNextWords.PREF_KEY, false)) }
    SettingsToggleItem(Icons.TwoTone.Translate, R.string.settings_language_en_next_word_title,
        R.string.settings_language_en_next_word_summary, SettingsAnchors.LanguageEnNextWord,
        checked = on, onCheckedChange = {
            on = it
            prefs.edit().putBoolean(com.kingzcheung.xime.service.EnglishNextWords.PREF_KEY, it).apply()
        })
}

/** #404 打开键盘时退出英文（默认关）；输入法每次进输入框时读这个开关。 */
@Composable
private fun LeaveEnglishOnOpenToggle() {
    val context = LocalContext.current
    val prefs = remember { com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(context) }
    var on by remember { mutableStateOf(prefs.getBoolean(com.kingzcheung.xime.settings.LeaveEnglishOnOpen.PREF_KEY, false)) }
    SettingsToggleItem(Icons.TwoTone.Translate, R.string.settings_language_en_leave_on_open_title,
        R.string.settings_language_en_leave_on_open_summary, SettingsAnchors.LanguageEnLeaveOnOpen,
        checked = on, onCheckedChange = {
            on = it
            prefs.edit().putBoolean(com.kingzcheung.xime.settings.LeaveEnglishOnOpen.PREF_KEY, it).apply()
        })
}

@Composable
private fun EnglishInputSection() {
    val context = LocalContext.current
    val input = com.kingzcheung.xime.ui.keyboard.rememberKeyboardInputPreferences()
    SettingsSection(
        titleRes = R.string.settings_language_english_input_title,
        searchKey = SettingsAnchors.LanguageEnInputSection,
    ) {
        SettingsToggleItem(Icons.TwoTone.Link, R.string.settings_language_en_address_title,
            R.string.settings_language_en_address_summary, SettingsAnchors.LanguageEnAddress,
            checked = input.addressFieldsEnglish, onCheckedChange = { input.copy(addressFieldsEnglish = it).save(context) })
        HorizontalDivider()
        LeaveEnglishOnOpenToggle()
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.SpaceBar, R.string.settings_language_en_auto_space_title,
            R.string.settings_language_en_auto_space_summary, SettingsAnchors.LanguageEnAutoSpace,
            checked = input.englishAutoSpace, onCheckedChange = { input.copy(englishAutoSpace = it).save(context) })
        AutoSpaceLegend(
            "english-auto-space-legend",
            stringResource(R.string.settings_language_en_auto_space_legend_label),
            "hello world",
            "|",
            input.englishAutoSpace,
        )
        HorizontalDivider()
        EnglishSuggestionToggles()
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.SpaceBar, R.string.settings_language_en_punct_space_title,
            R.string.settings_language_en_punct_space_summary, SettingsAnchors.LanguageEnPunctSpace,
            checked = input.englishPunctuationSpace, onCheckedChange = { input.copy(englishPunctuationSpace = it).save(context) })
        AutoSpaceLegend(
            "english-punctuation-space-legend",
            stringResource(R.string.settings_language_en_punct_space_legend_label),
            "Hello,",
            "|",
            input.englishPunctuationSpace,
        )
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.Spellcheck, R.string.settings_language_en_typo_title,
            R.string.settings_language_en_typo_summary, SettingsAnchors.LanguageEnTypo,
            checked = input.englishTypoCorrection, onCheckedChange = { input.copy(englishTypoCorrection = it).save(context) })
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.FontDownload, R.string.settings_language_en_cap_i_title,
            R.string.settings_language_en_cap_i_summary, SettingsAnchors.LanguageEnCapI,
            checked = input.englishCapitalI, onCheckedChange = { input.copy(englishCapitalI = it).save(context) })
        HorizontalDivider()
        SettingsToggleItem(Icons.TwoTone.AlternateEmail, R.string.settings_language_en_email_title,
            R.string.settings_language_en_email_summary, SettingsAnchors.LanguageEnEmail,
            checked = input.emailSuffixes, onCheckedChange = { input.copy(emailSuffixes = it).save(context) })
        EmailSuffixLegend(input.emailSuffixes)
    }
}
