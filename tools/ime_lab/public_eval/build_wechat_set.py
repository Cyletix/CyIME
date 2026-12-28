"""整句评测用例：现在的人发微信那种话（约人、上班、快递、看病、带娃、租房、吵架安慰、网络说法），1128 句。

别的几套是订酒店、影视对白、购物评论、Tatoeba 和按词造的句子，没有这种。句子是照着日常说法写的（wechat_sentences.txt），写的时候没看过
引擎打得对不对；`tune` 那 630 句逐句看过错在哪，`final` 498 句没逐句看过，只记数。只用来量，不进词库、不拿去训练。

    python3 build_wechat_set.py 输出目录        # 输出目录/wechat-cases.tsv
"""
import re
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin, load_phrases_dict

READINGS = {
    "我没收到": "wǒ méi shōu dào",
    "没收到": "méi shōu dào",
    "没过": "méi guò",
    "调休": "tiáo xiū",
    "都没": "dōu méi",
    "都行": "dōu xíng",
    "都是": "dōu shì",
    "都还": "dōu hái",
    "都写": "dōu xiě",
    "都好": "dōu hǎo",
    "都收": "dōu shōu",
    "都压": "dōu yā",
    "都软": "dōu ruǎn",
    "都做": "dōu zuò",
    "都出": "dōu chū",
    "都睁": "dōu zhēng",
    "还没": "hái méi",
    "还不": "hái bù",
    "还差": "hái chà",
    "还有": "hái yǒu",
    "你还": "nǐ huán",
    "弓长张": "gōng cháng zhāng",
    "还你": "huán nǐ",
    "该还了": "gāi huán le",
    "着火": "zháo huǒ",
    "睡着": "shuì zháo",
    "睡不着": "shuì bù zháo",
    "着急": "zháo jí",
    "觉得": "jué de",
    "好拍": "hǎo pāi",
    "好会": "hǎo huì",
    "还给": "huán gěi",
    "绝了": "jué le",
    "面发得": "miàn fā de",
    "照片拍得": "zhào piàn pāi de",
    "厉害": "lì hai",
    "还行": "hái xíng",
    "就行": "jiù xíng",
    "这也行": "zhè yě xíng",
    "那也行": "nà yě xíng",
    "行不行": "xíng bù xíng",
    "不行": "bù xíng",
    "我得": "wǒ děi",
    "得要命": "de yào mìng",
    "都这个点": "dōu zhè ge diǎn",
    "还不睡": "hái bù shuì",
    "还硬朗": "hái yìng lǎng",
    "路由器重启": "lù yóu qì chóng qǐ",
}


def main():
    load_phrases_dict({word: [[s] for s in reading.split()] for word, reading in READINGS.items()})
    rows, half, group = [], "", ""
    for line in (Path(__file__).parent / "wechat_sentences.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            half = line[3:]
        elif line.startswith("#"):
            group = line[1:]
        elif line:
            assert re.fullmatch("[\u4e00-\u9fff]+", line), line
            rows.append((half, group, line, "'".join(lazy_pinyin(line, style=Style.NORMAL)).replace("ü", "v")))
    out_dir = Path(sys.argv[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "wechat-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            f.write("\t".join([f"wx{n:04d}", *row, ""]) + "\n")
    print(len(rows), "cases,", sum(r[0] == "tune" for r in rows), "tune")


if __name__ == "__main__":
    main()
