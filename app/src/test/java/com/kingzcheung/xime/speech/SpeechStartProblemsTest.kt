package com.kingzcheung.xime.speech

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.kingzcheung.xime.R
import com.kingzcheung.xime.settings.InputLanguage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** 语音起不来时说清原因；模型类问题点提示能去设置下载（11-25 用户）。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = android.app.Application::class)
class SpeechStartProblemsTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test fun modelProblemsPointToSettings() {
        val settingsProblems = listOf(SpeechStartProblem.MODEL_MISSING, SpeechStartProblem.LANGUAGE_UNSUPPORTED,
            SpeechStartProblem.LANGUAGE_SWITCH_FAILED, SpeechStartProblem.LOAD_FAILED, SpeechStartProblem.PROCESS_DIED,
            SpeechStartProblem.LOCAL_OFF, SpeechStartProblem.NOT_READY, SpeechStartProblem.UNKNOWN,
            SpeechStartProblem.MODEL_NOT_DOWNLOADED, SpeechStartProblem.NO_SUPPORTED_MODEL)
        settingsProblems.forEach { problem ->
            assertTrue(problem.name, problem.opensSettings)
            assertTrue(problem.name, problem.text(context, InputLanguage.CHINESE).isNotBlank())
        }
    }

    @Test fun otherProblemsSayWhatToDoWithoutTheSettingsLink() {
        listOf(SpeechStartProblem.SERVICE_UNAVAILABLE, SpeechStartProblem.RUNTIME_MISSING,
            SpeechStartProblem.MICROPHONE_UNAVAILABLE, SpeechStartProblem.RECORDING_STOPPED).forEach { problem ->
            assertFalse(problem.name, problem.opensSettings)
            assertTrue(problem.name, problem.text(context).isNotBlank())
        }
    }

    @Test fun languageNameInTheMessageComesFromResources() {
        val japanese = context.getString(R.string.settings_language_name_ja)
        assertEquals(context.getString(R.string.settings_smart_speech_problem_language_unsupported, japanese),
            SpeechStartProblem.LANGUAGE_UNSUPPORTED.text(context, InputLanguage.JAPANESE))
    }

    @Test fun startupFailureCarriesItsProblemForTheDisplayLayer() {
        val failure = SpeechStartFailure(SpeechStartProblem.LANGUAGE_UNSUPPORTED, InputLanguage.JAPANESE)
        assertEquals(SpeechStartProblem.LANGUAGE_UNSUPPORTED, failure.speechStartProblem())
        assertEquals(SpeechStartProblem.LANGUAGE_UNSUPPORTED.text(context, InputLanguage.JAPANESE),
            speechStartMessage(context, failure, SpeechStartProblem.UNKNOWN))
        // 内部原因（异常对象名）不能顶替给用户看的话。
        assertNotEquals(failure.message, speechStartMessage(context, failure, SpeechStartProblem.UNKNOWN))
    }

    @Test fun unknownExceptionFallsBackWithoutShowingItsOwnText() {
        val message = speechStartMessage(context, IllegalStateException("stop failed at line 42"),
            SpeechStartProblem.RECORDING_STOPPED)
        assertEquals(SpeechStartProblem.RECORDING_STOPPED.text(context), message)
        assertFalse(message.contains("line 42"))
    }
}
