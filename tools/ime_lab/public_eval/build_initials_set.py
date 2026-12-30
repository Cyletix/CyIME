"""没打全的词、前面有字的评测题：从 build_piece_set.py 的 piece-cases.tsv 改打法，字和前文不变（2026-12-31）。

一个词一个词打的人多半不打全。每段 1–3 个字出最多三种打法，group 是打法加字数：
  full   每个字都打全（mingtian）：看打全的有没有被带坏
  tail   只有最后一个字打声母（mingt）
  heads  每个字都只打声母（mt）；zh ch sh 也只打一个字母
没有声母的字（a、o、e 开头）不缩，那种打法就不出。一个字的只有 full 和 tail。只用来量，不进词库、训练文本或安装包。

    python3 -I build_initials_set.py piece-cases.tsv initials-cases.tsv

列和 piece-cases.tsv 一样；keys.py 要加 --short（request.json 里 "short": true）；双拼没有这种打法，只给全拼、14 键、九键用。
"""
import random
import sys


def main():
    rows = [line.rstrip("\n").split("\t") for line in open(sys.argv[1], encoding="utf-8")][1:]
    out = []
    for _, half, _, text, pinyin, context in rows:
        syllables = pinyin.split("'")
        if len(syllables) > 3:
            continue
        ways = [("full", syllables)]
        if syllables[-1][0] not in "aeo":
            ways.append(("tail", syllables[:-1] + [syllables[-1][0]]))
        if len(syllables) > 1 and not any(s[0] in "aeo" for s in syllables):
            ways.append(("heads", [s[0] for s in syllables]))
        out += [(half, f"{way}{len(syllables)}", text, "'".join(typed), context) for way, typed in ways]
    random.Random(2).shuffle(out)
    with open(sys.argv[2], "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for k, row in enumerate(out, 1):
            f.write(f"in{k:06}\t" + "\t".join(row) + "\n")
    print(len(out), "cases")


if __name__ == "__main__":
    main()
