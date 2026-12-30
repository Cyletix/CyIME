"""整句重排模型（t9_rerank-*.onnx + t9_rerank.vocab）给整句打分，和引擎停一下时的分只差量化误差（几十分之一到零点几）。"""
import numpy as np, onnxruntime as ort
class Neural:
    def __init__(self, onnx, vocab):
        self.s = ort.InferenceSession(onnx)
        self.known = {}
        for i, line in enumerate(open(vocab, encoding="utf-8", newline="\n").read().split("\n")[:8000]):
            self.known.setdefault(line.rstrip("\r"), i)
        shape = self.s.get_inputs()[3].shape
        self.past = np.zeros((shape[0], shape[1], 1, shape[3]), np.float32)
    def score(self, texts):
        out = {}
        texts = list(dict.fromkeys(texts))
        for at in range(0, len(texts), 12):
            ids, pos, tgt, spans = [], [], [], []
            for t in texts[at:at + 12]:
                k = [self.known.get(c, 3) for c in t]
                spans.append((t, len(ids), len(ids) + len(k)))
                ids += [1] + k[:-1]; pos += range(len(k)); tgt += k
            mask = np.full((len(ids), len(ids) + 1), -np.inf, np.float32)
            for _, a, b in spans:
                for u in range(a, b): mask[u, a + 1:u + 2] = 0
            p = self.s.run(["logp"], {"ids": np.array(ids), "pos": np.array(pos), "tgt": np.array(tgt), "past_k": self.past, "past_v": self.past, "mask": mask})[0]
            for t, a, b in spans: out[t] = float(p[a:b].sum())
        return out
if __name__ == "__main__":
    import sys
    n = Neural(sys.argv[1], sys.argv[2]); rows=[l.rstrip('\n').split('\t') for l in open(sys.argv[3],encoding='utf-8')][:15]
    sc = n.score([r[5] for r in rows])
    for r in rows: print(r[4], round(sc[r[5]],4), r[5])
