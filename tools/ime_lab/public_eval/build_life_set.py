"""整句评测用例：过日子说的话（学校、带娃、装修、搬家家居、健身减肥、养生身体、做饭、宠物、出游、游戏追剧、农村老家、开车骑车），1440 句。

照现在的人发微信的说法写的（life_sentences.txt），写的人没看过词表、规则和引擎打得对不对。`tune` 半（720 句）逐句看过错在哪，`final` 半没逐句
看过，只记数。只用来量，不进词库、不拿去训练。

    python3 build_life_set.py 输出目录        # 输出目录/life-cases.tsv
"""
import re
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin, load_phrases_dict

# pypinyin 读错的地方，照整句核对过。
READINGS = {
    "起床得喊": "qǐ chuáng děi hǎn", "电线得": "diàn xiàn děi", "漏风得": "lòu fēng děi", "砸墙得": "zá qiáng děi", "还得等": "hái děi děng",
    "夕前得": "xī qián děi", "煎药得": "jiān yào děi", "不粘锅": "bù zhān guō", "日出没看成": "rì chū méi kàn chéng", "落了一层": "luò le yì céng",
    "出血": "chū xuè", "调一下": "tiáo yí xià", "调咸": "tiáo xián", "调稀": "tiáo xī", "调低": "tiáo dī", "往前调": "wǎng qián tiáo",
    "多长时间": "duō cháng shí jiān", "太长": "tài cháng", "排长队": "pái cháng duì", "好长": "hǎo cháng", "老长": "lǎo cháng",
    "东家长西家短": "dōng jiā cháng xī jiā duǎn", "熏着": "xūn zhe", "闭着": "bì zhe", "卡了": "kǎ le", "嚼不动": "jiáo bú dòng",
    "系上": "jì shàng", "睡不着": "shuì bù zháo", "够不着": "gòu bù zháo", "找不着": "zhǎo bù zháo", "没过": "méi guò", "没摸过": "méi mō guò", "有空调": "yǒu kōng tiáo", "面和得": "miàn huó de",
}


def main():
    load_phrases_dict({word: [[s] for s in reading.split()] for word, reading in READINGS.items()})
    rows, half, group = [], "", ""
    for line in (Path(__file__).parent / "life_sentences.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            half = line[3:]
        elif line.startswith("#"):
            group = line[1:]
        elif line:
            assert re.fullmatch("[\u4e00-\u9fff]+", line), line
            rows.append((half, group, line, "'".join(lazy_pinyin(line, style=Style.NORMAL)).replace("ü", "v")))
    out_dir = Path(sys.argv[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "life-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            f.write("\t".join([f"lf{n:04d}", *row, ""]) + "\n")
    print(len(rows), "cases,", sum(r[0] == "tune" for r in rows), "tune")


if __name__ == "__main__":
    main()
