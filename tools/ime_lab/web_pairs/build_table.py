"""merge_pairs 的表 → 引擎读的 cyime_web_pairs.bin（格式见 librime-t9/src/word_pairs.h）。

    python3 build_table.py pairs.tsv 输出.bin [--most 300000] [--least 20] [--gain 0.5] [--words 60000]

一行：前词、后词、篇数、前词后面接过词的篇数、词组模型现在给的 ln P。--gain：网页的 ln P 减去 kShare 以后至少还比模型高这么多才收。
pairs.tsv.words 是单个词：词、篇数、前面有过几种词、模型的 ln_lower；取垫了以后涨得最多的 --words 个。
"""
import argparse
import collections
import math
import struct

SHARE = -1.2  # word_pairs.h kShare


def varint(n):
    out = bytearray()
    while True:
        out.append(n & 0x7F | (0x80 if n > 0x7F else 0))
        n >>= 7
        if not n:
            return bytes(out)


def pack(rows, alone):
    """rows: [(前词, 后词, ln P)]，alone: {词: 单个词的 ln P}"""
    use = collections.Counter()
    for a, b, _ in rows:
        use[a] += 1
        use[b] += 1
    for word in alone:
        use[word] += 0
    words = sorted(use, key=lambda w: (-use[w], w))
    number = {w: i for i, w in enumerate(words)}
    after = collections.defaultdict(list)
    for a, b, p in rows:
        after[number[a]].append((number[b], min(255, max(0, round(-p * 16)))))
    text = "".join(w + "\n" for w in words).encode()
    out, last = bytearray(b"CYWP1\n" + struct.pack("<I", len(text)) + text), -1
    out += bytes(min(255, max(0, round(-alone[w] * 10))) if w in alone else 255 for w in words)
    for a in sorted(after):
        out += varint(a - last - 1) + varint(len(after[a]))
        last, before = a, 0
        for b, p in sorted(after[a]):
            out += varint(b - before) + bytes([p])
            before = b
    return bytes(out)


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("table")
    parser.add_argument("output")
    parser.add_argument("--most", type=int, default=300000)
    parser.add_argument("--least", type=int, default=20)
    parser.add_argument("--gain", type=float, default=0.5)
    parser.add_argument("--words", type=int, default=60000)
    args = parser.parse_args()
    found = [line.rstrip("\n").split("\t") for line in open(args.table + ".words", encoding="utf-8")]
    kinds, lifts = sum(int(f[2]) for f in found), []
    for word, _, k, lower in found:
        web = math.log(int(k) / kinds)
        lifts.append((-int(k) * math.log1p(math.exp(web + SHARE - float(lower))), word, web))
    alone = {word: web for _, word, web in sorted(lifts)[:args.words]}
    rows = []
    for line in open(args.table, encoding="utf-8"):
        a, b, n, total, now = line.rstrip("\n").split("\t")
        n, web = int(n), math.log(int(n) / int(total))
        gain = web + SHARE - float(now)
        if n >= args.least and gain >= args.gain:
            rows.append((n * gain, a, b, web))
    rows.sort(key=lambda r: (-r[0], r[1], r[2]))
    rows = [(a, b, web) for _, a, b, web in rows[:args.most]]
    data = pack(rows, alone)
    open(args.output, "wb").write(data)
    print(len(rows), "对", len({w for r in rows for w in r[:2]}), "个词", len(data), "字节")


if __name__ == "__main__":
    main()
