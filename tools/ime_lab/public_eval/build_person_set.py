"""整句评测用例：熟人之间「动词 + 你 / 我 / 他」的话（接你、回我、拉你进群、把钱还我），两个没看过代码、词表和规则的人各写 400 句。

`tune` 半逐句看过错在哪，`final` 半没看过，只记数。`same` 是另一个人写的反例：读音、按键和上面那些相同或相近的平常话（被你、对我、当我、还不、退步、闺蜜），改了规则它们不该变坏。
只用来量，不进词库、不拿去训练。

    python3 build_person_set.py 输出目录        # 输出目录/person-cases.tsv
"""
import re
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin

# pypinyin 读错的地方：「还」后面是人就是 huán；「得」当「要」讲的读 děi。
RETURN = re.compile("还(?=[你我他她])|(?<=现在没)还|(?<=但要)还|(?<=明天就)还|(?<=钱)还(?=了)")
MUST = re.compile("(?<=丢了)得|(?<!记)得(?=陪|带|问|请|去|吃顿|慢慢)|(?<=真)得(?=好好)|(?<=就)得(?=自己)")
ASLEEP = re.compile("(?<=睡不)着|(?<=借不)着|(?<=没找)着|(?<=别)着(?=凉)")
DONE = re.compile("(?<![不得])了")  # 去不了
WHILE = re.compile("(?<![睡不])着(?!凉)(?<!没找着)")
MOVE = re.compile("行(?=动)")


def reading(text):
    syllables = lazy_pinyin(text, style=Style.NORMAL)
    assert len(syllables) == len(text), text
    for pattern, right in ((RETURN, "huan"), (MUST, "dei"), (ASLEEP, "zhao"), (DONE, "le"), (WHILE, "zhe"), (MOVE, "xing")):
        for found in pattern.finditer(text):
            syllables[found.start()] = right
    return "'".join(syllables).replace("ü", "v")


def main():
    rows, half, seen = [], "", set()
    for line in (Path(__file__).parent / "person_sentences.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            half = line[3:]
        elif line and not line.startswith("#"):
            assert re.fullmatch("[\u4e00-\u9fff]{4,14}", line), line
            assert line not in seen, line
            seen.add(line)
            rows.append((half, "person", line, reading(line)))
    out_dir = Path(sys.argv[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "person-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            f.write("\t".join([f"ps{n:04d}", *row, ""]) + "\n")
    print(len(rows), "cases,", sum(r[0] == "tune" for r in rows), "tune")


if __name__ == "__main__":
    main()
