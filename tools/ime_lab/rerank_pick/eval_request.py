"""The public_eval/ci.py request comparing the base rerank model with the one trained in this run: eval_request.py IN OUT"""
import json
import sys

r = json.load(open(sys.argv[1], encoding="utf-8"))
out = {"half": "final", "every": r.get("eval_every", 2), "shards": 4, "list": 15,
       "schemas": "t9_pinyin,pinyin_14jian,rime_ice,double_pinyin_flypy",
       "runs": [{"tag": "base", "ref": "HEAD", "files": {"t9_rerank.onnx": r["base"]}},
                {"tag": "pick", "ref": "HEAD", "files": {"t9_rerank.onnx": "t9_rerank-pick.onnx"}}]}
json.dump(out, open(sys.argv[2], "w", encoding="utf-8"))
print(json.dumps(out))
