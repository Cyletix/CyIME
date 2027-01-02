"""整句评测用例：校园、打游戏、二手买卖、追剧、同事之间、穿搭、旅行、心情、吐槽、群通知、点菜、人情往来，十二类各 50 句，共 600 句。

照平常说话写的（campus_sentences.txt），写的时候没看过词表、规则和引擎打得对不对。`tune` 半逐句看过错在哪，`final` 半只记数。只用来量，
不进词库、不拿去训练。

    python3 build_campus_set.py 输出目录        # 输出目录/campus-cases.tsv
"""
import re
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin, load_phrases_dict

# pypinyin 读错的地方，照整句核对过。
READINGS = {
    "挂了得补考": "guà le děi bǔ kǎo", "重写": "chóng xiě", "查重率": "chá chóng lǜ", "重开吧": "chóng kāi ba", "有点长": "yǒu diǎn cháng",
    "自己调": "zì jǐ tiáo", "钱还了": "qián huán le", "从来不还": "cóng lái bù huán", "就还你": "jiù huán nǐ",
    "没收到邮件": "méi shōu dào yóu jiàn", "还得再改": "hái děi zài gǎi", "重来": "chóng lái", "抓个正着": "zhuā gè zhèng zháo", "调小一点": "tiáo xiǎo yì diǎn",
}


def main():
    load_phrases_dict({word: [[s] for s in reading.split()] for word, reading in READINGS.items()})
    rows, half, group = [], "", ""
    for line in (Path(__file__).parent / "campus_sentences.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            half = line[3:]
        elif line.startswith("#"):
            group = line[1:]
        elif line:
            assert re.fullmatch("[\u4e00-\u9fff]+", line), line
            rows.append((half, group, line, "'".join(lazy_pinyin(line, style=Style.NORMAL)).replace("ü", "v")))
    out_dir = Path(sys.argv[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "campus-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            f.write("\t".join([f"cp{n:04d}", *row, ""]) + "\n")
    print(len(rows), "cases,", sum(r[0] == "tune" for r in rows), "tune")


if __name__ == "__main__":
    main()
