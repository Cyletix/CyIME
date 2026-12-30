"""The public_eval/ci.py request of one evaluation set: the base word model against the mixed ones built in this run.

    python3 -I eval_request.py REQUEST.json SET OUT.json

SET as in rerank_life/eval_request.py (life = 过日子说的话 final 半, the half nobody looked at).
"""
import json
import os
import sys
from pathlib import Path

SETS = {
    "life": ("life-cases.tsv", "final", 1),
    "lifetune": ("life-cases.tsv", "tune", 1),
    "wechat": ("wechat-cases.tsv", "all", 1),
    "shop": ("shop-cases.tsv", "all", 1),
    "plain": ("cases.tsv", "final", 8),
    "spoken": ("spoken-cases.tsv", "final", 4),
    "everyday": ("everyday-cases.tsv", "final", 8),
    "formal": ("formal-cases.tsv", "final", 2),
}

r = json.load(open(sys.argv[1], encoding="utf-8"))
cases, half, every = SETS[sys.argv[2]]
local = os.environ.get("CYIME_LOCAL_MODELS")  # in the eval job: only the mixes that were built
rerank = {"t9_rerank.onnx": r["rerank"]}
runs = [{"tag": "base", "ref": "HEAD", "files": {"t9_ngram.lm": r["base"], **rerank}}]
runs += [{"tag": m["tag"], "ref": "HEAD", "files": {"t9_ngram.lm": f"t9_ngram-{m['tag']}.lm", **rerank}}
         for m in r["mixes"] if not local or (Path(local) / f"t9_ngram-{m['tag']}.lm").exists()]
out = {"half": half, "every": every, "shards": r.get("shards", 3), "list": 12, "cases": cases,
       "schemas": r.get("schemas", "t9_pinyin,pinyin_14jian,rime_ice"), "runs": runs}
json.dump(out, open(sys.argv[3], "w", encoding="utf-8"))
print(json.dumps(out))
