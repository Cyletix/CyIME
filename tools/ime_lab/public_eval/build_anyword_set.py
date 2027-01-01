"""一句里有一个两字词只打首字母的评测题，哪个词都可能（给同事带点 tc 特产、sf 说要多跑一趟 师傅），从已有的几套题改打法，字不变（2027-01-01）。

build_shorthand_set.py 只缩最常用的 300 个词，那些词几乎总在首字母相同的前几名里，量不出「同样两个首字母的词太多、要的那个没看到」。
每句出一种，按文字的哈希定，稳定：
  word   不带 zh ch sh 的两字词
  hword  带 zh ch sh 的（也只打一个字母）
  full   每个字都打全：看打全的有没有被带坏
没有声母的字（a、o、e 开头）不缩。只用来量，不进词库、训练文本或安装包。

    python3 -I build_anyword_set.py 用例目录      # 读 spoken-、life-、wechat-cases.tsv，写 anyword-cases.tsv
"""
import hashlib
import sys
from pathlib import Path

import jieba


def pick(text, n, salt):
    return int.from_bytes(hashlib.sha256((salt + text).encode()).digest()[:4], "big") % n


def main():
    folder, out = Path(sys.argv[1]), []
    for name in ("spoken", "life", "wechat"):
        rows = [r.split("\t") for r in (folder / f"{name}-cases.tsv").read_text(encoding="utf-8").split("\n")[1:] if r]
        for r in rows:
            text, syllables = r[3], r[4].split("'")
            if len(text) != len(syllables) or not 5 <= len(text) <= 14 or name == "spoken" and pick(text, 5, "keep"):
                continue
            words, begin = [], 0
            for word in jieba.cut(text, HMM=False):
                if len(word) == 2 and all(len(s) > 1 and s[0] not in "aoe" for s in syllables[begin:begin + 2]):
                    words.append(begin)
                begin += len(word)
            kind, places = "full", ()
            if words and pick(text, 4, "kind"):
                at = words[pick(text, len(words), "at")]
                places = (at, at + 1)
                kind = "hword" if any(syllables[i][:2] in ("zh", "ch", "sh") for i in places) else "word"
            typed = [s[0] if i in places else s for i, s in enumerate(syllables)]
            out.append([r[0], r[1], kind, text, "'".join(typed), ""])
    (folder / "anyword-cases.tsv").write_text(
        "id\thalf\tgroup\ttext\tpinyin\tcontext\n" + "".join("\t".join(r) + "\n" for r in out), encoding="utf-8")
    print("anyword-cases.tsv", len(out), {k: sum(r[2] == k for r in out) for k in ("word", "hword", "full")})


if __name__ == "__main__":
    main()
