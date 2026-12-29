"""整句评测用例：平常说话里用拼音打的数（价钱零头、工资、身高体重、打折、楼层、日期、比分），和听着像数其实不是的（走过去就是六分钟、给你一百吧）。

句子是自己写的（number_talk_sentences.txt）。`tune` 那半逐句看过错在哪、照着定过规则（librime_jni/numeral_spans.h）；`final` 那半是规则定了以后
另写的，只记数。只用来量，不进词库、不拿去训练。build_numeral_set.py 是按句式套出来的，这一套是现成的话。

    python3 build_number_talk_set.py 输出目录        # 输出目录/number-talk-cases.tsv
"""
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin, load_phrases_dict

READINGS = {"还差": "hái chà", "还有": "hái yǒu", "还剩": "hái shèng", "都行": "dōu xíng", "都四十": "dōu sì shí", "还贷": "huán dài", "重点": "zhòng diǎn", "就行": "jiù xíng"}


def main():
    load_phrases_dict({word: [[s] for s in reading.split()] for word, reading in READINGS.items()})
    rows, half, group = [], "", ""
    for line in (Path(__file__).parent / "number_talk_sentences.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            half = line[3:]
        elif line.startswith("#"):
            group = line[1:]
        elif line:
            pinyin = [s.replace("ü", "v") for s in lazy_pinyin(line, style=Style.NORMAL, v_to_u=False)]
            assert len(pinyin) == len(line), line
            rows.append((half, group, line, "'".join(pinyin)))
    with open(Path(sys.argv[1]) / "number-talk-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            f.write(f"nt{n:04d}\t" + "\t".join(row) + "\t\n")
    print(len(rows), "number talk cases")


if __name__ == "__main__":
    main()
