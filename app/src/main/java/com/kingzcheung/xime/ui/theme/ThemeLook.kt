package com.kingzcheung.xime.ui.theme

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.font.FontWeight

/**
 * 主题自带的键帽外观（12-15 扁平主题试做）。原来主题只管颜色和背景，圆角、阴影、字重是全局设置，
 * 所以一套主题没法带着自己的「样子」走。有 look 的主题选中时用它的值；没有 look 的主题（现有全部主题）
 * 完全照旧，读的还是 xime.yaml 的 keyboard.key / keyboard.shadow。
 *
 * 用户自己选的「按键形状」仍然最后生效：[KeyShape] 照旧在主题圆角上收小或放大。
 */
data class ThemeLook(
    /** 键帽圆角（dp）；null = 用 xime.yaml 的 keyboard.key.corner_radius。 */
    val cornerRadius: Int? = null,
    /** 键帽下方的实心阴影；null = 用 xime.yaml 的 keyboard.shadow.enabled。扁平主题关掉。 */
    val shadow: Boolean? = null,
    /** 字母键主字的字重；null = 原来的常规字重。 */
    val keyLabelWeight: FontWeight? = null,
    /**
     * false = 这套主题不用玻璃（扁平主题：底是一块纯色，玻璃透出来的只是同一块颜色，和扁平互斥，12-15 他定二选一）。
     * 只在画键盘时不开；用户存的玻璃设置不改，换回别的主题照旧。
     */
    val glass: Boolean? = null,
)

/** 当前所选主题的 [ThemeLook]，和 [KeyShapes.current] 一样在选主题和重载主题时更新。 */
object ThemeLooks {
    var current by mutableStateOf<ThemeLook?>(null)
        private set

    fun select(themeId: String) {
        current = KeyboardThemes.getThemeById(themeId).look
    }

    /** 强引用：SharedPreferences 只弱持有监听器。 */
    private var listener: SharedPreferences.OnSharedPreferenceChangeListener? = null

    /**
     * 跟着「keyboard_theme」走：除了设置页，备份恢复、设置导入也会直接写这个值，写了就跟着换。
     * 由 [KeyboardThemes.reload] 调用，只注册一次。
     */
    fun watch(context: Context) {
        if (listener != null) return
        val app = context.applicationContext
        val l = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == null || key == "keyboard_theme") select(com.kingzcheung.xime.settings.SettingsPreferences.getKeyboardTheme(app))
        }
        listener = l
        com.kingzcheung.xime.settings.SettingsPreferences.getPrefsPublic(app).registerOnSharedPreferenceChangeListener(l)
    }

    /** 字母键主字字重：主题没定就是原来的常规字重。 */
    val keyLabelWeight: FontWeight
        get() = current?.keyLabelWeight ?: FontWeight.Normal
}
