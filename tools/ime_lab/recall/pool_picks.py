"""第一阶段名单给第二阶段多少句、怎么挑这些句（要不要拉开前缀），离线比：进没进去、挑没挑对。只读，不改引擎。

    python3 -I pool_picks.py KEYS.tsv OUT.tsv[,..] POOL.tsv[,..] [--schema t9_pinyin] [--weight 2.05] [--margin 1.7] [--skip 4.5] [--end 0]

POOL 是放宽到 256 句以后引擎打过分的整份名单（CYIME_SENTENCE_DUMP，见 README）。挑法和引擎一样：词组模型 + 句尾 + 份量 × 整句模型，
比词组模型的第一句高出门槛才换；第一句领先第二句超过 skip 不挑。没有名单的句子照引擎的首选算。
"""
import argparse
from collections import Counter, defaultdict


def kind_of(kind, text, words):
    if kind == "首词":
        return words[0]
    if kind.startswith("前"):
        return text[:int(kind[1:])]
    if kind == "除末词":
        return " ".join(words[:-1])
    return " ".join(str(len(w)) for w in words)  # 切分：每个词几个字


def take(rows, n, kind=None, cap=0):
    if not kind:
        return rows[:n]
    seen, out, left = Counter(), [], []
    for r in rows:
        k = kind_of(kind, r[3], r[4])
        if seen[k] < cap:
            seen[k] += 1
            out.append(r)
            if len(out) == n:
                return out
        else:
            left.append(r)
    return out + left[:n - len(out)]  # places nobody else wants


def choose(rows, a):
    if len(rows) > 1 and rows[0][0] - rows[1][0] >= a.skip:
        return rows[0][3]
    lead = rows[0]
    best, pick = a.margin, lead
    for r in rows[1:]:
        gain = r[0] + a.end * r[1] - lead[0] - a.end * lead[1] + a.weight * (r[2] - lead[2])
        if gain > best:
            best, pick = gain, r
    return pick[3]


def main():
    p = argparse.ArgumentParser()
    p.add_argument("keys"), p.add_argument("out"), p.add_argument("pool")
    p.add_argument("--schema", default="t9_pinyin")
    for name, value in (("weight", 2.05), ("margin", 1.7), ("skip", 4.5), ("end", 0.0)):
        p.add_argument("--" + name, type=float, default=value)
    a = p.parse_args()
    text = {f[0]: f[1] for f in (l.rstrip("\n").split("\t") for l in open(a.keys, encoding="utf-8")) if len(f) > 1}
    pools = {}
    for path in a.pool.split(","):
        for line in open(path, encoding="utf-8", errors="replace"):
            f = line.rstrip("\n").split("\t")
            if len(f) != 7 or int(f[1]) >= 256 and f[1] != "0":
                continue
            if f[1] == "0":
                pools[f[0]] = {}
            pools.setdefault(f[0], {}).setdefault(f[5], (float(f[2]), float(f[3]), float(f[4]), f[5], f[6].split(" ")))
    cases, plain = [], 0
    for path in a.out.split(","):
        for line in open(path, encoding="utf-8"):
            f = line.rstrip("\n").split("\t")
            if len(f) >= 9 and f[0] == a.schema:
                rows = sorted(pools.get(f[2], {}).values(), key=lambda r: -r[0])
                if len(rows) > 1:
                    cases.append((text[f[1]], rows))
                else:
                    plain += int(f[4]) == 1
    print(f"[{a.schema}] 有名单的 {len(cases)} 句（平均 {sum(len(r) for _, r in cases) / max(len(cases), 1):.0f} 句可挑），没有名单、首选对的 {plain} 句")
    plans = [(n, None, 0) for n in (8, 16, 24, 32, 64, 128, 256)]
    plans += [(16, k, c) for k in ("首词", "前2", "前4", "除末词", "切分") for c in (2, 4)]
    base = None
    for n, kind, cap in plans:
        inside, right, got = 0, 0, []
        for want, rows in cases:
            some = take(rows, n, kind, cap)
            inside += any(r[3] == want for r in some)
            got.append(choose(some, a) == want)
        if n == 16 and not kind:
            base = got
        note = ""
        if base and kind:
            note = f"  和不拉开的 16 句比：变对 {sum(g and not b for g, b in zip(got, base))}、变错 {sum(b and not g for g, b in zip(got, base))}"
        name = f"{n} 句" + (f"，同{kind}最多 {cap} 句" if kind else "")
        print(f"  {name}：正确的在里面 {inside}，首选对 {sum(got) + plain}{note}")


if __name__ == "__main__":
    main()
