"""整句评测用例：照每条规则的条件反着写的平常话，规则不该动它们（打折后就是五块钱、看到信息打我手机、我又不是故意的嘛、充电线借我用用），
和同一条规则该管的话放在一起（离高考还有九十三天、验证码发我手机）。

公开语料里几乎没有和规则同键的句子，「一句没变」看不出误伤。新加或放宽一条规则，先往 counter_sentences.txt 里加几十句它不该动的，再量。
句子是自己写的（2026-12-29）；`tune` 那半逐句看过、照着改过规则，`final` 那半是改完以后另写的。有几句两种写法都说得通（他画的挺像）。只用来量。

    python3 build_counter_set.py 输出目录        # 输出目录/counter-cases.tsv
"""
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin, load_phrases_dict

READINGS = {"还差": "hái chà", "还有": "hái yǒu", "还剩": "hái shèng", "路边长": "lù biān zhǎng", "慢慢的长夜": "màn màn de cháng yè", "只剩": "zhǐ shèng", "只狗": "zhī gǒu", "只猫": "zhī māo", "指甲太长": "zhǐ jiǎ tài cháng", "长的比较": "cháng de bǐ jiào"}
ALWAYS = {"的": "de", "了": "le", "吗": "ma", "嘛": "ma"}


def main():
    load_phrases_dict({word: [[s] for s in reading.split()] for word, reading in READINGS.items()})
    rows, half, group = [], "", ""
    for line in (Path(__file__).parent / "counter_sentences.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            half = line[3:]
        elif line.startswith("#"):
            group = line[1:]
        elif line:
            pinyin = [s.replace("ü", "v") for s in lazy_pinyin(line, style=Style.NORMAL, v_to_u=False)]
            pinyin = [ALWAYS.get(c, s) for c, s in zip(line, pinyin)]
            if group == "该写 地":  # 没有人打 di
                pinyin = ["de" if c == "地" else s for c, s in zip(line, pinyin)]
            assert len(pinyin) == len(line), line
            rows.append((half, group, line, "'".join(pinyin)))
    with open(Path(sys.argv[1]) / "counter-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            f.write(f"ct{n:04d}\t" + "\t".join(row) + "\t\n")
    print(len(rows), "counter cases")


if __name__ == "__main__":
    main()
