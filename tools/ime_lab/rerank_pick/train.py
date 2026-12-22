"""Teach the sentence rerank model to pick: fine-tune it on the sentences the pause refinement chose among.

    python3 -I train.py MODEL.onnx VOCAB KEYS.tsv OUTS POOLS OUT.onnx [--minutes 240] [--lr 1e-5] ...

KEYS.tsv: public_eval/keys.py output for the training clauses; OUTS, POOLS: comma lists of SentenceEvalProbe out-*.tsv
and the pool-*.tsv written beside them (run.sh with POOL=1). The engine keeps its first sentence unless another one's
word score + 2.05 * model score passes it by the scheme's margin; the loss is the cross entropy of that choice
(softmax over the pool, the first sentence given the margin) with the typed clause as the answer, plus a little of the
model's own next-character loss on the answer so it stays a language model. Pools without the answer teach nothing
and are skipped. A tenth of the clauses (by a hash of the text) is held out: the step with the most held-out picks right
is the one exported, and the held-out numbers before and after are printed.

--teacher SCORES (comma list of llm_oracle.py score outputs, ln P of each sentence under a big language model) turns it
into distillation: the answer is no longer the typed clause but the big model's preference. The teacher's choice is the
engine's way with the big model added, word score + 2.05 * old model + b * big model (b per scheme, --teacher-weight
t9_pinyin=2,pinyin_14jian=3,...; the weights llm_oracle.py report fitted on the evaluation's tune half), and the loss is
the KL divergence from that softmax over the pool to the student's (word score + 2.05 * new model). Every pool whose
sentences the big model scored teaches, the answer inside or not. The held-out picks are still counted against the
typed clause.
"""
import argparse
import hashlib
import math
import os
import random
import sys
import time
from collections import defaultdict
from pathlib import Path

import torch

sys.path.insert(0, str(Path(__file__).resolve().parent))
from model import GPT, tree, vocab  # noqa: E402

WEIGHT = 2.05
MARGIN = {"t9_pinyin": 1.70, "pinyin_14jian": 1.40, "rime_ice": 1.15, "double_pinyin_flypy": 1.15}


def load_teacher(paths):
    big = {}
    for path in paths.split(","):
        for line in open(path, encoding="utf-8"):
            f = line.rstrip("\n").split("\t")
            if len(f) >= 2 and f[0] != "text":
                big[f[0]] = float(f[1])
    return big


def with_teacher(examples, big, weights, top):
    """Pools cut to their first `top` by the engine's order, all scored by the big model; adds the teacher's logits."""
    out = []
    for ex in examples:
        keep = [j for j in range(min(top, len(ex["texts"])))]
        if len(keep) < 2 or not all(ex["texts"][j] in big for j in keep):
            continue
        b = weights.get(ex["schema"], 1.0)
        texts = [ex["texts"][j] for j in keep]
        teacher = [ex["eng"][j] + WEIGHT * ex["old"][j] + b * big[ex["texts"][j]] for j in keep]
        out.append({**ex, "texts": texts, "eng": [ex["eng"][j] for j in keep], "old": [ex["old"][j] for j in keep],
                    "teacher": teacher, "answer": texts.index(ex["gold"]) if ex["gold"] in texts else -1})
    return out


def load(keys_path, outs, pools):
    text = {}
    for line in open(keys_path, encoding="utf-8"):
        f = line.rstrip("\n").split("\t")
        if len(f) > 1 and f[0] != "id":
            text[f[0]] = f[1]
    owner, clash = {}, set()
    for path in outs.split(","):
        for line in open(path, encoding="utf-8"):
            f = line.rstrip("\n").split("\t")
            if len(f) >= 3 and f[1] in text:
                key = f[2]
                if key in owner and owner[key][1] != f[1]:
                    clash.add(key)
                owner[key] = (f[0], f[1])
    rows = defaultdict(list)
    for path in pools.split(","):
        for line in open(path, encoding="utf-8", errors="replace"):
            f = line.rstrip("\n").split("\t")
            if len(f) != 7 or not f[1].isdigit() or int(f[1]) >= 100:
                continue
            if f[1] == "0":  # the same keys refined again: the last time counts
                rows[f[0]] = []
            rows[f[0]].append((float(f[2]), float(f[4]), f[5]))
    examples = []
    for key, pool in rows.items():
        if key in clash or key not in owner or len(pool) < 2:
            continue
        schema, cid = owner[key]
        gold = text[cid]
        texts = [r[2] for r in pool]
        examples.append({"schema": schema, "id": cid, "gold": gold, "texts": texts, "eng": [r[0] for r in pool],
                         "old": [r[1] for r in pool], "answer": texts.index(gold) if gold in texts else -1})
    return examples


