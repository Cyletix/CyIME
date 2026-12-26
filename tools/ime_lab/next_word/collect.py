"""What the keyboard suggests after a commit (联想), and what the sentence model makes of it: one record per place.

    python3 collect.py ASSETS MODEL.onnx VOCAB OUT.pkl [--places N] [--chars 25] CORPUS...

CORPUS is crosswoz:CONVLAB_SDIST.tar.gz, kdconv:DIR or cped:DIR (see ../public_eval for the sources; measurement only,
nothing from them may go into a dictionary, a model or the app). An utterance is cut into words with jieba and "typed" in
commits of one to four words; after every commit inside a run of Han characters there is a place: the text before it, what
really follows up to the next mark, the suggestions of the bundled tables (the arithmetic of NgramFusionEngine without
personal data and without the dictionary's own table, which needs a build) and the model's ln P of each, and the words the
model itself would go on with. eval.py makes figures of the records.
"""
import argparse, collections, csv, gzip, hashlib, json, pickle, random, re, sys, tarfile
from pathlib import Path

import numpy as np
import onnx, onnxruntime as ort
import jieba

HAN = "一-鿿"
RUN = re.compile(f"[{HAN}]+")


def han(c):
    return "一" <= c <= "鿿"


class Tables:
    def __init__(self, assets):
        a = Path(assets)
        self.base = collections.defaultdict(list)
        with gzip.open(a / "association/lccc-base-v1.bin", "rt", encoding="utf-8") as f:
            for l in f:
                if l.startswith("#") or not l.strip(): continue
                c, w, n, t = l.rstrip("\n").split("\t")
                self.base[c].append((w, int(n) / int(t), len(self.base[c])))
        self.marks = {}
        with gzip.open(a / "association/lccc-base-v1.completions.gz", "rt", encoding="utf-8") as f:
            for l in f:
                if l.startswith("#") or not l.strip(): continue
                p = l.rstrip("\n").split("\t")
                self.marks[p[0]] = int(p[1], 16)
        # The marks count rows in the order of the file, the suggestions go by score.
        for c, row in self.base.items():
            self.base[c] = [(w, s, bool(self.marks.get(c, 0) >> i & 1)) for w, s, i in sorted(row, key=lambda e: -e[1])]
        self.next = collections.defaultdict(list)
        with gzip.open(a / "association/lccc-words-v1.gz", "rt", encoding="utf-8") as f:
            next(f)
            for l in f:
                if not l.strip(): continue
                c, w, n, t = l.rstrip("\n").split("\t")
                self.next[c].append((w, int(n) / int(t)))
        self.words = {w for c, r in self.next.items() for w in [c] + [x for x, _ in r] if len(w) >= 2}
        # first character -> the second characters of its two-character words
        self.starts = collections.defaultdict(set)
        for w in self.words:
            if len(w) == 2: self.starts[w[0]].add(w[1])
        self.triples = {w[:3] for w in self.words if len(w) > 2}
        self.singles = {w[0] for w in self.words} | {w for r in self.base.values() for w, _, _ in r if len(w) == 1}

    def fuse(self, context, whole):
        tail = re.search(f"[{HAN}]*$", context).group()[-4:]
        out, size = {}, 0
        for n in range(len(tail), 0, -1):
            row = self.base.get(tail[-n:])
            if not row: continue
            size = n
            if whole:
                share = sum(s for _, s, ends in row if not ends) / max(1e-9, sum(s for _, s, _ in row))
                row = [] if n == 1 and len(tail) >= 2 and share < 0.15 else [e for e in row if not e[2]]
            for w, s, _ in row: out[w] = 0.7 * s
            break
        if whole:
            for n in range(len(tail), 1, -1):
                row = self.next.get(tail[-n:])
                if not row: continue
                if n >= size:
                    for w, s in row: out[w] = max(out.get(w, 0), 0.7 * s)
                break
        return sorted(out.items(), key=lambda e: -e[1])[:20]


class Model:
    def __init__(self, path, vocab, threads=2):
        m = onnx.load(path)
        m.graph.output.append(onnx.helper.make_tensor_value_info("/LogSoftmax_output_0", onnx.TensorProto.FLOAT, None))
        o = ort.SessionOptions(); o.intra_op_num_threads = threads
        self.s = ort.InferenceSession(m.SerializeToString(), o, providers=["CPUExecutionProvider"])
        self.v = open(vocab, encoding="utf-8", newline="\n").read().split("\n")[:8000]
        self.i = {t: k for k, t in enumerate(self.v)}
        self.L, self.H = [i.shape for i in self.s.get_inputs() if i.name == "past_k"][0][:2]
        self.han = np.array([len(t) == 1 and han(t) for t in self.v])

    def dist(self, context, branches):
        """ln P(next character) after `context` and after context + each branch (short strings)."""
        ids, pos, par = [1], [0], [-1]
        for c in context: ids.append(self.i.get(c, 3)); pos.append(len(pos)); par.append(len(par) - 1)
        root = len(ids) - 1; ends = [root]; seen = {(): root}
        for b in branches:
            for k in range(1, len(b) + 1):
                if b[:k] in seen: continue
                p = seen[b[:k - 1]] if k > 1 else root
                seen[b[:k]] = len(ids); ids.append(self.i.get(b[k - 1], 3)); pos.append(pos[p] + 1); par.append(p)
            ends.append(seen[b])
        n = len(ids); m = np.full((n, n + 1), -np.inf, np.float32)
        for u in range(n):
            a = u
            while a >= 0: m[u, a + 1] = 0; a = par[a]
        z = np.zeros((self.L, self.H, 1, 64), np.float32)
        t = np.zeros(n, np.int64)
        o = self.s.run(["/LogSoftmax_output_0"], dict(ids=np.array(ids), pos=np.array(pos), tgt=t, past_k=z, past_v=z, mask=m))[0]
        return {b: o[seen[b] if b else root] for b in set(seen) if b or True}


