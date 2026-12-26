#!/usr/bin/env python3
"""The tones each character takes as each syllable, for making 注音 sentences by the tones typed (cyime_rime/tone_table.h).

    python3 tools/zhuyin/build_tones.py --mcbopomofo <McBopomofo>/Source/Data --out app/src/main/assets/rime_chinese/cyime_tones.txt \
        --lua-out app/src/main/assets/rime_chinese/lua/cyime_zhuyin_tones.lua

Source: McBopomofo (MIT) BPMFBase.txt (characters) and BPMFMappings.txt (phrases: 不 in 不是 is ㄅㄨˊ, 們 in 我們 ㄇㄣ˙).
pypinyin's (MIT) phrases tell which characters are neutral at the end of a word on the mainland (晚上, 出来).
Lines "<syllable as rime_ice spells it>\t<tone 1-5, 5 = neutral, 6 = neutral, but not as the first of a word>\t<characters>". The dictionary is simplified, so each
character stands there in both forms. A character that is not listed under a syllable may take any tone there. A tone only
one rare phrase has is left out (飲料吧 ㄅㄚˋ let 吧 stand where ㄅㄚˋ was typed for 爸). The first reading on the mainland counts too
(期 ㄑㄧˉ, 研究 ㄧㄢˊ ㄐㄧㄡˉ). The neutral tone rules characters out only for the syllables of NEUTRAL, whose particles nearly always
are what is meant; elsewhere any character may be typed with it (晚上, 好哇, 地方).
The Lua table is the same by character alone, for the order of the candidates (cyime_zhuyin_tone.lua); it must not be the
stricter of the two, or a sentence made here is put behind every word there.
"""
import argparse
import collections
import re
import sys

import opencc
from pypinyin import Style, pinyin as mainland
from pypinyin.phrases_dict import phrases_dict
from build_cyime_tw import pinyin

MARK = {"ˊ": 2, "ˇ": 3, "ˋ": 4, "˙": 5}
# What people type besides the dictionary's tone: 一 and 不 change theirs before another syllable, and are typed either way.
ALSO = {("yi", "一"): (1, 2, 4), ("bu", "不"): (2, 4)}
# McBopomofo tags 那 in questions ㄋㄚˇ too; who types that tone wants 哪 (哪兩個 came out 那兩個).
NOT = {("na", "那"): 3}
NEUTRAL = set("de le ma men me ne ba zi zhe ge a".split())


def tone(bopomofo):
    return MARK.get(bopomofo[-1], MARK.get(bopomofo[0], 1))


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--mcbopomofo", required=True)
    parser.add_argument("--out", required=True)
    parser.add_argument("--lua-out", required=True)
    args = parser.parse_args()
    t2s = opencc.OpenCC("t2s.json")
    han = re.compile(r"[㐀-鿿]+")
    table, any_syllable = collections.defaultdict(set), collections.defaultdict(set)

    def add(char, syllable, t, alone=True):
        if alone:
            any_syllable[char].add(t)
        for form in {char, t2s.convert(char)}:
            table[syllable, t].add(form)

    said, common = collections.Counter(), collections.Counter()
    occ = {}
    for line in open(args.mcbopomofo + "/phrase.occ", encoding="utf-8"):
        fields = line.split()
        if len(fields) == 2 and fields[1].isdigit():
            occ[fields[0]] = int(fields[1])
    for line in open(args.mcbopomofo + "/BPMFMappings.txt", encoding="utf-8"):
        fields = line.split()
        if len(fields) == len(fields[0]) + 1 and han.fullmatch(fields[0]):
            for char, bopomofo in zip(fields[0], fields[1:]):
                if pinyin(bopomofo):
                    said[char, pinyin(bopomofo), tone(bopomofo)] += 1
                    common[char, pinyin(bopomofo), tone(bopomofo)] += occ.get(fields[0], 0)
    for (char, syllable, t), phrases in said.items():
        if phrases > 1 or common[char, syllable, t] >= 10 or t == 5:
            add(char, syllable, t)
    # A tone no phrase has, of a character common in phrases as that syllable (其 ㄑㄧˉ, 只 ㄓˉ which is 隻): not what is meant,
    # and it put 其實 before 七十, 只是 before 知識.
    often, readings = collections.Counter(), collections.defaultdict(set)
    for (char, syllable, t), count in common.items():
        often[char, syllable] += count
        readings[char].add(syllable)
    for line in open(args.mcbopomofo + "/BPMFBase.txt", encoding="utf-8"):
        fields = line.split()
        if len(fields) >= 2 and len(fields[0]) == 1 and han.fullmatch(fields[0]):
            syllable, t = pinyin(fields[1]), tone(fields[1])
            heard = any(said[fields[0], s, t] for s in readings[fields[0]])
            if syllable is None:
                any_syllable[fields[0]].add(t)
            elif said[fields[0], syllable, t] or often[fields[0], syllable] < 300:
                add(fields[0], syllable, t, heard or sum(often[fields[0], s] for s in readings[fields[0]]) < 300)
    for char in "".join({char for (syllable, t), chars in list(table.items()) for char in chars}):
        reading = re.fullmatch("([a-zü]+)([1-4])", mainland(char, style=Style.TONE3)[0][0])
        if reading:
            add(char, reading[1].replace("ü", "v") if reading[1][0] in "nl" else reading[1].replace("ü", "u"), int(reading[2]))
    for (syllable, char), tones in ALSO.items():
        for t in tones:
            add(char, syllable, t)
    for (syllable, char), t in NOT.items():
        table[syllable, t].discard(char)
        any_syllable[char].discard(t)
    for word, readings in phrases_dict.items():
        for char, reading in list(zip(word, readings))[1:]:
            syllable = reading[0].replace("ü", "v")
            if han.fullmatch(char) and re.fullmatch("[a-z]+", syllable) and char not in table[syllable, 5]:
                table[syllable, 6].add(char)
                any_syllable[char].add(5)
    for syllable, t in list(table):
        if t > 4 and syllable not in NEUTRAL:
            del table[syllable, t]
    # rime_ice writes nüe, lüe as nve, lve; both spellings are syllables there.
    for (syllable, t), chars in list(table.items()):
        other = {"nue": "nve", "lue": "lve", "nve": "nue", "lve": "lue"}.get(syllable)
        if other:
            table[other, t] |= chars
    with open(args.out, "w", encoding="utf-8", newline="\n") as out:
        out.write("# Generated by tools/zhuyin/build_tones.py from McBopomofo (MIT) BPMFBase.txt, BPMFMappings.txt and pypinyin (MIT).\n")
        for (syllable, t), chars in sorted(table.items()):
            out.write(f"{syllable}\t{t}\t{''.join(sorted(chars))}\n")
    groups = collections.defaultdict(list)
    for char, tones in any_syllable.items():
        groups["".join(map(str, sorted(tones)))].append(char)
    with open(args.lua_out, "w", encoding="utf-8", newline="\n") as out:
        out.write("-- Tones each character can take (1-4, 5 = neutral), from McBopomofo (MIT) BPMFBase.txt, BPMFMappings.txt and pypinyin (MIT);\n"
                  "-- generated by tools/zhuyin/build_tones.py for cyime_zhuyin_tone.lua.\nreturn {\n")
        for key in sorted(groups):
            out.write(f'  ["{key}"] = "{"".join(sorted(groups[key]))}",\n')
        out.write("}\n")
    print(len(table), "rows,", sum(map(len, table.values())), "characters", file=sys.stderr)


if __name__ == "__main__":
    main()
