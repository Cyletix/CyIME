"""整句评测用例：请假考勤、房贷基金、抢票、办证办事、看球这类词写在句子里（desk_sentences.txt，每行：词|句子|句子）。

`tune` 半挑过 modern_words.h 的 kDeskWords；`final` 半是同一批词，由没看过结果的人另写的句子，只记数。题里有的词就在表里，只说明「表里的词写进句子
好了多少」，不是对别的词的泛化；那个看 season-cases.tsv。只用来量，不进词库、不拿去训练。

    python3 build_desk_set.py 输出目录        # 输出目录/desk-cases.tsv
"""
import re
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin, load_phrases_dict

# pypinyin 读错的地方，照整句核对过。
READINGS = {"调休": "tiáo xiū", "倒班": "dǎo bān", "背调": "bèi diào", "静音": "jìng yīn", "联调": "lián tiáo", "贷不了": "dài bù liǎo", "差旅费": "chāi lǚ fèi",
            "调成": "tiáo chéng", "重启": "chóng qǐ", "路由器重启": "lù yóu qì chóng qǐ"}


def main():
    load_phrases_dict({word: [[s] for s in reading.split()] for word, reading in READINGS.items()})
    rows, half = [], ""
    for line in (Path(__file__).parent / "desk_sentences.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            half = line[3:]
            continue
        word, *sentences = line.split("|")
        for text in sentences:
            assert word in text and re.fullmatch("[\u4e00-\u9fff]+", text), line
            if len(text) >= 4:
                rows.append((half, word, text, "'".join(lazy_pinyin(text, style=Style.NORMAL)).replace("ü", "v")))
    out_dir = Path(sys.argv[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "desk-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            f.write("\t".join([f"dk{n:04d}", *row, ""]) + "\n")
    print(len(rows), "cases,", sum(r[0] == "tune" for r in rows), "tune")


if __name__ == "__main__":
    main()
