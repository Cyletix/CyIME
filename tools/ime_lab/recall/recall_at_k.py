"""第一阶段搜没搜出来、第二阶段挑没挑对，拆开量；没搜出来的死在哪一步。只读，不改引擎。

    python3 -I recall_at_k.py KEYS.tsv OUT.tsv[,OUT2..] TRACE.tsv[,..] [--schema t9_pinyin] [--beam 24] [--list 20]

KEYS：keys.py 的输出；OUT：SentenceEvalProbe 的输出；TRACE：主机引擎带 CYIME_RECALL_TRACE、CYIME_RECALL_WANT 跑出来的（见 README）。
Recall@K：停一下时第一阶段（词组模型，加两个模型一起搜到的）排好的整句里，正确的那句在不在前 K 句。停一下没有整理的句子只有首选，
对就算每个 K 都在，错就算都不在，另外报数。首选跳变率：打完时的首选和停一下以后的不一样的有多少，其中变对、变错多少。
"""
import argparse
from collections import Counter

KS = (1, 5, 16, 24, 32, 64, 256)
CAPS = [(k, c) for k in ("同后文", "同前缀", "同首词") for c in (1, 2, 4)]


def load(paths):
    pools, lost = {}, {}
    for path in paths.split(","):
        for line in open(path, encoding="utf-8", errors="replace"):
            f = line.rstrip("\n").split("\t")
            if f[0] == "S":
                pools[f[1]] = [p.split(" ", 2) for p in f[2:]]
            elif f[0] == "T":
                lost[(f[1], f[2])] = (f[3] == "1", int(f[4]), f[5], f[6:])
    return pools, lost


def narrowest(ways, places, column):
    """The way through the lattice on which the worst place of the line is best: the beam it needs (None: lost everywhere)."""
    rank = {}
    for place in places:
        v = place.split(",")
        r = int(v[2 + column])
        rank[(int(v[0]), int(v[1]))] = r if r >= 0 else None
    best = {(0, 0): 0}
    steps = sorted(tuple(tuple(map(int, p.split(","))) for p in w.split(">")) for w in ways.split(" "))
    for a, b in steps:  # by the keys they start at: every way into a place is known before the ways out of it
        if a in best and rank.get(b) is not None:
            need = max(best[a], rank[b] + 1)
            if need < best.get(b, 1 << 30):
                best[b] = need
    return best.get(max(rank))


def main():
    p = argparse.ArgumentParser()
    p.add_argument("keys"), p.add_argument("out"), p.add_argument("trace")
    p.add_argument("--schema", default="t9_pinyin")
    p.add_argument("--beam", type=int, default=24)
    p.add_argument("--list", type=int, default=0)
    a = p.parse_args()
    text = {f[0]: f[1] for f in (l.rstrip("\n").split("\t") for l in open(a.keys, encoding="utf-8")) if len(f) > 1}
    pools, lost = load(a.trace)
    n = first = typed = 0
    hits, plain, kinds, need, caps, crowd, waits, types = Counter(), Counter(), Counter(), Counter(), Counter(), [], [], []
    turned = Counter()
    shown = []
    for path in a.out.split(","):
        for line in open(path, encoding="utf-8"):
            f = line.rstrip("\n").split("\t")
            if len(f) < 9 or f[0] != a.schema:
                continue
            want, keys = text[f[1]], f[2]
            n += 1
            before, after = int(f[3]) == 1, int(f[4]) == 1
            typed += before
            first += after
            types.append(int(f[7]) / max(len(keys), 1)), waits.append(int(f[8]))
            turned["变对" if after and not before else "变错" if before and not after else "没变对错"] += 1
            pool = pools.get(keys)
            if pool is None:
                kinds["停一下没有拼整句·首选对" if after else "停一下没有拼整句·首选错"] += 1
                hits.update(k for k in KS if after)
                plain.update(k for k in KS if after)
                continue
            texts = [q[2] for q in pool]
            alone = [q[2] for q in pool if q[1] != "1"]
            place = texts.index(want) if want in texts else None
            hits.update(k for k in KS if place is not None and place < k)
            plain.update(k for k in KS if want in alone[:k])
            if place is not None:
                kinds["在里面·首选对" if after else "在里面·首选错"] += 1
            row = lost.get((keys, want))
            if row is None:
                kinds["没有记录"] += place is None
                continue
            reach, furthest, ways, places = row
            if place is None:
                kinds["没进去·词典里拼不出（没有词、切分，或每段的词被截掉）" if not reach else "没进去·半路被挤掉"] += 1
            if not reach:
                if len(shown) < a.list:
                    shown.append(f"拼不出：{want}（拼到第 {furthest} 个字）")
                continue
            beam = narrowest(ways, places, 0)
            need[beam] += 1
            for i, cap in enumerate(CAPS):
                caps[(cap, narrowest(ways, places, i + 1))] += 1
            if place is None:
                # the first place it is not at any more: what stands there instead
                for q in sorted(places, key=lambda q: int(q.split(",")[0])):
                    v = q.split(",")
                    if v[2] == "-1":
                        crowd.append(tuple(map(int, v[12:16])) + (int(v[0]), len(keys)))
                        break
    pct = lambda x: f"{x}（{100 * x / max(n, 1):.1f}%）"
    print(f"[{a.schema}] {n} 句；首选对 {pct(first)}；打完那一下首选对 {pct(typed)}")
    print("  第一阶段（两样都算） " + "  ".join(f"R@{k} {pct(hits[k])}" for k in KS))
    print("  第一阶段（只词组模型）" + "  ".join(f"R@{k} {pct(plain[k])}" for k in KS))
    for k, v in kinds.most_common():
        print(f"  {k}: {pct(v)}")
    print(f"  首选跳变：变对 {turned['变对']}、变错 {turned['变错']}")
    waits.sort(), types.sort()
    at = lambda v, q: v[min(len(v) - 1, int(q * len(v)))] / 1000 if v else 0
    print(f"  停一下 P50 {at(waits, .5):.0f} / P95 {at(waits, .95):.0f} 毫秒；每键 P50 {at(types, .5):.2f} / P95 {at(types, .95):.2f} 毫秒（每句平均）")
    if need:
        cut = lambda c: "  ".join(f"≤{b} {sum(v for k, v in c.items() if k is not None and k <= b)}" for b in (8, 16, 24, 32, 64, 128, 256, 1024))
        print(f"  拼得出的 {sum(need.values())} 句，一路留着要多宽的束： {cut(need)}")
        for cap in CAPS:
            print(f"    {cap[0]}最多留 {cap[1]} 条： {cut(Counter({b: v for (c, b), v in caps.items() if c == cap}))}")
    if crowd:
        m = len(crowd)
        print(f"  半路被挤掉的 {m} 句，挤掉的那一处平均 {sum(c[0] for c in crowd) / m:.1f} 条，其中不同的后文 {sum(c[1] for c in crowd) / m:.1f}、"
              f"不同的前缀 {sum(c[2] for c in crowd) / m:.1f}、不同的首词 {sum(c[3] for c in crowd) / m:.1f}；打到 {100 * sum(c[4] / c[5] for c in crowd) / m:.0f}% 处")
    for line in shown:
        print("   ", line)


if __name__ == "__main__":
    main()
