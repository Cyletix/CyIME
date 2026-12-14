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

    // 键盘布局 / 候选词 / 按键与手势 / 按键技巧 (Batch 4)
    const val LayoutSection = "settings_layout_section"
    const val LayoutSymbolsSection = "settings_layout_symbols_section"
    const val LayoutSplitSection = "settings_layout_split_section"
    const val LayoutSizeSection = "settings_layout_size_section"
    const val LayoutNumberSection = "settings_layout_number_section"
    const val LayoutManage = "settings_layout_manage"
    const val LayoutPerOrientation = "settings_layout_per_orientation"
    const val LayoutKeyEditor = "settings_layout_key_editor"
    const val LayoutPunctuationCandidate = "settings_layout_punctuation_candidate"
    const val LayoutPairedSymbols = "settings_layout_paired_symbols"
    const val LayoutDigitPunctuation = "settings_layout_digit_punctuation"
    const val LayoutEmojiReturn = "settings_layout_emoji_return"
    const val LayoutEnterSends = "settings_layout_enter_sends"
    const val LayoutSplit = "settings_layout_split"
    const val LayoutSplitRightG = "settings_layout_split_right_g"
    const val LayoutFillBlank = "settings_layout_fill_blank"
    const val LayoutWideKeys = "settings_layout_wide_keys"
    const val LayoutEvenMerged = "settings_layout_even_merged"
    const val LayoutZhuyinAligned = "settings_layout_zhuyin_aligned"
    const val LayoutNumberAuto = "settings_layout_number_auto"
    const val LayoutNumberOrder = "settings_layout_number_order"
    const val LayoutNumberSideRail = "settings_layout_number_side_rail"
    const val LayoutNumberRow = "settings_layout_number_row"
    const val LayoutNumberRowHeight = "settings_layout_number_row_height"
    const val LayoutDigitPhrases = "settings_layout_digit_phrases"
    const val LayoutEnglishPhrases = "settings_layout_english_phrases"
    const val LayoutNumberHistory = "settings_layout_number_history"
    const val LayoutExactSwipe = "settings_layout_exact_swipe"
    const val LayoutQwertyPage = "settings_layout_qwerty_page"
    const val LayoutNinePage = "settings_layout_nine_page"
    const val LayoutGlidePage = "settings_layout_glide_page"
    const val LayoutResizePage = "settings_layout_resize_page"
    const val LayoutArrangePage = "settings_layout_arrange_page"
    const val LayoutBottomGapPage = "settings_layout_bottom_gap_page"
    const val LayoutKeyTipsPage = "settings_layout_key_tips_page"
    const val CandidatesCode = "settings_layout_candidates_code"
    const val CandidatesPinyinSection = "settings_layout_candidates_pinyin_section"
    const val CandidatesCorrectionMarks = "settings_layout_candidates_correction_marks"
    const val CandidatesPreeditBar = "settings_layout_candidates_preedit_bar"
    const val CandidatesStyle = "settings_layout_candidates_style"
    const val CandidatesAlign = "settings_layout_candidates_align"
    const val CandidatesBubbleOpacity = "settings_layout_candidates_bubble_opacity"
    const val CandidatesTones = "settings_layout_candidates_tones"
    const val CandidatesLineCorrected = "settings_layout_candidates_line_corrected"
    const val CandidatesTextSize = "settings_layout_candidates_text_size"
    const val CandidatesWeight = "settings_layout_candidates_weight"
    const val CandidatesSpacing = "settings_layout_candidates_spacing"
    const val CandidatesPageSize = "settings_layout_candidates_page_size"
    const val CandidatesButtonsSection = "settings_layout_candidates_buttons_section"
    const val CandidatesNotesSection = "settings_layout_candidates_notes_section"
    const val CandidatesStyleSection = "settings_layout_candidates_style_section"
    const val CandidatesRightKey = "settings_layout_candidates_right_key"
    const val CandidatesSwipeExpand = "settings_layout_candidates_swipe_expand"
    const val CandidatesSwipeDistance = "settings_layout_candidates_swipe_distance"
    const val CandidatesDragEdit = "settings_layout_candidates_drag_edit"
    const val CandidatesCancelKey = "settings_layout_candidates_cancel_key"
    const val CandidatesCancelCross = "settings_layout_candidates_cancel_cross"
    const val CandidatesCommentMode = "settings_layout_candidates_comment_mode"
    const val CandidatesCommentContent = "settings_layout_candidates_comment_content"
    const val CandidatesWubiHints = "settings_layout_candidates_wubi_hints"
    const val GesturesCornerSection = "settings_layout_gestures_corner"
    const val GesturesDelete = "settings_layout_gestures_delete"
    const val GesturesCursor = "settings_layout_gestures_cursor"
    const val GesturesEdge = "settings_layout_gestures_edge"
    const val GesturesTiming = "settings_layout_gestures_timing"
    const val GesturesGuide = "settings_layout_gestures_guide"
    const val LayoutBottomPosition = "settings_layout_bottom_position"
    const val LayoutBottomSection = "settings_layout_bottom_section"
    const val LayoutBottomDiag = "settings_layout_bottom_diag"

    // 26 键 / 九键与 14 键 / 滑行输入 (Batch 4)
    const val QwertyCaseSection = "settings_layout_qwerty_case_section"
    const val QwertyMixedSection = "settings_layout_qwerty_mixed_section"
    const val QwertyArrangeSection = "settings_layout_qwerty_arrange_section"
    const val QwertyCaps = "settings_layout_qwerty_caps"
    const val QwertyMixed = "settings_layout_qwerty_mixed"
    const val QwertyStagger = "settings_layout_qwerty_stagger"
    const val QwertySemicolon = "settings_layout_qwerty_semicolon"
    const val QwertySpacePunct = "settings_layout_qwerty_space_punct"
    const val QwertyCommaKey = "settings_layout_qwerty_comma_key"
    const val QwertyPeriodKey = "settings_layout_qwerty_period_key"
    const val QwertySwapModeKeys = "settings_layout_qwerty_swap"
    const val QwertyBottomSwipe = "settings_layout_qwerty_bottom_swipe"
    const val QwertyCommaSplit = "settings_layout_qwerty_comma_split"
    const val QwertyShiftSplit = "settings_layout_qwerty_shift_split"
    const val QwertyShiftLock = "settings_layout_qwerty_shift_lock"
    const val QwertyLongVowel = "settings_layout_qwerty_long_vowel"
    const val NineMergeZero = "settings_layout_nine_merge_zero"
    const val NineMixedSection = "settings_layout_nine_mixed_section"
    const val NineKeysSection = "settings_layout_nine_keys_section"
    const val NineStrokeSection = "settings_layout_nine_stroke_section"
    const val NineStrokeGlyph = "settings_layout_nine_stroke_glyph"
    const val NineGestureSection = "settings_layout_nine_gesture_section"
    const val NineDoubleSection = "settings_layout_nine_double_section"
    const val NineSpaceZero = "settings_layout_nine_space_zero"
    const val NineFlick = "settings_layout_nine_flick"
    const val NineKeyEditor = "settings_layout_nine_key_editor"
    const val NineDragDistance = "settings_layout_nine_drag_distance"
    const val NineDoubleLetter = "settings_layout_nine_double_letter"
    const val NineFlickDiscGroup = "settings_layout_nine_flick_disc"
    const val GlideEnglish = "settings_layout_glide_en"
    const val GlideChinese = "settings_layout_glide_zh"
    const val GlideT9 = "settings_layout_glide_t9"
    const val GlideSection = "settings_layout_glide_section"
    const val GlideOptionsSection = "settings_layout_glide_options_section"
    const val GlideContributeSection = "settings_layout_glide_contribute_section"
    const val GlidePreview = "settings_layout_glide_preview"
    const val GlideDelete = "settings_layout_glide_delete"

    // 拼音纠错 / 模糊音 (Batch 4，显示在中文输入页)
    const val TypoSection = "settings_layout_typo_section"
    const val TypoNeighbor = "settings_layout_typo_neighbor"
    const val TypoNeighborStrength = "settings_layout_typo_neighbor_strength"
    const val TypoDouble = "settings_layout_typo_double"
    const val TypoTransposition = "settings_layout_typo_transposition"
    const val TypoExtra = "settings_layout_typo_extra"
    const val TypoOmission = "settings_layout_typo_omission"
    const val TypoT9 = "settings_layout_typo_t9"
    const val TypoT9Strength = "settings_layout_typo_t9_strength"
    const val FuzzySection = "settings_layout_fuzzy"
    const val FuzzyT9 = "settings_layout_fuzzy_t9"
    const val FuzzyDouble = "settings_layout_fuzzy_double"

    // 自定义按键 / 物理键盘 / 按键外观 (Batch 4)
    const val KeyHowToType = "settings_keys_how_to_type"
    const val KeyShownSection = "settings_keys_shown_section"
    const val KeyCornerOpacity = "settings_keys_corner_opacity"
    const val KeyT9Swipe = "settings_keys_t9_swipe"
    const val HwCtrlSpace = "settings_keys_hw_ctrl_space"
    const val HwShiftTap = "settings_keys_hw_shift_tap"
    const val HwShortcuts = "settings_keys_hw_shortcuts"
    const val HwShortcutsItem = "settings_keys_hw_shortcuts_item"
    const val HwPaging = "settings_keys_hw_paging"
    const val HwArrowKeys = "settings_keys_hw_arrow"
    const val HwPageMinus = "settings_keys_hw_page_minus"
    const val HwPageBrackets = "settings_keys_hw_page_brackets"
    const val HwPageComma = "settings_keys_hw_page_comma"
    const val HwScreenKeyboard = "settings_keys_hw_screen_keyboard"
    const val HwToolbarShow = "settings_keys_hw_toolbar_show"
    const val HwPosition = "settings_keys_hw_position"
    const val HwArrangeInline = "settings_keys_hw_arrange_inline"
    const val HwBottomRowButtons = "settings_keys_hw_bottom_row_buttons"
    const val HwButtonsSection = "settings_keys_hw_buttons"
    const val HwExpand = "settings_keys_hw_expand"
    const val HwPunctuation = "settings_keys_hw_punctuation"
    const val HwEmoji = "settings_keys_hw_emoji"
    const val HwClipboardButton = "settings_keys_hw_clipboard_button"
    const val HwVoice = "settings_keys_hw_voice"
    const val HwHandwriting = "settings_keys_hw_handwriting"
    const val HwSettingsButton = "settings_keys_hw_settings_button"
    const val HwCustomSymbols = "settings_keys_hw_custom_symbols"
    const val HwCollapseKeep = "settings_keys_hw_collapse_keep"
    const val HwFollowCursor = "settings_keys_hw_follow_cursor"
    const val HwAssociation = "settings_keys_hw_association"
    const val HwAvoid = "settings_keys_hw_avoid"
    const val HwDock = "settings_keys_hw_dock"
    const val HwBottomBar = "settings_keys_hw_bottom_bar"
    const val HwLockPosition = "settings_keys_hw_lock_position"
    const val HwMouseSide = "settings_keys_hw_mouse_side"
    const val HwGamepad = "settings_keys_hw_gamepad"
    const val HwPassthrough = "settings_keys_hw_passthrough"
    const val HwPerApp = "settings_keys_hw_per_app"
    const val KeyDpH = "settings_keys_dp_hints"
    const val KeyHideFunctionHints = "settings_keys_hide_function_hints"
    const val KeyPressBubble = "settings_keys_press_bubble"
    const val KeyAppearance = "settings_keys_appearance"
    const val KeyAppearanceSection = "settings_keys_appearance_section"
    const val KeyTopStyle = "settings_keys_top_style"
    const val KeyBottomStyle = "settings_keys_bottom_style"

    // 主题与外观 (Batch 5)
    const val ThemeDisplayMode = "settings_theme_display_mode"
    const val ThemeMaterialSection = "settings_theme_material_section"
    const val ThemeGlassEffect = "settings_theme_glass_effect"
    const val ThemeLiquidGlassStrength = "settings_theme_liquid_glass_strength"
    const val ThemeGlassSettings = "settings_theme_glass_settings"
    const val ThemeSchemesSection = "settings_theme_schemes_section"
    const val ThemeBackgroundSection = "settings_theme_background_section"
    const val ThemeBackgroundOwnImage = "settings_theme_background_own_image"
    const val ThemeBackgroundSlides = "settings_theme_background_slides"
    const val ThemeVeilLight = "settings_theme_veil_light"
    const val ThemeVeilDark = "settings_theme_veil_dark"
    const val ThemeBackgroundMotion = "settings_theme_background_motion"
    const val ThemeMotionEffects = "settings_theme_motion_effects"
    const val ThemeVisualStyle = "settings_theme_visual_style"
    const val ThemeKeyShape = "settings_theme_key_shape"
    const val ThemeIconsSection = "settings_theme_icons_section"
    const val ThemeIcons = "settings_theme_icons"
    const val ThemeIconsChoice = "settings_theme_icons_choice"
    const val ThemeIconsFrame = "settings_theme_icons_frame_section"
    const val ThemeIconsStyle = "settings_theme_icons_style_section"

    // 按键效果 (Batch 5)
    const val EffectSoundSection = "settings_theme_effect_sound_section"
    const val EffectSoundEnabled = "settings_theme_effect_sound_enabled"
    const val EffectSoundStyle = "settings_theme_effect_sound_style"
    const val EffectSoundVolume = "settings_theme_effect_sound_volume"
    const val EffectSoundCapturable = "settings_theme_effect_sound_capturable"
    const val EffectHapticSection = "settings_theme_effect_haptic_section"
    const val EffectHapticMode = "settings_theme_effect_haptic_mode"
    const val EffectHapticKeyUp = "settings_theme_effect_haptic_key_up"
    const val EffectHapticPress = "settings_theme_effect_haptic_press"
    const val EffectHapticLongPress = "settings_theme_effect_haptic_long_press"
    const val EffectFaceLightSection = "settings_theme_effect_face_light_section"
    const val EffectMotionSection = "settings_theme_effect_motion_section"
    const val EffectKeyBounce = "settings_theme_effect_key_bounce"
    const val EffectGapLight = "settings_theme_effect_gap_light"

    // 性能代价说明 (Batch 5C)
    const val PerformanceCostSection = "settings_performance_cost_section"

    // 性能与省电页 (Batch 7D1)
    const val PerformanceTierSection = "settings_performance_tier_section"
    const val PerformanceCpu = "settings_performance_cpu"
    const val PerformanceBackgroundSection = "settings_performance_background_section"
    const val PerformanceBackgroundKeep = "settings_performance_background_keep"
    const val PerformanceDetailSection = "settings_performance_detail_section"
    const val PerformanceRefinerIdle = "settings_performance_refiner_idle"
    const val PerformanceEngineIdle = "settings_performance_engine_idle"
    const val PerformanceModelSection = "settings_performance_model_section"
    const val PerformanceModelSetupGuide = "settings_performance_model_setup_guide"

    // 打字统计页 (Batch 7D2；页入口仍用首页的 HomeTypingStats)
    const val TypingStatsSettingsSection = "settings_performance_stats_settings_section"
    const val TypingStatsRecord = "settings_performance_stats_record"

    // 分类词库 (Batch 6A1)
    const val CellDictionaryPage = "settings_smart_cell_dictionaries_page"
    const val CellSettingsSection = "settings_smart_cell_settings_section"
    const val CellAutoUpdate = "settings_smart_cell_auto_update"
    const val CellEnglishCandidates = "settings_smart_cell_english_candidates"

    // 词库页的四个标签 (Batch 6A2)
    const val DictionaryPhrases = "settings_smart_dict_phrases"
    const val DictionaryLookup = "settings_smart_dict_lookup"
    const val DictionaryDeleted = "settings_smart_dict_deleted"

    // 错词反馈 / 贡献词库 (Batch 6A2b)
    const val DictionaryContribute = "settings_smart_dict_contribute_page"
    const val TypoReportPage = "settings_smart_dict_typo_page"
    const val TypoReportAutoRecord = "settings_smart_dict_typo_auto_record"

    // 智能联想页 (Batch 6B1)
    const val PredictionSwitchesSection = "settings_smart_prediction_switches_section"
    const val PredictionChinese = "settings_smart_prediction_chinese"
    const val PredictionBehaviorSection = "settings_smart_prediction_behavior_section"
    const val PredictionSpaceCommit = "settings_smart_prediction_space_commit"
    const val PredictionMode = "settings_smart_prediction_mode"
    const val PredictionIncognitoSection = "settings_smart_prediction_incognito_section"
    const val PredictionIncognito = "settings_smart_prediction_incognito"
    const val PredictionUnlearnRejected = "settings_smart_prediction_unlearn_rejected"
    const val PredictionLockWordOrder = "settings_smart_prediction_lock_word_order"
    const val PredictionLearnedMark = "settings_smart_prediction_learned_mark"
    const val PredictionLearningDataSection = "settings_smart_prediction_learning_data_section"

    // 语音转文本页 (Batch 6B2；语音总开关仍用首页的 HomeSpeech)
    const val SpeechInputSection = "settings_smart_speech_input_section"
    const val SpeechOtherAudio = "settings_smart_speech_other_audio"
    const val SpeechPillResume = "settings_smart_speech_pill_resume"
    const val SpeechBluetoothMic = "settings_smart_speech_bluetooth_mic"
    const val SpeechRemoteTyping = "settings_smart_speech_remote_typing"
    const val SpeechChoiceSection = "settings_smart_speech_choice_section"
    const val SpeechPunctuationSection = "settings_smart_speech_punctuation_section"
    const val SpeechNumbersSection = "settings_smart_speech_numbers_section"
    const val SpeechCorrectionSection = "settings_smart_speech_correction_section"
    const val SpeechCorrection = "settings_smart_speech_correction"
    const val SpeechOfflineSection = "settings_smart_speech_offline_section"
    const val SpeechTuningRecord = "settings_smart_speech_tuning_record"
    const val SpeechCorrectionOnlineSection = "settings_smart_speech_correction_online_section"
    const val SpeechCorrectionToggle = "settings_smart_speech_correction_toggle"
    const val SpeechCorrectionTimeout = "settings_smart_speech_correction_timeout"
    const val SpeechOnlineSection = "settings_smart_speech_online_section"
    const val SpeechOnlineRoute = "settings_smart_speech_online_route"
    const val SpeechOnlinePrefer = "settings_smart_speech_online_prefer"

    // 手写页 / 手写训练 / 贡献手写样本 (Batch 6C1)
    const val HandwritingModelsSection = "settings_smart_handwriting_models_section"
    const val HandwritingModels = "settings_smart_handwriting_models_installed"
    const val HandwritingImproveSection = "settings_smart_handwriting_improve_section"
    const val HandwritingTrainingPage = "settings_smart_handwriting_training_page"
    const val HandwritingContributePage = "settings_smart_handwriting_contribute_page"

    // 贡献滑行轨迹 (Batch 6C2)
    const val GlideContributePage = "settings_smart_glide_contribute_page"
    const val GlideAutoContribute = "settings_smart_glide_auto_contribute"
    const val GlideChoiceRow = "settings_smart_glide_choice"

    // 剪贴板面板 (Batch 7A1；分组、同步页、导出导入对话框属 7A2)
    const val ClipboardSyncPage = "settings_clipboard_sync_page"
    const val ClipboardLookSection = "settings_clipboard_look"
    const val ClipboardLayout = "settings_clipboard_layout"
    const val ClipboardPreviewLines = "settings_clipboard_preview_lines"
    const val ClipboardTextSize = "settings_clipboard_text_size"
    const val ClipboardRecentImages = "settings_clipboard_recent_images"
    const val ClipboardHistorySection = "settings_clipboard_history"
    const val ClipboardMaxCount = "settings_clipboard_max_count"
    const val ClipboardKeepDays = "settings_clipboard_keep_days"
    const val ClipboardImageCache = "settings_clipboard_image_cache"
    const val ClipboardPasteSection = "settings_clipboard_paste"
    const val ClipboardKeepBar = "settings_clipboard_keep_bar"
    const val ClipboardShowInBar = "settings_clipboard_show_in_bar"
    const val ClipboardCloseAfterPaste = "settings_clipboard_close_after_paste"
    const val ClipboardPasteToTop = "settings_clipboard_paste_to_top"
    const val ClipboardPrivacySection = "settings_clipboard_privacy"
    const val ClipboardVerificationSection = "settings_clipboard_verification"
    const val ClipboardSmsCode = "settings_clipboard_sms_code"
    const val ClipboardSmsSend = "settings_clipboard_sms_send"
    const val ClipboardSensitiveSection = "settings_clipboard_sensitive_section"
    const val ClipboardSensitive = "settings_clipboard_sensitive"
    const val ClipboardSyncSection = "settings_clipboard_sync"

    // 剪贴板同步页 / 分组页 / 导出导入 (Batch 7A2)
    const val ClipboardSyncServicesSection = "settings_clipboard_sync_services_section"
    const val ClipboardSyncWebdavSection = "settings_clipboard_sync_webdav_section"
    const val ClipboardSyncWebdav = "settings_clipboard_sync_webdav"
    const val ClipboardSyncEnableSection = "settings_clipboard_sync_enable_section"
    const val ClipboardSyncEnable = "settings_clipboard_sync_enable"
    const val ClipboardSyncPullSection = "settings_clipboard_sync_pull_section"
    const val ClipboardSyncPullInterval = "settings_clipboard_sync_pull_interval"
    const val ClipboardSyncKeepPulling = "settings_clipboard_sync_keep_pulling"
    const val ClipboardSyncDevicesSection = "settings_clipboard_sync_devices_section"
    const val ClipboardSyncMineSection = "settings_clipboard_sync_mine_section"
    const val ClipboardSyncDeviceSync = "settings_clipboard_sync_device_sync"
    const val ClipboardSyncAddDeviceSection = "settings_clipboard_sync_add_device_section"
    const val ClipboardSyncHostSection = "settings_clipboard_sync_host_section"
    const val ClipboardSyncRelaySection = "settings_clipboard_sync_relay_section"
    const val ClipboardSyncRelay = "settings_clipboard_sync_relay"
    const val ClipboardGroupsPage = "settings_clipboard_groups_page"
    const val ClipboardGroupsSection = "settings_clipboard_groups_section"
    const val ClipboardGroupNew = "settings_clipboard_group_new"
    const val ClipboardExport = "settings_clipboard_export"
    const val ClipboardImport = "settings_clipboard_import"

    // 备份与恢复 / WebDAV 同步与备份 (Batch 7B)
    const val BackupContentsSection = "settings_backup_contents_section"
    const val BackupIncludePersonal = "settings_backup_include_personal"
    const val BackupIncludeClipboard = "settings_backup_include_clipboard"
    const val BackupZipSection = "settings_backup_zip_section"
    const val BackupKeysSection = "settings_backup_keys_section"
    const val BackupManagePresets = "settings_backup_manage_presets"
    const val BackupPortableSection = "settings_backup_portable_section"
    const val BackupCloudSection = "settings_backup_cloud_section"
    const val BackupCloudEntry = "settings_backup_cloud_entry"
    const val WebDavPage = "settings_backup_webdav_page"
    const val WebDavServerSection = "settings_backup_webdav_server_section"
    const val WebDavCloudSection = "settings_backup_webdav_cloud_section"
    const val WebDavIncludePersonal = "settings_backup_webdav_include_personal"
    const val WebDavIncludeClipboard = "settings_backup_webdav_include_clipboard"
    // 跨端备份合并对话框的三个选项（不在设置页上，见 SettingsSearchExempt）
    const val BackupMergeInput = "settings_backup_merge_input"
    const val BackupMergeDisplay = "settings_backup_merge_display"
    const val BackupMergePersonal = "settings_backup_merge_personal"

    // 扩展市场（Batch 7C1）
    const val MarketSchemesTab = "settings_extensions_market_schemes_tab"
    const val MarketModelsTab = "settings_extensions_market_models_tab"
    const val MarketPluginsTab = "settings_extensions_plugin_market_tab"
    const val MarketBuiltinSchemes = "settings_extensions_market_builtin_schemes"
    const val MarketInstalledSection = "settings_extensions_market_installed_section"

    // 已安装插件页 / 插件配置页（Batch 7C2）
    const val PluginsPage = "settings_extensions_plugin_page_installed"
    const val PluginMarketEntry = "settings_extensions_plugin_page_market"
    const val PluginInstallFile = "settings_extensions_plugin_page_install_file"
    const val PluginPageEnable = "settings_extensions_plugin_page_enable"

    // 字幕插件页里的字幕设置（Batch 8A1）
    const val CaptionSettingsPage = "settings_caption_page"
    const val CaptionSettingsSection = "settings_caption_section"
    const val CaptionDesktopIcon = "settings_caption_desktop_icon"
    const val CaptionAutoSave = "settings_caption_autosave"
    const val CaptionKeepThreeDays = "settings_caption_keep_three_days"
    const val CaptionNameVibrate = "settings_caption_name_vibrate"
    const val CaptionFloat = "settings_caption_float"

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
        LayoutManage, LayoutPerOrientation, LayoutKeyEditor, LayoutPunctuationCandidate, LayoutPairedSymbols,
        LayoutDigitPunctuation, LayoutEmojiReturn, LayoutEnterSends,
        LayoutSplit, LayoutSplitRightG, LayoutFillBlank, LayoutWideKeys, LayoutEvenMerged, LayoutZhuyinAligned,
        LayoutNumberAuto, LayoutNumberOrder, LayoutNumberSideRail, LayoutNumberRow, LayoutNumberRowHeight,
        LayoutDigitPhrases, LayoutEnglishPhrases, LayoutNumberHistory, LayoutExactSwipe,
        LayoutSection, LayoutSymbolsSection, LayoutSplitSection, LayoutSizeSection, LayoutNumberSection,
        LayoutQwertyPage, LayoutNinePage, LayoutGlidePage, LayoutResizePage, LayoutArrangePage,
        LayoutBottomGapPage, LayoutKeyTipsPage,
        LayoutSection, LayoutSymbolsSection, LayoutSplitSection, LayoutSizeSection, LayoutNumberSection,
        CandidatesPinyinSection, CandidatesCorrectionMarks,
        CandidatesCode, CandidatesPreeditBar, CandidatesStyle, CandidatesAlign, CandidatesBubbleOpacity,
        CandidatesTones, CandidatesLineCorrected, CandidatesTextSize, CandidatesWeight, CandidatesSpacing,
        CandidatesPageSize, CandidatesRightKey, CandidatesSwipeExpand, CandidatesSwipeDistance, CandidatesDragEdit,
        CandidatesCancelKey, CandidatesCancelCross, CandidatesCommentMode, CandidatesCommentContent, CandidatesWubiHints,
        CandidatesButtonsSection, CandidatesNotesSection, CandidatesStyleSection,
        GesturesCornerSection, GesturesDelete, GesturesCursor, GesturesEdge, GesturesTiming, GesturesGuide,
        LayoutBottomPosition, LayoutBottomSection, LayoutBottomDiag,
        QwertyCaps, QwertyMixed, QwertyStagger, QwertySemicolon, QwertySpacePunct, QwertyCommaKey, QwertyPeriodKey,
        QwertySwapModeKeys, QwertyBottomSwipe, QwertyCommaSplit, QwertyShiftSplit, QwertyShiftLock, QwertyLongVowel,
        QwertyCaseSection, QwertyMixedSection, QwertyArrangeSection,
        NineMergeZero, NineSpaceZero, NineFlick, NineKeyEditor, NineDragDistance, NineDoubleLetter, NineFlickDiscGroup,
        NineMixedSection, NineKeysSection, NineStrokeSection, NineGestureSection, NineDoubleSection,
        GlideEnglish, GlideChinese, GlideT9, GlidePreview, GlideDelete,
        GlideSection, GlideOptionsSection, GlideContributeSection,
        TypoNeighbor, TypoNeighborStrength, TypoDouble, TypoTransposition, TypoExtra, TypoOmission,
        TypoT9, TypoT9Strength, FuzzySection, FuzzyT9, FuzzyDouble,
        TypoSection, NineStrokeGlyph,
        KeyHowToType, KeyShownSection, KeyCornerOpacity, KeyT9Swipe,
        HwCtrlSpace, HwShiftTap, HwShortcuts, HwShortcutsItem, HwPaging, HwArrowKeys,
        HwPageMinus, HwPageBrackets, HwPageComma, HwScreenKeyboard, HwToolbarShow, HwPosition,
        HwButtonsSection, HwExpand, HwPunctuation, HwEmoji, HwClipboardButton, HwVoice, HwHandwriting,
        HwSettingsButton, HwCustomSymbols, HwCollapseKeep, HwFollowCursor, HwAssociation, HwAvoid,
        HwDock, HwBottomBar, HwLockPosition, HwMouseSide, HwGamepad, HwPassthrough, HwPerApp,
        HwArrangeInline, HwBottomRowButtons,
        KeyDpH, KeyHideFunctionHints, KeyPressBubble, KeyTopStyle, KeyBottomStyle,
        KeyAppearance, KeyAppearanceSection,
        ThemeDisplayMode, ThemeMaterialSection, ThemeGlassEffect, ThemeLiquidGlassStrength, ThemeGlassSettings,
        ThemeSchemesSection, ThemeBackgroundSection, ThemeBackgroundOwnImage, ThemeBackgroundSlides,
        ThemeVeilLight, ThemeVeilDark, ThemeBackgroundMotion, ThemeMotionEffects, ThemeVisualStyle,
        ThemeKeyShape, ThemeIconsSection, ThemeIcons, ThemeIconsChoice, ThemeIconsFrame, ThemeIconsStyle,
        EffectSoundSection, EffectSoundEnabled, EffectSoundStyle, EffectSoundVolume, EffectSoundCapturable,
        EffectHapticSection, EffectHapticMode, EffectHapticKeyUp, EffectHapticPress, EffectHapticLongPress,
        EffectFaceLightSection, EffectMotionSection, EffectKeyBounce, EffectGapLight,
        PerformanceCostSection,
        PerformanceTierSection, PerformanceCpu, PerformanceBackgroundSection, PerformanceBackgroundKeep,
        PerformanceDetailSection, PerformanceRefinerIdle, PerformanceEngineIdle,
        PerformanceModelSection, PerformanceModelSetupGuide,
        TypingStatsSettingsSection, TypingStatsRecord,
        CellDictionaryPage, CellSettingsSection, CellAutoUpdate, CellEnglishCandidates,
        DictionaryPhrases, DictionaryLookup, DictionaryDeleted,
        DictionaryContribute, TypoReportPage, TypoReportAutoRecord,
        PredictionSwitchesSection, PredictionChinese, PredictionBehaviorSection, PredictionSpaceCommit,
        PredictionMode, PredictionIncognitoSection, PredictionIncognito, PredictionUnlearnRejected,
        PredictionLockWordOrder, PredictionLearnedMark, PredictionLearningDataSection,
        SpeechInputSection, SpeechOtherAudio, SpeechPillResume, SpeechBluetoothMic, SpeechRemoteTyping,
        SpeechChoiceSection, SpeechPunctuationSection, SpeechNumbersSection, SpeechCorrectionSection, SpeechCorrection,
        SpeechOfflineSection, SpeechTuningRecord, SpeechCorrectionOnlineSection, SpeechCorrectionToggle,
        SpeechCorrectionTimeout, SpeechOnlineSection, SpeechOnlineRoute, SpeechOnlinePrefer,
        HandwritingModelsSection, HandwritingModels, HandwritingImproveSection,
        HandwritingTrainingPage, HandwritingContributePage,
        GlideContributePage, GlideAutoContribute, GlideChoiceRow,
        ClipboardSyncPage, ClipboardLookSection, ClipboardLayout, ClipboardPreviewLines, ClipboardTextSize,
        ClipboardRecentImages, ClipboardHistorySection, ClipboardMaxCount, ClipboardKeepDays, ClipboardImageCache,
        ClipboardPasteSection, ClipboardKeepBar, ClipboardShowInBar, ClipboardCloseAfterPaste, ClipboardPasteToTop,
        ClipboardPrivacySection, ClipboardVerificationSection, ClipboardSmsCode, ClipboardSmsSend,
        ClipboardSensitiveSection, ClipboardSensitive, ClipboardSyncSection,
        ClipboardSyncServicesSection, ClipboardSyncWebdavSection, ClipboardSyncWebdav,
        ClipboardSyncEnableSection, ClipboardSyncEnable, ClipboardSyncPullSection, ClipboardSyncPullInterval,
        ClipboardSyncKeepPulling, ClipboardSyncDevicesSection, ClipboardSyncMineSection, ClipboardSyncDeviceSync,
        ClipboardSyncAddDeviceSection, ClipboardSyncHostSection, ClipboardSyncRelaySection, ClipboardSyncRelay,
        ClipboardGroupsPage, ClipboardGroupsSection, ClipboardGroupNew, ClipboardExport, ClipboardImport,
        BackupContentsSection, BackupIncludePersonal, BackupIncludeClipboard, BackupZipSection,
        BackupKeysSection, BackupManagePresets, BackupPortableSection, BackupCloudSection, BackupCloudEntry,
        WebDavPage, WebDavServerSection, WebDavCloudSection, WebDavIncludePersonal, WebDavIncludeClipboard,
        BackupMergeInput, BackupMergeDisplay, BackupMergePersonal,
        MarketSchemesTab, MarketModelsTab, MarketPluginsTab, MarketBuiltinSchemes, MarketInstalledSection,
        PluginsPage, PluginMarketEntry, PluginInstallFile, PluginPageEnable,
        CaptionSettingsPage, CaptionSettingsSection, CaptionDesktopIcon, CaptionAutoSave,
        CaptionKeepThreeDays, CaptionNameVibrate, CaptionFloat,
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
