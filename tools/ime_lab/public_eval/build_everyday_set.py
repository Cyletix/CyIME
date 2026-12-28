"""Build the set of everyday sentences (日常句子): a third, unrelated source to check what the other sets were tuned on.

By 2026-12-29 some hundred changes had been measured on the same two sources, CrossWOZ (booking a hotel) and CPED (television
dialogue). A change that only suits those two looks like progress there. These sentences took part in none of them: the
Chinese sentences of Tatoeba (tatoeba.org, CC BY 2.0 FR, written one by one by volunteers as examples of everyday
speech), used for measurement only: nothing from it may go into a dictionary, a model's training text or the app.

A case is a clause of 4-20 Han characters between punctuation, in simplified characters (the traditional ones converted),
whose dictionary reading equals pypinyin's (as in build_set.py). Clauses with the names every textbook example has
(汤姆, 玛丽 ...) are dropped: nobody types them, and they are a fifth of the file. Halves by the same hash.

    python3 build_everyday_set.py cmn_sentences.tsv.bz2 DICT_DIR OUT_DIR

Writes OUT_DIR/everyday-cases.tsv: id, half, group, text, pinyin. The group is the length, as in build_spoken_set.py:
b 4-6, c 7-10, d 11-14, e 15-20 characters.
"""
import bz2
import re
import sys
from collections import Counter
from pathlib import Path

import opencc

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_set import HAN, contextual_reading, dictionary_reading, half, readings  # noqa: E402

MIN_CHARS, MAX_CHARS = 4, 20
RUN = re.compile(rf"(?<![0-9A-Za-z０-９Ａ-Ｚａ-ｚ·{HAN}])[{HAN}]+(?![0-9A-Za-z０-９Ａ-Ｚａ-ｚ·{HAN}])")
TEXTBOOK = re.compile("汤姆|湯姆|玛丽|瑪麗|玛莉|约翰|約翰|杰克|傑克|比尔|鲍勃|鮑勃|爱丽丝|露西|贝蒂|迈克|麦克|吉姆|肯恩|南希|托姆|汤母|玛利亚|波士顿")
GROUPS = ((6, "b"), (10, "c"), (14, "d"), (20, "e"))


def main():
    source, dict_dir, out_dir = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
    words, chars = readings(dict_dir / "cn_dicts" if (dict_dir / "cn_dicts").is_dir() else dict_dir)
    simplified = opencc.OpenCC("t2s")
    seen, rows, stats = set(), [], Counter()
    with bz2.open(source, "rt", encoding="utf-8") as f:
        for line in f:
            text = simplified.convert(line.rstrip("\n").split("\t")[-1])
            stats["sentences"] += 1
            for run in RUN.findall(text):
                if not MIN_CHARS <= len(run) <= MAX_CHARS:
                    continue
                stats["runs"] += 1
                if run in seen:
                    stats["duplicate"] += 1
                    continue
                seen.add(run)
                if TEXTBOOK.search(run):
                    stats["textbook"] += 1
                    continue
                mine = dictionary_reading(run, words, chars)
                if mine is None or mine != contextual_reading(run):
                    stats["reading"] += 1
                    continue
                rows.append((half(run), next(g for n, g in GROUPS if len(run) <= n), run, "'".join(mine)))
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "everyday-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\n")
        for k, row in enumerate(rows, 1):
            f.write(f"ed{k:06}\t" + "\t".join(row) + "\n")
    print(dict(stats), len(rows), sorted(Counter((r[0], r[1]) for r in rows).items()))


if __name__ == "__main__":
    main()
