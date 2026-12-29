package com.kingzcheung.xime.ui.keyboard

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import com.kingzcheung.xime.glide.GlidePhysicalKey
import com.kingzcheung.xime.keyboard.ALL_LETTERS
import com.kingzcheung.xime.keyboard.LetterKeyRect
import com.kingzcheung.xime.keyboard.SpellingKeyGeometry
import com.kingzcheung.xime.keyboard.encodeLetterNeighbors
import kotlin.math.abs

/**
 * Main-thread layout collector. Only immutable encoded maps cross into the input queue.
 *
 * [spreadMergedKeys]：自建布局里的合并键（a、s 合一个键）。以前只认一个字母的键，合并键不登记，凑不齐 26 个字母，
 * 邻键表交空的，「邻键纠错」开着也不纠（「按到旁边的键时也能出想打的词」做不到）。开了这个时合并键上的每个字母
 * 都记在这个键的位置：同一个键上的字母距离为 0，不互为邻键；按偏到旁边的键照常纠。只给邻键表用，滑行的键位（[snapshot]）不变。
 * 14 键按 [com.kingzcheung.xime.keyboard.FOURTEEN_KEY_NEIGHBORS] 量键位（12-14 起），不走这里。
 *
 * [taps]：拼音、双拼键盘上每个键（配置里的名字）点按送的字母，见 [letterTaps]。乱序十七只有 17 个字母键，键帽还写着
 * HP、Zh、MS：以前按键帽认字母、又非要凑齐 26 个，邻键表和落点都交空的，按偏、漏键、多键、打反一样都不纠（2026-12-28）。
 * [letters]：要量到哪些字母才算齐。
 */
