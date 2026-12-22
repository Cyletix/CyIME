# export a fine-tuned LM to the engine's ONNX signature, int8-quantized like the bundled file
import os,sys,torch,onnx
sys.path.insert(0,os.path.dirname(os.path.abspath(__file__)))
from model import *
from onnxruntime.quantization import quantize_dynamic, QuantType
pt,out=sys.argv[1:3]
lm=load_from_onnx(); lm.load_state_dict(torch.load(pt)); lm.eval()
class Wrap(torch.nn.Module):
    def __init__(s,lm): super().__init__(); s.lm=lm
    def forward(s,ids,pos,tgt,past_k,past_v,mask):
        x=(s.lm.emb(ids)+s.lm.pos(pos))[None]
        nk=[];nv=[]
        for i,b in enumerate(s.lm.blocks):
            B,T,C=x.shape; h=b.h
            q,k,v=b.qkv(b.ln1(x)).split(C,dim=-1)
            q=q.view(1,T,h,C//h).transpose(1,2); k=k.view(1,T,h,C//h).transpose(1,2); v=v.view(1,T,h,C//h).transpose(1,2)
            nk.append(k[0]); nv.append(v[0])
            kk=torch.cat([past_k[i][None],k],2); vv=torch.cat([past_v[i][None],v],2)
            a=(q@kk.transpose(-1,-2))/8.0+mask
            y=(a.softmax(-1)@vv).transpose(1,2).reshape(1,T,C)
            x=x+b.proj(y); x=x+b.ff(b.ln2(x))
        lp=torch.log_softmax(s.lm.head(s.lm.ln(x))[0],-1)
        logp=lp.gather(1,tgt[:,None])[:,0]
        return logp,torch.stack(nk),torch.stack(nv)
w=Wrap(lm).eval()
T=3; ids=torch.tensor([1,100,200]); pos=torch.arange(3); tgt=torch.tensor([100,200,300])
nL=len(lm.blocks); pk=torch.zeros(nL,lm.blocks[0].h,2,64); m=torch.zeros(3,5)
fp=out+'.fp32.onnx'
torch.onnx.export(w,(ids,pos,tgt,pk,pk,m),fp,input_names=['ids','pos','tgt','past_k','past_v','mask'],output_names=['logp','new_k','new_v'],
  dynamic_axes={'ids':{0:'t'},'pos':{0:'t'},'tgt':{0:'t'},'past_k':{2:'p'},'past_v':{2:'p'},'mask':{0:'t',1:'pt'},'logp':{0:'t'},'new_k':{2:'t'},'new_v':{2:'t'}},opset_version=17,dynamo=False)
quantize_dynamic(fp,out,weight_type=QuantType.QInt8)
print('ok',out)
