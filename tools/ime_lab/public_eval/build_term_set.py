"""整句评测用例：句子里夹着专门词（药名、病名、材料、地名、器件），三个字以上，词典里有、词组模型没见过。

    python3 build_term_set.py 词典/base.dict.yaml 输出目录
        term-cases.tsv      手写的 165 句（term_sentences.txt），也有词组模型认得的词
        termlist-cases.tsv  从词典照词尾抽的 300 个词，各套一句常说的话

只用来量，不进词库、不拿去训练。tune 半用来定数，final 半只记数。
"""
import random
import re
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin

HEAD = "id\thalf\tgroup\ttext\tpinyin\n"
KINDS = {
    "药": (r"(他汀|替尼|沙星|西林|洛尔|地平|拉唑|康唑|霉素|沙坦|普利|单抗|韦林|夫定|胶囊|口服液|颗粒|滴眼液|软膏|糖浆|冲剂|缓释片)$",
          ["医生给我开了%s", "%s一天吃几次", "药店还有没有%s", "我爸一直在吃%s", "记得买一盒%s"]),
    "病": (r"(关节炎|综合征|结肠炎|皮炎|肌炎|肾炎|囊肿|结石|疱疹|贫血|癫痫|硬化|肿瘤|疣|麻痹|血栓|骨折|积液|脱垂)$",
          ["他去年得了%s", "医生说是%s", "%s能治好吗", "我妈有%s", "怎么会得%s呢"]),
    "料": (r"(酸钠|酸钾|酸钙|乙烯|丙烯|酸酯|酰胺|乙醇|甲醇|树脂|橡胶|纤维|合金|氧化物|化钠|化铝|化锌)$",
          ["这里面含有%s", "仓库还剩多少%s", "%s有毒吗", "这是用%s做的", "要先加一点%s"]),
    "地": (r"(社区|街道|水库|火车站|风景区|开发区|自然村|大桥|公园|工业园|步行街|古镇)$",
          ["我家就在%s", "明天去%s吧", "%s怎么走", "他住在%s附近", "快递送到%s了"]),
    "器": (r"(传感器|继电器|变压器|电容器|轴承|阀门|压缩机|发动机|减速机|断路器|连接器|控制器|散热器)$",
          ["那个%s坏了", "帮我买一个%s", "%s多少钱", "要换新的%s", "店里没有%s了"]),
    "物": (r"(花|树|鱼|鸟|蛇|草|菇|虾|蟹|兰|竹|松|犬|猫)$",
          ["他养了%s", "山上有很多%s", "这个是%s吧", "我没见过%s", "%s长什么样"]),
}
# pypinyin 读错的。
READINGS = {"睡不着": ["shui", "bu", "zhao"], "嚼着": ["jiao", "zhe"]}


def read(text):
    out = [s.replace("ü", "v") for s in lazy_pinyin(text, style=Style.NORMAL)]
    for word, reading in READINGS.items():
        if word in text:
            out[text.index(word):text.index(word) + len(word)] = reading
    return out


def main():
    dictionary, out_dir, here = Path(sys.argv[1]), Path(sys.argv[2]), Path(__file__).parent
    out_dir.mkdir(parents=True, exist_ok=True)
    written = (here / "term_sentences.txt").read_text(encoding="utf-8")
    with open(out_dir / "term-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write(HEAD)
        group, n = "", 0
        for line in written.split("\n"):
            if line.startswith("#"):
                group = line[1:]
            elif line:
                f.write(f"tm{n:04d}\t{'final' if n % 2 else 'tune'}\t{group}\t{line}\t{chr(39).join(read(line))}\n")
                n += 1
    words = []
    for line in dictionary.read_text(encoding="utf-8").splitlines():
        row = line.split("\t")
        if len(row) == 3 and row[2].isdigit() and 4 <= int(row[2]) < 135 and re.fullmatch("[一-鿿]{3,7}", row[0]) and \
                row[0] not in written and not re.search("[我你他她的了]", row[0]):
            words.append(row)
    random.seed(7)
    with open(out_dir / "termlist-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write(HEAD)
        n = 0
        for group, (ending, frames) in KINDS.items():
            pool = [w for w in words if re.search(ending, w[0])]
            for word, reading, _ in random.sample(pool, min(50, len(pool))):
                before, after = random.choice(frames).split("%s")
                syllables = read(before) + reading.split() + read(after) if after else read(before) + reading.split()
                if len(syllables) == len(before + word + after):
                    f.write(f"tl{n:04d}\t{'final' if n % 2 else 'tune'}\t{group}\t{before}{word}{after}\t{chr(39).join(syllables)}\n")
                    n += 1


if __name__ == "__main__":
    main()
