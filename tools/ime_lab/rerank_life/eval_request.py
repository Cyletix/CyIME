"""The public_eval/ci.py request of one evaluation set, comparing the base rerank model with those trained in this run:

    python3 -I eval_request.py REQUEST.json SET OUT.json

SET (all typed without context, as the keyboard does for the first clause of a message):
  life      过日子说的话 1440 句（build_life_set.py）, the set this training is for; tune and final halves both, they are
            scored apart ("life" = final, the half nobody looked at; "lifetune" = the half looked at sentence by sentence)
  wechat    照微信说法写的 1128 句: chat must not get worse
  shop      网购、快递 795 句（SnowNLP 购物评论）
  plain     CrossWOZ 分句 final 半: the set most earlier work was tuned on
  spoken    影视对白（CPED）final 半: everyday speech written by others
  everyday  Tatoeba 例句 final 半
  formal    新闻、说明 final 半
"""
import json
import os
import sys
from pathlib import Path

SETS = {  # cases, half, every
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
local = os.environ.get("CYIME_LOCAL_MODELS")  # in the eval job: only the variants whose training finished
ngram = {"t9_ngram.lm": r["ngram"]} if r.get("ngram") else {}
runs = [{"tag": "base", "ref": "HEAD", "files": {**ngram, "t9_rerank.onnx": r["base"]}}]
runs += [{"tag": v["tag"], "ref": "HEAD", "files": {**ngram, "t9_rerank.onnx": f"t9_rerank-{v['tag']}.onnx"}}
         for v in r["variants"] if not local or (Path(local) / f"t9_rerank-{v['tag']}.onnx").exists()]
out = {"half": half, "every": every, "shards": r.get("shards", 3), "list": 12, "cases": cases,
       "schemas": r.get("schemas", "t9_pinyin,pinyin_14jian,rime_ice"), "runs": runs}
json.dump(out, open(sys.argv[3], "w", encoding="utf-8"))
print(json.dumps(out))
