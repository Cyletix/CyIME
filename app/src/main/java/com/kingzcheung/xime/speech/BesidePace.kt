package com.kingzcheung.xime.speech

/**
 * 整句定稿时 SenseVoice 陪着 X-ASR 一起听，等得起吗（[SherpaSpeechEngine] 的 fuseFinalizer）。
 *
 * 短句最多等 0.6 秒，长的按每秒录音 0.15 秒（平板实测 0.07）。慢手机自己就不用了；偶尔慢一次（刚装好、别的程序在抢）不算数：
 * 看最近几次里最快的，跳过几次以后再试一次。
 */
internal class BesidePace {
    private val recent = ArrayDeque<Double>()
    private var skipped = 0

    /** 听 [audioSec] 秒录音用了 [ms] 毫秒。两秒以下的不算：固定的那点开销会被放大成「每秒很慢」。 */
    @Synchronized fun note(audioSec: Double, ms: Double) {
        if (audioSec < MIN_SEC) return
        recent.addLast(ms / audioSec)
        while (recent.size > KEEP) recent.removeFirst()
    }

    @Synchronized fun affords(audioSec: Double): Boolean {
        // 还没量过：只拿十秒以内的试，免得很慢的手机头一次就等上十几秒。
        val pace = recent.minOrNull() ?: return audioSec <= FIRST_SEC
        if (pace * audioSec <= maxOf(600.0, 150.0 * audioSec)) { skipped = 0; return true }
        if (audioSec > FIRST_SEC || ++skipped <= RETRY_AFTER) return false
        skipped = 0
        return true
    }

    private companion object {
        const val MIN_SEC = 2.0
        const val FIRST_SEC = 10.0
        const val KEEP = 3
        const val RETRY_AFTER = 10
    }
}
