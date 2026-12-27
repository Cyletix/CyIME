package com.kingzcheung.xime.settings

import java.io.File

/**
 * App 里由键位表生成的双拼方案（首道、自然码、智能ABC、拼音加加、微软、乱序十七，和前五种的 14 键版本）写进评测用的用户目录，
 * 用的就是 App 的 DoublePinyinScheme.kt，见 write.sh。参数：用户目录、编码表 OUT（方案、音节、编码，给 -Ddouble.codes）。
 */
fun main(a: Array<String>) {
    val dir = File(a[0]); val base = File(dir, "double_pinyin_flypy.schema.yaml").readText()
    val base14 = File(dir, "double_pinyin_flypy_14jian.schema.yaml").readText()
    val codes = StringBuilder("schema\tsyllable\tcode\n")
    fun w(n: String, t: String) { File(dir, n).writeText(t) }
    for (s in DoublePinyinScheme.ALL_BUILTINS + DoublePinyinScheme.FLYPY) {
        for (y in DoublePinyinScheme.SYLLABLES) s.code(y)?.let { codes.append("${s.id}\t$y\t$it\n") }
        if (s.id == "double_pinyin_flypy") continue
        w("${DoublePinyinScheme.pauseId(s.id)}.schema.yaml", s.pauseSchema())
        w("${DoublePinyinScheme.radicalId(s.id)}.schema.yaml", s.radicalSchema())
        w("${s.id}.schema.yaml", s.schema(base))
        w("${DoublePinyinScheme.cnEnDictName(s.id)}.dict.yaml", s.cnEnDict(File(dir, "cyime_cn_en_flypy.dict.yaml").readText()))
        w("${DoublePinyinScheme.cnEnDictName(s.id)}.schema.yaml", s.cnEnDictSchema())
        val t = File(dir, "en_dicts/cn_en_flypy.txt"); if (t.isFile) w("en_dicts/${DoublePinyinScheme.cnEnName(s.id)}.txt", s.cnEnTable(t.readText()))
        if (s.ownLayout == null) { w("${DoublePinyinScheme.k14Id(s.id)}.schema.yaml", s.k14Schema(base14)) }
        println(s.id)
    }
    File(a[1]).writeText(codes.toString())
}