def crosswoz(path):
    with tarfile.open(path) as tar:
        for m in tar.getmembers():
            if "/nlg/template/crosswoz/" in m.name and m.name.endswith(".json"):
                for items in json.load(tar.extractfile(m)).values():
                    for t in items if isinstance(items, list) else (): yield re.sub(r"\[[^\]]*\]|<[^>]*>", "|", t)


def kdconv(d):
    for f in sorted(Path(d).glob("data/*/*.json")):
        if f.stem not in ("train", "dev", "test"): continue
        for dialog in json.load(open(f, encoding="utf-8")):
            for m in dialog["messages"]: yield m["message"]


def cped(d):
    for part in ("train", "valid", "test"):
        with open(Path(d) / f"data/CPED/{part}_split.csv", encoding="utf-8-sig", newline="") as f:
            for r in csv.DictReader(f): yield r["Utterance"].strip()


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("assets"); ap.add_argument("model"); ap.add_argument("vocab"); ap.add_argument("out")
    ap.add_argument("corpus", nargs="+"); ap.add_argument("--places", type=int, default=3000)
    ap.add_argument("--chars", type=int, default=25); ap.add_argument("--threads", type=int, default=2)
    ap.add_argument("--firsts", type=int, default=16)
    a = ap.parse_args()
    T, M = Tables(a.assets), Model(a.model, a.vocab, a.threads)
    jieba.setLogLevel(60)
    records = []
    single = np.array([t in T.singles for t in M.v])
    for spec in a.corpus:
        kind, path = spec.split(":", 1)
        texts = sorted({t for t in {"crosswoz": crosswoz, "kdconv": kdconv, "cped": cped}[kind](path) if RUN.search(t)},
                       key=lambda t: hashlib.sha256(t.encode()).digest())
        n = 0
        for t in texts:
            if n >= a.places: break
            r = random.Random(hashlib.sha256(("c" + t).encode()).digest())
            places = []
            for m in RUN.finditer(t):
                words = list(jieba.cut(m.group(), HMM=False)); k = 0; at = m.start()
                while k < len(words):
                    take = r.choice((1, 1, 1, 2, 3, 4)); part = "".join(words[k:k + take]); k += take; at += len(part)
                    if k < len(words): places.append((at, part, words[k], m.end()))
            # Few places of one utterance: neighbours say the same thing over again.
            for at, part, word, end in r.sample(places, min(2, len(places))):
                before, rest = t[:at], t[at:end]
                cut = max(before.rfind("\n"), before.rfind("|"))
                context = before[cut + 1:][-a.chars:]
                whole = len(part) >= 2
                table = T.fuse(context, whole)
                read = "".join(c for c in context if han(c))
                d0 = M.dist(read, [])[()]
                top = [int(k) for k in np.argsort(-np.where(single, d0, -99))[:a.firsts]]
                firsts = {M.v[k] for k in top}
                heads = {tuple(w[:k]) for w, _ in table for k in range(1, len(w))} | {(c,) for c in firsts}
                d = M.dist(read, sorted(heads))
                def lp(w): return float(sum(d[tuple(w[:k])][M.i.get(w[k], 3)] for k in range(len(w))))
                rows = [(w, s, lp(w)) for w, s in table]
                own, singles = [], {}
                for c in firsts:
                    after = d[(c,)]; p = float(d0[M.i[c]])
                    seconds = [(float(after[M.i[x]]), x) for x in T.starts.get(c, ()) if x in M.i]
                    # A single character is worth what the words it begins leave of it.
                    singles[c] = float(np.log(max(1e-3, 1 - sum(np.exp(q) for q, _ in seconds))))
                    own.append((c, p + singles[c]))
                    own += [(c + x, p + q) for q, x in sorted(seconds, reverse=True)[:4]]
                if whole:  # as SentenceContinuations.kt: the model does not make a finished word longer
                    given = {w for w, _ in table}
                    longer = lambda w: (context[-1:] + w in T.triples) if len(w) > 1 else (context[-1:] + w in T.words or context[-2:] + w in T.triples)
                    own = [(w, q) for w, q in own if w in given or not longer(w)] if table else []
                records.append(dict(corpus=kind, half="tune" if hashlib.sha256(("h" + t).encode()).digest()[0] & 1 else "final",
                                    context=context, part=part, word=word, rest=rest, whole=whole, table=rows, own=own, singles=singles))
                n += 1
        print(kind, n, file=sys.stderr, flush=True)
    pickle.dump(records, open(a.out, "wb"))


if __name__ == "__main__":
    main()
