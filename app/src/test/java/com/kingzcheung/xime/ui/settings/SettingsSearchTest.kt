package com.kingzcheung.xime.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import androidx.compose.ui.text.TextRange

class SettingsSearchTest {
    private fun titles(q: String) = searchSettings(q).map { it.title }

    @Test fun portableSearchLeadsToTheJsonSection() {
        for (q in listOf("跨端", "JSON", "选词记忆")) {
            val entry = searchSettings(q).first { it.title == "跨端备份（JSON）" }
            assertEquals(SettingsRoutes.Backup, entry.target)
            assertEquals(SettingsAnchors.BackupPortableSection, entry.anchorId)
            assertNull(entry.anchor)
        }
    }

    /** Batch 7B：备份页各行带稳定锚点和资源标题，导出/恢复落到「手机备份（ZIP）」那一组。 */
    @Test fun backupRowsCarryTheirOwnAnchors() {
        val rows = listOf(
            Triple("包含词库和学习记录", SettingsAnchors.BackupIncludePersonal,
                com.kingzcheung.xime.R.string.settings_backup_include_personal_title),
            Triple("导出备份", SettingsAnchors.BackupZipSection,
                com.kingzcheung.xime.R.string.settings_backup_export_zip),
            Triple("从备份恢复", SettingsAnchors.BackupZipSection,
                com.kingzcheung.xime.R.string.settings_backup_restore_zip),
            Triple("包含剪贴板历史", SettingsAnchors.BackupIncludeClipboard,
                com.kingzcheung.xime.R.string.settings_backup_include_clipboard_title),
            Triple("自定义按键备份", SettingsAnchors.BackupKeysSection,
                com.kingzcheung.xime.R.string.settings_backup_keys_section),
            Triple("管理符号预设", SettingsAnchors.BackupManagePresets,
                com.kingzcheung.xime.R.string.settings_backup_manage_presets),
            Triple("WebDAV 云端备份", SettingsAnchors.BackupCloudEntry,
                com.kingzcheung.xime.R.string.settings_backup_cloud_entry_title),
        )
        for ((title, anchor, titleRes) in rows) {
            val entry = SettingsSearchIndex.single { it.title == title && it.target == SettingsRoutes.Backup }
            assertEquals(title, anchor, entry.anchorId)
            assertEquals(title, titleRes, entry.titleRes)
            assertNull(title, entry.anchor)
            assertEquals(title, listOf(com.kingzcheung.xime.R.string.section_system,
                com.kingzcheung.xime.R.string.item_other_title,
                com.kingzcheung.xime.R.string.item_backup_title), entry.pathRes)
        }
        assertEquals(SettingsAnchors.BackupContentsSection,
            SettingsSearchIndex.single { it.title == "包含剪贴板历史" }.sectionId)
        assertEquals(SettingsAnchors.BackupKeysSection,
            SettingsSearchIndex.single { it.title == "管理符号预设" }.sectionId)
        assertEquals(SettingsAnchors.BackupCloudSection,
            SettingsSearchIndex.single { it.title == "WebDAV 云端备份" }.sectionId)
        // WebDAV 页两个开关也各自一条，跟着那一页的路径。
        val webdavPath = listOf(com.kingzcheung.xime.R.string.section_system,
            com.kingzcheung.xime.R.string.item_other_title,
            com.kingzcheung.xime.R.string.item_backup_title,
            com.kingzcheung.xime.R.string.settings_clipboard_sync_webdav_title)
        for ((title, anchor) in listOf(
            "云端备份包含词库和学习记录" to SettingsAnchors.WebDavIncludePersonal,
            "云端备份包含剪贴板历史" to SettingsAnchors.WebDavIncludeClipboard,
        )) {
            val entry = SettingsSearchIndex.single { it.title == title }
            assertEquals(title, SettingsRoutes.WebDav, entry.target)
            assertEquals(title, anchor, entry.anchorId)
            assertEquals(title, SettingsAnchors.WebDavCloudSection, entry.sectionId)
            assertEquals(title, webdavPath, entry.pathRes)
        }
    }

    /** Batch 7C1：三个市场页和内置方案说明都能搜到，落到扩展页对应的标签。 */
    @Test fun extensionMarketPagesCarryTheirOwnAnchors() {
        val extPath = listOf(com.kingzcheung.xime.R.string.section_system,
            com.kingzcheung.xime.R.string.item_extensions_title)
        for ((title, target, entryId) in listOf(
            Triple("方案市场", SettingsRoutes.Market, SettingsAnchors.MarketSchemesTab),
            Triple("模型市场", "market?tab=1", SettingsAnchors.MarketModelsTab),
            Triple("插件市场", SettingsRoutes.MarketPlugins, SettingsAnchors.MarketPluginsTab),
        )) {
            val entry = SettingsSearchIndex.single { it.title == title }
            assertEquals(title, target, entry.target)
            assertEquals(title, entryId, entry.entryId)
            assertEquals(title, extPath, entry.pathRes)
            assertNull(title, entry.anchorId)
        }
        val builtin = SettingsSearchIndex.single { it.title == "已内置方案" }
        assertEquals(SettingsAnchors.MarketBuiltinSchemes, builtin.anchorId)
        assertEquals(SettingsRoutes.Market, builtin.target)
        assertTrue("已内置方案" in titles("不用下载"))
        assertTrue("模型市场" in titles("声纹"))
        assertTrue("方案市场" in titles("双拼"))
    }

