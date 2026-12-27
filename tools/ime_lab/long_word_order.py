#!/usr/bin/env python3
"""三到七个字、读音完全一样的词，词库次序和词组模型明显相反的，把更常说的提到前面：生成 app/data/cyime_long_word_order.tsv。

起因（2026-12-27）：weixinzhifu 首选是「微信之父」不是「微信支付」，feierzijiang 是「费尔兹奖」不是「菲尔兹奖」。词库（雾凇
base、ext、tencent）里三个字以上的词权重多半是个位数到一两百，谁前谁后几乎是随机的；词组模型（公开语料，安装包里那一份
.lm）见过它们各有多常说。一组同音词里，模型认为最常说的那个比词库排第一的那个常见 e^3（二十倍）以上，就把它的权重
提到后者的 1.1 倍。模型里只有最低分的（约 -18，只说明分词表收了它，不说明常说：捉贼捉脏、题名道姓）不提。只提不降，也只越过和它同音、本来排第一的那个词：别的读音、别的键上的词不受影响。

不动的：只差 的/地/得、他/她/它、那/哪 的（另有规则）；要提的词只在 tencent 里的（那份没有读音，猜的读音可能不对）。

词库目录要是没用上这张表时构建的（先把表清空再构建），不然已经提过的就不再列出来。

    pip install pypinyin
    python3 -I tools/ime_lab/long_word_order.py 模型.lm 构建好的词库目录(rime_ice) app/data/cyime_long_word_order.tsv
"""
import re
import sys
from collections import defaultdict
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from ext_weights import FastModel  # noqa: E402

APART, LEAD, HEARD = 3.0, 1.1, -17.6
WORD = re.compile("[\u4e00-\u9fff]{3,7}")
SAME = str.maketrans("地得她它哪", "的的他他那")
RUDE = re.compile("[逼屌肏屄]")
LONGEST = 8


def chain(model, text):
    """ln P(text)，照拼句那样切成模型里的词，取最好的一种切法；切不出来是 None。"""
    best = [None] * (len(text) + 1)
    best[0] = (0.0, None, None)
    for start in range(len(text)):
        if best[start] is None:
            continue
        score, last, before = best[start]
        for end in range(start + 1, min(len(text), start + LONGEST) + 1):
            word = model.id(text[start:end])
            if word is None:
                continue
            p = score + (model.logp(last, word) if before is None else model.logp3(before, last, word))
            if best[end] is None or p > best[end][0]:
                best[end] = (p, word, last)
    return best[-1][0] if best[-1] else None


def read(path):
    body = False
    for line in open(path, encoding="utf-8"):
        if line.startswith("..."):
            body = True
        elif body and not line.startswith("#"):
            fields = line.rstrip("\n").split("\t")
            if WORD.fullmatch(fields[0]):
                yield fields


def main():
    from pypinyin import lazy_pinyin
    model, dicts, out = FastModel(sys.argv[1]), Path(sys.argv[2]) / "cn_dicts", Path(sys.argv[3])
    groups, coded = defaultdict(dict), set()
    for name in ("base", "ext", "tencent"):
        for fields in read(dicts / f"{name}.dict.yaml"):
            text = fields[0]
            if name == "tencent":
                code, weight = " ".join(lazy_pinyin(text)).replace("ü", "v"), fields[1:2]
            else:
                code, weight = fields[1], fields[2:3]
                coded.add((text, code))
            weight = float(weight[0]) if weight and weight[0] else 0.0
            if weight > groups[code].get(text, -1):
                groups[code][text] = weight
    rows = []
    for code, words in groups.items():
        if len(words) < 2:
            continue
        first = max(sorted(words), key=words.get)
        likely = {w: p for w in words if (p := chain(model, w)) is not None}
        if not likely:
            continue
        best = max(sorted(likely), key=likely.get)
        if best == first or (best, code) not in coded or best.translate(SAME) == first.translate(SAME):
            continue
        if likely[best] < HEARD or RUDE.search(best) or (first in likely and likely[best] - likely[first] < APART):
            continue
        rows.append((best, code, int(words[first] * LEAD) + 1, first))
    head = ("# 同音的三字以上词，词库次序和词组模型明显相反的，把更常说的提到前面。由 tools/ime_lab/long_word_order.py 生成，请勿手改。\n"
            "# 只往上提权重，提到原来排第一的那个词（第四列，构建时不读）的 1.1 倍。词<TAB>拼音<TAB>权重<TAB>越过谁\n")
    out.write_text(head + "".join("\t".join(map(str, r)) + "\n" for r in sorted(rows, key=lambda r: (r[1], r[0]))), encoding="utf-8")
    print(len(rows), "条")


if __name__ == "__main__":
    main()
