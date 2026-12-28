"""听写结果错在哪：wrong.py 结果.tsv [...]。字错率不算标点、大小写、空格；数字按念法算（2008 念成 二零零八 或 两千零八，哪个近算哪个）。
错字分成：同音（不管声调）、只差他她它、只差的地得、差平翘舌前后鼻音、别的替换、漏字、多字。"""
import csv, re, sys, unicodedata
from collections import Counter, defaultdict

from pypinyin import Style, pinyin

DIGITS = "零一二三四五六七八九"
SAME = [set("他她它"), set("的地得")]


def whole(n):
    """整数的念法。"""
    if n == 0:
        return "零"
    def four(k):
        s, gap = "", False
        for unit, name in ((1000, "千"), (100, "百"), (10, "十"), (1, "")):
            d, k = divmod(k, unit)
            if d:
                s += ("零" if gap else "") + DIGITS[d] + name
                gap = False
            elif s:
                gap = True
        return s
    out, zero = "", False
    for unit, name in ((10 ** 8, "亿"), (10 ** 4, "万"), (1, "")):
        d, n = divmod(n, unit)
        if d:
            out += ("零" if zero or (out and d < 1000) else "") + four(d) + name
            zero = False
        elif out:
            zero = True
    return out[1:] if out.startswith("一十") else out


def said(text):
    """数字换成念法的几种写法。"""
    text = unicodedata.normalize("NFKC", text).lower()
    text = re.sub(r"(?<=\d),(?=\d{3})", "", text)
    text = re.sub(r"(\d+(?:\.\d+)?)%", r"百分之\1", text)
    def one(way):
        def turn(m):
            a, _, b = m.group().partition(".")
            left = "".join(DIGITS[int(c)] for c in a) if way == "each" or len(a) > 9 else whole(int(a))
            if way == "two" and left.startswith("二") and len(left) > 1 and left[1] in "百千万亿":
                left = "两" + left[1:]
            if way == "two" and left == "二":
                left = "两"
            return left + ("点" + "".join(DIGITS[int(c)] for c in b) if b else "")
        s = re.sub(r"\d+(?:\.\d+)?", turn, text)
        return [c for c in s if unicodedata.category(c)[0] in "LN"]
    return [one(w) for w in (("each", "whole", "two") if re.search(r"\d", text) else ("whole",))]


def align(ref, hyp):
    n, m = len(ref), len(hyp)
    d = [[0] * (m + 1) for _ in range(n + 1)]
    for i in range(n + 1):
        d[i][0] = i
    for j in range(m + 1):
        d[0][j] = j
    for i in range(1, n + 1):
        for j in range(1, m + 1):
            d[i][j] = min(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + (ref[i - 1] != hyp[j - 1]))
    pairs, i, j = [], n, m
    while i or j:
        if i and j and d[i][j] == d[i - 1][j - 1] + (ref[i - 1] != hyp[j - 1]):
            pairs.append((i - 1, j - 1)); i -= 1; j -= 1
        elif i and d[i][j] == d[i - 1][j] + 1:
            pairs.append((i - 1, None)); i -= 1
        else:
            pairs.append((None, j - 1)); j -= 1
    return d[n][m], pairs[::-1]


READ = {}


def readings(c):
    if c not in READ:
        READ[c] = {x for x in pinyin(c, style=Style.NORMAL, heteronym=True)[0]} if "\u4e00" <= c <= "\u9fff" else {c}
    return READ[c]


def loose(s):
    return re.sub("ng$", "n", re.sub("^([zcs])h", r"\1", s)).replace("l", "n")


def kind(a, b):
    if any(a in s and b in s for s in SAME):
        return "他她它" if a in "他她它" else "的地得"
    x, y = readings(a), readings(b)
    if x & y:
        return "同音"
    if {loose(s) for s in x} & {loose(s) for s in y}:
        return "近音"
    return "别的替换"


def compare(ref, hyp):
    """最接近的一种念法：错了几处、对齐、两边的字。括号里注的外文没人念，不算漏字。"""
    ref = re.sub(r"[（(][^（()）]*[A-Za-z][^（()）]*[)）]", "", ref)
    return min(((*align(r, h), r, h) for r in said(ref) for h in said(hyp)), key=lambda t: t[0])


def main():
    for path in sys.argv[1:]:
        sums = defaultdict(Counter)
        for group, _, ref, hyp in csv.reader(open(path, encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE):
            wrong, pairs, r, h = compare(ref, hyp)
            for c in (sums[group], sums["合计"]):
                c["字"] += len(r); c["句"] += 1; c["整句对"] += wrong == 0
                for i, j in pairs:
                    if j is None: c["漏字"] += 1
                    elif i is None: c["多字"] += 1
                    elif r[i] != h[j]: c[kind(r[i], h[j])] += 1
        for group, c in sums.items():
            bad = [k for k in ("同音", "他她它", "的地得", "近音", "别的替换", "漏字", "多字")]
            total = sum(c[k] for k in bad)
            print(f"{path} {group}: {c['句']} 句，整句全对 {100 * c['整句对'] / c['句']:.1f}%，字错率 {100 * total / c['字']:.2f}%，其中 "
                  + "、".join(f"{k} {100 * c[k] / c['字']:.2f}" for k in bad))


if __name__ == "__main__":
    main()
