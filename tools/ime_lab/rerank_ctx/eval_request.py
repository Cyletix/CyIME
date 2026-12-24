"""The public_eval/ci.py request of one evaluation set, comparing the base rerank model with those trained in this run:

    python3 -I eval_request.py REQUEST.json SET OUT.json

SET: field (KdConv/CrossWOZ turns read after the same person's earlier words in the text box, the last 48 characters,
as the keyboard gives them), sent (the same after a message was sent: the last 64), comma (clauses after a comma of the
same sentence), plain (CrossWOZ clauses with no context: must not get worse), long (15-28 character sentences, no context).
"""
import json
import os
import sys
from pathlib import Path

SETS = {
    "field": ("dialog-cases.tsv", {"context.pick": "2", "context.last": "48"}),
    "sent": ("dialog-cases.tsv", {"context.previous": "true", "context.pick": "2", "context.last": "64"}),
    "comma": ("context-cases.tsv", {}),
    "plain": ("cases.tsv", {}),
    "long": ("long-cases.tsv", {}),
}

r = json.load(open(sys.argv[1], encoding="utf-8"))
cases, java = SETS[sys.argv[2]]
local = os.environ.get("CYIME_LOCAL_MODELS")  # in the eval job: only the variants whose training finished
runs = [{"tag": "base", "ref": "HEAD", "java": java, "files": {"t9_rerank.onnx": r["base"]}}]
runs += [{"tag": v["tag"], "ref": "HEAD", "java": java, "files": {"t9_rerank.onnx": f"t9_rerank-{v['tag']}.onnx"}}
         for v in r["variants"] if not local or (Path(local) / f"t9_rerank-{v['tag']}.onnx").exists()]
if r.get("share_one") and cases in ("dialog-cases.tsv", "context-cases.tsv"):
    # also read the clause after its context only (CYIME_CONTEXT_SHARE=1): a model that reads context well may not
    # need the reading without it mixed in (kAfterMark, kAfterMessage)
    runs += [{**x, "tag": x["tag"] + "-s1", "env": {"CYIME_CONTEXT_SHARE": "1"}} for x in runs[1:]]
out = {"half": "final", "every": r.get("every", 2), "shards": r.get("shards", 6), "list": 10, "cases": cases,
       "schemas": "t9_pinyin,pinyin_14jian,rime_ice,double_pinyin_flypy", "runs": runs}
json.dump(out, open(sys.argv[3], "w", encoding="utf-8"))
print(json.dumps(out))
