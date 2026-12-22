"""How much better could the pause refinement pick with a much stronger language model?  An upper-bound test.

    python3 llm_oracle.py score POOLS OUT.tsv --model Qwen/Qwen2.5-0.5B [--model ...] [--top 16] [--minutes 60] [--shard I/N]
    python3 -I llm_oracle.py report KEYS_TUNE KEYS_FINAL OUTS POOLS SCORES

POOLS, OUTS: comma lists of pool-*.tsv / out-*.tsv (public_eval/run.sh with POOL=1). score writes, for every distinct
sentence among the first --top of each pool, ln P(sentence) under each causal language model (no context, the start
token only; sentences are scored in pool order and a time limit leaves whole pools out). report fits, on the tune half,
the weights of  word score + a * rerank model + b * big model  and the margin, the engine's way (its first sentence
stays unless another passes it by the margin), and prints the final half before and after with a sign test.

The big models are only a measuring stick (Qwen2.5 0.5B/1.5B, Apache-2.0): far too large for a phone. If even they
cannot pick much better, a better rerank model will not either and the time goes elsewhere; if they can, distilling
their choices into the 34 MB model is the next step.
"""
import argparse
import hashlib
import math
import os
import sys
import time
from collections import defaultdict

NAMES = {"t9_pinyin": "九键", "pinyin_14jian": "14 键", "rime_ice": "26 键全拼", "double_pinyin_flypy": "小鹤双拼"}
WEIGHT = 2.05
MARGIN = {"t9_pinyin": 1.70, "pinyin_14jian": 1.40, "rime_ice": 1.15, "double_pinyin_flypy": 1.15}


def read_pools(paths, top=None):
    rows = defaultdict(list)
    for path in paths.split(","):
        for line in open(path, encoding="utf-8", errors="replace"):
            f = line.rstrip("\n").split("\t")
            if len(f) != 7 or not f[1].isdigit():
                continue
            if f[1] == "0":  # the same keys refined again: the last time counts
                rows[f[0]] = []
            if top is None or int(f[1]) < top:
                rows[f[0]].append((float(f[2]), float(f[4]), f[5]))
    return rows


def score(a):
    import torch
    from transformers import AutoModelForCausalLM, AutoTokenizer
    torch.set_num_threads(os.cpu_count() or 2)
    pools = read_pools(a.pools, a.top)
    texts, seen = [], set()
    part, parts = map(int, a.shard.split("/"))
    for key in sorted(pools):
        for _, _, t in pools[key]:
            if t not in seen:
                seen.add(t)
                if int(hashlib.sha256(t.encode()).hexdigest()[:8], 16) % parts == part:
                    texts.append(t)
    print(len(pools), "pools,", len(texts), "sentences", flush=True)
    columns = []
    for name in a.model:
        started = time.time()
        tok = AutoTokenizer.from_pretrained(name)
        model = AutoModelForCausalLM.from_pretrained(name, torch_dtype=torch.float32)
        model.eval()
        start = tok.bos_token_id if tok.bos_token_id is not None else tok.eos_token_id
        got = {}
        chunk = 1024
        for c in range(0, len(texts), chunk):
            if time.time() - started > a.minutes * 60:
                print(f"  {name}: time is up after {len(got)} sentences", flush=True)
                break
            part = sorted(texts[c:c + chunk], key=len)
            for b in range(0, len(part), a.batch):
                batch = part[b:b + a.batch]
                ids = [[start] + tok(t, add_special_tokens=False)["input_ids"] for t in batch]
                width = max(map(len, ids))
                pad = tok.pad_token_id if tok.pad_token_id is not None else start
                x = torch.tensor([i + [pad] * (width - len(i)) for i in ids])
                att = torch.tensor([[1] * len(i) + [0] * (width - len(i)) for i in ids])
                with torch.inference_mode():
                    logits = model(input_ids=x, attention_mask=att).logits.float()
                lp = torch.log_softmax(logits[:, :-1], -1).gather(-1, x[:, 1:, None])[..., 0]
                for j, t in enumerate(batch):
                    got[t] = lp[j, :len(ids[j]) - 1].sum().item()
            print(f"  {name}: {len(got)}/{len(texts)} sentences, {len(got) / (time.time() - started):.1f}/s", flush=True)
        columns.append(got)
        del model
    with open(a.out, "w", encoding="utf-8", newline="\n") as f:
        f.write("text\t" + "\t".join(a.model) + "\n")
        for t in texts:
            if all(t in g for g in columns):
                f.write(t + "\t" + "\t".join(f"{g[t]:.4f}" for g in columns) + "\n")


def choice(rows, a, b, margin, col):
    """The engine's way: row 0 stays unless another one's gain passes the margin."""
    best, win = margin, 0
    e0, m0, l0 = rows[0][0], rows[0][1], rows[0][3][col] if b else 0.0
    for j in range(1, len(rows)):
        r = rows[j]
        gain = r[0] - e0 + a * (r[1] - m0) + (b * (r[3][col] - l0) if b else 0.0)
        if gain > best:
            best, win = gain, j
    return win


def sign_p(up, down):
    n = up + down
    if n == 0:
        return 1.0
    k = min(up, down)
    return min(1.0, 2 * sum(math.comb(n, i) for i in range(k + 1)) / 2 ** n)


