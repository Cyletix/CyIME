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

    // 引导 / 更新 / 模型 (Batch 2)
    const val HomeUpdateNoticeSection = "settings_home_update_notice_section"
    const val HomeUpdateNotice = "settings_home_update_notice"
    const val HomeReleaseNoticeSection = "settings_home_release_notice_section"
    const val HomeReleaseNotice = "settings_home_release_notice"
    const val AboutUpdateSection = "settings_about_update_section"
    const val AboutCheckUpdate = "settings_about_check_update"
    const val AboutSwitchEdition = "settings_about_switch_edition"
    const val AboutAutoUpdate = "settings_about_auto_update"
    const val ReleaseNotesPromptSection = "settings_release_notes_prompt_section"
    const val ReleaseNotesPrompt = "settings_release_notes_prompt"
    const val ModelInstalledSection = "settings_model_installed_section"
    const val ModelAutoUpdateSection = "settings_model_auto_update_section"
    const val ModelAutoUpdate = "settings_model_auto_update"
    const val ModelRouteSection = "settings_model_route_section"
    const val ModelImportSection = "settings_model_import_section"
    const val SpeechChineseSection = "settings_speech_chinese_section"
    const val SpeechWholeSentence = "settings_speech_whole_sentence"
    const val SpeechAutoPunctuation = "settings_speech_auto_punctuation"
    const val SpeechPauseSpace = "settings_speech_pause_space"
    const val SpeechArabicNumbers = "settings_speech_arabic_numbers"

    // 语言 / 输入 / 方案 (Batch 3)
    const val LanguageSchemesSection = "settings_language_schemes_section"
    const val LanguageImportSchema = "settings_language_import_schema"
    const val LanguageInstalledSchemas = "settings_language_installed_schemas"
    const val LanguageDoublePinyin = "settings_language_double_pinyin"
    const val LanguageAuxCode = "settings_language_aux_code"
    const val LanguageImportedSection = "settings_language_imported_section"
    const val LanguageInputSection = "settings_language_input_section"
    const val LanguageChineseInput = "settings_language_chinese_input"
    const val LanguageEnglishInput = "settings_language_english_input"
    const val LanguageKeySwitch = "settings_language_key_switch"

    const val LanguageZhOutputSection = "settings_language_zh_output_section"
    const val LanguageCylmLong = "settings_language_cylm_long"
    const val LanguageTraditionalOutput = "settings_language_traditional_output"
    const val LanguageRareCharacters = "settings_language_rare_characters"
    const val LanguageJapaneseKanji = "settings_language_japanese_kanji"
    const val LanguageKoreanHanja = "settings_language_korean_hanja"
    const val LanguageCantoneseChars = "settings_language_cantonese_chars"
    const val LanguageDatetime = "settings_language_datetime"
    const val LanguageCandidateEmoji = "settings_language_candidate_emoji"
    const val LanguageSymbolNames = "settings_language_symbol_names"
    const val LanguageChemicalFormulas = "settings_language_chemical_formulas"
    const val LanguageGreekLetters = "settings_language_greek_letters"

    const val LanguageEnInputSection = "settings_language_en_input_section"
    const val LanguageEnAddress = "settings_language_en_address"
    const val LanguageEnLeaveOnOpen = "settings_language_en_leave_on_open"
    const val LanguageEnAutoSpace = "settings_language_en_auto_space"
    const val LanguageEnCompletion = "settings_language_en_completion"
    const val LanguageEnNextWord = "settings_language_en_next_word"
    const val LanguageEnPunctSpace = "settings_language_en_punct_space"
    const val LanguageEnTypo = "settings_language_en_typo"
    const val LanguageEnCapI = "settings_language_en_cap_i"
    const val LanguageEnEmail = "settings_language_en_email"

    const val DpGeneralSection = "settings_dp_general_section"
    const val DpAbbreviation = "settings_dp_abbreviation"
    const val DpRawPreedit = "settings_dp_raw_preedit"
    const val DpSemicolonOnShift = "settings_dp_semicolon_on_shift"

    const val AuxShapeSection = "settings_aux_shape_section"
    const val AuxShapeTable = "settings_aux_shape_table"
    const val AuxDirect = "settings_aux_direct"
    const val AuxUppercase = "settings_aux_uppercase"
    const val AuxStrokeSection = "settings_aux_stroke_section"
    const val AuxStrokeFilter = "settings_aux_stroke_filter"
    const val AuxStrokeSlide = "settings_aux_stroke_slide"
    const val AuxToneSection = "settings_aux_tone_section"
    const val AuxToneFilter = "settings_aux_tone_filter"
    const val AuxToneDigits = "settings_aux_tone_digits"
    const val AuxGuideSection = "settings_aux_guide_section"
    const val AuxSemicolon = "settings_aux_semicolon"
    const val AuxShowChip = "settings_aux_show_chip"

    const val InputSymbolsSwipe = "settings_input_symbols_swipe"
    const val InputCornerSymbols = "settings_input_corner_symbols"
    const val InputLongPressBubble = "settings_input_long_press_bubble"
    const val InputLongPressDuration = "settings_input_long_press_duration"
    const val InputReverseSwipe = "settings_input_reverse_swipe"
    const val InputCornerHints = "settings_input_corner_hints"
    const val InputSwipeDelete = "settings_input_swipe_delete"
    const val InputDeleteSpeed = "settings_input_delete_speed"
    const val InputReverseDeleteSwipe = "settings_input_reverse_delete_swipe"
    const val InputClearSwipeDistance = "settings_input_clear_swipe_distance"
    const val InputClearComposing = "settings_input_clear_composing"
    const val InputClearBeforeCursor = "settings_input_clear_before_cursor"
    const val InputDeleteSkipsAssoc = "settings_input_delete_skips_assoc"
    const val InputDeleteRecovery = "settings_input_delete_recovery"
    const val InputFlickDisc = "settings_input_flick_disc"
    const val InputKanaHints = "settings_input_kana_hints"
    const val InputEdgeExclusion = "settings_input_edge_exclusion"
    const val InputSpaceHold = "settings_input_space_hold"
    const val InputVoiceSwipeCancel = "settings_input_voice_swipe_cancel"
    const val InputKeyboardSwipeCursor = "settings_input_keyboard_swipe_cursor"
    const val InputBottomLiftCursor = "settings_input_bottom_lift_cursor"
    const val InputCursorStepHaptic = "settings_input_cursor_step_haptic"
    const val InputCursorStepSound = "settings_input_cursor_step_sound"
    const val InputSpaceHoldDuration = "settings_input_space_hold_duration"
    const val InputCursorSwipeLines = "settings_input_cursor_swipe_lines"
    const val InputCursorStepDistance = "settings_input_cursor_step_distance"
    const val InputLangKeyHold = "settings_input_lang_key_hold"
    const val InputSymbolCtrlHold = "settings_input_symbol_ctrl_hold"
    const val InputHwPause = "settings_input_hw_pause"
    const val InputHwLive = "settings_input_hw_live"
    const val InputHwFormulaDelimiter = "settings_input_hw_formula_delimiter"
    const val InputKeyTextSize = "settings_input_key_text_size"
    const val InputBlindTyping = "settings_input_blind_typing"
    const val InputKeyLabelCase = "settings_input_key_label_case"
    const val InputKeySlideSection = "settings_input_key_slide_section"
    const val InputSymbolSwipeDistance = "settings_input_symbol_swipe_distance"
    const val InputLetterSwipeDistance = "settings_input_letter_swipe_distance"
    const val InputSlideCorner = "settings_input_slide_corner"
    const val InputSlideFourteen = "settings_input_slide_fourteen"
    const val InputSlideFlick = "settings_input_slide_flick"
    const val InputSlideGlide = "settings_input_slide_glide"
    const val InputSlideStrokeAssist = "settings_input_slide_stroke_assist"
    const val InputSlideHandwriting = "settings_input_slide_handwriting"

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
        HomeUpdateNoticeSection, HomeUpdateNotice, HomeReleaseNoticeSection, HomeReleaseNotice,
        AboutUpdateSection, AboutCheckUpdate, AboutSwitchEdition, AboutAutoUpdate,
        ReleaseNotesPromptSection, ReleaseNotesPrompt,
        ModelInstalledSection, ModelAutoUpdateSection, ModelAutoUpdate, ModelRouteSection, ModelImportSection,
        SpeechChineseSection, SpeechWholeSentence, SpeechAutoPunctuation, SpeechPauseSpace, SpeechArabicNumbers,
        LanguageSchemesSection, LanguageImportSchema, LanguageInstalledSchemas, LanguageDoublePinyin, LanguageAuxCode,
        LanguageImportedSection, LanguageInputSection, LanguageChineseInput, LanguageEnglishInput, LanguageKeySwitch,
        LanguageZhOutputSection, LanguageCylmLong, LanguageTraditionalOutput, LanguageRareCharacters,
        LanguageJapaneseKanji, LanguageKoreanHanja, LanguageCantoneseChars, LanguageDatetime,
        LanguageCandidateEmoji, LanguageSymbolNames, LanguageChemicalFormulas, LanguageGreekLetters,
        LanguageEnInputSection, LanguageEnAddress, LanguageEnLeaveOnOpen, LanguageEnAutoSpace,
        LanguageEnCompletion, LanguageEnNextWord, LanguageEnPunctSpace, LanguageEnTypo, LanguageEnCapI, LanguageEnEmail,
        DpGeneralSection, DpAbbreviation, DpRawPreedit, DpSemicolonOnShift,
        AuxShapeSection, AuxShapeTable, AuxDirect, AuxUppercase, AuxStrokeSection, AuxStrokeFilter, AuxStrokeSlide,
        AuxToneSection, AuxToneFilter, AuxToneDigits, AuxGuideSection, AuxSemicolon, AuxShowChip,
        InputSymbolsSwipe, InputCornerSymbols, InputLongPressBubble, InputLongPressDuration, InputReverseSwipe,
        InputCornerHints, InputSwipeDelete, InputDeleteSpeed, InputReverseDeleteSwipe, InputClearSwipeDistance,
        InputClearComposing, InputClearBeforeCursor, InputDeleteSkipsAssoc, InputDeleteRecovery,
        InputFlickDisc, InputKanaHints, InputEdgeExclusion, InputSpaceHold, InputVoiceSwipeCancel,
        InputKeyboardSwipeCursor, InputBottomLiftCursor, InputCursorStepHaptic, InputCursorStepSound,
        InputSpaceHoldDuration, InputCursorSwipeLines, InputCursorStepDistance, InputLangKeyHold, InputSymbolCtrlHold,
        InputHwPause, InputHwLive, InputHwFormulaDelimiter, InputKeyTextSize, InputBlindTyping, InputKeyLabelCase,
        InputKeySlideSection, InputSymbolSwipeDistance, InputLetterSwipeDistance,
        InputSlideCorner, InputSlideFourteen, InputSlideFlick, InputSlideGlide, InputSlideStrokeAssist, InputSlideHandwriting,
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
