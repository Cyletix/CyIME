#!/usr/bin/env python3
"""常见的姓和名（2026-12-25）：给引擎的一张表，和补进主词库的名。

  uv run --with pypinyin python tools/dictionaries/given_names/build.py [--weights 800,300,100]

读同目录的 given-names.txt（两个字的名，分三档）、surnames.tsv（姓）、called.tsv（称呼、单字名）。写两份：
  app/src/main/assets/rime_chinese/cyime_given_names.txt  引擎用：S 姓 占人口百分比、G 名 分量、T 称呼 分量（librime-t9/src/person_names.h）
  app/data/cyime_given_names.tsv                          词库里没有、或者压得太低的：词、拼音、权重（构建时只往上提）。
                                                          两个字的名（心怡）；常见的姓配称呼（张姐、陈工）、小李 老王、姓配单字名（刘军）
三个字的全名不收：姓和名各一张表，引擎自己拼（张 + 心怡）。
名在词库里的权重按档给，再压到同音、同一串键上最常用的词的一半以下，平常的词不会被名压住（和 new_words.py 同一条规矩）。
"""
import argparse
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[2]
sys.path.insert(0, str(HERE.parent))
import new_words  # noqa: E402

SHARE = {1: 8, 2: 3, 3: 1}  # 引擎那张表里一档的一个名有多常见（相对）
SHARE_ONE = {1: 80, 2: 25, 3: 6}  # 单字名的（单字名约占两成，字少，一个字的份量大）
COUNT_ONE = {1: 30, 2: 12, 3: 4}  # 词库里姓 + 单字名，每一个百分点人口的姓多少次
LEAST = 8  # 比这还少见的不收


# 当姓、称呼时和 pypinyin 单字读音不一样的。
SAID = {"单": "shan", "曾": "zeng", "解": "xie", "仇": "qiu", "区": "ou", "查": "zha", "盖": "ge", "尉": "wei", "缪": "miao", "朴": "piao",
        "翟": "zhai", "覃": "qin", "任": "ren", "华": "hua", "宁": "ning", "乐": "yue", "召": "shao", "冼": "xian", "员": "yun", "长": "chang",
        "吕": "lv", "佳": "jia", "大夫": "dai fu", "会计": "kuai ji", "教练": "jiao lian", "校长": "xiao zhang", "行": "hang", "都": "du",
        "尧": "yao", "阿": "a", "阿姨": "a yi", "处": "chu", "种": "chong", "燕": "yan", "兴": "xing", "正": "zheng"}


def read_given():
    tier, names = 0, {}
    for line in (HERE / "given-names.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("["):
            tier = int(line[1])
        elif line and not line.startswith("#"):
            for name in line.split():
                names.setdefault(name, tier)
    return names


def read_called():
    after, before, one = {}, {}, {}
    for line in (HERE / "called.tsv").read_text(encoding="utf-8").splitlines():
        f = line.split("\t")
        if line[0] == "C":
            after[f[1]] = int(f[2])
        elif line[0] == "P":
            before[f[1]] = int(f[2])
        elif line[0] in "123":
            for name in f[1].split():
                one.setdefault(name, int(line[0]))
    return after, before, one


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--weights", default="800,300,100")
    p.add_argument("--data", type=Path, default=ROOT / "app/data/cyime_given_names.tsv")
    p.add_argument("--table", type=Path, default=ROOT / "app/src/main/assets/rime_chinese/cyime_given_names.txt")
    a = p.parse_args()
    weights = dict(zip((1, 2, 3), map(int, a.weights.split(","))))
    names = read_given()
    surnames = [line.split("\t") for line in (HERE / "surnames.tsv").read_text(encoding="utf-8").splitlines() if line[0] != "#"]
    after, before, one = read_called()
    a.table.write_text("# 姓（占人口百分比）和名（相对分量），tools/dictionaries/given_names/build.py 生成，不手改。\n" +
                       "".join(f"S\t{x[0]}\t{x[1]}\n" for x in surnames) +
                       "".join(f"G\t{n}\t{SHARE[t]}\n" for n, t in names.items()) +
                       "".join(f"G\t{n}\t{SHARE_ONE[t]}\n" for n, t in one.items() if n not in after) +
                       "".join(f"T\t{n}\t{w}\n" for n, w in after.items()), encoding="utf-8", newline="\n")
    words, by_code, _ = new_words.load_dict()
    for line in (ROOT / "app/data/cyime_new_words.tsv").read_text(encoding="utf-8").splitlines():
        f = line.split("\t")
        if line and line[0] != "#" and f[2].isdigit() and words.get(f[0], ("", 0))[1] < int(f[2]):
            words[f[0]] = (f[1], int(f[2]))
            by_code.setdefault(f[1], []).append((int(f[2]), f[0]))
    keys = {}
    for code, entries in by_code.items():
        for table in (new_words.KEYS9, new_words.KEYS14):
            k = code.replace(" ", "").translate(table)
            keys[k] = max(keys.get(k, (0, "")), max(entries))
    # 词 → (读音, 想要的权重)。姓的读音按姓念（单 shan、曾 zeng），名和称呼按词念。
    wanted = {name: (None, weights[tier]) for name, tier in names.items()}
    say = lambda text: SAID.get(text) or new_words.pinyin(text)[0]
    for surname, share in ((x[0], float(x[1])) for x in surnames):
        for called, count in after.items():
            wanted.setdefault(surname + called, (f"{say(surname)} {say(called)}", round(count * share)))
        for called, count in before.items():
            wanted.setdefault(called + surname, (f"{say(called)} {say(surname)}", round(count * share)))
        for name, tier in one.items():
            wanted.setdefault(surname + name, (f"{say(surname)} {say(name)}", round(COUNT_ONE[tier] * share)))
    rows = []
    for name, (code, weight) in wanted.items():
        if weight < LEAST:
            continue
        own_code, own = words.get(name, (None, 0))
        code = code or own_code or new_words.pinyin(name)[0]
        if own_code and own_code != code:
            own = 0  # 词库里那个是另一个读音（高兴、长乐）
        others = [w for w, x in by_code.get(code, []) if x != name]
        for table in (new_words.KEYS9, new_words.KEYS14):
            top, word = keys.get(code.replace(" ", "").translate(table), (0, ""))
            if word != name:
                others.append(top)
        if others and max(others) >= new_words.RARE:
            weight = min(weight, max(others) // 2)
        if own < weight:
            rows.append(f"{name}\t{code}\t{max(weight, 1)}\n")
    a.data.write_text("# 常见的名，词库里没有或压得太低的。tools/dictionaries/given_names/build.py 生成，不手改。构建时只往上提。\n" +
                      "".join(sorted(rows)), encoding="utf-8", newline="\n")
    print(f"{len(surnames)} 个姓、{len(names)} 个名，补进词库 {len(rows)} 个")


if __name__ == "__main__":
    main()
