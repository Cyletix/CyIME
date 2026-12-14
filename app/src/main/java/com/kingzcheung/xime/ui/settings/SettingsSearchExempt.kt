package com.kingzcheung.xime.ui.settings

/**
 * 设置搜索的例外表（12-08）：设置页上的每一行都必须能在 [SettingsSearchIndex] 里搜到，
 * SettingsSearchCoverageTest 扫设置页源码，没进索引又不在这里的行会让测试失败。
 *
 * 新加设置时正常做法是在 [SettingsSearchIndex] 补一条，不是往这里加。
 * 只有确实不该搜到的才写在这里，并写清为什么；行删了或改名了，这里对不上也会失败。
 */
internal object SettingsSearchExempt {
    /** 标题写死、故意不进搜索的行：标题 → 理由。 */
    val rows: Map<String, String> = mapOf(
        SettingsAnchors.BackupMergeInput to "跨端备份合并对话框里的选项，不在设置页上",
        SettingsAnchors.BackupMergeDisplay to "跨端备份合并对话框里的选项，不在设置页上",
        SettingsAnchors.BackupMergePersonal to "跨端备份合并对话框里的选项，不在设置页上",
        SettingsAnchors.HomeReleaseNotice to "更新后首页临时出现的提示，看过就没了；更新内容搜「更新内容」",
        SettingsAnchors.AboutSwitchEdition to "版本更新里换另一种安装包的按钮，名字跟着当前版本变；搜「检查更新」到那一组",
        SettingsAnchors.HomeUpdateNotice to "有新版本时才出现的提示",
        SettingsAnchors.InputSlideGlide to "搜「滑行输入」已有独立设置页，键盘滑动组里的总开关随整页同步",
        SettingsAnchors.HomeWaitWifi to "首页临时提示，只在有模型等 Wi-Fi 时出现",
        SettingsAnchors.HomeEnableIme to "首页引导，只在输入法还没启用时出现，启用后这一行不在",
        SettingsAnchors.HomeSelectIme to "首页引导，只在没选中本输入法时出现，选中后这一行不在",
        SettingsAnchors.PluginPageEnable to "每个插件自己页面上的启用开关，插件名才是搜索词；从「已安装的插件」进那一页",
        SettingsAnchors.ThemeIconsChoice to "图标设置子页里的选择卡片，搜「桌面图标」走「图标设置」那一条",
        SettingsAnchors.HwEmoji to "物理键盘「工具栏按钮」下的子开关，搜「工具栏按钮」定位到这一组",
        SettingsAnchors.HwVoice to "物理键盘「工具栏按钮」下的子开关，搜「工具栏按钮」定位到这一组",
        SettingsAnchors.HwClipboardButton to "物理键盘「工具栏按钮」下的子开关，搜「工具栏按钮」定位到这一组",
        SettingsAnchors.HwHandwriting to "物理键盘「工具栏按钮」下的子开关，搜「工具栏按钮」定位到这一组",
        SettingsAnchors.AboutVerboseLogging to "仅调试构建显示的开发开关，正式包不出现",
        SettingsAnchors.AboutGithubIssues to "关于页的 GitHub Issues 入口，搜索已索引问题反馈页的 GitHub Issues",
        SettingsAnchors.PerformanceModelSetupGuide to "和首页「按设备推荐配置」是同一个入口，搜那一条进同一页",
    )

    /**
     * 标题是拼出来的行（键为「文件名: 源码里的表达式」）→ 这一行可能出现的全部标题，每个都要能搜到。
     */
    val dynamicTitles: Map<String, () -> List<String>> = mapOf(
        "LayoutInputSettingsScreen.kt: typo.searchAnchor()" to { com.kingzcheung.xime.settings.SpellingPatches.Typo.entries.map { it.title } },
        "LayoutDisplaySettingsScreen.kt: category.searchAnchor()" to { listOf("26 键", "九键与 14 键", "滑行输入") },
        "LayoutDisplaySettingsScreen.kt: searchKey ?: title" to {
            listOf("左右滑展开候选", "拖选长句片段重新选词", "显示 ‹ 取消键", "关联想用 ⊗")
        },
    )

    /** 标题是拼出来的、故意不进搜索的行 → 理由。 */
    val dynamicReasons: Map<String, String> = mapOf(
        "HardwareKeyboardSettingsScreen.kt: searchKey" to "物理键盘行的标题由 HardwareOption 的 searchKey 传入，各锚点在索引里有对应条目",
        "KeyEditorEntry.kt: searchKey" to "「自定义按键」跳转行由 KeyEditorJumpRow 的 searchKey 传入，锚点在索引里有对应条目",
        "LayoutInputSettingsScreen.kt: searchKey" to "纠错强度滑条由 TypoLevelSlider 的 searchKey 传入，锚点在索引里有对应条目",
        "LayoutInputSettingsScreen.kt: item.searchAnchor()" to "模糊音每一对一行（z 和 zh…），搜「模糊音」或「zh」定位到模糊音那一组",
        "LanguageSettingsScreen.kt: \"导入方案的语言:\${schema.schemaId}\"" to "每个导入的方案一行，名字是用户自己的方案；搜「导入方案的语言」到语言与方案页",
        "SpeechToTextSettingsScreen.kt: pluginNames[id] ?: id" to "每个装了的语音插件一行，名字来自插件",
        "ClipboardGroupSettingsScreen.kt: stringResource(tab.filter.labelRes())" to "自带分类每类一行（文本、链接、图片…），名字来自 ClipboardFilter 的资源映射；整页「剪贴板分组」能搜到",
        "ExternalGlideSettings.kt: \"导入方案滑行 \$id\"" to "每个导入方案一行，名字来自方案",
        "GlidePractice.kt: mode.searchAnchor()" to "贡献滑行轨迹页上按当前键盘重复的滑行开关，和滑行输入页的「英文滑行」「中文滑行」「九键滑行」是同一设置，搜那些条目到滑行输入页",
    )
}
