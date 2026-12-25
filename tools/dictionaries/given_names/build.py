#!/usr/bin/env python3
"""常见的姓和名（2026-12-25）：给引擎的一张表，和补进主词库的名。

  uv run --with pypinyin python tools/dictionaries/given_names/build.py [--weights 800,300,100]

读同目录的 given-names.txt（名，分三档）、surnames.tsv（姓）。写两份：
  app/src/main/assets/rime_chinese/cyime_given_names.txt  引擎用：S 姓 占人口百分比、G 名 分量（librime-t9/src/person_names.h）
  app/data/cyime_given_names.tsv                          词库里没有、或者压得太低的名：词、拼音、权重（构建时只往上提）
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


def read_given():
    tier, names = 0, {}
    for line in (HERE / "given-names.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("["):
            tier = int(line[1])
        elif line and not line.startswith("#"):
            for name in line.split():
                names.setdefault(name, tier)
    return names


def main():
    p = argparse.ArgumentParser()
    p.add_argument("--weights", default="800,300,100")
    p.add_argument("--data", type=Path, default=ROOT / "app/data/cyime_given_names.tsv")
    p.add_argument("--table", type=Path, default=ROOT / "app/src/main/assets/rime_chinese/cyime_given_names.txt")
    a = p.parse_args()
    weights = dict(zip((1, 2, 3), map(int, a.weights.split(","))))
    names = read_given()
    surnames = [line.split("\t") for line in (HERE / "surnames.tsv").read_text(encoding="utf-8").splitlines() if line[0] != "#"]
    a.table.write_text("# 姓（占人口百分比）和名（相对分量），tools/dictionaries/given_names/build.py 生成，不手改。\n" +
                       "".join(f"S\t{x[0]}\t{x[1]}\n" for x in surnames) +
                       "".join(f"G\t{n}\t{SHARE[t]}\n" for n, t in names.items()), encoding="utf-8", newline="\n")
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
    rows = []
    for name, tier in names.items():
        own_code, own = words.get(name, (None, 0))
        code = own_code or new_words.pinyin(name)[0]
        weight = weights[tier]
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