def held_out(example):
    return hashlib.sha256(example["gold"].encode()).digest()[0] < 26


def choice(eng, neural, margin):
    best, win = margin, 0
    for j in range(1, len(eng)):
        gain = eng[j] - eng[0] + WEIGHT * (neural[j] - neural[0])
        if gain > best:
            best, win = gain, j
    return win


def scores(model, batch, V):
    """Model score of every text of every example in one tree; pools are independent (the mask keeps them apart)."""
    texts, spans = [], []
    for ex in batch:
        spans.append((len(texts), len(ex["texts"])))
        texts += ex["texts"]
    ids, pos, tgt, mask, ways = tree(texts, V)
    lp = model(ids, pos, tgt, mask)
    per = torch.stack([lp[w].sum() for w in ways])
    return [per[a:a + n] for a, n in spans], lp, ways, spans


def evaluate(model, examples, V, size=32):
    right = defaultdict(int)
    total = defaultdict(int)
    with torch.no_grad():
        for i in range(0, len(examples), size):
            batch = examples[i:i + size]
            got, *_ = scores(model, batch, V)
            for ex, s in zip(batch, got):
                win = choice(ex["eng"], s.tolist(), MARGIN[ex["schema"]])
                right[ex["schema"]] += ex["texts"][win] == ex["gold"]
                total[ex["schema"]] += 1
    return {k: (right[k], total[k]) for k in total}


def show(name, result, base=None):
    parts = []
    for k in sorted(result):
        r, n = result[k]
        parts.append(f"{k} {r}/{n} {100 * r / max(1, n):.1f}%" + (f" ({r - base[k][0]:+d})" if base else ""))
    print(name, "  ".join(parts), flush=True)


