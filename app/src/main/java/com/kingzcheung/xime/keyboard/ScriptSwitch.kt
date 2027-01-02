package com.kingzcheung.xime.keyboard

import com.kingzcheung.xime.service.InputUIState
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.settings.InputScheme
import com.kingzcheung.xime.settings.SchemaInfo
import com.kingzcheung.xime.viewmodel.KeyboardUiState
import com.kingzcheung.xime.viewmodel.SchemaSwitchUiState

/**
 * 方案自己写的简繁开关里，哪一项是简体、哪几项是繁体（序号对应 states）。
 * 导入的方案两种写法都有：单个开关（朙月拼音 `simplification: [漢字, 汉字]`、五笔 `zh_trad: [简体, 繁体]`），
 * 和多选一（粤拼一类：傳統漢字、香港、臺灣、大陸簡化）。
 */
internal data class ScriptSides(val simplified: Int, val traditional: List<Int>)

private enum class Script { SIMPLIFIED, TRADITIONAL }

/** 「简码、简拼」说的不是字形。 */
private val SIMPLIFIED_LABEL = Regex("[简簡](?![码碼拼洁潔单單易明])")
private val TRADITIONAL_MARKS = listOf("繁", "傳統", "传统", "正體", "正体", "漢", "臺", "台", "香港")

/**
 * 先看显示的文字：两边的字都有（「简入繁出」）时说不准，当没认出来；「大陸簡化漢字」里的「漢」不算繁体，
 * 「传统汉字」里的「汉」不算简体。
 */
private fun scriptOfLabel(label: String): Script? = when {
    SIMPLIFIED_LABEL.containsMatchIn(label) -> if ("繁" in label) null else Script.SIMPLIFIED
    TRADITIONAL_MARKS.any { it in label } -> Script.TRADITIONAL
    "汉" in label -> Script.SIMPLIFIED
    else -> null
}

private val SIMPLIFIED_OPTION = Regex("simp(?!le)|hans|[a-z]2s")
private val TRADITIONAL_OPTION = Regex("trad|hant|s2t")

/** 选项名写明是简还是繁的；只写地区的（variants_hk、zh_tw）不算，单个开关时它的另一边未必是简体。 */
private fun scriptOfOption(option: String): Script? {
    val id = option.lowercase()
    return when {
        SIMPLIFIED_OPTION.containsMatchIn(id) -> Script.SIMPLIFIED
        TRADITIONAL_OPTION.containsMatchIn(id) -> Script.TRADITIONAL
        else -> null
    }
}

private val REGIONAL_OPTIONS = listOf("tw", "hk", "variants", "noop")

/** 不是简繁开关时返回 null。 */
internal fun scriptSides(sw: SchemaSwitchUiState): ScriptSides? {
    if (sw.options.isNotEmpty()) {
        val sides = sw.options.mapIndexed { i, option ->
            sw.states.getOrNull(i)?.let(::scriptOfLabel) ?: scriptOfOption(option)
                ?: Script.TRADITIONAL.takeIf { REGIONAL_OPTIONS.any { it in option.lowercase() } }
        }
        val simplified = sides.indexOf(Script.SIMPLIFIED)
        val traditional = sides.indices.filter { sides[it] == Script.TRADITIONAL }
        return if (simplified < 0 || traditional.isEmpty()) null else ScriptSides(simplified, traditional)
    }
    if (sw.states.size != 2) return null
    val (off, on) = sw.states.map(::scriptOfLabel)
    val named = scriptOfOption(sw.name)
    val onIs = when {
        off != null && on != null -> on.takeIf { it != off }
        named == null -> null
        on != null -> on
        off != null -> if (off == Script.SIMPLIFIED) Script.TRADITIONAL else Script.SIMPLIFIED
        else -> named
    } ?: return null
    return if (onIs == Script.TRADITIONAL) ScriptSides(0, listOf(1)) else ScriptSides(1, listOf(0))
}

/**
 * 「简繁」按钮该拨的、方案自己的开关；跟设置里「繁体输出」走的那几个（内置拼音、双拼的 traditionalization，
 * 仓颉的 simplification，注音的 zh_tw）不算，返回 null，按钮照旧改设置。刚换方案、开关还是上一个方案的也不算。
 */
internal fun ownScriptSwitch(switches: List<SchemaSwitchUiState>, scheme: InputScheme, schemaId: String): SchemaSwitchUiState? =
    switches.firstOrNull { sw ->
        if (sw.schemaId.isNotEmpty() && sw.schemaId != schemaId) return@firstOrNull false
        val drivenBySetting = when (scheme) {
            InputScheme.CANGJIE, InputScheme.ZHUYIN -> true
            InputScheme.PINYIN, InputScheme.DOUBLE_PINYIN -> sw.name == "traditionalization"
            else -> false
        }
        !drivenBySetting && scriptSides(sw) != null
    }

internal fun showsTraditional(sw: SchemaSwitchUiState): Boolean =
    scriptSides(sw)?.traditional?.contains(sw.currentIndex) == true

/** 现在出的是不是繁体：方案自己有简繁开关的看那个开关（粤拼、朙月拼音、简入繁出五笔），其余看设置「繁体输出」[setting]。 */
internal fun KeyboardUiState.outputsTraditional(setting: Boolean): Boolean =
    outputsTraditional(setting, currentSchemaId, schemas, schemaSwitches)

internal fun InputUIState.outputsTraditional(setting: Boolean): Boolean =
    outputsTraditional(setting, currentSchemaId, schemas, schemaSwitches)

private fun outputsTraditional(setting: Boolean, schemaId: String, schemas: List<SchemaInfo>,
    switches: List<SchemaSwitchUiState>): Boolean {
    // 英文状态下界面状态里的 inputProfile 是英文键盘；这里要的是中文那边的方案，注音等才不会被当成导入方案。
    val entry = schemas.firstOrNull { it.schemaId == schemaId }
    val scheme = InputProfiles.current(schemaId, asciiMode = false, entry?.language, entry?.scheme).scheme
    return ownScriptSwitch(switches, scheme, schemaId)?.let(::showsTraditional) ?: setting
}

/**
 * 点一下在简体和繁体之间来回，不把几种繁体挨个转一遍。多选一的开关点下去走到「现在的下一项」，
 * 所以把现在的位置写成目标的前一项。[backTo] 是上次用的那种繁体，没有就用方案的默认、再没有用第一种。
 */
internal fun towardOtherScript(sw: SchemaSwitchUiState, backTo: Int?): SchemaSwitchUiState {
    val sides = scriptSides(sw) ?: return sw
    if (sw.options.isEmpty()) return sw
    val target = if (sw.currentIndex in sides.traditional) sides.simplified
        else listOf(backTo, sw.reset).firstOrNull { it in sides.traditional } ?: sides.traditional.firstOrNull() ?: return sw
    return sw.copy(currentIndex = Math.floorMod(target - 1, sw.options.size))
}
