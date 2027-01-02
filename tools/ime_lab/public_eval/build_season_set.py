"""整句评测用例：过年元旦、上班、找工作、感情、理财、看球、电脑手机、办事、天气、聚会，十类各 60 句，共 600 句。

照平常说话写的（season_sentences.txt），写的时候没看过词表、规则和引擎打得对不对。`tune` 半逐句看过错在哪，`final` 半只记数。只用来量，
不进词库、不拿去训练。

    python3 build_season_set.py 输出目录        # 输出目录/season-cases.tsv
"""
import re
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin, load_phrases_dict

# pypinyin 读错的地方，照整句核对过。
READINGS = {
    "就得回去": "jiù děi huí qù", "重发": "chóng fā", "重启": "chóng qǐ", "路由器重启": "lù yóu qì chóng qǐ", "重新": "chóng xīn", "怎么调高": "zěn me tiáo gāo", "调大": "tiáo dà", "联调": "lián tiáo", "调休": "tiáo xiū",
    "睡不着": "shuì bù zháo", "弹窗": "tán chuāng",
}


def main():
    load_phrases_dict({word: [[s] for s in reading.split()] for word, reading in READINGS.items()})
    rows, half, group = [], "", ""
    for line in (Path(__file__).parent / "season_sentences.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            half = line[3:]
        elif line.startswith("#"):
            group = line[1:]
        elif line:
            assert re.fullmatch("[\u4e00-\u9fff]+", line), line
            rows.append((half, group, line, "'".join(lazy_pinyin(line, style=Style.NORMAL)).replace("ü", "v")))
    out_dir = Path(sys.argv[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "season-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            f.write("\t".join([f"ss{n:04d}", *row, ""]) + "\n")
    print(len(rows), "cases,", sum(r[0] == "tune" for r in rows), "tune")


if __name__ == "__main__":
    main()
