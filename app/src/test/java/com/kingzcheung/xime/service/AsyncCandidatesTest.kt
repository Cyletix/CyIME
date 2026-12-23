package com.kingzcheung.xime.service

import com.kingzcheung.xime.plugin.core.lua.CandidateProviderCandidate
import com.kingzcheung.xime.rime.CandidateReadingInfo
import com.kingzcheung.xime.settings.EngineProfile
import com.kingzcheung.xime.settings.InputLanguage
import com.kingzcheung.xime.settings.InputLayout
import com.kingzcheung.xime.settings.InputProfile
import com.kingzcheung.xime.settings.InputScheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AsyncCandidatesTest {
    private val profile = InputProfile(
        InputLanguage.CHINESE, InputScheme.PINYIN, InputLayout.QWERTY, EngineProfile.Rime("rime_ice"),
    )

    @Test fun providerSelectionUsesPriorityThenPluginId() {
        assertEquals("b", AsyncCandidateRules.chooseProvider(listOf("a" to 0, "b" to 10, "c" to 10)))
        assertEquals("a", AsyncCandidateRules.chooseProvider(listOf("b" to -1, "a" to 0)))
        assertNull(AsyncCandidateRules.chooseProvider(emptyList()))
    }

    @Test fun requestCarriesOnlyCurrentCompositionAndProfile() {
        val request = AsyncCandidateRules.requestFor(
            profile, CandidateReadingInfo(reading = "yanglikun", input = "yang'likun"), "yang'li'kun", "rime_ice",
        )
        assertEquals("yang'likun", request.inputText)
        assertEquals("yanglikun", request.reading)
        assertEquals("yang'li'kun", request.preedit)
        assertEquals("zh", request.language)
        assertEquals("pinyin", request.scheme)
        assertEquals("qwerty", request.layout)
        assertEquals("alphabetic", request.layoutKind)
        assertEquals("keyboard", request.mode)
        assertEquals("rime_ice", request.schemaId)
    }

    @Test fun sanitizeDropsInvalidDuplicatesAndLoadingText() {
        val out = AsyncCandidateRules.sanitizeCandidates(
            listOf(
                CandidateProviderCandidate("  "),
                CandidateProviderCandidate("本地一"),
                CandidateProviderCandidate("杨丽坤", " 云端 "),
                CandidateProviderCandidate("杨丽坤", "重复"),
                CandidateProviderCandidate(AsyncCandidateRules.LOADING_TEXT),
                CandidateProviderCandidate("带\n换行"),
                CandidateProviderCandidate("长".repeat(AsyncCandidateRules.MAX_TEXT_LENGTH + 1)),
                CandidateProviderCandidate("阳历", "注".repeat(AsyncCandidateRules.MAX_COMMENT_LENGTH + 1)),
            ),
            limit = 5,
            shownOrLocal = listOf("本地一"),
        )
        assertEquals(listOf("杨丽坤", "阳历"), out.map { it.text })
        assertEquals("云端", out[0].comment)
        assertEquals("", out[1].comment)
        assertEquals(2, AsyncCandidateRules.sanitizeCandidates(
            listOf(CandidateProviderCandidate("一"), CandidateProviderCandidate("二"), CandidateProviderCandidate("三")),
            limit = 2, shownOrLocal = emptyList(),
        ).size)
    }

    @Test fun loadingSlotGoesAfterFirstLocalAndRestoresExactly() {
        val original = CandidateState(
            candidates = listOf("本地一", "本地二"),
            candidateComments = listOf("c1", "c2"),
            inputText = "yanglikun", isComposing = true, engineRevision = 7,
        )
        val loading = AsyncCandidateRules.withLoadingSlot(original)!!
        assertEquals(listOf("本地一", AsyncCandidateRules.LOADING_TEXT, "本地二"), loading.candidates)
        assertEquals(1, AsyncCandidateRules.loadingSlotIndex(loading))
        assertNull(AsyncCandidateRules.withLoadingSlot(loading))
        assertEquals(original, AsyncCandidateRules.removeLoadingSlot(loading, 1))
    }

    @Test fun replacingLoadingSlotInsertsProviderCandidatesWithLearnMetadata() {
        val loading = AsyncCandidateRules.withLoadingSlot(
            CandidateState(candidates = listOf("本地"), candidateComments = listOf("bd"), isComposing = true)
        )!!
        val replaced = AsyncCandidateRules.replaceLoadingSlot(
            loading, 1, listOf(CandidateProviderCandidate("杨丽坤"), CandidateProviderCandidate("阳历", "注释")),
            learnSchema = "rime_ice", learnCode = "yanglikun",
        )!!
        assertEquals(listOf("本地", "杨丽坤", "阳历"), replaced.candidates)
        assertEquals(listOf("bd", "", "注释"), replaced.candidateComments)
        assertEquals(CandidateAction.engine(0), replaced.candidateActions[0])
        val async = replaced.candidateActions[1]
        assertTrue(async.isAsyncCandidate)
        assertEquals("杨丽坤", async.commitText)
        assertEquals("rime_ice", async.asyncLearnSchema)
        assertEquals("yanglikun", async.asyncLearnCode)
        assertNull(AsyncCandidateRules.replaceLoadingSlot(replaced, 1, listOf(CandidateProviderCandidate("别"))))
    }

    @Test fun asyncCandidateActionCarriesProviderPluginId() {
        val loading = AsyncCandidateRules.withLoadingSlot(
            CandidateState(candidates = listOf("本地"), isComposing = true)
        )!!
        val replaced = AsyncCandidateRules.replaceLoadingSlot(
            loading, 1, listOf(CandidateProviderCandidate("杨丽坤")),
            learnSchema = "rime_ice", learnCode = "yanglikun",
            providerPluginId = "com.kingzcheung.xime.plugin.cloud_candidates",
        )!!
        val action = replaced.candidateActions[1]
        assertEquals("com.kingzcheung.xime.plugin.cloud_candidates", action.providerPluginId)
        assertEquals("杨丽坤", action.commitText)
    }

    @Test fun emptyLocalCandidatesUseFirstSlotAndRemovalRestoresEmptyActions() {
        val empty = CandidateState(inputText = "a", isComposing = true, engineRevision = 1)
        val loading = AsyncCandidateRules.withLoadingSlot(empty)!!
        assertEquals(listOf(AsyncCandidateRules.LOADING_TEXT), loading.candidates)
        assertEquals(listOf(CandidateAction.asyncLoading()), loading.candidateActions)
        assertEquals(empty, AsyncCandidateRules.removeLoadingSlot(loading, 0))
    }
}
