package com.kingzcheung.xime.service

import android.app.Application
import android.text.InputType
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.association.AssociationService
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputProfiles
import com.kingzcheung.xime.settings.PersonalDictManager
import com.kingzcheung.xime.settings.SettingsPreferences
import com.kingzcheung.xime.ui.keyboard.KeyboardInputPreferences
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29], application = Application::class)
class EnglishDirectOptionsIntegrationTest {
    private val app get() = ApplicationProvider.getApplicationContext<Application>()
    private fun enable(spell: Boolean, capital: Boolean) {
        SettingsPreferences.getPrefsPublic(app).edit()
            .putBoolean(KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY, spell)
            .putBoolean(KeyboardInputPreferences.ENGLISH_CAPITAL_I_KEY, capital).commit()
    }

    @Test fun correctionsAndShortcutsHaveIndependentSwitches() = runBlocking<Unit> {
        val file = PersonalDictManager.getCustomPhraseFile(app)
        file.parentFile!!.mkdirs()
        file.writeText("版本Alpha2\tteh\t9\n")
        val manager = PredictionManager(app, this, {})
        SettingsPreferences.setDirectWordCompletionEnabled(app, false)
        EnglishPhrases.setEnabled(app, true)
        for (spelling in listOf(true, false)) {
            enable(spelling, true)
            val words = manager.getDirectWordSuggestions("teh", true)
            assertEquals("版本Alpha2", words.first())
            assertEquals(spelling, "the" in words)
            assertFalse("hello" in manager.getDirectWordSuggestions("hel", true))
            assertEquals(listOf("I"), manager.getDirectWordSuggestions("i", true))
            assertTrue(manager.getDirectWordSuggestions("i", false).isEmpty())
        }
        enable(true, false)
        EnglishPhrases.setEnabled(app, false)
        assertTrue(manager.getDirectWordSuggestions("i", true).isEmpty())
        assertEquals("The", manager.getDirectWordSuggestions("Teh", true).first())
        SettingsPreferences.setDirectWordCompletionEnabled(app, true)
        assertTrue("hello" in manager.getDirectWordSuggestions("hel", true, 20))
        assertFalse("went" in manager.getDirectWordSuggestions("went", true))
        assertFalse("the" in manager.getDirectWordSuggestions("the", true))
        assertTrue("they" in manager.getDirectWordSuggestions("the", true))
        enable(false, false)
        assertFalse("sent" in manager.getDirectWordSuggestions("went", true))
        assertFalse("the" in AssociationService.getEnglishKeyboardWords(app, "teh", 10, englishOptions = false))
        val malay = PredictionManager(app, this, {}, completionLanguage = { InputLanguage.MALAY })
        assertFalse("the" in malay.getDirectWordSuggestions("teh", true))
    }

    @Test fun typedCandidateClickAndShortcutKeepTheirDisplayedIndices() = runBlocking<Unit> {
        val file = PersonalDictManager.getCustomPhraseFile(app)
        file.parentFile!!.mkdirs()
        file.writeText("我的Alpha2\ti\t9\n")
        EnglishPhrases.setEnabled(app, true)
        SettingsPreferences.setDirectWordCompletionEnabled(app, false)
        enable(false, true)
        val manager = PredictionManager(app, this, {})
        for ((index, expected) in listOf(0 to "I", 1 to "我的Alpha2")) {
            val editor = EditText(app)
            val ic = requireNotNull(editor.onCreateInputConnection(EditorInfo()))
            val typed = requireNotNull(commitEnglishLetter(CandidateState(), "i", false, { true }, completionOn = false) {
                ic.commitText(it, 1)
            })
            val words = manager.getDirectWordSuggestions("i", true)
            val state = typed.withEnglishWords(words, ic.hasStandaloneEnglishI())
            assertEquals(expected, associationWordAt(state, index))
            assertTrue(commitAssociationSelection(state, index, { false }, ic::commitEnglishCompletion))
            assertEquals(expected, editor.text.toString())
        }
        val state = CandidateState(pendingEnglishText = "i").withEnglishWords(listOf("idea"), false)
        assertEquals("i", associationWordAt(state, 0))
        assertEquals("idea", associationWordAt(state, 1))
    }

