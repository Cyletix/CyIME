#!/usr/bin/env python3
"""Readings the pinyin keyboards hold against a word, but 注音 must not: those Taiwan reads it with.

app/data/cyime_misread.tsv (暂停 zhan ting, 角色 jiao se, 说服 shui fu) and the rarer readings of rime_ice go by the mainland
standard; a sentence with such a word pays for it (t9/reading_table). McBopomofo's BPMFMappings.txt (MIT, Taiwan) lists many of
them as the reading of the word. Those rows are left out of the table cyime_zhuyin reads (tasks-chinese.gradle.kts writes
cyime_readings_tw.txt). A longer row (不包括 bu bao gua) goes with the listed word it holds when its other characters are read
as BPMFBase.txt has them.

Usage:
  python3 tools/zhuyin/build_readings.py --readings app/build/generated/chinese-assets/rime_ice/cyime_readings.txt \
      --mcbopomofo <McBopomofo>/Source/Data --out app/data/cyime_zhuyin_readings.tsv
"""
import argparse
import collections
import os
import sys

import opencc

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from build_cyime_tw import pinyin  # noqa: E402


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--readings", required=True)
    p.add_argument("--mcbopomofo", required=True)
    p.add_argument("--out", required=True)
    a = p.parse_args()
    simplified = opencc.OpenCC("t2s")
    same = lambda s: s.replace("lue", "lve").replace("nue", "nve")
    words, characters = collections.defaultdict(set), collections.defaultdict(set)
    for name, table in (("BPMFMappings.txt", words), ("BPMFBase.txt", characters)):
        for line in open(os.path.join(a.mcbopomofo, name), encoding="utf-8"):
            f = line.split()
            if len(f) < 2 or f[0].startswith("#"):
                continue
            spoken = [pinyin(b) for b in f[1:len(f[0]) + 1]]
            if len(spoken) == len(f[0]) and all(spoken):
                table[simplified.convert(f[0])].add(tuple(map(same, spoken)))
    rows = [line.rstrip("\n").split("\t") for line in open(a.readings, encoding="utf-8") if line.strip() and line[0] != "#"]
    rows = [(r[0], tuple(r[1].split()), "misread" in r[3:]) for r in rows if len(r) >= 3]
    # Single characters stay: the model scores words, and 的 is read di here as there.
    rows = [r for r in rows if len(r[0]) == len(r[1]) > 1]
    listed = {(text, code) for text, code, _ in rows if tuple(map(same, code)) in words.get(text, ())}
    held = collections.defaultdict(set)
    for text, code in listed:
        held[text].add(code)

    def with_listed(text, code):
        for n in range(len(text) - 1, 1, -1):
            for at in range(len(text) - n + 1):
                if code[at:at + n] in held.get(text[at:at + n], ()) and all(
                        (same(s),) in characters.get(c, ()) for i, (c, s) in enumerate(zip(text, code)) if not at <= i < at + n):
                    return True
        return False
    kept = sorted(listed | {(text, code) for text, code, misread in rows if misread and with_listed(text, code)})
    with open(a.out, "w", encoding="utf-8", newline="\n") as out:
        out.write("# 台湾就这么读的词（词、读音），注音整句里不当误读、少见读音扣分。tools/zhuyin/build_readings.py 由 McBopomofo (MIT) 生成，不要手改。\n")
        out.writelines(f"{text}\t{' '.join(code)}\n" for text, code in kept)
    print(len(kept), "readings,", len(listed), "listed,", sum(m for *_, m in rows), "misread rows", file=sys.stderr)


if __name__ == "__main__":
    main()
