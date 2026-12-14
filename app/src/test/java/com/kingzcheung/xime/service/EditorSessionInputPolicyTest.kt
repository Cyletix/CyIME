package com.kingzcheung.xime.service

import android.text.InputType
import android.view.inputmethod.EditorInfo
import org.junit.Assert.*
import org.junit.Test

class EditorSessionInputPolicyTest {
    @Test fun termiusShellCanComposeChineseWhileItsCredentialsStillUsePasswordPolicy() {
        fun field(app: String, type: Int, options: Int) = EditorInfo().apply {
            packageName = app
            inputType = type
            imeOptions = options
        }
        val termius = "com.server.auditor.ssh.client"
        val shell = field(termius, 0x91, 0x50000001)
        val session = EditorSessionInputPolicy()
        assertFalse(session.begin(shell, false, false, "rime_ice").isAsciiMode)
        assertTrue(session.choose(false))
        assertFalse(session.directInput)
        assertTrue(EditorInfoClassifier.isTerminalEditor(shell))
        assertTrue(EditorInfoClassifier.isSecretEditor(shell))
        assertTrue(com.kingzcheung.xime.settings.IncognitoState.isSensitiveEditor(shell))
        // Termius 的密码框按密码框：先给英文；文字密码能切中文（11-16），数字密码不能。
        for ((password, switchable) in listOf(field(termius, 0x81, 0x50000001) to true, field(termius, 0x12, 0x50000001) to false)) {
            assertFalse(EditorInfoClassifier.isTerminalEditor(password))
            assertTrue(session.begin(password, false, false, "rime_ice").isAsciiMode)
            assertEquals(switchable, session.choose(false))
        }
        // 可见密码框（Termius 登录页、别的应用的代码编辑器）先给英文，可以切回中文，仍按密码框不学词。
        for (visible in listOf(field(termius, 0x91, EditorInfo.IME_ACTION_DONE), field("other.editor", 0x91, 0x50000001))) {
            assertFalse(EditorInfoClassifier.isTerminalEditor(visible))
            assertTrue(EditorInfoClassifier.isSecretEditor(visible))
            assertTrue(session.begin(visible, false, false, "rime_ice").isAsciiMode)
            assertTrue(session.choose(false))
        }
    }
    private fun editor(type: Int, id: Int = 1) = EditorInfo().apply {
        inputType = type
        fieldId = id
        packageName = "fixture.invalid"
    }

