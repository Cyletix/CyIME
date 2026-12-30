"""The sentence rerank model (t9_rerank-*.onnx) in PyTorch, weights read from and written back into the ONNX file.
Only the initializers change on export, so the graph (and the engine's own reader, which checks it) stays the same."""
import numpy as np, onnx, torch, torch.nn as nn, torch.nn.functional as F
from onnx import numpy_helper as nh

def deq(inits, name):
    q = inits[name + '_quantized'].astype(np.float32); return (q - inits[name + '_zero_point'].astype(np.float32)) * inits[name + '_scale']

class GPT(nn.Module):
    def __init__(self, path):
        super().__init__()
        self.path = path
        m = onnx.load(path); I = {t.name: nh.to_array(t) for t in m.graph.initializer}
        self.head_name = next(k[:-len('_quantized')] for k in I if k.startswith('onnx::MatMul') and k.endswith('_quantized'))
        self.L = 1 + max(int(k.split('.')[2]) for k in I if k.startswith('lm.blocks.'))
        P = lambda a: nn.Parameter(torch.tensor(np.array(a, np.float32)))
        self.emb = P(deq(I, 'lm.emb.weight')); self.pos = P(deq(I, 'lm.pos.weight'))
        self.blocks = nn.ModuleList()
        for i in range(self.L):
            b = nn.Module(); p = f'lm.blocks.{i}.'
            for n in ('ln1', 'ln2'):
                setattr(b, n + 'w', P(I[p + n + '.weight'])); setattr(b, n + 'b', P(I[p + n + '.bias']))
            for n in ('qkv', 'proj', 'ff.0', 'ff.2'):
                k = n.replace('.', '')
                setattr(b, k + 'w', P(deq(I, p + n + '.weight'))); setattr(b, k + 'b', P(I[p + n + '.bias']))
            self.blocks.append(b)
        self.lnw = P(I['lm.ln.weight']); self.lnb = P(I['lm.ln.bias'])
        self.head = P(deq(I, self.head_name))
        self.D = self.emb.shape[1]; self.H = self.D // 64

    def forward(self, ids, pos, tgt, mask):
        """ids, pos, tgt: [T] long; mask: [T, T] bool (attend). Returns ln P(tgt) per node."""
        x = self.emb[ids] + self.pos[pos]
        T = x.shape[0]; bias = torch.zeros(T, T).masked_fill(~mask, float('-inf'))
        for b in self.blocks:
            h = F.layer_norm(x, (self.D,), b.ln1w, b.ln1b)
            q, k, v = (h @ b.qkvw + b.qkvb).split(self.D, -1)
            q, k, v = (t.view(T, self.H, 64).transpose(0, 1) for t in (q, k, v))
            a = torch.softmax(q @ k.transpose(1, 2) / 8.0 + bias, -1) @ v
            x = x + a.transpose(0, 1).reshape(T, self.D) @ b.projw + b.projb
            h = F.layer_norm(x, (self.D,), b.ln2w, b.ln2b)
            x = x + F.gelu(h @ b.ff0w + b.ff0b) @ b.ff2w + b.ff2b
        x = F.layer_norm(x, (self.D,), self.lnw, self.lnb)
        return torch.log_softmax(x @ self.head, -1).gather(1, tgt[:, None])[:, 0]

    def export(self, out):
        m = onnx.load(self.path); I = {t.name: t for t in m.graph.initializer}
        def put(name, arr):
            t = I[name]; t.CopyFrom(nh.from_array(np.asarray(arr, nh.to_array(t).dtype), name))
        def quant(name, w):
            w = w.detach().numpy(); zp = nh.to_array(I[name + '_zero_point'])
            if zp.dtype == np.uint8:  # embeddings: asymmetric uint8
                lo, hi = min(0.0, w.min()), max(0.0, w.max()); s = (hi - lo) / 255.0; z = int(round(-lo / s))
                put(name + '_scale', np.float32(s)); put(name + '_zero_point', np.uint8(z)); put(name + '_quantized', np.clip(np.round(w / s) + z, 0, 255))
            else:  # matrices: symmetric int8, one scale
                s = np.abs(w).max() / 127.0
                put(name + '_scale', np.float32(s)); put(name + '_quantized', np.clip(np.round(w / s), -127, 127))
        quant('lm.emb.weight', self.emb); quant('lm.pos.weight', self.pos); quant(self.head_name, self.head)
        for i, b in enumerate(self.blocks):
            p = f'lm.blocks.{i}.'
            for n in ('ln1', 'ln2'):
                put(p + n + '.weight', getattr(b, n + 'w').detach().numpy()); put(p + n + '.bias', getattr(b, n + 'b').detach().numpy())
            for n in ('qkv', 'proj', 'ff.0', 'ff.2'):
                k = n.replace('.', ''); quant(p + n + '.weight', getattr(b, k + 'w')); put(p + n + '.bias', getattr(b, k + 'b').detach().numpy())
        put('lm.ln.weight', self.lnw.detach().numpy()); put('lm.ln.bias', self.lnb.detach().numpy())
        onnx.save(m, out)

def vocab(path):
    return {l: i for i, l in enumerate(open(path, encoding='utf8', newline='\n').read().split('\n')[:8000])}

def tree(texts, V, context=''):
    """The engine's batch: every text after `context`, shared beginnings read once. Node u reads the previous token
    and is scored on its own; ways[i] lists text i's nodes (context nodes excluded)."""
    ids, pos, tgt, par, child, ways = [], [], [], [], {}, []
    for t in texts:
        n, p, w = -1, 1, []
        for d, c in enumerate(context + t):
            k = V.get(c, 3); u = child.get((n, k))
            if u is None:
                u = len(ids); child[(n, k)] = u; ids.append(p); pos.append(d); tgt.append(k); par.append(n)
            if d >= len(context): w.append(u)
            n, p = u, k
        ways.append(w)
    N = len(ids); mask = np.zeros((N, N), bool)
    for u in range(N):
        a = u
        while a >= 0: mask[u, a] = True; a = par[a]
    return torch.tensor(ids), torch.tensor(pos), torch.tensor(tgt), torch.tensor(mask), ways