    /** Batch 7C2：已安装插件页、从文件安装和去插件市场都有锚点和英文标题。 */
    @Test fun installedPluginsPageCarriesAnchorsAndResources() {
        val extPath = listOf(com.kingzcheung.xime.R.string.section_system,
            com.kingzcheung.xime.R.string.item_extensions_title)
        val installed = SettingsSearchIndex.single { it.entryId == SettingsAnchors.PluginsPage }
        assertEquals(SettingsRoutes.Plugins, installed.target)
        assertEquals(com.kingzcheung.xime.R.string.settings_extensions_plugin_page_title, installed.titleRes)
        assertEquals(extPath, installed.pathRes)
        assertNull(installed.anchorId)

        val install = SettingsSearchIndex.single { it.anchorId == SettingsAnchors.PluginInstallFile }
        assertEquals(SettingsRoutes.Plugins, install.target)
        assertEquals(com.kingzcheung.xime.R.string.settings_extensions_plugin_page_install_file, install.titleRes)
        assertTrue("从文件安装插件" in titles("xipk"))

        val market = SettingsSearchIndex.single { it.anchorId == SettingsAnchors.PluginMarketEntry }
        assertEquals(SettingsRoutes.MarketPlugins, market.target)
        assertEquals(com.kingzcheung.xime.R.string.settings_extensions_plugin_page_go_market, market.titleRes)
    }

    @Test fun gifSearchOpensTheImagePicker() {        assertTrue("用自己的图片" in titles("gif"))
    }

    @Test fun emojiReturnHasItsOwnSearchableSwitch() {
        for (query in listOf("emoji", "表情锁定", "非锁定", "输入界面")) {
            assertTrue(query, "选完 Emoji 自动返回" in titles(query))
        }
    }

    @Test fun enterBehaviorAndPhoneShortcutFindTheSendSwitch() {
        for (query in listOf("换行变空格", "回车变空格", "发送不了", "发不出去", "Ctrl+Enter")) {
            assertTrue(query, "回车发送" in titles(query))
        }
    }

    @Test fun oldKeyLightNamesPointToTheSingleLightingControl() {
        for (query in listOf("按下亮起", "键内炫光", "仅亮灭", "按键反馈")) {
            val entry = searchSettings(query).single { it.target == SettingsRoutes.KeyEffect && it.title == "键面光效" }
            assertEquals(SettingsAnchors.EffectFaceLightSection, entry.anchorId)
        }
        assertTrue("键帽回弹" in titles("按键动效"))
        assertFalse(SettingsSearchIndex.any { it.target == SettingsRoutes.KeyEffect && it.title in listOf("按下亮起", "键内炫光", "按键动效") })
    }

    /** 按键效果页迁移后：每行都有稳定锚点和标题资源，不再靠中文标题定位。 */
    @Test fun keyEffectRowsUseStableAnchorsAndResources() {
        val rows = SettingsSearchIndex.filter { it.target == SettingsRoutes.KeyEffect && it.anchorId != null }
        assertEquals(11, rows.size)
        for (row in rows) {
            assertTrue(row.title, row.titleRes != 0)
            assertEquals(row.title, listOf(com.kingzcheung.xime.R.string.section_look, com.kingzcheung.xime.R.string.item_key_effect_title), row.pathRes)
            assertNull(row.title, row.anchor)
            assertTrue(row.title, row.anchorId!! in SettingsAnchors.ALL)
        }
        val press = rows.first { it.anchorId == SettingsAnchors.EffectHapticPress }
        SettingsSearchFocus.open(press)
        val request = SettingsSearchFocus.request!!
        assertEquals(listOf(SettingsAnchors.EffectHapticPress, SettingsAnchors.EffectHapticSection), request.keys)
        assertTrue(SettingsSearchFocus.claim(SettingsAnchors.EffectHapticPress, request))
        assertNull(SettingsSearchFocus.request)
        // 英文名走资源：搜 “Haptic feedback” 能找到整页，搜 “Tap vibration” 定位到点按振动。
        val strings = mapOf(
            com.kingzcheung.xime.R.string.item_key_effect_title to "Key effects",
            com.kingzcheung.xime.R.string.section_look to "Look",
            com.kingzcheung.xime.R.string.settings_theme_effect_haptic_press_title to "Tap vibration",
        )
        assertTrue(searchSettings("Key effects", resolveString = { strings[it].orEmpty() })
            .any { it.entryId == SettingsAnchors.HomeKeyEffect })
        assertTrue(searchSettings("Tap vibration", resolveString = { strings[it].orEmpty() })
            .any { it.anchorId == SettingsAnchors.EffectHapticPress })
    }

    @Test fun layoutManagementIsReachableWithThePreviousName() {
        for (query in listOf("布局管理", "自定义布局", "布局排序")) {
            assertTrue(searchSettings(query).any { it.title == "布局管理" && it.target == SEARCH_TARGET_CUSTOM_LAYOUT })
        }
    }

    @Test fun candidateEmphasisIsSearchable() {
        for (name in listOf("太黑", "首选词", "候选字", "字重", "加粗")) assertTrue(name, "突出显示选中词" in titles(name))
        for (name in listOf("英文补全单词", "单词补全", "英文补全")) assertEquals(name, "英文补全建议", titles(name).first())
    }

    @Test fun everydayWordsFindTheSwitch() {
        // 用户以为九键长按坏了：搜“长按”要能找到九键拂动。
        assertTrue("拂动选字母" in titles("长按"))
        assertTrue("数字框自动数字键盘" in titles("验证码"))
        assertTrue("按键效果" in titles("振动"))
    }

