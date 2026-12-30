"""Teach the sentence rerank model to read a longer context: go on training it as a language model on public multi-turn
chat (LCCC-base, MIT) where each clause is read after the Han characters of everything said before it in the dialogue.

    python3 train.py MODEL.onnx VOCAB LCCC.jsonl.gz OUT.onnx [--exclude a.tsv,b.tsv] [--minutes 300] [--lr 2e-5] ...

Why: the keyboard gives the model the last 48 characters of the text box, or 64 of a message just sent
(t9_sentence_scorer.cc kFieldChars, kPreviousChars). Reading 48 instead of 16 helped (KdConv/CrossWOZ, 2026-12-24) but
reading more than that did not, and the model was trained with contexts of about 20 characters.

What the engine reads, this reads: the context is Han characters only (punctuation, spaces, emoji dropped,
sentence_context.h HanBefore), after the start token; the score is the sum of ln P of the clause's characters.
The loss is the next-character loss on the clause only. A share of the clauses is read without any context so that the
model stays as good when there is none. Clauses whose text is in an evaluation set (--exclude: tsv files with a "text"
column) are never trained on. One dialogue in 100 (by a hash of its text) is held out: the held-out log-likelihood per
character with and without context is printed before training and every --eval-every steps; the step with the best
with-context score whose no-context score is not worse than before (by --slack) is exported.

rerank_life (2026-12-30): --web adds a second corpus read the same way (web_life.py writes one page a line as a
"dialogue"), --web-examples clauses of it, so the model reads everyday web text and LCCC chat together. Each corpus has
its own held-out part; the step exported is the one with the best mean no-context score of the two whose LCCC
no-context score has not dropped by more than --slack (the evaluation sets are typed without context).
"""
import argparse
import gzip
import hashlib
import json
import math
import os
import random
import re
import sys
import time
from pathlib import Path

import torch
import torch.nn.functional as F

sys.path.insert(0, str(Path(__file__).resolve().parent))
from model import GPT, vocab  # noqa: E402

HAN = "\u3400-\u4dbf\u4e00-\u9fff\u3007"
RUN = re.compile(f"[{HAN}]+")
MAX_CLAUSE = 36  # the engine scores no longer text (ScoreOwn)
MAX_POSITIONS = 126


def utterances(row):
    if isinstance(row, dict):
        row = next((row[k] for k in ("dialog", "dialogue", "conversation", "text") if k in row), [])
    return [re.sub(r"\s+", "", u) for u in row if isinstance(u, str)]


def held_out(dialogue):
    return hashlib.sha256("\n".join(dialogue).encode()).digest()[0] < 3


def clauses(dialogue):
    """(Han text before the clause in the whole dialogue, the clause) for every Han run of every turn."""
    before, out = "", []
    for turn in dialogue:
        for m in RUN.finditer(turn):
            out.append((before, m.group()))
            before += m.group()
    return out


def context_length(rng, available, none, full, most):
    if available == 0 or rng.random() < none:
        return 0
    if rng.random() < full:
        return min(available, most)
    return min(available, rng.randint(1, most))


def examples(path, V, exclude, a, rng, take=None, most_examples=None):
    take = a.take if take is None else take
    most_examples = a.max_examples if most_examples is None else most_examples
    train, dev = [], []
    seen = 0
    with gzip.open(path, "rt", encoding="utf-8") as f:
        for line in f:
            if not line.strip():
                continue
            d = utterances(json.loads(line))
            if len(d) < 2:
                continue
            seen += 1
            cs = [(b, c) for b, c in clauses(d) if a.min_clause <= len(c) <= MAX_CLAUSE and c not in exclude and b]
            if not cs:
                continue
            dev_dialogue = held_out(d)
            if not dev_dialogue and rng.random() > take:
                continue
            for b, c in rng.sample(cs, min(len(cs), a.per_dialogue)):
                if dev_dialogue:
                    ctx = b[-a.most:]
                    dev.append(([V.get(x, 3) for x in ctx], [V.get(x, 3) for x in c]))
                else:
                    n = context_length(rng, len(b), a.none, a.full, a.most)
                    train.append(([V.get(x, 3) for x in b[len(b) - n:]] if n else [], [V.get(x, 3) for x in c]))
            if len(train) >= most_examples:
                break
    print(f"{seen} dialogues read; {len(train)} training clauses "
          f"({sum(1 for c, _ in train if not c)} without context), {len(dev)} held out", flush=True)
    return train, dev