    @Test fun bigLexiconCorrectsWithoutOffensiveWordsOrLowercaseNames() = runBlocking<Unit> {
        SettingsPreferences.getPrefsPublic(app).edit()
            .putBoolean(KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY, true)
            .putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_KEY, true).commit()
        SettingsPreferences.setDirectWordCompletionEnabled(app, true)
        assertNotNull(com.kingzcheung.xime.association.EnglishLexicon.get(app))
        val manager = PredictionManager(app, this, {})
        suspend fun target(typed: String, previous: String? = null) =
            manager.getDirectSuggestions(typed, true, previousWord = { previous }).autoCorrection
        for ((typo, word) in listOf("duckong" to "ducking", "thier" to "their", "webt" to "went", "wubmut" to "submit",
                "ptpblen" to "problem", "howecer" to "however")) {
            assertEquals(typo, word, manager.getDirectWordSuggestions(typo, true).first())
            assertEquals(typo, word, target(typo))
        }
        assertEquals("Paris", manager.getDirectWordSuggestions("paris", true).first())
        assertEquals("Paris", target("paris"))
        assertEquals("iPhone", manager.getDirectWordSuggestions("iphone", true).first())
        assertEquals("TV", manager.getDirectWordSuggestions("tv", true).first())
        assertNull(target("tv"))
        assertFalse("May" in manager.getDirectWordSuggestions("may", true))
        assertFalse("Paris" in manager.getDirectWordSuggestions("Paris", true))
        assertNull(target("Paris"))
        val pari = manager.getDirectWordSuggestions("pari", true)
        assertTrue(pari.toString(), "Paris" in pari && "paris" !in pari)
        for ((typed, word) in listOf("iphone" to "iPhone", "github" to "GitHub", "kyoto" to "Kyoto",
                "mondya" to "Monday", "englsih" to "English", "frnace" to "France", "thursady" to "Thursday")) {
            assertEquals(typed, word, manager.getDirectWordSuggestions(typed, true).first())
            assertEquals(typed, word, target(typed))
        }
        // 打的正好是名字/缩写时同 Gboard：当已知词，4 个字母起只改大小写，3 个字母不换（不纠成 hours、and、DNA）。
        for ((typed, word) in listOf("horus" to "Horus", "lsat" to "LSAT", "greta" to "Greta", "wang" to "Wang")) {
            assertEquals(typed, word, manager.getDirectWordSuggestions(typed, true).first())
            assertEquals(typed, word, target(typed))
        }
        for (typed in listOf("hsa", "nad", "nda", "csv")) assertNull(typed, target(typed))
        assertNull(target("dela"))
        assertEquals("Thierry", target("thierry"))
        assertNull(target("wwf"))
        assertTrue(manager.getDirectWordSuggestions("comtenpl", true).first().startsWith("contempl"))
        assertEquals("yesterday", manager.getDirectWordSuggestions("yestwrd", true).first())
        assertNull(target("yestwrd"))
        SettingsPreferences.setDirectWordCompletionEnabled(app, false)
        // 补全关时不出更长的词：开头按偏的 dangerously、submitted 只当对手，改正照给。
        for ((typed, word) in listOf("dangreous" to "dangerous", "wubmut" to "submit")) {
            val shown = manager.getDirectWordSuggestions(typed, true)
            assertEquals(typed, word, shown.first())
            assertTrue("$typed $shown", shown.none { it.length > typed.length })
        }
        assertNull(target("yestwrd"))
        for ((typed, word) in listOf("paris" to "Paris", "monday" to "Monday", "iphone" to "iPhone", "mondya" to "Monday")) {
            manager.getDirectWordSuggestions(typed, true)
            assertEquals("$typed (completion off)", word, target(typed))
        }
        SettingsPreferences.setDirectWordCompletionEnabled(app, true)
        assertEquals("Paris", target("paris"))
        SettingsPreferences.getPrefsPublic(app).edit().putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_CASE_KEY, false).commit()
        SettingsPreferences.setDirectWordCompletionEnabled(app, false)
        assertNull(target("paris"))
        SettingsPreferences.setDirectWordCompletionEnabled(app, true)
        assertEquals("Paris", manager.getDirectWordSuggestions("paris", true).first())
        assertNull(target("paris"))
        assertEquals("Monday", manager.getDirectWordSuggestions("mondya", true).first())
        assertEquals("Monday", target("mondya"))
        assertNull(target("thierry"))
        SettingsPreferences.getPrefsPublic(app).edit().putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_CASE_KEY, true).commit()
        assertFalse("sucking" in manager.getDirectWordSuggestions("sucki", true))
        assertNull(target("sucki"))
        com.kingzcheung.xime.association.EnglishAutoCorrect.keep(app, "london", persist = true)
        try {
            manager.getDirectWordSuggestions("london", true)
            assertNull(target("london"))
        } finally {
            com.kingzcheung.xime.association.EnglishAutoCorrect.clearKept(app)
        }
        val senti = manager.getDirectWordSuggestions("senti", true)
        assertTrue(senti.toString(), senti.first().startsWith("senti"))
        val sentim = manager.getDirectWordSuggestions("sentim", true)
        assertTrue(sentim.toString(), sentim.first().startsWith("sentim"))
        assertEquals("the", manager.getDirectWordSuggestions("thw", true).first())
        val dangreous = manager.getDirectWordSuggestions("dangreous", true)
        assertEquals(listOf("dangerous", "dangerously"), dangreous.take(2))
        assertEquals("dangerous", target("dangreous"))
        assertFalse("Tait" in manager.getDirectWordSuggestions("twit", true))
        manager.getDirectWordSuggestions("kotlin", true)
        assertEquals("Kotlin", target("kotlin"))
        for (word in listOf("async", "omg", "tweeted", "reimbursed")) {
            manager.getDirectWordSuggestions(word, true)
            assertNull(word, target(word))
        }
    }

    @Test fun correctionsMatchTheBarAndTypedNamesStayOffered() = runBlocking<Unit> {
        SettingsPreferences.getPrefsPublic(app).edit()
            .putBoolean(KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY, true)
            .putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_KEY, true).commit()
        val manager = PredictionManager(app, this, {})
        // 纠正成去撇号写法时，目标和候选栏一样换成缩写，补全开关开关都一样。
        for (complete in listOf(true, false)) {
            SettingsPreferences.setDirectWordCompletionEnabled(app, complete)
            for ((typo, word) in listOf("didnr" to "didn't", "dpnt" to "don't", "Didnr" to "Didn't")) {
                val found = manager.getDirectSuggestions(typo, true)
                assertEquals("$typo complete=$complete", word, found.words.first())
                assertEquals("$typo complete=$complete", word, found.autoCorrection)
            }
        }
        SettingsPreferences.setDirectWordCompletionEnabled(app, true)
        // 打的就是名字/缩写时它排第一，候选栏与「自动纠正」开关无关。
        val names = listOf("horus", "greta", "hsa", "nda", "csv", "wang")
        val first = listOf("Horus", "Greta", "HSA", "NDA", "CSV", "Wang")
        assertEquals(first, names.map { manager.getDirectSuggestions(it, true).words.first() })
        SettingsPreferences.getPrefsPublic(app).edit().putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_KEY, false).commit()
        assertEquals(first, names.map { manager.getDirectSuggestions(it, true).words.first() })
        assertNull(manager.getDirectSuggestions("greta", true).autoCorrection)
        SettingsPreferences.getPrefsPublic(app).edit().putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_KEY, true).commit()
        // 拼音音节多是人名，不换成英文词（jing 不改 king），候选照给。
        for (typed in listOf("jing", "xue", "shen", "Jing", "Xue")) assertNull(typed, manager.getDirectSuggestions(typed, true).autoCorrection)
        assertTrue("king" in manager.getDirectSuggestions("jing", true).words)
        // 句中手动大写的词只换成大写名字；句首（自动大写）照纠。
        assertNull(manager.getDirectSuggestions("Tge", true, previousWord = { "thanks" }, midSentence = true).autoCorrection)
        assertEquals("The", manager.getDirectSuggestions("Tge", true).autoCorrection)
        assertEquals("Michael", manager.getDirectSuggestions("Mivhael", true, previousWord = { "thanks" }, midSentence = true).autoCorrection)
        // 按空格补全只差末尾一两个字母的词；差三个以上（tomo）或几个补全差不多（stor）不补，句中手动大写也不补。
        for ((typed, word) in listOf("becaus" to "because", "becau" to "because", "beautif" to "beautiful", "tomorro" to "tomorrow",
                "travelin" to "traveling", "goin" to "going")) {
            val found = manager.getDirectSuggestions(typed, true)
            assertEquals(typed, word, found.autoCorrection)
            assertEquals(typed, word, found.words.first())
        }
        for (typed in listOf("tomo", "stor")) assertNull(typed, manager.getDirectSuggestions(typed, true).autoCorrection)
        assertNull(manager.getDirectSuggestions("Goin", true, previousWord = { "thanks" }, midSentence = true).autoCorrection)
        // 去撇号写法按空格补撇号；本身也是词的（its、cant、well）不改。
        for ((typed, word) in listOf("dont" to "don't", "Dont" to "Don't", "didnt" to "didn't", "im" to "I'm", "theyre" to "they're")) {
            val found = manager.getDirectSuggestions(typed, true)
            assertEquals(typed, word, found.autoCorrection)
            assertEquals(typed, word, found.words.first())
        }
        for (typed in listOf("its", "cant", "well", "were")) assertNull(typed, manager.getDirectSuggestions(typed, true).autoCorrection)
        // 补全关时一样补撇号（dont 收在补全词表里、didnt 不在，两者结果相同）。
        SettingsPreferences.setDirectWordCompletionEnabled(app, false)
        for ((typed, word) in listOf("dont" to "don't", "thats" to "that's", "didnt" to "didn't")) {
            val found = manager.getDirectSuggestions(typed, true)
            assertEquals("$typed (completion off)", word, found.autoCorrection)
            assertEquals("$typed (completion off)", word, found.words.first())
        }
        SettingsPreferences.setDirectWordCompletionEnabled(app, true)
    }

    @Test fun importedDictionaryWordsAreNotAutoCorrected() = runBlocking<Unit> {
        SettingsPreferences.getPrefsPublic(app).edit()
            .putBoolean(KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY, true)
            .putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_KEY, true).commit()
        SettingsPreferences.setDirectWordCompletionEnabled(app, true)
        val manager = PredictionManager(app, this, {})
        // 没导入时照纠：goin → going（补全）、dont → don't（补撇号）。
        assertEquals("going", manager.getDirectSuggestions("goin", true).autoCorrection)
        assertEquals("don't", manager.getDirectSuggestions("dont", true).autoCorrection)
        val store = com.kingzcheung.xime.settings.CellDictionaryManager.store(app)
        val entry = store.install("goin\ndont\n".toByteArray())
        store.select(entry.id, true)
        store.markApplied(setOf(entry.id))
        try {
            // 导入词库里就有的整词：不补全成别的，也不补撇号。
            assertNull(manager.getDirectSuggestions("goin", true).autoCorrection)
            assertNull(manager.getDirectSuggestions("dont", true).autoCorrection)
        } finally {
            store.markApplied(emptySet())
            store.remove(entry.id)
        }
    }

    @Test fun rememberedEnglishWordsComeBackAndAreNotCorrected() = runBlocking<Unit> {
        SettingsPreferences.getPrefsPublic(app).edit()
            .putBoolean(KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY, true)
            .putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_KEY, true).commit()
        SettingsPreferences.setDirectWordCompletionEnabled(app, true)
        val file = java.io.File(com.kingzcheung.xime.settings.SchemaManager.getRimeDir(app),
            com.kingzcheung.xime.settings.EnglishWordMemory.FILE_NAME)
        file.parentFile!!.mkdirs()
        file.writeText("CyIME\nTeh\nrecieve\nDont\ndidnt\n")
        try {
            val manager = PredictionManager(app, this, {})
            // 自己打过的词：开头对上就给，打全了排第一。
            assertTrue("CyIME" in manager.getDirectSuggestions("cyi", true).words)
            val exact = manager.getDirectSuggestions("cyime", true)
            assertEquals("CyIME", exact.words.first())
            // 大词表也收了 CyIME：只可能改大小写，不会换成别的词。
            assertTrue("${exact.autoCorrection}", exact.autoCorrection == null || exact.autoCorrection == "CyIME")
            // 带大写的记忆词（Teh）挡住纠错；纯小写的（中文里回车上屏过的 recieve）照纠，免得错拼一次就纠不回来。
            assertNull(manager.getDirectSuggestions("teh", true).autoCorrection)
            assertEquals("receive", manager.getDirectSuggestions("recieve", true).autoCorrection)
            // 记过的写法原样打出来不补撇号；小写 dont 照补。
            assertNull(manager.getDirectSuggestions("Dont", true).autoCorrection)
            assertEquals("don't", manager.getDirectSuggestions("dont", true).autoCorrection)
            // 中文里回车记进去的纯小写 didnt 不挡补撇号（同不挡纠错）。
            assertEquals("didn't", manager.getDirectSuggestions("didnt", true).autoCorrection)
        } finally {
            file.delete()
        }
    }

    @Test fun thePreviousWordRanksCorrectionsAndCompletions() = runBlocking<Unit> {
        SettingsPreferences.getPrefsPublic(app).edit()
            .putBoolean(KeyboardInputPreferences.ENGLISH_TYPO_CORRECTION_KEY, true)
            .putBoolean(KeyboardInputPreferences.ENGLISH_AUTO_CORRECT_KEY, true).commit()
        SettingsPreferences.setDirectWordCompletionEnabled(app, true)
        com.kingzcheung.xime.glide.GlideLexicon.bigrams(app)
        val manager = PredictionManager(app, this, {})
        suspend fun target(typed: String, previous: String? = null) =
            manager.getDirectSuggestions(typed, true, previousWord = { previous }).autoCorrection
        suspend fun first(typed: String, previous: String?) = manager.getDirectWordSuggestions(typed, true, previousWord = { previous }).first()
        assertEquals("hello", first("helo", "say")); assertEquals("hello", target("helo", "say"))
        assertEquals("help", first("helo", "can")); assertEquals("help", target("helo", "can"))
        // 没有上文时按纠错引擎的单词频率：help 比 hello 常见得多，helo 换成 help（12-18 评测：改用大词表词分整体更差，不改）。
        first("helo", null); assertEquals("help", target("helo"))
        assertEquals("help", target("helo", "can"))
        // 上游纠错引擎漏打记 4.5、按偏记 2.5：the webt 的 went（b→n）和 web（多打 t）分数接近，两个都在前面、不自动换。
        assertTrue("web" in manager.getDirectWordSuggestions("webt", true, previousWord = { "the" }).take(2))
        assertNull(target("webt", "the"))
        assertEquals("went", first("webt", "i")); assertEquals("went", target("webt", "i"))
        assertEquals("going", first("g", "am"))
        assertFalse("sent" in manager.getDirectWordSuggestions("went", true, previousWord = { "i" }))
    }

    @Test fun thePreviousWordIsTheOneRightBeforeTheTypedWord() {
        assertEquals("say", previousWordBefore("I just say "))
        assertEquals("im", previousWordBefore("I'm "))
        assertEquals("so", previousWordBefore("so  "))
        assertNull(previousWordBefore(""))
        assertNull(previousWordBefore("end. "))
        assertNull(previousWordBefore("well, "))
        assertNull(previousWordBefore("中文 "))
        assertNull(previousWordBefore("word"))
        assertNull(previousWordBefore("abc1say "))
        assertNull(previousWordBefore("cafésay "))
        assertEquals("say", previousWordBefore("café say "))
        assertNull(previousWordBefore("say \n"))
    }

    @Test fun realEditorSpaceReturnsExactlyTheWordUsedByTheNextWordGuard() {
        for ((before, enabled, expected) in listOf(Triple("i", true, "I"),
                Triple("i", false, "i"), Triple("taxi", true, "taxi"), Triple("a.i", true, "a.i"))) {
            val editor = EditText(app)
            editor.setText(before)
            editor.setSelection(before.length)
            val ic = requireNotNull(editor.onCreateInputConnection(EditorInfo()))
            val word = commitDirectEnglishSpace("i", enabled, ic) { ic.commitText(" ", 1) }
            assertEquals(expected + " ", editor.text.toString())
            assertEquals(if (expected == "I") "I" else "i", word)
            assertEquals(word + " ", ic.getTextBeforeCursor(word.length + 1, 0).toString())
            if (expected == "I") assertTrue(EnglishNextWords.predict(app, word).isNotEmpty())
        }
    }

    @Test fun pinyinWordModeUrlPasswordAndInternalFieldsKeepTheirInputUnmodified() {
        val chinese = InputProfiles.current("rime_ice")
        fun allowed(ascii: Boolean, profile: com.kingzcheung.xime.settings.InputProfile = chinese, type: Int = InputType.TYPE_CLASS_TEXT,
            secret: Boolean = false, internal: Boolean = false) = englishDirectOptionsAllowed(ascii, profile, secret,
                EditorFieldPolicy.fromInputType(type).scoped, internal)
        assertFalse(allowed(false))
        assertTrue(allowed(true))
        assertFalse(allowed(true, secret = true))
        assertFalse(allowed(true, internal = true))
        for (variation in listOf(InputType.TYPE_TEXT_VARIATION_URI, InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS,
                InputType.TYPE_TEXT_VARIATION_PASSWORD)) assertFalse(allowed(true, type = InputType.TYPE_CLASS_TEXT or variation))
        assertFalse(allowed(false, chinese.copy(language = InputLanguage.ENGLISH, scheme = com.kingzcheung.xime.settings.InputScheme.WORDS)))
        assertFalse(allowed(false, chinese.copy(language = InputLanguage.MALAY, scheme = com.kingzcheung.xime.settings.InputScheme.DIRECT)))
    }
}
