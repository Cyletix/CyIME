"""Clauses in which 得 or 地 is right (写得太潦草了, 不停地打电话), to see whether the keyboard writes 的 there instead.

The other sets take a clause's keys from the dictionary, where the 地 of 慢慢地 reads di; nobody types it so. Here both are typed
de. Sources: the edited text of build_formal_set.py (group "edited": news, translations, laws; few, but always right) and the
subtitles of build_spoken_set.py (group "subtitle": where they write 得 or 地 it is right; they often write 的 for either, which
is why a 的 of theirs proves nothing). Measurement only, as those two.

    python3 build_particle_set.py CORPUS_DIR SPOKEN_CASES.tsv OUT.tsv

CORPUS_DIR as build_formal_set.py left it; jieba and pypinyin installed. Halves by the same hash. Writes id, half, group, text, pinyin.
"""
import re
import sys
from pathlib import Path

import jieba.posseg
from pypinyin import Style, lazy_pinyin

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_formal_set import CLAUSE, paragraphs  # noqa: E402
from build_set import half  # noqa: E402

# 地 that jieba takes for the particle and is none: 等地, 各地, 当地 ...
PLACE = "等各当本两该占此外内异属实場场基陆土田工草林湿盆山高平产营阵"


def particles(text):
    """Where 得 and 地 stand as particles, the first and the last character left out."""
    found, at = [], 0
    for word, flag in jieba.posseg.cut(text):
        if word in "得地" and flag.startswith("u") and 0 < at < len(text) - 1 and not (word == "地" and text[at - 1] in PLACE):
            found.append(at)
        at += len(word)
    return found


def main():
    corpus, spoken, out = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
    clauses = [("edited", m.group(0)) for _, text in paragraphs(corpus) for m in CLAUSE.finditer(text)]
    clauses += [("subtitle", line.split("\t")[3]) for line in open(spoken, encoding="utf-8")][1:]
    seen, count = set(), 0
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\n")
        for group, text in clauses:
            if not 4 <= len(text) <= 20 or text in seen or not re.search("[得地]", text):
                continue
            seen.add(text)
            places = particles(text)
            if not places:
                continue
            reading = [s.replace("ü", "v") for s in lazy_pinyin(text, style=Style.NORMAL)]
            for at in places:
                reading[at] = "de"
            count += 1
            f.write(f"pt{count:05}\t{half(text)}\t{group}\t{text}\t{chr(39).join(reading)}\n")
    print(count, "cases")


if __name__ == "__main__":
    main()
