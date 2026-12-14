package com.kingzcheung.xime.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import android.content.Context
import com.kingzcheung.xime.R
import com.kingzcheung.xime.handwriting.training.ContributePromptDeck
import com.kingzcheung.xime.handwriting.training.TrainingBank
import com.kingzcheung.xime.handwriting.training.TrainingPromptType
import com.kingzcheung.xime.settings.InputLanguage

/**
 * 手写训练 / 贡献手写样本（Batch 6C1）里纯 Kotlin 数据的显示映射：题库名、题型名和「写什么」都是数据层的键，
 * 文字在界面层按资源取；题库 id 和中文名仍按原样存着。
 */
@StringRes
internal fun TrainingBank.labelRes(): Int = when (this) {
    TrainingBank.MathFormula -> R.string.settings_smart_handwriting_bank_formula
    TrainingBank.Japanese -> R.string.settings_smart_handwriting_bank_japanese
    TrainingBank.English -> R.string.settings_smart_handwriting_bank_english
    TrainingBank.Kana -> R.string.settings_smart_handwriting_bank_kana
    TrainingBank.Latin -> R.string.settings_smart_handwriting_bank_latin
    TrainingBank.Symbol -> R.string.settings_smart_handwriting_bank_symbol
    TrainingBank.Chinese -> R.string.settings_smart_handwriting_bank_chinese
    TrainingBank.Text -> R.string.settings_smart_handwriting_bank_text
    TrainingBank.Missed -> R.string.settings_smart_handwriting_bank_missed
    TrainingBank.ImportedFormula -> R.string.settings_smart_handwriting_bank_imported_formula
    TrainingBank.RandomFormula -> R.string.settings_smart_handwriting_bank_random_formula
    TrainingBank.Contribute -> R.string.settings_smart_handwriting_contribute_title
}

@StringRes
internal fun TrainingPromptType.labelRes(): Int = when (this) {
    TrainingPromptType.Kana -> R.string.settings_smart_handwriting_type_kana
    TrainingPromptType.Latin -> R.string.settings_smart_handwriting_type_latin
    TrainingPromptType.Symbol -> R.string.settings_smart_handwriting_type_symbol
    TrainingPromptType.Formula -> R.string.settings_smart_handwriting_type_formula
    TrainingPromptType.Japanese -> R.string.settings_smart_handwriting_type_japanese
    TrainingPromptType.English -> R.string.settings_smart_handwriting_type_english
    TrainingPromptType.Chinese -> R.string.settings_smart_handwriting_type_chinese
    TrainingPromptType.Custom -> R.string.settings_smart_handwriting_type_custom
}

@StringRes
internal fun ContributePromptDeck.Choice.labelRes(): Int = when (this) {
    ContributePromptDeck.Choice.Random -> R.string.settings_smart_handwriting_choice_random
    ContributePromptDeck.Choice.Common -> R.string.settings_smart_handwriting_choice_common
    ContributePromptDeck.Choice.Rare -> R.string.settings_smart_handwriting_choice_rare
    ContributePromptDeck.Choice.Words -> R.string.settings_smart_handwriting_choice_words
    ContributePromptDeck.Choice.Latin -> R.string.settings_smart_handwriting_choice_latin
    ContributePromptDeck.Choice.Kana -> R.string.settings_smart_handwriting_choice_kana
    ContributePromptDeck.Choice.Japanese -> R.string.settings_smart_handwriting_choice_japanese
    ContributePromptDeck.Choice.Symbol -> R.string.settings_smart_handwriting_choice_symbol
    ContributePromptDeck.Choice.Formula -> R.string.settings_smart_handwriting_choice_formula
    ContributePromptDeck.Choice.Paragraph -> R.string.settings_smart_handwriting_choice_paragraph
    ContributePromptDeck.Choice.Own -> R.string.settings_smart_handwriting_choice_own
}

/** 手写不可用时的说明（Batch 8C）：语言名走资源，键盘手写页与 Toast 共用。 */
internal fun handwritingUnavailableMessage(context: Context, language: InputLanguage): String =
    if (language == InputLanguage.UNSPECIFIED)
        context.getString(R.string.settings_smart_handwriting_unavailable_unspecified)
    else context.getString(R.string.settings_smart_handwriting_unavailable_language,
        context.getString(language.displayNameRes()))

@Composable
internal fun handwritingUnavailableMessage(language: InputLanguage): String =
    handwritingUnavailableMessage(LocalContext.current, language)

/** 日语等手写要靠公式模型算特征：缺模型时说去哪下载，不再拼「语言名 + 中文」。 */
@Composable
internal fun handwritingFormulaModelMessage(language: InputLanguage): String =
    stringResource(R.string.settings_smart_handwriting_unavailable_formula_language,
        stringResource(language.displayNameRes()))

/** 「写什么」下拉里那一行的小字；没有说明的返回 0。 */
@StringRes
internal fun ContributePromptDeck.Choice.noteRes(): Int = when (this) {
    ContributePromptDeck.Choice.Random -> R.string.settings_smart_handwriting_choice_random_note
    ContributePromptDeck.Choice.Latin -> R.string.settings_smart_handwriting_choice_latin_note
    ContributePromptDeck.Choice.Kana -> R.string.settings_smart_handwriting_choice_kana_note
    ContributePromptDeck.Choice.Japanese -> R.string.settings_smart_handwriting_choice_japanese_note
    ContributePromptDeck.Choice.Formula -> R.string.settings_smart_handwriting_choice_formula_note
    ContributePromptDeck.Choice.Paragraph -> R.string.settings_smart_handwriting_choice_paragraph_note
    ContributePromptDeck.Choice.Own -> R.string.settings_smart_handwriting_choice_own_note
    else -> 0
}
