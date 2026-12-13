package com.kingzcheung.xime.ui.settings

/**
 * 设置搜索与页内跳转的稳定锚点 ID。
 * 迁移后搜索定位、`SettingsJumpText` 与测试标签都依赖这里的 ID，不再绑定中文标题文本。
 */
internal object SettingsAnchors {
    // 设置首页
    const val HomeModelDownload = "settings_home_model_download"
    const val HomeWaitWifi = "settings_home_wait_wifi"
    const val HomeSetupSection = "settings_home_setup"
    const val HomeEnableIme = "settings_home_enable_ime"
    const val HomeSelectIme = "settings_home_select_ime"
    const val HomeSetupGuide = "settings_home_setup_guide"
    const val HomeInputSection = "settings_home_input"
    const val HomeLanguages = "settings_home_languages"
    const val HomeLayouts = "settings_home_layouts"
    const val HomeGestures = "settings_home_gestures"
    const val HomeHardware = "settings_home_hardware"
    const val HomeLookSection = "settings_home_look"
    const val HomeTheme = "settings_home_theme"
    const val HomeCandidates = "settings_home_candidates"
    const val HomeKeyEffect = "settings_home_key_effect"
    const val HomeSmartSection = "settings_home_smart"
    const val HomeDictionary = "settings_home_dictionary"
    const val HomeSmartPrediction = "settings_home_smart_prediction"
    const val HomeSpeech = "settings_home_speech"
    const val HomeHandwriting = "settings_home_handwriting"
    const val HomeTypingStats = "settings_home_typing_stats"
    const val HomeSystemSection = "settings_home_system"
    const val HomeClipboard = "settings_home_clipboard"
    const val HomeExtensions = "settings_home_extensions"
    const val HomeOther = "settings_home_other"
    const val HomeAbout = "settings_home_about"

    // 其他设置
    const val OtherSection = "settings_other_section"
    const val OtherBackup = "settings_other_backup"
    const val OtherPerformance = "settings_other_performance"
    const val OtherAppLanguage = "settings_other_app_language"

    // 关于与问题反馈
    const val AboutProjectSection = "settings_about_project"
    const val AboutRepo = "settings_about_repo"
    const val AboutGithubIssues = "settings_about_github_issues"
    const val AboutDeveloper = "settings_about_developer"
    const val AboutDiagnosticsSection = "settings_about_diagnostics"
    const val AboutReleaseNotes = "settings_about_release_notes"
    const val AboutFeedback = "settings_about_feedback"
    const val AboutStorageSpace = "settings_about_storage_space"
    const val AboutLogViewer = "settings_about_log_viewer"
    const val AboutDocs = "settings_about_docs"
    const val AboutVerboseLogging = "settings_about_verbose_logging"
    const val AboutLegalSection = "settings_about_legal"
    const val AboutPrivacy = "settings_about_privacy"
    const val AboutLicenses = "settings_about_licenses"
    const val AboutCredits = "settings_about_credits"
    const val AboutLaunchAd = "settings_about_launch_ad"
    const val FeedbackTrackerSection = "settings_feedback_tracker"
    const val FeedbackGithubIssues = "settings_feedback_github_issues"

    /** 所有已定义的锚点常量值，供单元测试校验与扫描器识别。 */
    val ALL: Set<String> = setOf(
        HomeModelDownload, HomeWaitWifi, HomeSetupSection, HomeEnableIme, HomeSelectIme,
        HomeSetupGuide, HomeInputSection, HomeLanguages, HomeLayouts, HomeGestures, HomeHardware,
        HomeLookSection, HomeTheme, HomeCandidates, HomeKeyEffect, HomeSmartSection,
        HomeDictionary, HomeSmartPrediction, HomeSpeech, HomeHandwriting, HomeTypingStats,
        HomeSystemSection, HomeClipboard, HomeExtensions, HomeOther, HomeAbout,
        OtherSection, OtherBackup, OtherPerformance, OtherAppLanguage,
        AboutProjectSection, AboutRepo, AboutGithubIssues, AboutDeveloper,
        AboutDiagnosticsSection, AboutReleaseNotes, AboutFeedback, AboutStorageSpace,
        AboutLogViewer, AboutDocs, AboutVerboseLogging, AboutLegalSection,
        AboutPrivacy, AboutLicenses, AboutCredits, AboutLaunchAd,
        FeedbackTrackerSection, FeedbackGithubIssues,
    )

    /** 迁移过渡期映射：旧中文标题 -> 稳定锚点 ID。 */
    val LEGACY_TITLE_TO_ANCHOR: Map<String, String> = mapOf(
        "模型下载" to HomeModelDownload,
        "等连上 Wi-Fi 再下载模型" to HomeWaitWifi,
        "配置选择" to HomeSetupSection,
        "启用输入法" to HomeEnableIme,
        "选择输入法" to HomeSelectIme,
        "按设备推荐配置" to HomeSetupGuide,
        "输入" to HomeInputSection,
        "语言与方案" to HomeLanguages,
        "键盘布局" to HomeLayouts,
        "按键与手势" to HomeGestures,
        "物理键盘" to HomeHardware,
        "外观" to HomeLookSection,
        "主题与外观" to HomeTheme,
        "候选词" to HomeCandidates,
        "按键效果" to HomeKeyEffect,
        "智能" to HomeSmartSection,
        "词库" to HomeDictionary,
        "智能联想" to HomeSmartPrediction,
        "语音转文本" to HomeSpeech,
        "手写" to HomeHandwriting,
        "打字统计" to HomeTypingStats,
        "系统" to HomeSystemSection,
        "剪贴板" to HomeClipboard,
        "扩展" to HomeExtensions,
        "其他设置" to HomeOther,
        "关于 CyIME" to HomeAbout,
        "备份与恢复" to OtherBackup,
        "性能与省电" to OtherPerformance,
        "界面语言" to OtherAppLanguage,
    )

    fun isDefined(id: String): Boolean = id in ALL
}
