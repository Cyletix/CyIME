"""去掉网页里的「伪原创」：同义词乱换过的洗稿（十三喷鼻小龙虾、口胃任君抉择、超越钱塘江），读起来通顺的留下。

    python3 -I filter_pages.py LCCC.jsonl.gz IN.jsonl.gz OUT.jsonl.gz [--keep 0.6]

办法：拿 LCCC 聊天（MIT）数两个字连着出现的次数；一页里两个汉字连着、LCCC 里见过不到 2 次的占多少（「生搭配率」）。
洗稿把词一个个换掉，生搭配特别多。按生搭配率从低到高留 --keep 那么多页。汉字连着不到 60 对的页不要。
--rare-chars：LCCC 里出现不到 30 次的字占一页汉字的比例超过它就不要（繁体页、乱码、生僻字堆的页；LCCC 是简体聊天）。
打印几个分位数和留下、去掉的边上各几页，看门槛合不合适。
"""
import argparse
import collections
import gzip
import json
import re

HAN = re.compile("[\u3400-\u4dbf\u4e00-\u9fff\u3007]+")


def texts(row):
    if isinstance(row, dict):
        row = next((row[k] for k in ("dialog", "dialogue", "conversation", "text") if k in row), [])
    return [u for u in row if isinstance(u, str)]


def pairs(text):
    for run in HAN.findall(text):
        for i in range(len(run) - 1):
            yield run[i:i + 2]


def main():
    p = argparse.ArgumentParser()
    p.add_argument("lccc"); p.add_argument("pages"); p.add_argument("out")
    p.add_argument("--keep", type=float, default=0.6)
    p.add_argument("--min-pairs", type=int, default=60)
    p.add_argument("--rare-chars", type=float, default=1.0)
    a = p.parse_args()
    counts, chars = collections.Counter(), collections.Counter()
    with gzip.open(a.lccc, "rt", encoding="utf-8") as f:
        for line in f:
            if line.strip():
                for u in texts(json.loads(line)):
                    u = u.replace(" ", "")
                    counts.update(pairs(u))
                    chars.update(u)
    odd = 0
    print(f"LCCC: {len(counts)} kinds of character pairs, {sum(counts.values())} in all", flush=True)
    scored = []
    with gzip.open(a.pages, "rt", encoding="utf-8") as f:
        for line in f:
            if not line.strip():
                continue
            page = texts(json.loads(line))
            ps = [x for s in page for x in pairs(s)]
            if len(ps) < a.min_pairs:
                continue
            han = [c for s in page for run in HAN.findall(s) for c in run]
            if sum(1 for c in han if chars[c] < 30) > a.rare_chars * len(han):
                odd += 1
                continue
            scored.append((sum(1 for x in ps if counts[x] < 2) / len(ps), line))
    scored.sort(key=lambda x: x[0])
    n = len(scored)
    print(f"{odd} pages dropped for rare characters", flush=True)
    cut = int(n * a.keep)
    print(f"{n} pages; rare-pair share at 10/25/50/60/75/90%: "
          + " ".join(f"{scored[int(n * q)][0]:.3f}" for q in (0.1, 0.25, 0.5, 0.6, 0.75, 0.9)) if n else "no pages", flush=True)
    for name, rows in (("kept, near the cut", scored[max(0, cut - 4):cut]), ("dropped, near the cut", scored[cut:cut + 4]),
                       ("dropped, worst", scored[-3:])):
        print(name)
        for rate, line in rows:
            print(f"  {rate:.3f} {'/'.join(texts(json.loads(line))[:6])[:200]}")
    with gzip.open(a.out, "wt", encoding="utf-8") as f:
        for _, line in scored[:cut]:
            f.write(line)
    print(f"kept {cut} pages", flush=True)


if __name__ == "__main__":
    main()
