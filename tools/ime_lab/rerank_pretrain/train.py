# train.py DATA.json START.pt|base OUT.pt MINUTES LR KL THREADS
# Continued pretraining of the sentence reranker LM for a fixed time. Loss = cross entropy + KL x KL(shipped model || new).
# The learning rate follows the elapsed share of MINUTES (warm-up, then cosine to 10%).
import json, math, os, random, sys, time, torch, torch.nn.functional as F
sys.path.insert(0, os.path.join(os.path.dirname(os.path.abspath(__file__)), '..', 'rerank_ft'))
from model import *
data, start, out, minutes, lr, kl, threads = sys.argv[1], sys.argv[2], sys.argv[3], float(sys.argv[4]), float(sys.argv[5]), float(sys.argv[6]), int(sys.argv[7])
torch.manual_seed(0); random.seed(0); torch.set_num_threads(threads)
d = json.load(open(data))
seqs = [enc(c + r) for _, c, r in d['train']]
val = [enc(c + r) for _, c, r in d['val']][:2000]
print('train', len(seqs), 'val', len(val), d.get('stats'), flush=True)
base = load_from_onnx().eval()
for p in base.parameters(): p.requires_grad = False
lm = load_from_onnx()
if start != 'base': lm.load_state_dict(torch.load(start))
lm.train()
opt = torch.optim.AdamW(lm.parameters(), lr=lr, weight_decay=0.01)
B = 48
order = sorted(range(len(seqs)), key=lambda i: (len(seqs[i]), random.random()))
batches = [order[i:i + B] for i in range(0, len(order), B)]; random.Random(5).shuffle(batches)
def batch(S):
    T = max(len(s) for s in S) - 1
    ids = torch.zeros(len(S), T, dtype=torch.long); tg = torch.full((len(S), T), -100, dtype=torch.long)
    for i, s in enumerate(S): ids[i, :len(s) - 1] = torch.tensor(s[:-1]); tg[i, :len(s) - 1] = torch.tensor(s[1:])
    return ids, tg, T
def loss_of(model, S, with_kl=False):
    ids, tg, T = batch(S); mask = torch.triu(torch.full((T, T), -1e9), 1)
    lg = model.logits(ids, torch.arange(T)[None].expand(len(S), T), mask)
    ce = F.cross_entropy(lg.reshape(-1, lg.shape[-1]), tg.reshape(-1), ignore_index=-100)
    if not with_kl: return ce, None
    with torch.no_grad(): bl = base.logits(ids, torch.arange(T)[None].expand(len(S), T), mask)
    m = (tg != -100).float()
    k = (F.softmax(bl, -1) * (F.log_softmax(bl, -1) - F.log_softmax(lg, -1))).sum(-1)
    return ce, (k * m).sum() / m.sum()
def evalv(model):
    model.eval(); tot = 0; cnt = 0
    with torch.no_grad():
        for i in range(0, len(val), 64):
            S = val[i:i + 64]; ce, _ = loss_of(model, S); k = sum(len(s) - 1 for s in S); tot += ce.item() * k; cnt += k
    model.train(); return tot / max(cnt, 1)
print('val start', round(evalv(lm), 4), 'val shipped', round(evalv(base), 4), flush=True)
t0 = time.time(); budget = minutes * 60; step = 0
while True:
    frac = (time.time() - t0) / budget
    if frac >= 1: break
    S = [seqs[i] for i in batches[step % len(batches)]]
    ce, k = loss_of(lm, S, kl > 0); loss = ce + (kl * k if kl > 0 else 0)
    cur = lr * min(1, (step + 1) / 300) * (0.1 + 0.9 * 0.5 * (1 + math.cos(math.pi * min(frac, 1))))
    for g in opt.param_groups: g['lr'] = cur
    opt.zero_grad(); loss.backward(); torch.nn.utils.clip_grad_norm_(lm.parameters(), 1.0); opt.step(); step += 1
    if step % 200 == 0: print(step, round(ce.item(), 3), round(k.item(), 4) if k is not None else '', round(time.time() - t0), flush=True)
    if step % 5000 == 0: torch.save(lm.state_dict(), out)
torch.save(lm.state_dict(), out)
print('DONE steps', step, 'epochs', round(step / len(batches), 2), 'val end', round(evalv(lm), 4), flush=True)
