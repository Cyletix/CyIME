package com.kingzcheung.xime.speech

import java.text.Normalizer

/**
 * 这阵子说的是不是粤语（#1413）。能听粤语的只有 SenseVoice；流式首遍和 X-ASR 只会普通话，写出来的是照音凑的字。
 * 装不下两个整句模型的手机平时只有 X-ASR，等认出是粤语就换 SenseVoice 上，说回普通话再换回来。
 *
 * 认粤语靠 SenseVoice（[SenseVoiceCtc.Result.cantonese]）。它没在听的时候看另外两个：普通话上它们写的差不多，粤语上各凑各的，
 * 差一半以上就请 SenseVoice 听一遍。2027-01-01 公开录音：粤语句子六成到九成五对不上，普通话 0～4%。
 */
internal class CantoneseHabit {
    /** 说着粤语：整句定稿直接交给 SenseVoice。 */
    @get:Synchronized var speaking = false
        private set
    private var misses = 0
    private var wait = 0

    /** SenseVoice 听完一段。偶尔一段没认出来不算说回普通话，连着两段才算。 */
    @Synchronized fun heard(cantonese: Boolean) {
        if (cantonese) { speaking = true; misses = 0; wait = 0 }
        else if (speaking && ++misses >= 2) { speaking = false; misses = 0 }
    }

    /** 首遍和 X-ASR 对不上，值得请 SenseVoice 听一遍。刚请过、不是粤语的，隔 [WAIT] 段再说：装一次要一两秒。 */
    @Synchronized fun suspects(first: String, second: String): Boolean {
        if (speaking) return false
        if (wait > 0) { wait--; return false }
        return farApart(first, second)
    }

    @Synchronized fun mistaken() { wait = WAIT }

    companion object {
        const val WAIT = 20
        private const val LEAST = 4

        /** 两种写法（不算标点、大小写）差的字超过一半。太短的不算：三两个字本来就容易对不上。 */
        fun farApart(first: String, second: String): Boolean {
            val a = letters(first); val b = letters(second)
            val longer = maxOf(a.length, b.length)
            if (a.isEmpty() || b.isEmpty() || longer < LEAST) return false
            val row = IntArray(b.length + 1) { it }
            for (i in 1..a.length) {
                var corner = row[0]; row[0] = i
                for (j in 1..b.length) {
                    val above = row[j]
                    row[j] = minOf(above + 1, row[j - 1] + 1, corner + if (a[i - 1] == b[j - 1]) 0 else 1)
                    corner = above
                }
            }
            return row[b.length] * 2 > longer
        }

        /** 数字不算：同一个号码，一个写「一三八」一个写「138」。 */
        private fun letters(text: String) = Normalizer.normalize(text, Normalizer.Form.NFKC).lowercase()
            .filter { it.isLetter() && it !in "零〇一二两三四五六七八九十百千万亿幺点" }
    }
}
