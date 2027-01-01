"""一句中间有单字只打声母的评测题（我q上班、保研名额j两个），从已有的几套题改打法，字不变（2027-01-01）。

build_shorthand_set.py 出的是两个字的词打首字母和最后一个字只打声母，量不到这一种。每句出一种，按文字的哈希定，稳定：
  one    一个常用单字（的、是、不、去、就……）只打声母，不在句首、句尾，自己就是一个词（jieba 分词；没有 的 没 不算，没人把一个词打成一半）
  two    两个这样的字
  other  一个别的字只打声母
  full   每个字都打全：看打全的有没有被带坏
没有声母的字（a、o、e 开头）不缩，zh ch sh 也只打一个字母。只用来量，不进词库、训练文本或安装包。

    python3 -I build_one_set.py 用例目录      # 读 spoken-、life-、wechat-cases.tsv，写 one-cases.tsv、oneonly-cases.tsv（只有 one）
"""
import hashlib
import sys
from pathlib import Path

import jieba

COMMON = set("的是不了在就都还有要去我你他她个到说也这那给想再很没把会能让跟先")


def pick(text, n, salt):
    return int.from_bytes(hashlib.sha256((salt + text).encode()).digest()[:4], "big") % n


def main():
    folder, out, only = Path(sys.argv[1]), [], []
    for name in ("spoken", "life", "wechat"):
        rows = [r.split("\t") for r in (folder / f"{name}-cases.tsv").read_text(encoding="utf-8").split("\n")[1:] if r]
        for r in rows:
            half, text, syllables = r[1], r[3], r[4].split("'")
            if len(text) != len(syllables) or not 5 <= len(text) <= 14 or name == "spoken" and pick(text, 5, "keep"):
                continue
            alone, begin = set(), 0
            for word in jieba.cut(text, HMM=False):
                if len(word) == 1:
                    alone.add(begin)
                begin += len(word)
            at = [i for i in range(1, len(text) - 1) if i in alone and len(syllables[i]) > 1 and syllables[i][0] not in "aoe"]
            common = [i for i in at if text[i] in COMMON]
            rest = [i for i in at if text[i] not in COMMON]
            kinds = ["full"] + ["one"] * 2 * bool(common) + ["two"] * (len(common) > 1) + ["other"] * bool(rest)
            kind = kinds[pick(text, len(kinds), "kind")]
            pool = rest if kind == "other" else common
            k = pick(text, len(pool), "at") if pool else 0
            places = [] if kind == "full" else [pool[k]] + ([pool[(k + 1) % len(pool)]] if kind == "two" else [])
            if not any(syllables[i][1:2] == "h" for i in places): continue
            typed = [(s[:2] if s[1:2] == "h" else s[0]) if i in places else s for i, s in enumerate(syllables)]
            row = [r[0], half, kind, text, "'".join(typed), ""]
            out.append(row)
            if kind == "one":
                only.append(row)
    for name, rows in (("one-cases.tsv", out), ("oneonly-cases.tsv", only)):
        (folder / name).write_text("id\thalf\tgroup\ttext\tpinyin\tcontext\n" + "".join("\t".join(r) + "\n" for r in rows), encoding="utf-8")
        print(name, len(rows), {k: sum(r[2] == k for r in rows) for k in ("one", "two", "other", "full")})


if __name__ == "__main__":
    main()
