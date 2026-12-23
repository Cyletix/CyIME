"""Is the teacher better than the engine on the training clauses themselves?  teacher_check.py KEYS OUTS POOLS TEACHER

The pools and keys of Rerank Pick (LCCC chat clauses typed on the engine), the big model's scores of llm_oracle.py score.
For each scheme: how often the engine's choice is the typed clause, and how often the teacher's (engine + 2.05 * old model
+ b * big model, b from 0 to 3) is, on all pools and on train.py's held-out tenth. No torch needed.
"""
import sys
from collections import defaultdict
from pathlib import Path

sys.modules["torch"] = type(sys)("torch")  # train.py imports it; nothing here uses it
sys.modules["model"] = type(sys)("model")
sys.modules["model"].GPT = sys.modules["model"].tree = sys.modules["model"].vocab = None
sys.path.insert(0, str(Path(__file__).resolve().parent))
import train  # noqa: E402

keys, outs, pools, teacher = sys.argv[1:5]
examples = train.load(keys, outs, pools)
big = train.load_teacher(teacher)
for b in (0.0, 0.5, 1.0, 1.5, 2.0, 3.0):
    taught = train.with_teacher(examples, big, {k: b for k in train.MARGIN}, 12)
    right = defaultdict(lambda: [0, 0, 0, 0])
    for e in taught:
        t = train.choice(e["eng"], [(x - y) / train.WEIGHT for x, y in zip(e["teacher"], e["eng"])], train.MARGIN[e["schema"]])
        o = train.choice(e["eng"], e["old"], train.MARGIN[e["schema"]])
        r = right[e["schema"]]
        r[0] += e["texts"][o] == e["gold"]
        r[1] += e["texts"][t] == e["gold"]
        if train.held_out(e):
            r[2] += e["texts"][o] == e["gold"]
            r[3] += e["texts"][t] == e["gold"]
    print(f"b={b}: " + "  ".join(f"{k} 全部 {v[0]}→{v[1]} 留出 {v[2]}→{v[3]}" for k, v in sorted(right.items())), flush=True)
