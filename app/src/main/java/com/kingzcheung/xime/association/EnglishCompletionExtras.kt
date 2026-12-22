package com.kingzcheung.xime.association

import com.kingzcheung.xime.glide.glideExtraWords

/**
 * 英文补全、拼错改正用的补充词（#774：prioritize、voucher、embarrassed、guessed 这些常用词补全不出，还被当成拼错）。
 * english.txt 只有九千多个网页常用词；滑行的补充词表 english_glide_words.txt 正好是它没有的六千多个日常词，这里接着用，
 * 按那张表给的排名插进来。去掉两种：脏话（english.txt 本来就去掉了，滑行另说），和语料里别人拼错的写法、残缺的词。
 */
internal object EnglishCompletionExtras {
    const val FILE = "english_glide_words.txt"

    private val rude = ("shit shitty bullshit fuck fucked fucker fuckers fucking motherfucker goddamn damnit bitch bitches crap crappy " +
        "piss pissed ass asshole assholes arse dick cock cum slut whore bastard bastards boobs porn pornography pussy penis penises " +
        "vagina horny rape raped wtf lmao").split(' ')
    private val misspelled = ("accomodate accomodations avaliable barbeque bertuccis blet bletted caf cappucino carmel coffe conlang expresso " +
        "fianc franca frappucino jalape jalepenos kung nobu olds pepporoni reciept recieve recipt resturant sinograms thankyou " +
        "theather tommorow trenta vente wil wokeism").split(' ')
    private val excluded = (rude + misspelled).toHashSet()

    fun words(lines: Sequence<String>): List<Pair<String, Int>> = glideExtraWords(lines).filter { it.first !in excluded }
}
