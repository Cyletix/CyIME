package com.kingzcheung.xime.service

import android.content.SharedPreferences
import android.os.Handler
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.ExtractedText
import android.view.inputmethod.InputConnection
import androidx.compose.runtime.mutableStateOf
import com.kingzcheung.xime.settings.InputLanguage
import org.junit.Assert.*
import org.junit.Test
import org.mockito.kotlin.*

/** #1360：模拟宿主的上屏回执和换框，真正执行服务的探测和结果投递。 */
class TerminalAssociationTest {
    private val service = mock<XimeInputMethodService>()
    private val prediction = mock<PredictionManager>()
    private val handler = mock<Handler>()
    private val connection = mock<InputConnection>()
    private val prefs = mock<SharedPreferences>()
    private val readiness = InputReadiness().apply { completeStartup() }
    private val ui = mutableStateOf(InputUIState(currentSchemaId = "rime_ice"))
    private val candidates = mutableStateOf(CandidateState())

    init {
        mapOf(
            "predictionManager" to prediction, "candidateState" to candidates,
            "mainHandler" to handler, "uiState" to ui,
            "inputReadiness" to readiness, "editorInputPolicy" to EditorSessionInputPolicy(),
        ).forEach { (name, value) ->
            XimeInputMethodService::class.java.getDeclaredField(name).apply {
                isAccessible = true
                set(service, value)
            }
        }
        whenever(service.isTerminalEditor()).thenReturn(true)
        whenever(service.isChineseMode).thenReturn(true)
        whenever(service.currentInputConnection).thenReturn(connection)
        whenever(service.currentInputEditorInfo).thenReturn(EditorInfo().apply { inputType = 0x220000 })
        whenever(service.getSharedPreferences(any(), any())).thenReturn(prefs)
        whenever(prefs.getBoolean(any(), any())).thenReturn(true)
        doCallRealMethod().whenever(service).predictInReadableTerminal(any(), any())
    }

    private fun post(): Runnable {
        service.predictInReadableTerminal("我们")
        val posted = argumentCaptor<Runnable>()
        verify(handler).post(posted.capture())
        return posted.firstValue
    }

    @Test fun onlyTheCommittedWordReachesThePredictionEngineAndResultsExpireWithTheEditor() {
        whenever(connection.getExtractedText(any(), any())).thenReturn(ExtractedText().apply {
            text = "草稿我们"
            selectionStart = 4
            selectionEnd = 4
        })
        post().run()
        val deliver = argumentCaptor<(List<String>) -> Unit>()
        verify(prediction).predictForReadableTerminal(eq("我们"), eq(InputLanguage.CHINESE), deliver.capture())
        verify(prediction, never()).recordInput(any())
        verify(prediction, never()).replaceCommittedText(any())
        verify(prediction, never()).getPrediction(any(), any(), any())
        deliver.firstValue(listOf("的"))
        assertEquals(listOf("的"), candidates.value.associationCandidates)
        readiness.newEditorSession()
        candidates.value = CandidateState()
        deliver.firstValue(listOf("旧词"))
        assertTrue(candidates.value.associationCandidates.isEmpty())
    }

    @Test fun completionOnlyAppendsTheSuffixAtTheOriginalVerifiedPrefix() {
        ui.value = ui.value.copy(isAsciiMode = true)
        candidates.value = CandidateState(pendingEnglishText = "hel", englishReplaceSupported = false)
        val snapshot = ExtractedText().apply { text = "hel"; selectionStart = 3; selectionEnd = 3 }
        whenever(connection.getExtractedText(any(), any())).thenReturn(snapshot)
        service.predictInReadableTerminal("hel", completing = true)
        val task = argumentCaptor<Runnable>()
        verify(handler).post(task.capture())
        task.firstValue.run()
        verify(prediction).predictForReadableTerminal(eq("hel"), eq(InputLanguage.ENGLISH), any())
        doCallRealMethod().whenever(service).appendTerminalCompletion(any(), any())
        whenever(service.commitTextSilently(any(), any(), any(), any())).thenReturn(TextCommitResult.ACCEPTED_HOST)
        assertFalse(service.appendTerminalCompletion("hel", "Help"))
        assertFalse(service.appendTerminalCompletion("hel", "hel"))
        snapshot.text = "hey"
        assertFalse(service.appendTerminalCompletion("hel", "hello"))
        snapshot.text = "hel"
        snapshot.startOffset = 4
        assertFalse(service.appendTerminalCompletion("hel", "hello"))
        snapshot.startOffset = 0
        assertTrue(service.appendTerminalCompletion("hel", "hello"))
        verify(service).commitTextSilently("lo", false, true, CommitCaret.NONE)
        verify(connection, never()).deleteSurroundingText(any(), any())
    }

    @Test fun unreadableTerminalDoesNotReserveOrPredict() {
        post().run()
        verify(connection).getExtractedText(any(), any())
        verify(prediction, never()).reservePrediction()
        verify(prediction, never()).predictForReadableTerminal(any(), any(), any())
    }

    @Test fun newerKeyInvalidatesProbeBeforeReadingEditor() {
        val posted = post()
        whenever(prediction.requestRevision).thenReturn(1L)
        posted.run()
        verifyNoInteractions(connection)
    }

    @Test fun disabledPredictionAndNonChineseInputNeverProbe() {
        service.predictInReadableTerminal("hello")
        whenever(service.isChineseMode).thenReturn(false)
        service.predictInReadableTerminal("我们")
        whenever(service.isChineseMode).thenReturn(true)
        whenever(prefs.getBoolean(any(), any())).thenReturn(false)
        service.predictInReadableTerminal("我们")
        val tasks = argumentCaptor<Runnable>()
        verify(handler).post(tasks.capture())
        tasks.firstValue.run()
        verifyNoInteractions(connection)
    }
}