    @Test fun englishWordsFindTheGlossSetting() {
        // 用户 10-30：想在中文键盘里选英文单词，搜“单词”“英文”找不到要选「释义」的那一项。
        for (q in listOf("单词", "英文单词", "选英文", "下一项")) assertEquals(q, "候选注释内容", titles(q).first())
        assertTrue("候选注释内容" in titles("英文"))
    }

    /** 11-02 整理：中文输出、拼音纠错、模糊音收进「中文输入」页，英文输入单独一页；搜到的都去那一页。 */
    @Test fun chineseAndEnglishInputItemsOpenTheirOwnPages() {
        val chinese = listOf("繁体输出", "生僻字", "日文汉字", "韩文汉字", "粤语字", "时间日期候选", "候选里显示表情", "打符号名出符号", "化学式", "希腊字母",
            "邻键纠错", "双拼邻键纠错", "九键按数字也模糊", "模糊音也用于双拼", "模糊音")
        val english = listOf("网址、邮箱框自动切英文", "选词后自动加空格", "标点后自动加空格", "拼错时给正确的词", "单独的 i 改成 I",
            "打 @ 时给邮箱后缀")
        for (title in chinese) SettingsSearchIndex.single { it.title == title }.let {
            assertEquals(title, SettingsRoutes.ChineseInput, it.target)
            assertEquals(title, "输入 › 语言与方案 › 中文输入", it.path)
        }
        for (title in english) SettingsSearchIndex.single { it.title == title }.let {
            assertEquals(title, SettingsRoutes.EnglishInput, it.target)
            assertEquals(title, "输入 › 语言与方案 › 英文输入", it.path)
        }
        assertEquals(SettingsRoutes.ChineseInput, settingsJumpEntry("语言与方案 › 中文输入")?.target)
    }

    /** 用户 11-19：找不到怎么导入 Rime 方案。搜「导入方案」「rime」直接到语言与方案页的那一行。 */
    @Test fun importSchemeIsFoundOnTheLanguagePage() {
        for (q in listOf("导入方案", "rime", "怎么导入")) {
            val entry = searchSettings(q).first { it.title == "导入方案" }
            assertEquals(q, "languages", entry.target)
        }
    }

    @Test fun titleMatchesComeFirst() {
        assertEquals("拂动选字母", titles("拂动").first())
    }

    @Test fun allTermsMustMatchAndBlankFindsNothing() {
        assertEquals("假名方向提示", titles("假名 方向").first())
        assertTrue(titles("假名 方向").none { it == "按键效果" })
        assertTrue(titles("   ").isEmpty())
        assertTrue(titles("不存在的设置词").isEmpty())
    }

    @Test fun layoutSubPagesExistAndEveryPageIsSearchable() {
        val pages = LayoutDisplayPages.map { it.first }.toSet()
        val linked = SettingsSearchIndex.mapNotNull { it.target.substringAfter("?page=", "").ifEmpty { null } }.toSet()
        assertEquals(pages, linked)
    }

    /** 「时长与距离」默认收起：里面每一项搜到都要能让它自动展开（用户 10-31）。 */
    @Test fun foldedTimingItemsExpandOnSearch() {
        val folded = SettingsSearchIndex.filter { it.sectionId == SettingsAnchors.GesturesTiming }.map { it.title }
        assertEquals(5, folded.size)
        assertTrue("没登记自动展开：${folded - TIMING_SEARCH_KEYS}", TIMING_SEARCH_KEYS.containsAll(folded))
    }

    /** 滑行（英文、中文、九键和两个选项）11-09 合到「键盘布局 › 滑行输入」一页，搜「滑行输入」先出这一页，各项都在同一页。 */
    @Test fun glideSettingsLiveOnOnePage() {
        val found = searchSettings("滑行输入")
        assertEquals("滑行输入", found.first().title)
        for (name in listOf("划选输入", "滑选输入")) {
            assertEquals(name, found.first().target, searchSettings(name).first().target)
        }
        assertEquals(LayoutInputCategory.Glide.route, found.first().target)
        for (title in listOf("英文滑行", "中文滑行", "九键滑行", "滑行时实时显示词", "逐字删除中文滑行")) {
            val entry = found.single { it.title == title }
            assertEquals(title, LayoutInputCategory.Glide.route, entry.target)
            assertEquals(title, "输入 › 键盘布局 › 滑行输入", entry.path)
        }
        assertTrue("九键滑行" in titles("九宫格 滑行"))
    }

    /** 新设置树：每项只出现一处，路径都从首页五组之一开始。 */
    @Test fun everySettingLivesInOnePlaceUnderTheNewGroups() {
        val dup = SettingsSearchIndex.groupBy { it.title }.filterValues { it.size > 1 }.keys
        assertTrue("重复：$dup", dup.isEmpty())
        val groups = setOf("配置选择", "输入", "外观", "智能", "系统")
        val stray = SettingsSearchIndex.filter { it.path.substringBefore(" › ") !in groups }.map { it.title }
        assertTrue("不在新分组下：$stray", stray.isEmpty())
    }

