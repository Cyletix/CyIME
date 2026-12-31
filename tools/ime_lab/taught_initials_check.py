"""按声母打过一次的词（bj 笔记、xq 需求），换一句话再这样打，停一下首选对不对。真引擎，量的工具，不是过不过的检查。

教：每个词在一句话里打一次，这个词只打声母、别的字打全，像人改字那样上屏。量三样（只打，不上屏）：
  再打    同一个词，换一句话，照样只打声母
  别的词  同样的声母，这一句里是另一个词（教过 沙发 sf，这句是 身份）
  打全    每个字都打全的句子，应该一句不变
改前的样子：CYIME_MEANT=0（主机版引擎认这个环境变量）。

    python3 tools/ime_lab/taught_initials_check.py 工作目录 CASES.tsv[,CASES.tsv] [--layout 26键] [--half tune] [--out 逐句结果]

工作目录：host_replay/cloud_setup.sh 备好的。CASES.tsv：public_eval 的 build_wechat_set.py、build_life_set.py、build_person_set.py 出的。要装 jieba。
"""
from __future__ import annotations

import argparse
import collections
import csv
from pathlib import Path
import random

from taught_aside_check import LAYOUTS, measure

SEED = 20270101


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("work", type=Path)
    parser.add_argument("cases")
    parser.add_argument("--layout", default="26键", choices=["26键", "14键", "九键"])
    parser.add_argument("--half", default="tune")
    parser.add_argument("--picks", type=int, default=1)
    parser.add_argument("--others", type=int, default=300)
    parser.add_argument("--full", type=int, default=300)
    parser.add_argument("--alone", action="store_true", help="教的时候单打这个词（九键一句里夹简拼多半选不出来）")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    import jieba
    jieba.setLogLevel(60)
    keys = LAYOUTS[args.layout][1]
    rows = []
    for path in args.cases.split(","):
        with open(path, encoding="utf-8") as f:
            rows += [(row["text"], row["pinyin"].split("'")) for row in csv.DictReader(f, delimiter="\t")
                     if row["half"] == args.half and 5 <= len(row["text"]) <= 16]

    def short(text: str, reading: list[str], at: int) -> str:
        return keys([one[0] if i in (at, at + 1) else one for i, one in enumerate(reading)])

    rng = random.Random(SEED)
    uses = collections.defaultdict(list)
    for text, reading in rows:
        at = 0
        for word in jieba.cut(text):
            if len(word) == 2 and all(one[0] not in "aeo" for one in reading[at:at + 2]):
                uses[word].append((text, reading, at))
            at += len(word)
    words = [word for word, found in uses.items() if len({one[0] for one in found}) > 1]
    rng.shuffle(words)
    taught, meant = {}, {}  # 声母的键 -> 词
    again = []
    for word in words:
        first, *rest = rng.sample(uses[word], len(uses[word]))
        letters = keys([one[0] for one in first[1][first[2]:first[2] + 2]])
        if letters in meant:
            continue
        meant[letters] = word
        taught[word] = first
        again += [one for one in rest if one[0] != first[0]][:2]
    lessons = {one[0] for one in taught.values()}
    others = [one for word, found in uses.items() for one in found
              if meant.get(keys([s[0] for s in one[1][one[2]:one[2] + 2]]), word) != word and one[0] not in lessons]
    full = [one for one in rows if one[0] not in lessons]
    if args.alone:
        script = [f"T\t{letters}\t{word}" for letters, word in meant.items() for _ in range(args.picks)]
    else:
        script = [f"T\t{short(*one)}\t{one[0]}" for one in taught.values() for _ in range(args.picks)]
    script += [f"M\t再打\t{short(*one)}\t{one[0]}" for one in again]
    script += [f"M\t别的词\t{short(*one)}\t{one[0]}" for one in rng.sample(others, min(args.others, len(others)))]
    script += [f"M\t打全\t{keys(reading)}\t{text}" for text, reading in rng.sample(full, min(args.full, len(full)))]
    measured = measure(args.work.resolve(), args.layout, script, most_failed=0.7)  # 九键、14 键上有的词列表里没有，教不进去
    if args.out:
        args.out.write_text("".join("\t".join(row) + "\n" for row in measured), encoding="utf-8")
    for label in ("再打", "别的词", "打全"):
        here = [row for row in measured if row[1] == label]
        right = sum(row[4] == "1" for row in here)
        print(f"{args.layout} {label}：{right} / {len(here)}（{100 * right / max(1, len(here)):.1f}%），前三 {sum(row[4] in ('1', '2', '3') for row in here)}")


if __name__ == "__main__":
    main()
