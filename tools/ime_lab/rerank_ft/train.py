# fine-tune the bundled sentence reranker LM on a text (split by time for evaluation), KL to the base model
import os,sys,json,re,random,math,time,torch,torch.nn.functional as F
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from model import *
torch.manual_seed(0); random.seed(0); torch.set_num_threads(int(sys.argv[5]) if len(sys.argv)>5 else 3)
out=sys.argv[1]; lr=float(sys.argv[2]); epochs=int(sys.argv[3]); kl=float(sys.argv[4])
HAN=re.compile(r'[\u4e00-\u9fff]+')
msgs=open(os.environ['MSGS'],encoding='utf-8').read().split('\n\n')
seqs=[]
for text in msgs:
    for mm in HAN.finditer(text):
        c=mm.group(0)
        if not 2<=len(c)<=20: continue
        ctx=text[:mm.start()].split('\n')[-1][-20:]
        seqs.append(enc(ctx+c))
n=len(seqs); val=seqs[int(n*.92):]; tr=seqs[:int(n*.92)]
print('train seqs',len(tr),'val',len(val),flush=True)
base=load_from_onnx().eval(); lm=load_from_onnx().train()
for p in base.parameters(): p.requires_grad=False
opt=torch.optim.AdamW(lm.parameters(),lr=lr,weight_decay=0.0)
def batch(S):
    T=max(len(s) for s in S)-1
    ids=torch.zeros(len(S),T,dtype=torch.long); tg=torch.full((len(S),T),-100,dtype=torch.long)
    for i,s in enumerate(S): ids[i,:len(s)-1]=torch.tensor(s[:-1]); tg[i,:len(s)-1]=torch.tensor(s[1:])
    return ids,tg,T
def loss_of(model,S,with_kl=False):
    ids,tg,T=batch(S); mask=torch.triu(torch.full((T,T),-1e9),1)
    lg=model.logits(ids,torch.arange(T)[None].expand(len(S),T),mask)
    ce=F.cross_entropy(lg.reshape(-1,lg.shape[-1]),tg.reshape(-1),ignore_index=-100)
    if not with_kl: return ce,None
    with torch.no_grad(): bl=base.logits(ids,torch.arange(T)[None].expand(len(S),T),mask)
    m=(tg!=-100).float()
    k=(F.softmax(bl,-1)*(F.log_softmax(bl,-1)-F.log_softmax(lg,-1))).sum(-1)
    return ce,(k*m).sum()/m.sum()
def evalv(model):
    model.eval(); tot=0;cnt=0
    with torch.no_grad():
        for i in range(0,len(val),64):
            S=val[i:i+64]; ce,_=loss_of(model,S); k=sum(len(s)-1 for s in S); tot+=ce.item()*k; cnt+=k
    model.train(); return tot/cnt
print('val base',round(evalv(base),4),flush=True)
B=32; steps=epochs*math.ceil(len(tr)/B); step=0; t0=time.time(); best=9
for ep in range(epochs):
    random.shuffle(tr)
    for i in range(0,len(tr),B):
        S=tr[i:i+B]; ce,k=loss_of(lm,S,kl>0); loss=ce+(kl*k if kl>0 else 0)
        cur=lr*min(1,(step+1)/50)*0.5*(1+math.cos(math.pi*step/steps))
        for g in opt.param_groups: g['lr']=cur
        opt.zero_grad(); loss.backward(); torch.nn.utils.clip_grad_norm_(lm.parameters(),1.0); opt.step(); step+=1
        if step%100==0: print(ep,step,round(ce.item(),3),round(k.item(),4) if k is not None else '',round(time.time()-t0),flush=True)
    v=evalv(lm); print('epoch',ep,'val',round(v,4),flush=True)
    torch.save(lm.state_dict(),f'{out}.ep{ep}.pt')