    /** 说明里的词、同义说法、语音输入常见的同音错字都能找到。 */
    @Test fun descriptionsSynonymsAndVoiceTypos() {
        assertEquals("触觉反馈模式", titles("触觉反馈").first())
        assertTrue("触觉反馈模式" in titles("震动"))
        assertTrue("点按振动" in titles("震动强度"))
        assertTrue("点按振动" in titles("按键振动振幅"))
        assertTrue("空格两侧的标点" in titles("拳角"))
        assertTrue("空格两侧的标点" in titles("板角"))
        assertTrue("靠边停靠" in titles("扶窗"))
        assertTrue("游戏直通" in titles("打游戏"))
        assertTrue("游戏直通" in titles("WASD"))
        assertTrue("鼠标侧键" in titles("鼠标"))
        assertTrue("鼠标侧键" in titles("侧键"))
        assertTrue("手柄操作" in titles("手柄"))
        assertTrue("手柄操作" in titles("xbox"))
        assertTrue("手柄操作" in titles("遥控器"))
        assertTrue("显示模式" in titles("夜间模式"))
        assertTrue("玻璃效果" in titles("毛玻璃"))
        assertTrue("剪贴板排列" in titles("剪切板"))
        // 12-07 去掉的旧选项名照样搜得到，指到「外观」那组。
        assertTrue("剪贴板排列" in titles("卡片显示行数"))
        assertTrue("剪贴板排列" in titles("图片高度"))
        assertTrue("最近图片" in titles("最近截图"))
        assertTrue("性能与省电" in titles("卡顿"))
        assertTrue("我的短语" in titles("快捷短语"))
        assertTrue("Ctrl + 空格" in titles("ctrl"))
        assertTrue("Ctrl + 空格" in titles("ＣＴＲＬ"))
    }

    /** 开着「繁体输出」搜设置：繁体字按简体找（10-31 新用户模拟里搜“十四鍵”什么都没找到）。 */
    @Test fun traditionalCharactersFindSimplifiedSettings() {
        assertEquals(titles("繁体输出"), titles("繁體輸出"))
        assertTrue("繁体输出" in titles("繁體"))
        assertTrue("繁体输出" in titles("注音轉簡體"))
        assertEquals(titles("14键"), titles("十四鍵"))
        assertTrue(titles("十四鍵").isNotEmpty())
        assertTrue("剪贴板排列" in titles("剪貼板"))
    }

    /** 「时间日期候选」按说法能搜到（用户 10-31 要的功能）。 */
    @Test fun timeAndDateCandidatesAreSearchable() {
        assertTrue("时间日期候选" in titles("当前时间"))
        assertTrue("时间日期候选" in titles("日期"))
    }

    /** 「打符号名出符号」按符号名和说法能搜到。 */
    @Test fun symbolNameCandidatesAreSearchable() {
        assertTrue("打符号名出符号" in titles("加号"))
        assertTrue("打符号名出符号" in titles("符号名"))
        assertTrue("打符号名出符号" in titles("带圈数字"))
        assertTrue("打符号名出符号" in titles("①"))
    }

    /** 「希腊字母」按字母名和说法能搜到。 */
    @Test fun greekLetterCandidatesAreSearchable() {
        assertTrue("希腊字母" in titles("希腊"))
        assertTrue("希腊字母" in titles("西塔"))
        assertTrue("希腊字母" in titles("alpha"))
    }

    /** 14 键默认没启用：搜“14键”要能找到启用它的「已安装的方案」，不只是 14 键的手势设置。 */
    @Test fun fourteenKeySearchFindsWhereToEnableIt() {
        assertTrue("已安装的方案" in titles("14键"))
        assertTrue("已安装的方案" in titles("启用14键"))
    }

    /** 词没有连着出现时按相邻两字近似匹配：“候选字号”“按键声音大小”这类自己组的说法。 */
    @Test fun nearMatchesFindSettingsWithoutExactWords() {
        assertEquals("候选字大小", titles("候选字号").first())
        assertTrue("音量大小" in titles("按键声音大小"))
        assertTrue("长按语言键" in titles("语言键长按时间"))
        // 只沾一个字的不算：太宽的近似会把整张列表都翻出来。
        assertTrue(titles("键盘高度调节").size < 5)
    }

    /** 「数字行」：用户说法「数字栏」「平板一排数字」都能找到。 */
    @Test fun numberRowIsSearchable() {
        assertTrue("数字行" in titles("数字栏"))
        assertTrue("数字行" in titles("平板 一排数字"))
    }

    /** 11-01 整理：新功能和用户自己的说法都能找到。 */
    @Test fun newFeaturesAndEverydayWordsAreSearchable() {
        assertTrue("中英混输" in titles("中英混打"))
        assertTrue("拍照识别模型" in titles("OCR"))
        assertTrue("拍照识别模型" in titles("拍照识字"))
        assertTrue("逗号键分词" in titles("隔音符"))
        assertTrue("中文滑行" in titles("划词"))
        assertTrue("生僻字" in titles("罕用字"))
        assertTrue("插件市场" in titles("扩展市场"))
        assertTrue("按键音色" in titles("案件音色"))
        assertTrue("浅色遮罩" in titles("变暗"))
        assertTrue("深色遮罩" in titles("背景暗度"))
        assertTrue("数字转阿拉伯数字" in titles("阿拉伯数字"))
        assertTrue("数字转阿拉伯数字" in titles("中文数字"))
        assertTrue("语音纠错" in titles("纠错"))
        assertTrue("语音纠错" in titles("同音字"))
        assertTrue("数字后标点自动半角" in titles("数字 标点 半角"))
        assertTrue("左右滑展开距离" in titles("左右滑 灵敏度"))
    }

