# merge.py OUT.pt VAL1.json,VAL2.json,... W1.pt W2.pt ... : average the workers' weights; keep the average when its
# held-out loss is the lowest, otherwise the best single worker. Prints the losses.
import json, os, sys, torch
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'rerank_ft'))
from model import *
import torch.nn.functional as F
out, ws = sys.argv[1], sys.argv[3:]
val = []
for f in sys.argv[2].split(','):
    if os.path.exists(f): val += [enc(c + r) for _, c, r in json.load(open(f))['val'][:500]]
def loss(sd):
    lm = load_from_onnx(); lm.load_state_dict(sd); lm.eval(); tot = cnt = 0
    with torch.no_grad():
        for i in range(0, len(val), 64):
            S = val[i:i + 64]; T = max(len(s) for s in S) - 1
            ids = torch.zeros(len(S), T, dtype=torch.long); tg = torch.full((len(S), T), -100, dtype=torch.long)
            for j, s in enumerate(S): ids[j, :len(s) - 1] = torch.tensor(s[:-1]); tg[j, :len(s) - 1] = torch.tensor(s[1:])
            lg = lm.logits(ids, torch.arange(T)[None].expand(len(S), T), torch.triu(torch.full((T, T), -1e9), 1))
            k = int((tg != -100).sum()); tot += F.cross_entropy(lg.reshape(-1, lg.shape[-1]), tg.reshape(-1), ignore_index=-100).item() * k; cnt += k
    return tot / cnt
sds = [torch.load(w) for w in ws]
avg = {k: sum(sd[k].float() for sd in sds) / len(sds) for k in sds[0]}
res = [(loss(avg), 'average', avg)] + [(loss(sd), os.path.basename(w), sd) for w, sd in zip(ws, sds)]
res.append((loss(load_from_onnx().state_dict()), 'shipped', None))
for l, n, _ in sorted(res, key=lambda x: x[0]): print('VAL', n, round(l, 4), flush=True)
best = min((r for r in res if r[2] is not None), key=lambda x: x[0])
print('KEEP', best[1], round(best[0], 4)); torch.save(best[2], out)