    @Test fun numberPasswordLocksDirectAsciiWithoutSavingLanguage() {
        val types = listOf(
            InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD,
        )
        types.forEach { type ->
            val session = EditorSessionInputPolicy()
            val entered = session.begin(editor(type), false, false, "original-layout")
            assertTrue(entered.isAsciiMode)
            assertTrue(session.directInput)
            assertTrue(session.locksNativeInput)
            assertFalse(session.choose(false, "other-layout"))
            assertNull(session.schemaOverride)
            assertTrue(session.asciiOverride == true)
            val restored = session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, true, "original-layout")
            assertFalse(restored.isAsciiMode)
            assertEquals("original-layout", restored.currentSchemaId)
            assertFalse(session.scoped)
            assertNull(session.asciiOverride)
            assertFalse(session.engineAsciiOverride()!!)
            session.completePreparation(restored.isAsciiMode, restored.currentSchemaId)
            assertNull(session.engineAsciiOverride())
        }
    }

    /** 用户 11-16：压缩包密码是中文，密码框一直是英文 26 键，切不了语言。 */
    @Test fun textPasswordStartsEnglishButCanSwitchToChineseForThisFieldOnly() {
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) {
            val password = editor(InputType.TYPE_CLASS_TEXT or variation)
            val session = EditorSessionInputPolicy()
            // 进框照旧是英文、直接上屏。
            assertTrue(session.begin(password, false, false, "rime_ice").isAsciiMode)
            assertEquals(EditorFieldPolicy.Kind.PASSWORD, session.field.kind)
            assertTrue(session.directInput)
            assertFalse(session.locksNativeInput)
            assertTrue(session.field.allowsNativeInput)
            // 语言键切到中文：只在这个框里有效。
            assertTrue(session.choose(false, "rime_ice"))
            assertFalse(session.directInput)
            assertFalse(session.begin(password, true, false, "rime_ice").isAsciiMode)
            // 离开后回到进框前的中文；下一个密码框又是英文。
            assertFalse(session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "rime_ice").isAsciiMode)
            assertTrue(session.begin(editor(password.inputType, 3), false, false, "rime_ice").isAsciiMode)
            // 不开语音；可见密码（代码编辑器）照旧能说。
            assertTrue(session.field.blocksVoice)
            assertFalse(EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD).blocksVoice)
        }
        // 仍是密码框：不学词、不联想。
        assertTrue(EditorInfoClassifier.isSecretEditor(editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)))
    }

    /** 用户 11-13：写代码的软件（关联想用 VISIBLE_PASSWORD）被锁成英文，切不回中文。 */
    @Test fun visiblePasswordCodeEditorsStartEnglishButCanSwitchToChineseForThisFieldOnly() {
        val code = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)
        val session = EditorSessionInputPolicy()
        assertTrue(session.begin(code, false, false, "rime_ice").isAsciiMode)
        assertEquals(EditorFieldPolicy.Kind.VISIBLE_PASSWORD, session.field.kind)
        assertTrue(session.directInput)
        assertFalse(session.locksNativeInput)
        assertTrue(session.field.allowsNativeInput)
        assertTrue(session.choose(false, "rime_ice"))
        assertFalse(session.directInput)
        // 同一个框重启连接（编辑器刷新）不丢中文。
        assertFalse(session.begin(code, true, false, "rime_ice").isAsciiMode)
        // 离开后原来的语言照旧，下一个可见密码框又先给英文。
        assertFalse(session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "rime_ice").isAsciiMode)
        assertTrue(session.begin(editor(code.inputType, 3), false, false, "rime_ice").isAsciiMode)
        // 英文时照密码框直接上屏：只收半角可见字符。
        assertEquals("a", session.field.typedLiteral("a"))
        assertTrue(session.field.typedLiteral("中").isEmpty())
    }

    /** 用户 11-13（Cxxdroid）：代码编辑器、终端、命令行一类的输入框都不能锁成只能打英文。 */
    @Test fun codeEditorsAndTerminalsNeverLockOutChinese() {
        val session = EditorSessionInputPolicy()
        // 终端（TYPE_NULL、Termux 不带类别的可见密码）：不改语言，中文照常（编码显示在候选栏，上屏走 commitText）。
        for (type in listOf(InputType.TYPE_NULL,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS)) {
            val terminal = editor(type)
            assertTrue(EditorInfoClassifier.isTerminalEditor(terminal))
            assertFalse(session.begin(terminal, false, false, "rime_ice").isAsciiMode)
            assertFalse(session.scoped)
            assertFalse(session.locksNativeInput)
            assertFalse(session.directInput)
        }
        // 关联想、多行的普通文本框：不受限。
        for (type in listOf(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS or
                InputType.TYPE_TEXT_FLAG_IME_MULTI_LINE)) {
            assertFalse(session.begin(editor(type, 2), false, false, "rime_ice").isAsciiMode)
            assertFalse(session.scoped)
        }
        // 借密码类型的多行编辑器：先给英文，能切中文；可见密码同样。
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
            InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)) {
            val code = editor(InputType.TYPE_CLASS_TEXT or variation or InputType.TYPE_TEXT_FLAG_MULTI_LINE, 3)
            assertTrue(session.begin(code, false, false, "rime_ice").isAsciiMode)
            assertFalse(session.locksNativeInput)
            assertTrue(session.choose(false, "rime_ice"))
            assertFalse(session.directInput)
        }
        // 网址框（有的编辑器用它关联想）：先给英文也能切中文。
        val uri = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_TEXT_FLAG_MULTI_LINE, 4)
        session.begin(uri, false, false, "rime_ice")
        assertFalse(session.locksNativeInput)
        // 单行密码框也先给英文、能切中文（11-16：压缩包密码是中文），但不开语音；数字密码照旧锁数字。
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) {
            val password = editor(InputType.TYPE_CLASS_TEXT or variation, 5)
            assertTrue(session.begin(password, false, false, "rime_ice").isAsciiMode)
            assertFalse(session.locksNativeInput)
            assertTrue(session.field.blocksVoice)
            assertTrue(session.choose(false, "rime_ice"))
        }
        assertTrue(EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD).locksNativeInput)
    }

    @Test fun numberPasswordIsDigitsEvenWhenSignedAndDecimalFlagsArePresent() {
        val policy = EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_NUMBER or
            InputType.TYPE_NUMBER_VARIATION_PASSWORD or InputType.TYPE_NUMBER_FLAG_SIGNED or InputType.TYPE_NUMBER_FLAG_DECIMAL)
        assertTrue(policy.numberPanel)
        assertEquals("42", policy.typedLiteral("４２"))
        listOf("+", "-", ".", "a", "中").forEach { assertTrue(policy.typedLiteral(it).isEmpty()) }
    }

    @Test fun numericFlagsAreIndependentAndDoNotEnableChineseOrCalculatorExpressions() {
        for (signed in listOf(false, true)) for (decimal in listOf(false, true)) {
            val policy = EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_NUMBER or
                (if (signed) InputType.TYPE_NUMBER_FLAG_SIGNED else 0) or
                (if (decimal) InputType.TYPE_NUMBER_FLAG_DECIMAL else 0))
            assertTrue(policy.numberPanel)
            assertTrue(policy.locksNativeInput)
            assertEquals("7", policy.typedLiteral("7"))
            assertEquals(signed, policy.typedLiteral("-").isNotEmpty())
            // 小数点不看 decimal 标记：纯数字框是否收小数由输入框自己决定（#92）。
            assertEquals(".", policy.typedLiteral("."))
            assertEquals(",", policy.typedLiteral("，"))
            assertTrue(policy.typedLiteral("*").isEmpty())
            assertTrue(policy.typedLiteral("中").isEmpty())
        }
    }

    @Test fun numberPanelFollowsTheSwitchExceptForPins() {
        // 11-29 群友：关了「数字框自动数字键盘」，手机号框还是弹数字键盘。数字密码框照旧一定弹。
        val phone = EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_PHONE)
        val number = EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_NUMBER)
        val pin = EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD)
        assertTrue(phone.wantsNumberPanel(true))
        assertTrue(!phone.wantsNumberPanel(false))
        assertTrue(!number.wantsNumberPanel(false))
        assertTrue(pin.wantsNumberPanel(false))
        assertTrue(!EditorFieldPolicy().wantsNumberPanel(true))
    }

    @Test fun phoneAndDateTimeUseTheirOwnPunctuation() {
        val phone = EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_PHONE)
        val date = EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE)
        val time = EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME)
        val dateTime = EditorFieldPolicy.fromInputType(InputType.TYPE_CLASS_DATETIME)
        assertEquals("+*#,;", phone.typedLiteral("+*#,;"))
        assertEquals("/-.", date.typedLiteral("/-."))
        assertTrue(date.typedLiteral(":").isEmpty())
        assertEquals(":. PM", time.typedLiteral(":. PM"))
        assertTrue(time.typedLiteral("/").isEmpty())
        assertEquals("/-:", dateTime.typedLiteral("/-:"))
        listOf(phone, date, time, dateTime).forEach {
            assertTrue(it.numberPanel)
            assertTrue(it.locksNativeInput)
        }
    }

    @Test fun emailAndUriStartAsciiButExplicitNativeSelectionSurvivesRestartAndLeavesOriginalUntouched() {
        listOf(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI).forEach { variation ->
            val session = EditorSessionInputPolicy()
            val info = editor(InputType.TYPE_CLASS_TEXT or variation)
            assertTrue(session.begin(info, false, false, "original-layout").isAsciiMode)
            assertFalse(session.locksNativeInput)
            assertTrue(session.choose(false, "international-layout"))
            assertFalse(session.directInput)
            val restarted = session.begin(info, true, false, "international-layout")
            assertFalse(restarted.isAsciiMode)
            assertEquals("international-layout", restarted.currentSchemaId)
            val restored = session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "international-layout")
            assertFalse(restored.isAsciiMode)
            assertEquals("original-layout", restored.currentSchemaId)
            assertNull(session.schemaOverride)
        }
    }

    @Test fun movingBetweenConstrainedFieldsDoesNotReplaceOriginalProfileWithTemporaryEnglish() {
        val session = EditorSessionInputPolicy()
        session.begin(editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD), false, false, "original")
        session.begin(editor(InputType.TYPE_CLASS_PHONE, 2), false, true, "temporary")
        val restored = session.begin(editor(InputType.TYPE_CLASS_TEXT, 3), false, true, "temporary")
        assertFalse(restored.isAsciiMode)
        assertEquals("original", restored.currentSchemaId)
    }

    @Test fun ordinaryNoSuggestionsSearchAndRawTerminalsDoNotForceEnglish() {
        listOf(InputType.TYPE_NULL, InputType.TYPE_CLASS_TEXT,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS,
            InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE).forEach { type ->
            val session = EditorSessionInputPolicy()
            assertFalse(session.begin(editor(type), false, false, "original").isAsciiMode)
            assertFalse(session.scoped)
            assertFalse(session.directInput)
        }
    }

    private fun uri(action: Int, hint: String? = null, id: Int = 1) =
        editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI, id).apply {
            imeOptions = action or EditorInfo.IME_FLAG_NO_FULLSCREEN
            hintText = hint
        }

    @Test fun chromeNavigationBarKeepsLanguageAndLayoutAcrossNewConnections() {
        val bar = uri(EditorInfo.IME_ACTION_GO, "在 Google 中搜索或输入网址").apply {
            inputType = 0x80011
            imeOptions = 0x12000002
            packageName = "com.android.chrome"
        }
        for (english in listOf(false, true)) {
            val session = EditorSessionInputPolicy()
            assertEquals(english, session.begin(bar, false, english, "chinese-14").isAsciiMode)
            assertEquals(EditorFieldPolicy.Kind.SEARCH_OR_ADDRESS, session.field.kind)
            assertNull(session.engineAsciiOverride())
            assertFalse(session.directInput)
            session.completePreparation(english, "chinese-14")
            assertTrue(session.choose(!english, "other-layout"))
            bar.hintText = null
            bar.inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            for (restart in listOf(true, false)) {
                val resumed = session.begin(bar, restart, english, "chinese-14")
                assertEquals(EditorSessionPresentation(!english, "other-layout"), resumed)
                assertFalse(session.directInput)
            }
            assertEquals(EditorSessionPresentation(english, "chinese-14"),
                session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, !english, "other-layout"))
        }
    }

    @Test fun metadataSeparatesMixedInputsFromDedicatedAddressesWithoutReadingContent() {
        listOf(uri(EditorInfo.IME_ACTION_SEARCH), uri(EditorInfo.IME_ACTION_GO),
            uri(EditorInfo.IME_ACTION_GO, "Rechercher ou saisir une URL"),
            uri(EditorInfo.IME_ACTION_DONE, "Search the web or type a URL"),
            uri(EditorInfo.IME_ACTION_DONE, "輸入網址或搜尋"), uri(EditorInfo.IME_ACTION_NEXT, "搜索")
        ).forEach { assertEquals(EditorFieldPolicy.Kind.SEARCH_OR_ADDRESS, EditorFieldPolicy.from(it).kind) }
        listOf(uri(EditorInfo.IME_ACTION_NEXT), uri(EditorInfo.IME_ACTION_DONE),
            uri(EditorInfo.IME_ACTION_GO, "https://example.org"), uri(EditorInfo.IME_ACTION_GO, "请输入网址"),
            uri(EditorInfo.IME_ACTION_GO, "请输入 URL"), uri(EditorInfo.IME_ACTION_GO, "Server address"),
            uri(EditorInfo.IME_ACTION_GO, "Search engine URL"), uri(EditorInfo.IME_ACTION_DONE, "搜索引擎网址"),
            uri(EditorInfo.IME_ACTION_GO).apply { fieldName = "callback_url" }
        ).forEach { assertEquals(EditorFieldPolicy.Kind.ADDRESS, EditorFieldPolicy.from(it).kind) }
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_PASSWORD, InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD)) {
            val info = uri(EditorInfo.IME_ACTION_SEARCH, "搜索").apply { inputType = InputType.TYPE_CLASS_TEXT or variation }
            val session = EditorSessionInputPolicy()
            assertTrue(session.begin(info, false, false, "chinese-9").isAsciiMode)
            assertTrue(session.directInput)
        }
    }

    @Test fun coldEnginePreferenceAndTemporaryPasswordModeAreNotConfused() {
        val session = EditorSessionInputPolicy()
        val mixed = uri(EditorInfo.IME_ACTION_GO)
        session.begin(mixed, false, false, "")
        session.completePreparation(true, "saved-layout")
        session.choose(false, "temporary-layout")
        assertEquals(EditorSessionPresentation(true, "saved-layout"),
            session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "temporary-layout"))

        val password = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD)
        session.begin(password, false, false, "chinese-9")
        assertFalse(session.begin(mixed, false, true, "temporary").isAsciiMode)
        assertEquals(false, session.engineAsciiOverride())
    }

    @Test fun anonymousPageEditorsKeepManualLanguageOnlyForRestartsOfTheSameField() {
        val session = EditorSessionInputPolicy()
        val page = uri(EditorInfo.IME_ACTION_GO, id = -1)
        session.begin(page, false, true, "original")
        session.choose(false, "chinese-14")
        page.inputType = page.inputType or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
        assertEquals(EditorSessionPresentation(false, "chinese-14"), session.begin(page, true, true, "original"))
        assertEquals(EditorSessionPresentation(true, "original"), session.begin(page, false, false, "chinese-14"))
        page.imeOptions = EditorInfo.IME_ACTION_NEXT
        assertTrue(session.begin(page, true, false, "chinese-14").isAsciiMode)
        assertTrue(session.directInput)
    }

    @Test fun emailAndUrlKeepCurrentLanguageWhenAutoEnglishIsOffButPasswordsStayLocked() {
        listOf(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, InputType.TYPE_TEXT_VARIATION_WEB_EMAIL_ADDRESS,
            InputType.TYPE_TEXT_VARIATION_URI).forEach { variation ->
            val session = EditorSessionInputPolicy()
            val address = editor(InputType.TYPE_CLASS_TEXT or variation)
            val entered = session.begin(address, false, false, "chinese", addressEnglish = false)
            assertEquals(EditorSessionPresentation(false, "chinese"), entered)
            assertEquals(EditorFieldPolicy.Kind.ADDRESS, session.field.kind)
            assertFalse(session.directInput)
            assertNull(session.engineAsciiOverride())
            // Switching inside the field stays local, as with auto-English on.
            assertTrue(session.choose(true))
            assertTrue(session.directInput)
            assertEquals(EditorSessionPresentation(false, "chinese"),
                session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, true, "chinese", addressEnglish = false))

            // 密码框不跟「网址、邮箱框自动切英文」：照旧先给英文。
            val password = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 3)
            assertTrue(session.begin(password, false, false, "chinese", addressEnglish = false).isAsciiMode)
            assertTrue(session.directInput)
        }
    }

    @Test fun emailFieldWithAutoEnglishOffAdoptsTheSavedLanguageOnColdStart() {
        val session = EditorSessionInputPolicy()
        val email = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS)
        session.begin(email, false, false, "", addressEnglish = false)
        session.completePreparation(false, "saved-layout")
        session.choose(true)
        assertEquals(EditorSessionPresentation(false, "saved-layout"),
            session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, true, "saved-layout"))
    }

    @Test fun onlyTypedKeysAreNormalizedAndNativeWordsAreNeverPartiallyInserted() {
        val policy = EditorFieldPolicy(EditorFieldPolicy.Kind.PASSWORD)
        // Individual fictional key samples only; no password or host content is retained by the policy.
        assertEquals("A", policy.typedLiteral("Ａ"))
        assertEquals("@", policy.typedLiteral("＠"))
        assertEquals(".", policy.typedLiteral("。"))
        assertEquals("\"", policy.typedLiteral("“"))
        assertEquals(" ", policy.typedLiteral("\u3000"))
        assertTrue(policy.typedLiteral("a中").isEmpty())
        assertTrue(policy.typedLiteral("\n").isEmpty())
    }

    /** #648 Duolingo、Anki 一类的应用给输入框设了建议语言（imeHintLocales）：进框就切，只对这个框生效。 */
    @Test fun hintLocalesEnterTheSuggestedLanguageAndRestoreOnLeaving() {
        val session = EditorSessionInputPolicy()
        val answer = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        val entered = session.begin(answer, false, false, "rime_ice",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, "japanese"))
        assertEquals(EditorSessionPresentation(false, "japanese"), entered)
        assertTrue(session.scoped)
        assertFalse(session.directInput)
        assertFalse(session.locksNativeInput)
        // 语言键仍能在这个框里换语言（换成英文直接输入），同一框重启不丢。
        assertTrue(session.choose(true))
        assertEquals(EditorSessionPresentation(true, "japanese"),
            session.begin(answer, true, true, "japanese",
                hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, "japanese")))
        // 离开后回到进框前的语言。
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, true, "japanese")
        assertEquals(EditorSessionPresentation(false, "rime_ice"), left)
        assertFalse(session.scoped)
        assertEquals(false, session.engineAsciiOverride())
    }

    /** #648 建议英文：进框就是英文直接输入；密码框那些照旧由字段用途决定，建议不进门。 */
    @Test fun englishHintLocalesEnterDirectEnglishAndRestoreThePreviousLanguageOnLeaving() {
        val session = EditorSessionInputPolicy()
        val english = editor(InputType.TYPE_CLASS_TEXT)
        val entered = session.begin(english, false, false, "rime_ice",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.ENGLISH, null))
        assertTrue(entered.isAsciiMode)
        assertTrue(session.scoped)
        assertFalse(session.locksNativeInput)
        // 英文框里也能切回中文（只对这个框），同一框重启不丢。
        assertTrue(session.choose(false, "rime_ice"))
        assertFalse(session.begin(english, true, false, "rime_ice",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.ENGLISH, null)).isAsciiMode)
        // 离开后恢复原来的语言状态。
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "rime_ice")
        assertFalse(left.isAsciiMode)
        assertEquals("rime_ice", left.currentSchemaId)
        assertFalse(session.scoped)
        assertEquals(false, session.engineAsciiOverride())
    }

    /** #648 评审跟进：英文建议的承载键盘不能落回存的手写方案——建议仍是直接英文才拦，用户切回中文就不拦。 */
    @Test fun hintedDirectEnglishGuardsTheHandwritingFallbackWhileTheHintStillApplies() {
        val session = EditorSessionInputPolicy()
        val english = editor(InputType.TYPE_CLASS_TEXT)
        val hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.ENGLISH, null)
        session.begin(english, false, false, "rime_ice", hint = hint)
        assertTrue(session.hintedDirectEnglish(hint))
        // 用户在框里自己切回中文（手写）：建议虽在，会话已不是直接英文，护栏不再拦手写。
        assertTrue(session.choose(false, "handwriting"))
        assertFalse(session.hintedDirectEnglish(hint))
        // 语言键切回英文直接输入：又是直接英文。
        assertTrue(session.choose(true))
        assertTrue(session.hintedDirectEnglish(hint))
        // 非英文的建议不置直接英文；没建议的普通框也不算。
        val japanese = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, "japanese")
        session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "rime_ice", hint = japanese)
        assertFalse(session.hintedDirectEnglish(japanese))
        session.begin(editor(InputType.TYPE_CLASS_TEXT, 3), false, false, "rime_ice")
        assertFalse(session.hintedDirectEnglish(null))
    }

    /** #648 应用在同一个框上换了建议语言（换课、换题）：跟着换，不困在旧建议里。 */
    @Test fun changedHintLocalesOnTheSameFieldReswitchTheLanguage() {
        val session = EditorSessionInputPolicy()
        val field = editor(InputType.TYPE_CLASS_TEXT)
        session.begin(field, false, false, "rime_ice",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, "japanese"))
        assertEquals("japanese", session.schemaOverride)
        val reswitched = session.begin(field, true, false, "japanese",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.KOREAN, "korean"))
        assertEquals(EditorSessionPresentation(false, "korean"), reswitched)
        assertEquals("korean", session.schemaOverride)
        // 应用撤掉了建议（框还是那个框）：回到进框前的语言。
        val restored = session.begin(field, true, false, "korean")
        assertEquals(EditorSessionPresentation(false, "rime_ice"), restored)
        assertNull(session.schemaOverride)
        assertFalse(session.scoped)
    }

    /** #648 从建议语言的框再进密码框：照旧英文；从密码框出来，回到建议语言之前记下的原语言。 */
    @Test fun hintLocaleSessionsChainWithScopedFieldsLikeScopedOnesDo() {
        val session = EditorSessionInputPolicy()
        session.begin(editor(InputType.TYPE_CLASS_TEXT, 1), false, false, "rime_ice",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, "japanese"))
        val password = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD, 2)
        assertTrue(session.begin(password, false, false, "japanese").isAsciiMode)
        assertTrue(session.directInput)
        val restored = session.begin(editor(InputType.TYPE_CLASS_TEXT, 3), false, true, "japanese")
        assertEquals(EditorSessionPresentation(false, "rime_ice"), restored)
        assertFalse(session.scoped)
    }

    /** #648 冷启动引擎未就绪时进的建议框：进框前状态先挂起（uiState 默认值不作数），引擎载入持久状态后补记。 */
    @Test fun coldStartHintWaitsForTheEngineBeforeRecordingThePreHintState() {
        val session = EditorSessionInputPolicy()
        val answer = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        // 冷启动：uiState 还是默认值（非英文、空方案），此刻记的进框前状态不作数。
        val entered = session.begin(answer, false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        assertFalse(entered.isAsciiMode)
        assertTrue(session.scoped)
        // 引擎就绪：刚载入的持久状态（保存的英文模式与方案）才是进框前状态，趁恢复选项前补记；补记只一次。
        session.captureOriginal(true, "saved-layout")
        session.captureOriginal(false, "stale-layout")
        // 同一个框重启连接（引擎就绪后）：建议照旧生效，挂起已清。
        assertEquals(EditorSessionPresentation(false, ""),
            session.begin(answer, true, false, "", engineReady = true,
                hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null)))
        // 离开建议的框：恢复保存的英文模式与方案，而不是冷启动的默认值。
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "saved-layout")
        assertTrue(left.isAsciiMode)
        assertEquals("saved-layout", left.currentSchemaId)
        assertEquals(true, session.engineAsciiOverride())
        session.completePreparation(left.isAsciiMode, left.currentSchemaId)
        assertNull(session.engineAsciiOverride())
    }

    /** #648 建议的语言一个可用方案都没有（语言开着、方案全关了）：当作没建议，不强关英文、不算会话域。 */
    @Test fun unsatisfiableHintIsDroppedLikeNoHintWasGiven() {
        val session = EditorSessionInputPolicy()
        val answer = editor(InputType.TYPE_CLASS_TEXT)
        // 用户正用英文直接输入，应用建议了一个挑不出方案的语言。
        session.begin(answer, false, true, "rime_ice",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        assertTrue(session.scoped)
        assertEquals(false, session.engineAsciiOverride())
        // 准备时发现兑现不了：整个会话回到普通文本框，不再强关英文（引擎保持原样）。
        session.ignoreHint(session.hint)
        assertNull(session.hint)
        assertNull(session.schemaOverride)
        assertNull(session.asciiOverride)
        assertFalse(session.scoped)
        assertNull(session.engineAsciiOverride())
        session.completePreparation(true, "rime_ice")
        assertNull(session.engineAsciiOverride())
        // 之后的框照普通文本框恢复/写回，不再挂在这个建议上。
        assertEquals(EditorSessionPresentation(true, "rime_ice"),
            session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, true, "rime_ice"))
        // 再丢一次不作数（本来就没建议了）。
        session.begin(answer, false, true, "rime_ice",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        session.ignoreHint(session.hint)
        session.ignoreHint(session.hint)
        assertNull(session.hint)
    }

    /** #648 评审跟进：核对建议期间换框的竞态——旧准备只作废自己核对的那份快照，不清 begin 已换上的新框建议。 */
    @Test fun staleIgnoreHintDoesNotClearANewerFieldsHint() {
        val session = EditorSessionInputPolicy()
        val answer = editor(InputType.TYPE_CLASS_TEXT)
        val staleHint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null)
        session.begin(answer, false, false, "rime_ice", hint = staleHint)
        // 引擎线程还在核对这个挑不出方案的建议，焦点已进了带可行建议的新框：主线程 begin 已换上新建议。
        session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "rime_ice",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.KOREAN, "korean"))
        // 旧准备拿旧快照来作废：新框的建议、带上的方案、进框前状态都还是新框自己的，不动。
        session.ignoreHint(staleHint)
        assertEquals(com.kingzcheung.xime.settings.InputLanguage.KOREAN, session.hint?.language)
        assertEquals("korean", session.schemaOverride)
        assertTrue(session.scoped)
        // 新框自己的准备来作废自己那份（它也确认兑现不了）时才清得动。
        session.ignoreHint(session.hint)
        assertNull(session.hint)
        assertNull(session.schemaOverride)
        assertFalse(session.scoped)
    }

    /** #648 评审跟进：旧准备的 ignoreHint 与新框的 begin() 真并发时也不能清掉刚换上的建议——
     *  归属核对与清除在锁内整段做完，任何交错下新框的建议都得原样在。 */
    @Test fun concurrentIgnoreHintNeverTearsDownTheHintBeginJustInstalled() {
        repeat(500) {
            val session = EditorSessionInputPolicy()
            val answer = editor(InputType.TYPE_CLASS_TEXT)
            val staleHint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null)
            session.begin(answer, false, false, "rime_ice", hint = staleHint)
            val freshHint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.KOREAN, "korean")
            // rime 任务线程拿旧快照来作废（staleHint），主线程同一时刻进带可行建议的新框。
            val barrier = java.util.concurrent.CyclicBarrier(2)
            val stalePreparation = Thread {
                barrier.await(10, java.util.concurrent.TimeUnit.SECONDS)
                session.ignoreHint(staleHint)
            }
            stalePreparation.start()
            barrier.await(10, java.util.concurrent.TimeUnit.SECONDS)
            session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "rime_ice", hint = freshHint)
            stalePreparation.join()
            // 无论哪个先做：旧快照要么先清后被新建议盖过，要么核对时发现已换直接让路。
            assertEquals(com.kingzcheung.xime.settings.InputLanguage.KOREAN, session.hint?.language)
            assertEquals("korean", session.schemaOverride)
            assertTrue(session.scoped)
        }
    }

    /** #648 冷启动挂起的进框前状态：建议被丢弃时一并作废，不再补记。 */
    @Test fun droppedHintDiscardsItsPendingColdStartCapture() {
        val session = EditorSessionInputPolicy()
        session.begin(editor(InputType.TYPE_CLASS_TEXT), false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        session.ignoreHint(session.hint)
        // 补记作废：离开时不按已丢弃的建议恢复，按当前真实状态走。
        session.captureOriginal(true, "saved-layout")
        assertEquals(EditorSessionPresentation(false, "current"),
            session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "current"))
    }

    /** #648 引擎就绪前从建议框挪去普通框：挂起的补记不作废，普通框停在刚载入的持久状态上，保存的模式不被临时状态顶掉。 */
    @Test fun pendingPreHintStateSurvivesTheMoveToAPlainFieldBeforeTheEngineIsReady() {
        val session = EditorSessionInputPolicy()
        val answer = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        session.begin(answer, false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        // 引擎仍未就绪，焦点已挪去普通框：挂起的补记不清，离框要恢复的值也不拿冷启动默认值凑数。
        assertFalse(session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "", engineReady = false).isAsciiMode)
        assertFalse(session.scoped)
        assertNull(session.engineAsciiOverride())
        // 引擎就绪：焦点在普通框，补记只消费挂起、不给普通会话留过期基线；引擎照保存的英文模式继续。
        session.captureOriginal(true, "saved-layout")
        assertNull(session.engineAsciiOverride())
        // 保存的英文模式没丢：再进建议框，离开时恢复的是它，不是被建议顶掉的临时状态。
        session.begin(answer, false, true, "saved-layout",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 3), false, false, "saved-layout")
        assertTrue(left.isAsciiMode)
        assertEquals("saved-layout", left.currentSchemaId)
        assertEquals(true, session.engineAsciiOverride())
    }

    /** #648 引擎就绪前宿主撤掉了建议（框没换）：同框回到普通会话，挂起的补记继续等引擎，不被临时状态顶掉。 */
    @Test fun hintRemovedBeforeEngineReadyStillRestoresThePersistedMode() {
        val session = EditorSessionInputPolicy()
        val answer = editor(InputType.TYPE_CLASS_TEXT)
        session.begin(answer, false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        // 同框撤掉建议（引擎仍未就绪）：建议没了，但真实的进框前状态还是没载入，挂起继续。
        assertEquals(EditorSessionPresentation(false, ""), session.begin(answer, true, false, "", engineReady = false))
        assertFalse(session.scoped)
        assertNull(session.engineAsciiOverride())
        session.captureOriginal(true, "saved-layout")
        assertNull(session.engineAsciiOverride())
        // 撤建议后又回到建议（引擎已就绪）：按刚载入的持久状态当进框前状态，离开恢复保存的英文模式。
        session.begin(answer, false, true, "saved-layout",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "saved-layout")
        assertTrue(left.isAsciiMode)
        assertEquals(true, session.engineAsciiOverride())
    }

    /** #648 引擎就绪前从建议框进搜索/网址框：沿用的语言还不知道就不硬定，引擎就绪后停在持久状态上。 */
    @Test fun keepsLanguageFieldsWaitForThePersistedModeInsteadOfTheTemporaryOne() {
        val session = EditorSessionInputPolicy()
        session.begin(editor(InputType.TYPE_CLASS_TEXT), false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        val bar = uri(EditorInfo.IME_ACTION_GO, "搜索", id = 2)
        // 搜索框沿用语言：此刻该沿用谁还不知道（引擎没就绪），保持空，不拿冷启动默认值凑数。
        assertEquals(EditorSessionPresentation(false, ""), session.begin(bar, false, false, "", engineReady = false))
        assertNull(session.engineAsciiOverride())
        // 引擎就绪：搜索框还在（仍是会话域），补记照常落上；离开时恢复保存的英文模式。
        session.captureOriginal(true, "saved-layout")
        assertNull(session.engineAsciiOverride())
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 3), false, false, "")
        assertTrue(left.isAsciiMode)
        assertEquals("saved-layout", left.currentSchemaId)
        assertEquals(true, session.engineAsciiOverride())
    }

    /** #648 评审跟进：补记收尾后、就绪线（persistedStateRestored）发布前的恢复窗口里换进另一个
     *  带建议的框——不重新挂起（第二次补记不会来），沿用刚补记的基线，离框恢复保存的会话。 */
    @Test fun switchingHintedFieldsInTheRestoreWindowKeepsTheSettledPreHintState() {
        val session = EditorSessionInputPolicy()
        val answer = editor(InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        // 冷启动第一个框带日文建议：引擎没就绪，进框前状态挂起等补记。
        session.begin(answer, false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        // 恢复路径前一半：持久状态已载入，补记收尾，记下保存的英文会话。
        session.captureOriginal(true, "saved-layout")
        // 恢复路径后一半（就绪线还没发布，engineReady 还是 false）：换进另一个带建议的框，
        // 不重新挂起、不清刚补记的基线。
        session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.KOREAN, "korean"))
        // 离开第二个建议框：恢复补记到的保存会话（英文、saved-layout），不是建议自己的会话。
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 3), false, false, "korean")
        assertTrue(left.isAsciiMode)
        assertEquals("saved-layout", left.currentSchemaId)
        assertEquals(true, session.engineAsciiOverride())
    }

    /** #648 评审跟进：就绪前挪去普通框（补记只消费挂起、不写 original）后，恢复窗口里再换进
     *  带建议的框——进框前基线拿补记刚记下的持久会话兜底，不拿还没同步的冷启动默认值凑数。 */
    @Test fun hintEnteredAfterAPlainFieldMoveInTheRestoreWindowSettlesOnThePersistedSession() {
        val session = EditorSessionInputPolicy()
        session.begin(editor(InputType.TYPE_CLASS_TEXT), false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        // 引擎仍未就绪，焦点挪去普通框：挂起保持，补记收尾时焦点不在建议框、不写 original。
        session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "", engineReady = false)
        session.captureOriginal(true, "saved-layout")
        // 恢复窗口里换进带建议的框：uiState 还是默认值，基线用刚载入的持久会话，不重新挂起。
        session.begin(editor(InputType.TYPE_CLASS_TEXT, 3), false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.KOREAN, "korean"))
        // 离开建议框：恢复保存的英文会话，不是冷启动默认值，也不是建议自己的会话。
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 4), false, false, "korean")
        assertTrue(left.isAsciiMode)
        assertEquals("saved-layout", left.currentSchemaId)
        assertEquals(true, session.engineAsciiOverride())
    }

    /** #648 评审跟进：就绪线发布后补记兜底值作废——普通框里手动换过语言再进建议框，
     *  进框前状态按当前真实状态记，不被上一轮补记的持久会话顶掉。 */
    @Test fun settledFallbackExpiresOnceTheEngineReportsReady() {
        val session = EditorSessionInputPolicy()
        session.begin(editor(InputType.TYPE_CLASS_TEXT), false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        session.captureOriginal(true, "saved-layout")
        // 就绪线发布：离开建议框按补记恢复；兜底值从此作废。
        session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "", engineReady = true)
        // 普通框里手动切到别的语言（uiState 已同步），再进带建议的框。
        session.begin(editor(InputType.TYPE_CLASS_TEXT, 3), false, false, "manually-chosen", engineReady = true,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.KOREAN, "korean"))
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 4), false, false, "korean")
        assertEquals("manually-chosen", left.currentSchemaId)
        assertFalse(left.isAsciiMode)
        assertEquals(false, session.engineAsciiOverride())
    }

    /** #648 评审跟进：引擎重启一轮持久状态重载（导出、恢复备份）——兜底值作废，重载完成前
     *  换进带建议的框重新挂起，补记按这一轮刚载入的持久会话取值，不沿用上一轮的旧基线。 */
    @Test fun restartedPersistedRestoreCapturesTheNewlyLoadedSession() {
        val session = EditorSessionInputPolicy()
        session.begin(editor(InputType.TYPE_CLASS_TEXT), false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        session.captureOriginal(true, "saved-layout")
        // 引擎重启、新一轮恢复开始：上一轮补记的兜底值作废。
        session.restartPersistedStateRestore()
        // 重载完成前（就绪线未发布）换进带建议的框：按未就绪对待，重新挂起等这一轮补记。
        session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.KOREAN, "korean"))
        session.captureOriginal(false, "reloaded-layout")
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 3), false, false, "korean", engineReady = true)
        assertFalse(left.isAsciiMode)
        assertEquals("reloaded-layout", left.currentSchemaId)
        assertEquals(false, session.engineAsciiOverride())
    }

    /** #648 评审跟进：引擎重载持久状态时建议框还开着、期间没有再进框——上一轮补记已把
     *  挂起标记消费掉，得在 [EditorSessionInputPolicy.restartPersistedStateRestore] 里重挂，
     *  这一轮补记把新载入的持久会话顶进还开着的建议会话，离开按新载入的会话还原，
     *  不沿着重载前的旧值。 */
    @Test fun persistedReloadWhileTheHintedFieldStaysActiveRearmsTheConsumedCapture() {
        val session = EditorSessionInputPolicy()
        session.begin(editor(InputType.TYPE_CLASS_TEXT), false, false, "", engineReady = false,
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null))
        session.captureOriginal(true, "saved-layout")
        // 引擎重启一轮重载（建议框还开着、没再进框）：挂起标记上一轮已消费，重新挂上。
        session.restartPersistedStateRestore()
        // 这一轮恢复的补记直接跑，不再被 if (!originalPending) return 空跑。
        session.captureOriginal(false, "reloaded-layout")
        val left = session.begin(editor(InputType.TYPE_CLASS_TEXT, 2), false, false, "japanese", engineReady = true)
        assertFalse(left.isAsciiMode)
        assertEquals("reloaded-layout", left.currentSchemaId)
        assertEquals(false, session.engineAsciiOverride())
    }

    /** #648 评审跟进：挑不出可用方案被作废的建议，宿主重设同一个框时原样回来——语言实际
     *  没换，begin 走同框续接的短路，作废过的建议不重新装上：续接路径不排引擎准备，装上
     *  没人再作废它，用户在框里手动切的语言会被顶掉（Codex 评审 P2：Preserve composition
     *  after ignoring an unavailable hint）。 */
    @Test fun anIgnoredHintDoesNotHijackItsSameFieldRestartAsALanguageChange() {
        val session = EditorSessionInputPolicy()
        val ignored = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, "japanese")
        session.begin(editor(InputType.TYPE_CLASS_TEXT), false, false, "", hint = ignored)
        // 该语言挑不出可用方案：建议作废，会话回到普通文本框，语言沿用当前、随用户切。
        session.ignoreHint(ignored)
        assertNull(session.hint)
        assertFalse(session.scoped)
        // 用户在框里手动把全局语言切成英文（普通会话的语言切换不走会话 override，uiState 即真值）。
        // 宿主打字中间重设同一个框（文字一变就 setText），还是那份被作废的建议：不算换语言，照常续接。
        val resumed = session.begin(editor(InputType.TYPE_CLASS_TEXT), true, true, "english", hint = ignored)
        assertTrue(resumed.isAsciiMode)
        assertEquals("english", resumed.currentSchemaId)
        assertNull(session.hint)
        assertFalse(session.scoped)
        assertNull(session.asciiOverride)
    }

    /** #648 换了建议才走完整流程：作废过日语建议的框里宿主把题换成韩语，同框重启要切
     *  语言、不续接（fab34fd 的原意），别让作废记录把换建议也当成没换。 */
    @Test fun aDifferentHintOnTheSameFieldStillStartsANewSession() {
        val session = EditorSessionInputPolicy()
        val ignored = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.JAPANESE, null)
        session.begin(editor(InputType.TYPE_CLASS_TEXT), false, false, "", hint = ignored)
        session.ignoreHint(ignored)
        val switched = session.begin(editor(InputType.TYPE_CLASS_TEXT), true, false, "chinese",
            hint = EditorHintLocales.Hint(com.kingzcheung.xime.settings.InputLanguage.KOREAN, "korean"))
        assertTrue(session.scoped)
        assertFalse(switched.isAsciiMode)
        assertEquals("korean", switched.currentSchemaId)
        assertEquals("korean", session.schemaOverride)
    }
}