    /** 11-09 反馈：按「取消候选按钮」「关闭候选按钮」找候选栏最左边的取消键，排第一。 */
    @Test fun candidateCancelButtonFoundByOtherWordOrders() {
        for (q in listOf("取消候选按钮", "关闭候选按钮", "候选时取消按钮", "取消候选", "关闭候选", "关闭按钮")) {
            assertEquals(q, "显示 ‹ 取消键", titles(q).first())
        }
        assertTrue("关联想用 ⊗" in titles("取消联想"))
        assertEquals("显示 ‹ 取消键", titles("候选栏取消按钮").first())
        assertEquals("关联想用 ⊗", titles("联想关闭键用叉号").first())
        assertTrue("键盘尺寸与位置" in titles("单手模式"))
    }

    /** 字幕是插件（11-05）：装着时搜到字幕插件页里的设置；没装时这些换成一条「字幕」去插件市场。 */
    @Test fun captionSettingsFollowThePlugin() {
        val found = searchSettings("字幕")
        assertTrue(found.any { it.title == "自动保存字幕" && it.target == CAPTION_PLUGIN_TARGET })
        assertEquals(found, withCaptionPluginState(found, captionActive = true))
        val offered = withCaptionPluginState(found, captionActive = false)
        assertTrue(offered.none { it.target == CAPTION_PLUGIN_TARGET })
        assertEquals(1, offered.count { it.target == SettingsRoutes.MarketPlugins && it.title == "字幕" })
        // 搜别的不受影响。
        val other = searchSettings("繁体输出")
        assertEquals(other, withCaptionPluginState(other, captionActive = false))
    }

    /** Batch 8A1：字幕设置的每一行带稳定锚点和资源标题，都落在字幕插件页的那一组里。 */
    @Test fun captionRowsCarryTheirOwnAnchors() {
        val rows = listOf(
            Triple("字幕", SettingsAnchors.CaptionSettingsPage, com.kingzcheung.xime.R.string.caption_settings_section),
            Triple("桌面显示“字幕”图标", SettingsAnchors.CaptionDesktopIcon, com.kingzcheung.xime.R.string.caption_settings_icon_title),
            Triple("后台浮窗", SettingsAnchors.CaptionFloat, com.kingzcheung.xime.R.string.caption_settings_float_title),
            Triple("自动保存字幕", SettingsAnchors.CaptionAutoSave, com.kingzcheung.xime.R.string.caption_settings_autosave_title),
            Triple("字幕只保留 3 天", SettingsAnchors.CaptionKeepThreeDays, com.kingzcheung.xime.R.string.caption_settings_keep_days_title),
            Triple("有人叫我名字时振动", SettingsAnchors.CaptionNameVibrate, com.kingzcheung.xime.R.string.caption_settings_name_title),
        )
        for ((title, anchor, titleRes) in rows) {
            val entry = SettingsSearchIndex.first { it.title == title && it.target == CAPTION_PLUGIN_TARGET }
            assertEquals(anchor, entry.entryId ?: entry.anchorId)
            assertEquals(titleRes, entry.titleRes)
            assertEquals(SettingsAnchors.CaptionSettingsSection, entry.sectionId)
            assertNull(entry.anchor)
            assertTrue(entry.pathRes.isNotEmpty())
        }
    }