class LetterGeometry(
    private val publish: (String) -> Unit,
    private val spelling: SpellingKeyGeometry? = null,
    private val spreadMergedKeys: Boolean = false,
    private val glideSemicolon: Boolean = false,
    private val taps: Map<String, Char>? = null,
    private val letters: Set<Char> = ALL_LETTERS,
) {
    private val keys = mutableMapOf<Char, LetterKeyRect>()
    private var semicolon: LetterKeyRect? = null
    private val spellingKeys = mutableMapOf<Char, LetterKeyRect>()
    private val mergedKeys = mutableMapOf<Char, LetterKeyRect>()
    /** 所有单个字母的键（含 ä ñ й），给不走引擎的纠错量距离用，见 [com.kingzcheung.xime.keyboard.LiveLetterKeys]。 */
    private val letterKeys = mutableMapOf<Char, LetterKeyRect>()
    /** 渲染出的物理打字键（单字母键、14/17/18 合并键、乱序十七、分体双 G、双拼分号键），专供布局自适应滑行使用，不污染点击邻键表。 */
    private val glidePhysical = LinkedHashMap<String, GlidePhysicalKey>()

    /** [group]：这个键上的字母（合并键是整组，如 "as"），没有时按 [text]。 */
    fun place(text: String, rect: Rect, group: String? = null) {
        val measured = LetterKeyRect(rect.left, rect.top, rect.width, rect.height)
        recordGlidePhysicalKey(text, measured, group)
        if (spelling != null) {
            val code = group?.let { spelling.codeOfGroup?.invoke(it) } ?: spelling.code(text) ?: return
            if (spellingKeys.put(code, measured) != measured) {
                spelling.touchKeys?.publish(spellingKeys)
                publish(spelling.encode(spellingKeys))
            }
            return
        }
        val tap = tapped(group)
        (tap ?: text.lowercase().singleOrNull()?.takeIf { it.isLetter() })?.let { letter ->
            if (letterKeys.put(letter, measured) != measured)
                com.kingzcheung.xime.keyboard.LiveLetterKeys.publish(letterKeys, letters)
        }
        // 微软双拼的 ing 键可能显示为全角「；」。按原键值登记，只参与滑行，不改邻键表。
        if (glideSemicolon && group == ";") {
            semicolon = measured
            return
        }
        val key = tap ?: text.lowercase().singleOrNull()?.takeIf { it in 'a'..'z' }
        if (key != null) {
            if (keys.put(key, measured) != measured) publishNeighbors()
            return
        }
        val letters = group?.lowercase()?.takeIf { spreadMergedKeys && it.length > 1 && it.all { c -> c in 'a'..'z' } } ?: return
        var changed = false
        for (letter in letters) if (mergedKeys.put(letter, measured) != measured) changed = true
        if (changed) publishNeighbors()
    }

    /** 这个键按下时落点记在哪个键码下：26 键是字母本身，14 键是整组的键码；不记的给 null。 */
    fun touchCode(text: String, group: String?): Char? =
        if (spelling == null) tapped(group) ?: text.singleOrNull()?.lowercaseChar()?.takeIf { it in 'a'..'z' }
        else if (spelling.touchKeys == null) null
        else group?.let { spelling.codeOfGroup?.invoke(it) } ?: spelling.code(text)

    private fun recordGlidePhysicalKey(text: String, measured: LetterKeyRect, group: String?) {
        if (glideSemicolon && group == ";") {
            glidePhysical[";"] = GlidePhysicalKey(";", ";", measured, ';')
            return
        }
        val rawGroup = group?.lowercase()?.takeIf { it.isNotEmpty() && it.all { c -> c in 'a'..'z' } }
            ?: text.lowercase().singleOrNull()?.takeIf { it in 'a'..'z' }?.toString()
            ?: return
        val tap = spelling?.codeOfGroup?.invoke(rawGroup) ?: rawGroup[0]
        // 分体右半边重复 G 键：横坐标与已登记的同组键相距超过 2 倍键宽时，作为第二个独立物理键保留。
        val existing = glidePhysical[rawGroup]
        // 14 键按 Shift 时「qw」拆成 q、w，松开又合回来：同一处换上来的键顶掉原来的，不留着拆开时的（滑行会当成多出几个键）。
        glidePhysical.values.removeAll { it.codes != rawGroup && it.codes.any(rawGroup::contains) && sameSpot(it.rect, measured) }
        val slotId = if (existing != null && abs(existing.rect.x - measured.x) > measured.width * 2f) {
            if (measured.x > existing.rect.x) "$rawGroup#right" else {
                glidePhysical["$rawGroup#right"] = existing.copy(id = "$rawGroup#right")
                rawGroup
            }
        } else rawGroup
        glidePhysical[slotId] = GlidePhysicalKey(slotId, rawGroup, measured, tap)
    }

    /** 一个键的正中落在另一个键里：两次量的是同一块地方。 */
    private fun sameSpot(a: LetterKeyRect, b: LetterKeyRect): Boolean {
        fun holds(outer: LetterKeyRect, inner: LetterKeyRect): Boolean {
            val x = inner.x + inner.width / 2; val y = inner.y + inner.height / 2
            return x > outer.x && x < outer.x + outer.width && y > outer.y && y < outer.y + outer.height
        }
        return holds(a, b) || holds(b, a)
    }

    /** 按住 Shift 时整组送来的是大写。 */
    private fun tapped(group: String?): Char? = group?.let { taps?.get(it.lowercase()) }

    private fun publishNeighbors() =
        publish(encodeLetterNeighbors(if (mergedKeys.isEmpty()) keys else mergedKeys + keys, letters))

    /** 当前各字母键的根坐标矩形（滑行识别用）。 */
    fun snapshot(): Map<Char, LetterKeyRect> =
        semicolon?.takeIf { keys.size == 26 }?.let { keys + (';' to it) } ?: keys.toMap()

    /** 是否已测量齐一套可供滑行的字母/合并键布局（支持 14/17/18 键、乱序十七、26 键及自定义布局）。 */
    fun hasGlideKeys(): Boolean = glidePhysical.size >= 10

    /** 当前屏幕实际渲染出的物理按键快照（无独立分号键而方案需要分号时，自动将分号并入 L 键）。 */
    fun glidePhysicalKeys(): List<GlidePhysicalKey> {
        if (glidePhysical.isEmpty()) return emptyList()
        val mergeSemicolonToL = glideSemicolon && !glidePhysical.containsKey(";") && semicolon == null
        return glidePhysical.values.map { key ->
            if (mergeSemicolonToL && key.codes == "l") key.copy(codes = "l;") else key
        }
    }
}

/**
 * 拼音、双拼键盘上每个键点按送的字母（[LetterGeometry] 的 taps）：[rows] 是配置里的键名，[tapValue] 给出一个键点按送什么。
 * 有一个键上写着几个字母的合并键（we）、或两个键送同一个字母时给 null：那些另有办法（自建布局、14 键），或者本来就不纠。
 */
internal fun letterTaps(rows: List<List<String>>, tapValue: (String) -> String): Map<String, Char>? {
    val cells = rows.flatten().filter { cell -> cell.isNotEmpty() && cell.all { it in 'a'..'z' } }
    if (cells.isEmpty() || cells.any { it.length > 1 }) return null
    val taps = cells.associateWith { cell -> tapValue(cell).singleOrNull()?.takeIf { it in 'a'..'z' } ?: return null }
    return taps.takeIf { it.values.toSet().size == cells.size }
}

val LocalLetterGeometry = staticCompositionLocalOf<LetterGeometry?> { null }