def forward(model, ids, pos):
    """Batched, causal: ids, pos [B, T]. Returns log-probabilities [B, T, V] of the next token."""
    x = model.emb[ids] + model.pos[pos]
    B, T, D = x.shape
    H = model.H
    for b in model.blocks:
        h = F.layer_norm(x, (D,), b.ln1w, b.ln1b)
        q, k, v = (h @ b.qkvw + b.qkvb).split(D, -1)
        q, k, v = (t.view(B, T, H, 64).transpose(1, 2) for t in (q, k, v))
        a = F.scaled_dot_product_attention(q, k, v, is_causal=True, scale=1 / 8.0)
        x = x + a.transpose(1, 2).reshape(B, T, D) @ b.projw + b.projb
        h = F.layer_norm(x, (D,), b.ln2w, b.ln2b)
        x = x + F.gelu(h @ b.ff0w + b.ff0b) @ b.ff2w + b.ff2b
    x = F.layer_norm(x, (D,), model.lnw, model.lnb)
    return torch.log_softmax(x @ model.head, -1)


def batch_tensors(batch, with_context=True):
    """Input [start] + context + clause[:-1]; targets context + clause; only the clause's characters are counted."""
    rows = []
    for ctx, clause in batch:
        ctx = ctx if with_context else []
        ctx = ctx[max(0, len(ctx) + len(clause) - (MAX_POSITIONS - 1)):]
        seq = ctx + clause
        rows.append(([1] + seq[:-1], seq, len(ctx)))
    T = max(len(r[0]) for r in rows)
    ids = torch.zeros(len(rows), T, dtype=torch.long)
    tgt = torch.zeros(len(rows), T, dtype=torch.long)
    mask = torch.zeros(len(rows), T)
    for i, (inp, out, start) in enumerate(rows):
        ids[i, :len(inp)] = torch.tensor(inp)
        tgt[i, :len(out)] = torch.tensor(out)
        mask[i, start:len(out)] = 1
    pos = torch.arange(T).expand(len(rows), T)
    return ids, pos, tgt, mask


def clause_logprob(model, batch, with_context=True):
    ids, pos, tgt, mask = batch_tensors(batch, with_context)
    lp = forward(model, ids, pos).gather(2, tgt[..., None])[..., 0]
    return (lp * mask).sum(1), mask.sum(1)


def evaluate(model, dev, size=64):
    """Mean ln P per character of the held-out clauses: read without context, read after it."""
    out = {}
    with torch.no_grad():
        for name, flag in (("none", False), ("context", True)):
            total, chars = 0.0, 0.0
            for i in range(0, len(dev), size):
                s, n = clause_logprob(model, dev[i:i + size], flag)
                total += s.sum().item()
                chars += n.sum().item()
            out[name] = total / max(1.0, chars)
    return out


