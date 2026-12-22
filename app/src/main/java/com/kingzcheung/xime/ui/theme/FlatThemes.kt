package com.kingzcheung.xime.ui.theme

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight

/**
 * 扁平主题（12-15 试做，他要看别家扁平风格做成 CyIME 会是什么样，现有主题一个不动）。
 *
 * 和 [TonalThemes] 的区别：
 * - 底色是纯色、低彩度，不留给背景图/动态背景；字母键和功能键几乎同色，只靠图标区分；
 * - 只有回车用一块实色强调，候选选中用同色系的浅底；
 * - 自带 [ThemeLook]：大圆角、无阴影、字母加粗一档，不用玻璃（和玻璃二选一）。
 *
 * 对比度（WCAG，脚本见 /mnt/project-files/flat-theme-1215/）：字/键 ≥ 12，功能字/回车 ≥ 5.3，
 * 选中候选/底 ≥ 5.9，候选字/底 ≥ 7。浅色回车图标是主题文字色，深色是白色（与 [resolveKeyboardPalette] 一致）。
 */
object FlatThemes {
    const val SAGE_ID = "flat_sage"
    const val AMBER_ID = "flat_amber"

    // 每组依次为：底、字母键、功能键、文字、回车、选中候选/强调、候选文字、分隔线、选中标签底（同 TonalThemes）。
    private fun flat(id: String, name: String, light: LongArray, dark: LongArray, look: ThemeLook): KeyboardColorScheme {
        fun Long.c() = Color(0xFF000000 or this)
        return KeyboardColorScheme(
            id = id, name = name,
            specialKeyLight = light[2].c(), specialKeyDark = dark[2].c(),
            accentLight = light[5].c(), accentDark = dark[5].c(),
            primaryContainerLight = light[8].c(), primaryContainerDark = dark[8].c(),
            surfaceLight = light[0].c(), surfaceDark = dark[0].c(),
            keyBgLight = light[1].c(), keyBgDark = dark[1].c(),
            keyTextColorLight = light[3].c(), keyTextColorDark = dark[3].c(),
            candidateTextColorLight = light[6].c(), candidateTextColorDark = dark[6].c(),
            candidateSelectedTextColorLight = light[5].c(), candidateSelectedTextColorDark = dark[5].c(),
            dividerColorLight = light[7].c(), dividerColorDark = dark[7].c(),
            useThemeColors = true,
            enterKeyLight = light[4].c(), enterKeyDark = dark[4].c(),
            specialKeyTextColorLight = light[3].c(), specialKeyTextColorDark = dark[3].c(),
            look = look,
        )
    }

    fun create(): List<KeyboardColorScheme> = listOf(
        // 浅：暖灰绿底、近白键、鼠尾草绿回车；深：墨绿黑底。
        flat(SAGE_ID, "扁平·鼠尾草",
            longArrayOf(0xECEEE4, 0xFBFCF5, 0xE3E7D8, 0x2F3527, 0xB9C7A1, 0x4E5F38, 0x4A5043, 0xD6DACB, 0xDCE4CC),
            longArrayOf(0x121411, 0x252822, 0x1C1F19, 0xE8EBE1, 0x5A6B45, 0xB8CB98, 0xB3B8AA, 0x2C3029, 0x2C3524),
            ThemeLook(cornerRadius = 12, shadow = false, keyLabelWeight = FontWeight.SemiBold, glass = false)),
        // 深：近黑暖底、深咖键、琥珀回车；浅：米白底、白键。
        flat(AMBER_ID, "扁平·琥珀",
            longArrayOf(0xF3F0E9, 0xFFFFFF, 0xE9E4D9, 0x2A2520, 0xE9B572, 0x7A4A0E, 0x4F4840, 0xDCD5C8, 0xF3DFC0),
            longArrayOf(0x131210, 0x26231F, 0x1D1B18, 0xF2EADB, 0x9E5A10, 0xE6A85A, 0xBDB3A4, 0x2E2A25, 0x4A3820),
            ThemeLook(cornerRadius = 12, shadow = false, keyLabelWeight = FontWeight.Medium, glass = false)),
    )
}