def main():
    p = argparse.ArgumentParser()
    p.add_argument("model"); p.add_argument("vocab"); p.add_argument("keys"); p.add_argument("outs"); p.add_argument("pools")
    p.add_argument("out")
    p.add_argument("--minutes", type=float, default=240)
    p.add_argument("--lr", type=float, default=1e-5)
    p.add_argument("--lm", type=float, default=0.1, help="weight of the next-character loss on the answer")
    p.add_argument("--batch", type=int, default=8)
    p.add_argument("--keep", type=int, default=12, help="sentences of a pool trained on (the answer always among them)")
    p.add_argument("--epochs", type=float, default=2)
    p.add_argument("--eval-every", type=int, default=400)
    p.add_argument("--freeze", type=int, default=0, help="lower blocks kept as they are")
    p.add_argument("--teacher", help="comma list of llm_oracle.py score outputs: distil the big model's choice")
    p.add_argument("--teacher-weight", default="t9_pinyin=2,pinyin_14jian=3,rime_ice=1,double_pinyin_flypy=1")
    p.add_argument("--teacher-top", type=int, default=12)
    p.add_argument("--teacher-temp", type=float, default=1.0, help="softmax temperature of teacher and student (loss times T^2)")
    p.add_argument("--gold-ce", type=float, default=0.0, help="weight of the typed clause's cross entropy beside the KL")
    a = p.parse_args()
    torch.set_num_threads(os.cpu_count() or 2)
    torch.manual_seed(20261222)
    random.seed(20261222)
    V = vocab(a.vocab)
    examples = load(a.keys, a.outs, a.pools)
    useful = [e for e in examples if e["answer"] >= 0]
    print(f"{len(examples)} pools, answer inside {len(useful)}; first already right "
          f"{sum(e['answer'] == choice(e['eng'], e['old'], MARGIN[e['schema']]) for e in useful)}", flush=True)
    dev = [e for e in examples if held_out(e)]
    train = [e for e in useful if not held_out(e)]
    if a.teacher:
        weights = {k: float(v) for k, v in (x.split("=") for x in a.teacher_weight.split(","))}
        taught = with_teacher(examples, load_teacher(a.teacher), weights, a.teacher_top)
        train = [e for e in taught if not held_out(e)]
        agree = sum(choice(e["eng"], [(t - x) / WEIGHT for t, x in zip(e["teacher"], e["eng"])], MARGIN[e["schema"]]) ==
                    choice(e["eng"], e["old"], MARGIN[e["schema"]]) for e in train)
        print(f"teacher: {len(taught)} pools fully scored, {len(train)} to train on; the teacher keeps the engine's "
              f"choice in {agree}", flush=True)
    model = GPT(a.model)
    for i, b in enumerate(model.blocks):
        if i < a.freeze:
            for q in b.parameters():
                q.requires_grad_(False)
    if a.freeze:
        model.emb.requires_grad_(False); model.pos.requires_grad_(False)
    params = [q for q in model.parameters() if q.requires_grad]
    opt = torch.optim.AdamW(params, lr=a.lr, weight_decay=0.0)
    base = evaluate(model, dev, V)
    show("held out, before:", base)
    best = sum(r for r, _ in base.values())
    model.export(a.out)
    steps = int(a.epochs * len(train) / a.batch)
    started = time.time()
    step = 0
    while step < steps and time.time() - started < a.minutes * 60:
        random.shuffle(train)
        for i in range(0, len(train) - a.batch + 1, a.batch):
            batch = []
            for ex in train[i:i + a.batch]:
                if a.teacher:
                    batch.append(ex)
                    continue
                order = sorted(range(len(ex["texts"])), key=lambda j: -(ex["eng"][j] + WEIGHT * ex["old"][j]))
                keep = [0] + [j for j in order if j != 0][:a.keep - 1]
                if ex["answer"] not in keep:
                    keep[-1] = ex["answer"]
                keep = sorted(set(keep))
                batch.append({**ex, "texts": [ex["texts"][j] for j in keep], "eng": [ex["eng"][j] for j in keep],
                              "answer": keep.index(ex["answer"])})
            got, lp, ways, spans = scores(model, batch, V)
            loss = 0.0
            lm = 0.0
            for ex, s, (start, _) in zip(batch, got, spans):
                eng = torch.tensor(ex["eng"], dtype=torch.float32)
                bonus = torch.zeros_like(eng); bonus[0] = MARGIN[ex["schema"]]
                logits = eng + WEIGHT * s + bonus
                if a.teacher:
                    T = a.teacher_temp
                    target = torch.softmax((torch.tensor(ex["teacher"], dtype=torch.float32) + bonus) / T, 0)
                    loss = loss + T * T * (target * (torch.log(target + 1e-12) - torch.log_softmax(logits / T, 0))).sum()
                    if ex["answer"] < 0:
                        continue
                    if a.gold_ce:
                        loss = loss - a.gold_ce * torch.log_softmax(logits, 0)[ex["answer"]]
                else:
                    loss = loss - torch.log_softmax(logits, 0)[ex["answer"]]
                w = ways[start + ex["answer"]]
                lm = lm - lp[w].mean()
            total = (loss + a.lm * lm) / len(batch)
            opt.zero_grad()
            total.backward()
            torch.nn.utils.clip_grad_norm_(params, 1.0)
            for group in opt.param_groups:  # warm up, then down to a tenth
                group["lr"] = a.lr * min(1.0, (step + 1) / 100) * (1 - 0.9 * step / max(1, steps))
            opt.step()
            step += 1
            if step % 50 == 0:
                print(f"step {step}/{steps} loss {total.item():.3f} {time.time() - started:.0f}s", flush=True)
            if step % a.eval_every == 0 or step >= steps:
                now = evaluate(model, dev, V)
                show(f"held out, step {step}:", now, base)
                if sum(r for r, _ in now.values()) > best:
                    best = sum(r for r, _ in now.values())
                    model.export(a.out)
                    print("  exported", flush=True)
            if step >= steps or time.time() - started > a.minutes * 60:
                break
    print("best held out right", best, "of", len(dev), flush=True)


if __name__ == "__main__":
    main()