def main():
    p = argparse.ArgumentParser()
    p.add_argument("model"); p.add_argument("vocab"); p.add_argument("lccc"); p.add_argument("out")
    p.add_argument("--exclude", default="")
    p.add_argument("--minutes", type=float, default=300)
    p.add_argument("--lr", type=float, default=2e-5)
    p.add_argument("--batch", type=int, default=32)
    p.add_argument("--steps", type=int, default=100000)
    p.add_argument("--eval-every", type=int, default=1000)
    p.add_argument("--most", type=int, default=64, help="context characters at most")
    p.add_argument("--none", type=float, default=0.25, help="share of clauses trained without context")
    p.add_argument("--full", type=float, default=0.6, help="of the others, share read after all of the context (up to --most)")
    p.add_argument("--min-clause", type=int, default=2)
    p.add_argument("--per-dialogue", type=int, default=2)
    p.add_argument("--take", type=float, default=0.25, help="share of the dialogues looked at")
    p.add_argument("--max-examples", type=int, default=400000)
    p.add_argument("--dev", type=int, default=3000)
    p.add_argument("--slack", type=float, default=0.01, help="ln P per character the LCCC no-context score may lose")
    p.add_argument("--freeze", type=int, default=0, help="lower blocks kept as they are")
    p.add_argument("--web", default="", help="web_life.py pages, read as dialogues and trained on with LCCC")
    p.add_argument("--web-examples", type=int, default=200000)
    p.add_argument("--web-take", type=float, default=1.0)
    a = p.parse_args()
    torch.set_num_threads(os.cpu_count() or 2)
    torch.manual_seed(20261224)
    rng = random.Random(20261224)
    V = vocab(a.vocab)
    exclude = set()
    for path in filter(None, a.exclude.split(",")):
        lines = open(path, encoding="utf-8").read().split("\n")
        col = lines[0].split("\t").index("text")
        exclude |= {l.split("\t")[col] for l in lines[1:] if l.count("\t") >= col}
    print(f"{len(exclude)} evaluation texts excluded", flush=True)
    train, dev = examples(a.lccc, V, exclude, a, rng)
    rng.shuffle(dev)
    dev = dev[:a.dev]
    devs = {"lccc": dev}
    if a.web:
        web, web_dev = examples(a.web, V, exclude, a, rng, take=a.web_take, most_examples=a.web_examples)
        rng.shuffle(web_dev)
        devs["web"] = web_dev[:a.dev]
        train += web
    print("held-out context length: mean", sum(len(c) for c, _ in dev) / max(1, len(dev)),
          "train context length: mean", sum(len(c) for c, _ in train) / max(1, len(train)), flush=True)
    model = GPT(a.model)
    for i, b in enumerate(model.blocks):
        if i < a.freeze:
            for q in b.parameters():
                q.requires_grad_(False)
    params = [q for q in model.parameters() if q.requires_grad]
    opt = torch.optim.AdamW(params, lr=a.lr, weight_decay=0.0)
    def scores():
        out = {k: evaluate(model, d) for k, d in devs.items()}
        return out, sum(v["none"] for v in out.values()) / len(out)

    base, base_mean = scores()
    for k, v in base.items():
        print(f"held out {k} ({len(devs[k])}), before: none {v['none']:.4f} context {v['context']:.4f}", flush=True)
    best = base_mean
    model.export(a.out)
    steps = min(a.steps, len(train) // a.batch)
    started = time.time()
    rng.shuffle(train)
    train.sort(key=lambda e: len(e[0]) + len(e[1]))  # similar lengths together, then batches in random order
    order = list(range(0, len(train) - a.batch + 1, a.batch))
    rng.shuffle(order)
    step = 0
    for i in order[:steps]:
        ctx_lp, chars = clause_logprob(model, train[i:i + a.batch])
        loss = -ctx_lp.sum() / chars.sum()
        opt.zero_grad()
        loss.backward()
        torch.nn.utils.clip_grad_norm_(params, 1.0)
        for group in opt.param_groups:  # warm up, then down to a tenth
            group["lr"] = a.lr * min(1.0, (step + 1) / 100) * (1 - 0.9 * step / max(1, steps))
        opt.step()
        step += 1
        if step % 50 == 0:
            print(f"step {step}/{steps} loss {loss.item():.3f} {time.time() - started:.0f}s", flush=True)
        done = step >= steps or time.time() - started > a.minutes * 60
        if step % a.eval_every == 0 or done:
            now, mean = scores()
            for k, v in now.items():
                print(f"held out {k}, step {step}: none {v['none']:.4f} ({v['none'] - base[k]['none']:+.4f}) "
                      f"context {v['context']:.4f} ({v['context'] - base[k]['context']:+.4f})", flush=True)
            if mean > best and now["lccc"]["none"] >= base["lccc"]["none"] - a.slack:
                best = mean
                model.export(a.out)
                print(f"  exported (mean no-context {mean:.4f})", flush=True)
        if done:
            break
    print(f"best held-out mean no-context score {best:.4f} (before {base_mean:.4f}); {step} steps, "
          f"{time.time() - started:.0f}s", flush=True)


if __name__ == "__main__":
    main()
