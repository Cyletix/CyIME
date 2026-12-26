"""Figures of collect.py's records: how often what follows is among the first 1, 3, 5 suggestions, and the characters the
first five save, for the order of today and for orders by the sentence model.

    python3 eval.py RECORDS.pkl [--half tune|final] [--sweep]
"""
import argparse, math, pickle

SHOWN = 20


def today(r): return [w for w, s, _ in r["table"]]


def mixed(r, share, power=1.0, own=True, floor=0.0):
    """P(word) = share * table + (1 - share) * model, the model's P of a single character without the words it begins."""
    table = {w: s / 0.7 for w, s, _ in r["table"]}
    model = {w: q + r["singles"].get(w, 0.0) for w, _, q in r["table"]}
    if own:
        for w, q in r["own"]:
            if not r["whole"] or True: model[w] = max(model.get(w, -99), q) if w not in model else model[w]
    out = {w: share * table.get(w, 0.0) + (1 - share) * math.exp(power * q) for w, q in model.items()}
    return [w for w, p in sorted(out.items(), key=lambda e: -e[1])][:SHOWN]


def loglin(r, a, b, own=False, floor=1e-4):
    table = {w: s / 0.7 for w, s, _ in r["table"]}
    model = {w: q + r["singles"].get(w, 0.0) for w, _, q in r["table"]}
    if own:
        for w, q in r["own"]: model.setdefault(w, q)
    out = {w: a * math.log(max(floor, table.get(w, 0.0))) + b * q for w, q in model.items()}
    return [w for w, p in sorted(out.items(), key=lambda e: -e[1])][:SHOWN]


def figures(records, order):
    n = len(records); hit = {1: 0, 3: 0, 5: 0, 20: 0}; word = saved = 0
    for r in records:
        o = order(r); ok = [r["rest"].startswith(w) for w in o]
        for k in hit: hit[k] += any(ok[:k])
        word += any(x and len(w) >= len(r["word"]) for x, w in zip(ok[:5], o))
        saved += max([len(w) for x, w in zip(ok[:5], o) if x] or [0])
    return " ".join(f"@{k} {100 * v / n:5.1f}" for k, v in hit.items()) + f" | word@5 {100 * word / n:5.1f} | chars@5 {saved / n:.3f}"


def main():
    ap = argparse.ArgumentParser(); ap.add_argument("records"); ap.add_argument("--half"); ap.add_argument("--sweep", action="store_true")
    a = ap.parse_args()
    every = [r for r in pickle.load(open(a.records, "rb")) if not a.half or r["half"] == a.half]
    methods = [("today", today)]
    if a.sweep:
        methods += [(f"order only {x}/{y}", lambda r, x=x, y=y: loglin(r, x, y)) for x, y in ((0, 1), (.3, 1), (.5, 1), (1, 1))]
        methods += [(f"mixed {s} no own", lambda r, s=s: mixed(r, s, own=False)) for s in (.3, .5)]
        methods += [(f"mixed {s}", lambda r, s=s: mixed(r, s)) for s in (0, .1, .2, .3, .5, .7)]
        methods += [(f"loglin own {x}/{y}", lambda r, x=x, y=y: loglin(r, x, y, True)) for x, y in ((.2, 1), (.3, 1), (.5, 1))]
    else:
        methods += [("order only", lambda r: loglin(r, .3, 1)), ("with own", lambda r: mixed(r, .3))]
    for corpus in sorted({r["corpus"] for r in every}):
        for whole in (True, False):
            rs = [r for r in every if r["corpus"] == corpus and r["whole"] == whole]
            print(f"== {corpus} after {'two or more characters' if whole else 'one character'}: {len(rs)} places, nothing suggested {sum(not r['table'] for r in rs)}")
            for name, f in methods: print(f"{name:22s} {figures(rs, f)}")


if __name__ == "__main__":
    main()