def report(a):
    half = {}
    text = {}
    for name, path in (("tune", a.keys_tune), ("final", a.keys_final)):
        for line in open(path, encoding="utf-8"):
            f = line.rstrip("\n").split("\t")
            if len(f) > 1 and f[0] != "id":
                half[f[0]] = name
                text[f[0]] = f[1]
    big = {}
    names = []
    for path in a.scores.split(","):
        for line in open(path, encoding="utf-8"):
            f = line.rstrip("\n").split("\t")
            if f[0] == "text":
                names = f[1:]
                continue
            big[f[0]] = [float(x) for x in f[1:]]
    full = read_pools(a.pools)
    cases = defaultdict(list)  # schema -> (half, gold, rank, pool or None)
    for path in a.outs.split(","):
        for line in open(path, encoding="utf-8"):
            f = line.rstrip("\n").split("\t")
            if len(f) < 9 or f[1] not in half:
                continue
            pool = full.get(f[2])
            cases[f[0]].append((half[f[1]], text[f[1]], int(f[4]), pool))
    print("big models:", ", ".join(names), "; sentences scored", len(big))
    grid_a = (0.0, 1.0, WEIGHT)
    grid_b = (0.0, 0.25, 0.5, 0.75, 1.0, 1.5, 2.0, 3.0)
    grid_m = (0.0, 0.5, 1.0, 1.7, 2.5, 3.5)
    for schema in sorted(cases, key=lambda s: list(NAMES).index(s) if s in NAMES else 9):
        print(f"\n[{NAMES.get(schema, schema)}]")
        sets = {}
        for h in ("tune", "final"):
            usable, rest = [], []
            for hh, gold, rank, pool in cases[schema]:
                if hh != h:
                    continue
                top = [r for r in (pool or [])][:a.top]
                if len(top) >= 2 and all(r[2] in big for r in top):
                    usable.append((gold, [(r[0], r[1], r[2], big[r[2]]) for r in top], rank))
                else:
                    rest.append(rank == 1)
            sets[h] = (usable, rest)
            n = len(usable) + len(rest)
            inside = sum(any(r[2] == g for r in rows) for g, rows, _ in usable)
            engine = sum(r == 1 for _, _, r in usable) + sum(rest)
            offline = sum(rows[choice(rows, WEIGHT, 0, MARGIN[schema], 0)][2] == g for g, rows, _ in usable) + sum(rest)
            print(f"  {h}: {n} 句（打过分的 {len(usable)}，其余照引擎首选）；引擎首选对 {engine}（{100 * engine / max(1, n):.1f}%），"
                  f"离线照引擎挑法 {offline}；前 {a.top} 句里有正确答案 {inside + sum(rest)}（{100 * (inside + sum(rest)) / max(1, n):.1f}%）")
        for col, name in enumerate(names):
            usable, rest = sets["tune"]
            fits = []
            for wa in grid_a:
                for wb in grid_b:
                    for m in grid_m:
                        right = sum(rows[choice(rows, wa, wb, m, col)][2] == g for g, rows, _ in usable)
                        fits.append((right, wa, wb, m))
            fits.sort(reverse=True)
            usable, rest = sets["final"]
            n = len(usable) + len(rest)
            base = [rows[choice(rows, WEIGHT, 0, MARGIN[schema], col)][2] == g for g, rows, _ in usable]
            alone = [max(range(len(rows)), key=lambda j: rows[j][3][col]) for g, rows, _ in usable]
            alone = sum(rows[j][2] == g for (g, rows, _), j in zip(usable, alone))
            print(f"  {name}：只看大模型挑（不看引擎分）final {alone + sum(rest)}（{100 * (alone + sum(rest)) / max(1, n):.1f}%）")
            for right, wa, wb, m in fits[:3]:
                new = [rows[choice(rows, wa, wb, m, col)][2] == g for g, rows, _ in usable]
                up = sum(x and not y for x, y in zip(new, base))
                down = sum(y and not x for x, y in zip(new, base))
                nb, nn = sum(base) + sum(rest), sum(new) + sum(rest)
                print(f"    tune 最好：重排 {wa} 大模型 {wb} 门槛 {m}（tune 对 {right}）→ final {nb} → {nn}"
                      f"（{100 * nb / max(1, n):.1f}% → {100 * nn / max(1, n):.1f}%，错句 {n - nb} → {n - nn}，"
                      f"变对 {up} 变错 {down} p={sign_p(up, down):.3g}）")


def main():
    p = argparse.ArgumentParser()
    sub = p.add_subparsers(dest="cmd", required=True)
    s = sub.add_parser("score")
    s.add_argument("pools"); s.add_argument("out")
    s.add_argument("--model", action="append", required=True)
    s.add_argument("--top", type=int, default=16)
    s.add_argument("--batch", type=int, default=64)
    s.add_argument("--minutes", type=float, default=60, help="per model")
    s.add_argument("--shard", default="0/1", help="I/N: only the sentences whose text hash is I mod N")
    r = sub.add_parser("report")
    r.add_argument("keys_tune"); r.add_argument("keys_final"); r.add_argument("outs"); r.add_argument("pools"); r.add_argument("scores")
    r.add_argument("--top", type=int, default=16)
    a = p.parse_args()
    (score if a.cmd == "score" else report)(a)


if __name__ == "__main__":
    main()
