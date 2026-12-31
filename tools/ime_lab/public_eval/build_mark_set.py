"""标点后面、句首第一个词：三套合成一个文件，按 group 分开看（2026-12-31）。

    python3 -I build_mark_set.py start-cases.tsv first-cases.tsv DICT_DIR mark-cases.tsv

  S、M  build_start_set.py：句首（前面什么都没有）、标点后面，两三个字，同一个词最多 12 次
  F     build_first_word_set.py 不加 --most：标点后面的第一个词，照平常说话的频率，常用词出现得多
  W3    词库里最常用的 3000 个三字词，空框单打（half 都是 final）
只用来量。
"""
import sys
from pathlib import Path


def rows(path):
    return [line.rstrip("\n").split("\t") for line in open(path, encoding="utf-8")][1:]


def main():
    out = [r[1:3] + r[3:6] for r in rows(sys.argv[1])]
    out += [[r[1], "F"] + r[3:6] for r in rows(sys.argv[2])]
    words = {}
    for path in sorted(Path(sys.argv[3]).rglob("*.dict.yaml")):
        if path.name not in ("base.dict.yaml", "ext.dict.yaml"):
            continue
        body = False
        for line in open(path, encoding="utf-8"):
            line = line.rstrip("\n")
            if not body:
                body = line == "..."
                continue
            f = line.split("\t")
            if len(f) > 2 and len(f[0]) == 3 and len(f[1].split()) == 3 and f[2].isdigit():
                words[f[0]] = max(words.get(f[0], (0, "")), (int(f[2]), "'".join(f[1].split())))
    for word, (_, pinyin) in sorted(words.items(), key=lambda e: -e[1][0])[:3000]:
        out.append(["final", "W3", word, pinyin, ""])
    with open(sys.argv[4], "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for k, r in enumerate(out, 1):
            f.write(f"mk{k:05}\t" + "\t".join(r) + "\n")
    print(len(out), "cases")


if __name__ == "__main__":
    main()
