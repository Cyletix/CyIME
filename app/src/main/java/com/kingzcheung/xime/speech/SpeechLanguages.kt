package com.kingzcheung.xime.speech

import com.kingzcheung.xime.settings.InputLanguage

/** Explicit capabilities of the shipped recognizers. Unknown models are never assumed Chinese. */
object SpeechLanguages {
    internal val japaneseModels = listOf(SpeechModelCatalog.ZIPFORMER_JA_INT8,
        SpeechModelCatalog.ZIPFORMER_JA, SpeechModelCatalog.SENSEVOICE)

    fun supports(mode: String, language: InputLanguage): Boolean = when (SpeechModelSelection.primary(mode)) {
        SpeechModelCatalog.ZIPFORMER -> language == InputLanguage.CHINESE
        SpeechModelCatalog.ZIPFORMER_JA, SpeechModelCatalog.ZIPFORMER_JA_INT8 -> language == InputLanguage.JAPANESE
        SpeechModelCatalog.PARAFORMER -> language in setOf(InputLanguage.CHINESE, InputLanguage.ENGLISH)
        SpeechModelCatalog.SENSEVOICE -> language in InputLanguage.speech
        else -> false
    }

    /** Keep a compatible saved choice. A language fallback is session-local, never persisted. */
    fun select(language: InputLanguage, preferred: String, isReady: (String) -> Boolean): String {
        if (language == InputLanguage.UNSPECIFIED) throw SpeechLanguageFailure(SpeechStartProblem.LANGUAGE_NOT_MARKED, language)
        if (language !in InputLanguage.speech) throw SpeechLanguageFailure(SpeechStartProblem.NO_RECOGNIZER, language)
        if (supports(preferred, language)) {
            if (!isReady(preferred)) throw SpeechStartFailure(SpeechStartProblem.MODEL_NOT_DOWNLOADED, language)
            return preferred
        }
        val alternatives = when (language) {
            InputLanguage.CHINESE -> listOf(SpeechModelCatalog.PARAFORMER, SpeechModelCatalog.ZIPFORMER, SpeechModelCatalog.SENSEVOICE)
            InputLanguage.ENGLISH -> listOf(SpeechModelCatalog.PARAFORMER, SpeechModelCatalog.SENSEVOICE)
            InputLanguage.JAPANESE -> japaneseModels
            in InputLanguage.senseVoiceOnly -> listOf(SpeechModelCatalog.SENSEVOICE)
            else -> emptyList()
        }
        // A selected two-pass mode may already have a suitable multilingual second recognizer.
        val candidates = if (SpeechModelSelection.hasCorrection(preferred))
            listOf(SpeechModelCatalog.SENSEVOICE) + alternatives else alternatives
        return candidates.distinct().firstOrNull { supports(it, language) && isReady(it) }
            ?: throw SpeechStartFailure(SpeechStartProblem.NO_SUPPORTED_MODEL, language)
    }
}
