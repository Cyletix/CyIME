import os, torch, torch.nn as nn, torch.nn.functional as F, onnx, numpy as np
from onnx import numpy_helper
D=os.environ.get('RERANK_DIR','app/src/main/assets/rime_chinese/').rstrip('/')+'/'
class Block(nn.Module):
    def __init__(s,d=384,h=6,ff=1536):
        h=d//64; ff=4*d
        super().__init__(); s.h=h
        s.ln1=nn.LayerNorm(d); s.ln2=nn.LayerNorm(d)
        s.qkv=nn.Linear(d,3*d); s.proj=nn.Linear(d,d)
        s.ff=nn.Sequential(nn.Linear(d,ff),nn.GELU(),nn.Linear(ff,d))
    def forward(s,x,mask,pk=None,pv=None):
        B,T,C=x.shape; h=s.h
        q,k,v=s.qkv(s.ln1(x)).split(C,dim=-1)
        q=q.view(B,T,h,C//h).transpose(1,2); k=k.view(B,T,h,C//h).transpose(1,2); v=v.view(B,T,h,C//h).transpose(1,2)
        if pk is not None: k=torch.cat([pk,k],2); v=torch.cat([pv,v],2)
        a=(q@k.transpose(-1,-2))/8.0+mask
        y=(a.softmax(-1)@v).transpose(1,2).reshape(B,T,C)
        x=x+s.proj(y)
        return x+s.ff(s.ln2(x)), k, v
class LM(nn.Module):
    def __init__(s,V=8000,d=384,L=6,P=128):
        super().__init__()
        s.emb=nn.Embedding(V,d); s.pos=nn.Embedding(P,d)
        s.blocks=nn.ModuleList([Block(d) for _ in range(L)]); s.ln=nn.LayerNorm(d)
        s.head=nn.Linear(d,V,bias=False)
    def logits(s,ids,pos,mask):
        x=s.emb(ids)+s.pos(pos)
        for b in s.blocks: x,_,_=b(x,mask)
        return s.head(s.ln(x))
BASE=os.environ.get('BASE',D+'t9_rerank.onnx')
def load_from_onnx(path=None):
    path=path or BASE
    m=onnx.load(path); W={t.name:numpy_helper.to_array(t) for t in m.graph.initializer}
    def deq(n):
        q=W[n+'_quantized'].astype(np.float32); return (q-np.float32(W[n+'_zero_point']))*W[n+'_scale']
    d=W['lm.ln.weight'].shape[0]; L=len({k.split('.')[2] for k in W if k.startswith('lm.blocks.')})
    head=[k[:-len('_quantized')] for k in W if k.startswith('onnx::MatMul') and k.endswith('_quantized')][0]
    lm=LM(d=d,L=L); sd={}
    sd['emb.weight']=deq('lm.emb.weight'); sd['pos.weight']=deq('lm.pos.weight')
    for i in range(L):
        p=f'lm.blocks.{i}.'
        for ln in ['ln1','ln2']:
            sd[f'blocks.{i}.{ln}.weight']=W[p+ln+'.weight']; sd[f'blocks.{i}.{ln}.bias']=W[p+ln+'.bias']
        for nm,tn in [('qkv','qkv'),('proj','proj'),('ff.0','ff.0'),('ff.2','ff.2')]:
            sd[f'blocks.{i}.{nm}.weight']=deq(p+tn+'.weight').T; sd[f'blocks.{i}.{nm}.bias']=W[p+tn+'.bias']
    sd['ln.weight']=W['lm.ln.weight']; sd['ln.bias']=W['lm.ln.bias']
    sd['head.weight']=deq(head).T
    lm.load_state_dict({k:torch.tensor(np.ascontiguousarray(v)) for k,v in sd.items()})
    return lm
VOCAB=[l.rstrip('\n') for l in open(D+'t9_rerank.vocab',encoding='utf-8')]
IDX={w:i for i,w in enumerate(VOCAB)}
def enc(text): return [IDX['<s>']]+[IDX.get(c,IDX['<unk>']) for c in text]+[IDX['</s>']]