    /** 定位的锚点必须真在页面源码里，改了行标题而没改索引会在这里失败。 */
    @Test fun everyAnchorExistsOnItsPage() {
        val dir = java.io.File("src/main/java/com/kingzcheung/xime/ui/settings")
        // 「拼音纠错」里每种纠错一行，标题来自 SpellingPatches.Typo，页面上按它循环画出来。
        val typoTitles = java.io.File("src/main/java/com/kingzcheung/xime/settings/SpellingPatches.kt")
        // 语音转文本页每种语言一组，标题按 "${language.displayName}语音" 拼出来（中文语音、英文语音…）。
        val speechSections = com.kingzcheung.xime.settings.InputLanguage.speech.joinToString("\n") { "\"${it.displayName}语音\"" }
        val source = (dir.listFiles { f ->
            f.extension == "kt" && f.name != "SettingsSearch.kt" && f.name != "SettingsAnchors.kt"
        }!! + typoTitles).joinToString("\n") { it.readText() } + "\n" + speechSections
        val anchorsSource = java.io.File("src/main/java/com/kingzcheung/xime/ui/settings/SettingsAnchors.kt").readText()
        val constByValue = Regex("""const\s+val\s+(\w+)\s*=\s*"([^"]+)"""").findAll(anchorsSource)
            .associate { it.groupValues[2] to "SettingsAnchors.${it.groupValues[1]}" }

        val missingLegacy = SettingsSearchIndex.flatMap { listOfNotNull(it.anchor, it.section) }.distinct()
            .filter { "\"$it\"" !in source }
        assertTrue("页面上找不到：$missingLegacy", missingLegacy.isEmpty())

        val missingIds = SettingsSearchIndex.flatMap { listOfNotNull(it.anchorId, it.sectionId) }.distinct()
            .filter { id ->
                val constRef = constByValue[id]
                (constRef == null || constRef !in source) && "\"$id\"" !in source
            }
        assertTrue("页面上找不到锚点 ID：$missingIds", missingIds.isEmpty())
    }

    @Test fun focusPrefersTheRowAndFallsBackToItsGroup() {
        val entry = SettingsSearchIndex.first { it.title == "移动光标时振动" }
        // 行此刻不显示（不能移动光标时）：只有组在页面上，组亮。
        SettingsSearchFocus.open(entry)
        val first = SettingsSearchFocus.request!!
        SettingsSearchFocus.register(SettingsAnchors.GesturesCursor)
        assertTrue(SettingsSearchFocus.claim(SettingsAnchors.GesturesCursor, first))
        assertNull(SettingsSearchFocus.request)
        // 行和组都在：组让给行，行亮一次后请求清空。
        SettingsSearchFocus.open(entry)
        val second = SettingsSearchFocus.request!!
        SettingsSearchFocus.register(SettingsAnchors.InputCursorStepHaptic)
        assertFalse(SettingsSearchFocus.claim(SettingsAnchors.GesturesCursor, second))
        assertTrue(SettingsSearchFocus.claim(SettingsAnchors.InputCursorStepHaptic, second))
        assertFalse(SettingsSearchFocus.claim(SettingsAnchors.InputCursorStepHaptic, second))
        SettingsSearchFocus.unregister(SettingsAnchors.GesturesCursor)
        SettingsSearchFocus.unregister(SettingsAnchors.InputCursorStepHaptic)
        // 整页条目不带定位。
        SettingsSearchFocus.open(SettingsSearchIndex.first { it.title == "主题与外观" })
        assertNull(SettingsSearchFocus.request)
    }

    @Test fun clipboardSyncAndGroupRowsUseStableAnchors() {
        val syncRows = SettingsSearchIndex.filter { it.target == SettingsRoutes.ClipboardSync && it.anchorId != null }
        assertEquals(8, syncRows.size)
        for (row in syncRows) {
            assertTrue(row.title, row.titleRes != 0)
            assertTrue(row.title, row.pathRes.isNotEmpty())
            assertNull(row.title, row.anchor)
            assertTrue(row.title, row.anchorId!! in SettingsAnchors.ALL)
        }
        val keepPulling = syncRows.single { it.anchorId == SettingsAnchors.ClipboardSyncKeepPulling }
        SettingsSearchFocus.open(keepPulling)
        assertEquals(listOf(SettingsAnchors.ClipboardSyncKeepPulling, SettingsAnchors.ClipboardSyncPullSection),
            SettingsSearchFocus.request!!.keys)
        // 整页条目把它清掉，别的用例拿到的是干净的请求。
        SettingsSearchFocus.open(SettingsSearchIndex.single { it.entryId == SettingsAnchors.ClipboardSyncPage })
        assertNull(SettingsSearchFocus.request)
        val groups = SettingsSearchIndex.single { it.title == "剪贴板分组" && it.target == SettingsRoutes.ClipboardGroups }
        assertEquals(SettingsAnchors.ClipboardGroupsPage, groups.entryId)
        assertNull(groups.anchor)
        val newGroup = SettingsSearchIndex.single { it.title == "新建分组" }
        assertEquals(SettingsAnchors.ClipboardGroupNew, newGroup.anchorId)
        assertEquals(SettingsAnchors.ClipboardGroupsSection, newGroup.sectionId)
        for (title in listOf("导出剪贴板", "导入剪贴板")) {
            val entry = SettingsSearchIndex.single { it.title == title }
            assertTrue(title, entry.titleRes != 0)
            assertNull(title, entry.anchor)
        }
    }

    @Test fun dictionaryTabsCarryTheirOwnAnchors() {
        val tabs = listOf(
            Triple("我的短语", SettingsAnchors.DictionaryPhrases, com.kingzcheung.xime.R.string.settings_smart_dict_tab_phrases),
            Triple("查词", SettingsAnchors.DictionaryLookup, com.kingzcheung.xime.R.string.settings_smart_dict_tab_lookup),
            Triple("删掉的候选", SettingsAnchors.DictionaryDeleted, com.kingzcheung.xime.R.string.settings_smart_dict_tab_deleted),
        )
        for ((title, anchor, titleRes) in tabs) {
            val entry = SettingsSearchIndex.single { it.title == title && it.target == SettingsRoutes.Dictionary }
            assertEquals(title, anchor, entry.anchorId)
            assertEquals(title, titleRes, entry.titleRes)
            assertEquals(title, listOf(com.kingzcheung.xime.R.string.section_smart, com.kingzcheung.xime.R.string.item_dictionary_title),
                entry.pathRes)
            assertNull(title, entry.anchor)
            SettingsSearchFocus.open(entry)
            assertEquals(title, listOf(anchor), SettingsSearchFocus.request!!.keys)
        }
    }

    @Test fun composingPinyinIsNotSearched() {
        // 11-11：编码显示在输入框时，没选字的 wu'hen 不能拿去搜。
        assertEquals("", committedSearchText("wu'hen", TextRange(0, 6)))
        assertEquals("无", committedSearchText("无hen", TextRange(1, 4)))
        assertEquals("无痕", committedSearchText("无痕", null))
        assertEquals("无痕", committedSearchText("无痕", TextRange(2, 2)))
        // 输入法给的范围越界也不崩。
        assertEquals("无", committedSearchText("无h", TextRange(1, 9)))
        // 实际搜的词：拼音搜不到就不拿去搜；整段能搜到（别的输入法边拼英文边搜）照旧。
        assertEquals("", searchTextFor("wu'hen", TextRange(0, 6)))
        assertEquals("字号", searchTextFor("字号", null))
        assertTrue(searchSettings("字号").isNotEmpty())
        assertEquals("字号", searchTextFor("字号", TextRange(1, 2)))
    }

    @Test fun `english screen finds settings by the English names it shows`() {
        // 全部设置条目通过 resolveString 按当前语言标题和路径检索，同时中文照样能搜。
        val fakeEn = mapOf(
            com.kingzcheung.xime.R.string.section_look to "Look",
            com.kingzcheung.xime.R.string.item_theme_title to "Theme & appearance",
            com.kingzcheung.xime.R.string.settings_input_key_text_size_title to "Key label size",
            com.kingzcheung.xime.R.string.settings_home_typing_stats_title to "Typing stats",
            com.kingzcheung.xime.R.string.section_smart to "Smart",
            com.kingzcheung.xime.R.string.settings_app_language to "Language · 语言",
            com.kingzcheung.xime.R.string.section_system to "System",
            com.kingzcheung.xime.R.string.item_other_title to "More settings",
            com.kingzcheung.xime.R.string.item_about_title to "About CyIME",
            com.kingzcheung.xime.R.string.settings_about_feedback_title to "Report a problem",
            com.kingzcheung.xime.R.string.settings_about_storage_title to "Storage",
            com.kingzcheung.xime.R.string.settings_about_github_issues_title to "GitHub Issues",
            com.kingzcheung.xime.R.string.item_speech_title to "Speech to text",
            com.kingzcheung.xime.R.string.settings_smart_speech_correction_title to "Voice correction",
        )
        assertTrue(searchSettings("theme", resolveString = { fakeEn[it].orEmpty() }).any { it.title == "主题与外观" })
        assertTrue(searchSettings("key label", resolveString = { fakeEn[it].orEmpty() }).any { it.title == "按键字号" })
        assertTrue(searchSettings("主题", resolveString = { fakeEn[it].orEmpty() }).any { it.title == "主题与外观" })
        assertFalse(searchSettings("appearance").any { it.title == "主题与外观" })
        val resResults = searchSettings("Typing stats", resolveString = { fakeEn[it].orEmpty() })
        assertTrue(resResults.any { it.entryId == SettingsAnchors.HomeTypingStats })
        val langResults = searchSettings("More settings", resolveString = { fakeEn[it].orEmpty() })
        assertTrue(langResults.any { it.anchorId == SettingsAnchors.OtherAppLanguage })
        val feedbackResults = searchSettings("Report a problem", resolveString = { fakeEn[it].orEmpty() })
        assertTrue(feedbackResults.any { it.entryId == SettingsAnchors.AboutFeedback })
        val issuesResults = searchSettings("GitHub Issues", resolveString = { fakeEn[it].orEmpty() })
        assertTrue(issuesResults.any { it.anchorId == SettingsAnchors.FeedbackGithubIssues })
        val voiceCorrResults = searchSettings("Voice correction", resolveString = { fakeEn[it].orEmpty() })
        assertTrue(voiceCorrResults.any { it.anchorId == SettingsAnchors.SpeechCorrection })
    }

    @Test fun everySearchEntryHasResourceTitleAndPath() {
        val missingTitle = SettingsSearchIndex.filter { it.titleRes == 0 }.map { it.title }
        val missingPath = SettingsSearchIndex.filter { it.pathRes.isEmpty() }.map { it.title }
        assertEquals("搜索索引条目缺少 titleRes", emptyList<String>(), missingTitle)
        assertEquals("搜索索引条目缺少 pathRes", emptyList<String>(), missingPath)
    }

    @Test fun liquidGlassStrengthHasItsOwnAnchorAndEnglishName() {
        val entry = SettingsSearchIndex.single { it.title == "液态玻璃强度" }
        assertEquals(SettingsRoutes.Theme, entry.target)
        assertEquals(SettingsAnchors.ThemeLiquidGlassStrength, entry.anchorId)
        assertEquals(com.kingzcheung.xime.R.string.settings_theme_liquid_glass_strength_title, entry.titleRes)
        assertTrue(entry.pathRes.isNotEmpty())
        // 迁移后英文名走资源，不再依赖 en.tsv 里的「液态玻璃强度」。
        val strings = mapOf(
            com.kingzcheung.xime.R.string.settings_theme_liquid_glass_strength_title to "Liquid glass strength",
            com.kingzcheung.xime.R.string.section_look to "Look",
            com.kingzcheung.xime.R.string.item_theme_title to "Theme & appearance",
        )
        assertTrue(searchSettings("Liquid glass strength", resolveString = { strings[it].orEmpty() })
            .any { it.anchorId == SettingsAnchors.ThemeLiquidGlassStrength })
    }

    /** Batch 6B1：智能联想页整组带稳定锚点和资源标题，行不在时落到所在组。 */
    @Test fun predictionRowsCarryTheirOwnAnchors() {
        val rows = listOf(
            Triple("中文上屏联想", SettingsAnchors.PredictionChinese,
                com.kingzcheung.xime.R.string.settings_smart_prediction_chinese_title),
            Triple("空格上屏联想候选", SettingsAnchors.PredictionSpaceCommit,
                com.kingzcheung.xime.R.string.settings_smart_prediction_space_commit_title),
            Triple("联想方式", SettingsAnchors.PredictionMode,
                com.kingzcheung.xime.R.string.settings_smart_prediction_mode_title),
            Triple("无痕模式", SettingsAnchors.PredictionIncognito,
                com.kingzcheung.xime.R.string.settings_smart_prediction_incognito_title),
            Triple("删掉刚打的词不学习", SettingsAnchors.PredictionUnlearnRejected,
                com.kingzcheung.xime.R.string.settings_smart_prediction_unlearn_title),
            Triple("锁定词序", SettingsAnchors.PredictionLockWordOrder,
                com.kingzcheung.xime.R.string.settings_smart_prediction_lock_order_title),
            Triple("学习标记", SettingsAnchors.PredictionLearnedMark,
                com.kingzcheung.xime.R.string.settings_smart_prediction_learned_mark_title),
            Triple("用户学习数据", SettingsAnchors.PredictionLearningDataSection,
                com.kingzcheung.xime.R.string.settings_smart_prediction_data_section),
        )
        for ((title, anchor, titleRes) in rows) {
            val entry = SettingsSearchIndex.single { it.title == title && it.target == SettingsRoutes.SmartPrediction }
            assertEquals(title, anchor, entry.anchorId)
            assertEquals(title, titleRes, entry.titleRes)
            assertNull(title, entry.anchor)
            assertEquals(title, listOf(com.kingzcheung.xime.R.string.section_smart,
                com.kingzcheung.xime.R.string.item_prediction_title), entry.pathRes)
        }
        assertEquals(SettingsAnchors.PredictionIncognitoSection,
            SettingsSearchIndex.single { it.anchorId == SettingsAnchors.PredictionUnlearnRejected }.sectionId)
        assertEquals(SettingsAnchors.PredictionBehaviorSection,
            SettingsSearchIndex.single { it.anchorId == SettingsAnchors.PredictionMode }.sectionId)
        // 迁移后英文名走资源，不再依赖 en.tsv 里的「联想方式」。
        val strings = mapOf(
            com.kingzcheung.xime.R.string.settings_smart_prediction_mode_title to "Prediction mode",
            com.kingzcheung.xime.R.string.section_smart to "Smart",
            com.kingzcheung.xime.R.string.item_prediction_title to "Smart prediction",
        )
        assertTrue(searchSettings("Prediction mode", resolveString = { strings[it].orEmpty() })
            .any { it.anchorId == SettingsAnchors.PredictionMode })
    }

    /** Batch 6B2：语音转文本页整组带稳定锚点、资源标题和所在组；英文名走资源，不再依赖 en.tsv。 */
    @Test fun speechRowsCarryTheirOwnAnchors() {
        val rows = listOf(
            Triple("屏蔽外放音", SettingsAnchors.SpeechOtherAudio,
                com.kingzcheung.xime.R.string.settings_smart_speech_other_audio_title),
            Triple("连续语音", SettingsAnchors.SpeechPillResume,
                com.kingzcheung.xime.R.string.settings_smart_speech_pill_resume_title),
            Triple("隔空输入", SettingsAnchors.SpeechRemoteTyping,
                com.kingzcheung.xime.R.string.settings_smart_speech_remote_title),
            Triple("用蓝牙耳机的麦克风", SettingsAnchors.SpeechBluetoothMic,
                com.kingzcheung.xime.R.string.settings_smart_speech_bluetooth_title),
            Triple("保存语音调优录音", SettingsAnchors.SpeechTuningRecord,
                com.kingzcheung.xime.R.string.settings_smart_speech_tuning_title),
            Triple("本地识别后在线校正", SettingsAnchors.SpeechCorrectionToggle,
                com.kingzcheung.xime.R.string.settings_smart_speech_correction_toggle_title),
            Triple("校正等待上限", SettingsAnchors.SpeechCorrectionTimeout,
                com.kingzcheung.xime.R.string.settings_smart_speech_correction_timeout_title),
            Triple("在线语音", SettingsAnchors.SpeechOnlineSection,
                com.kingzcheung.xime.R.string.settings_smart_speech_online_section),
            Triple("上面填的接口", SettingsAnchors.SpeechOnlineRoute,
                com.kingzcheung.xime.R.string.settings_smart_speech_route_builtin_title),
            Triple("优先使用在线语音", SettingsAnchors.SpeechOnlinePrefer,
                com.kingzcheung.xime.R.string.settings_smart_speech_online_prefer_title),
        )
        for ((title, anchor, titleRes) in rows) {
            val entry = SettingsSearchIndex.single { it.title == title && it.target == SettingsRoutes.SpeechToText }
            assertEquals(title, anchor, entry.anchorId)
            assertEquals(title, titleRes, entry.titleRes)
            assertNull(title, entry.anchor)
            assertEquals(title, listOf(com.kingzcheung.xime.R.string.section_smart,
                com.kingzcheung.xime.R.string.item_speech_title), entry.pathRes)
        }
        assertEquals(SettingsAnchors.SpeechInputSection,
            SettingsSearchIndex.single { it.anchorId == SettingsAnchors.SpeechRemoteTyping }.sectionId)
        assertEquals(SettingsAnchors.SpeechOfflineSection,
            SettingsSearchIndex.single { it.anchorId == SettingsAnchors.SpeechTuningRecord }.sectionId)
        assertEquals(SettingsAnchors.SpeechCorrectionOnlineSection,
            SettingsSearchIndex.single { it.anchorId == SettingsAnchors.SpeechCorrectionTimeout }.sectionId)
        assertEquals(SettingsAnchors.SpeechOnlineSection,
            SettingsSearchIndex.single { it.anchorId == SettingsAnchors.SpeechOnlinePrefer }.sectionId)
        val strings = mapOf(
            com.kingzcheung.xime.R.string.settings_smart_speech_online_prefer_title to "Prefer online voice",
            com.kingzcheung.xime.R.string.section_smart to "Smart",
            com.kingzcheung.xime.R.string.item_speech_title to "Speech to text",
        )
        assertTrue(searchSettings("Prefer online voice", resolveString = { strings[it].orEmpty() })
            .any { it.anchorId == SettingsAnchors.SpeechOnlinePrefer })
    }
}
