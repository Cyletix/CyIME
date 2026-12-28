"""训练逐处融合的判定模型，和现在那份在同样的句子上比：

    fit.py 结果目录 现在的fusion-model.json [新文件 金标准样例.json]

结果目录里是 Speech Eval 日志取回的 <模型>.tsv 和 disputes.tsv。每句照录音名分成五份，拿别的四份训练、这一份量，
量的数都是没参与训练的。给了新文件名就用全部句子训练一份写出去。
"""
import hashlib, json, re, sys
from collections import Counter, defaultdict
from pathlib import Path

import numpy as np
from rapidfuzz.distance import Levenshtein
from sklearn.ensemble import HistGradientBoostingClassifier

import fusion as F
from wrong import said

TIE = 0.25  # 换不换错字一样多的（多半是 2000 和 两千），轻轻往「不换」推，免得白换


def reference(text):
    return ["".join(x) for x in said(re.sub(r"[（(][^（()）]*[A-Za-z][^（()）]*[)）]", "", text))]


def errors(refs, text):
    return min(Levenshtein.distance(r, "".join(h)) for r in refs for h in said(text))


def load(folder):
    """每一对：[(录音, 组, 字数, 前一个错几处, 后一个错几处, [(特征, 换了多错几处)])]。"""
    folder, texts, refs, group = Path(folder), {}, {}, {}
    for m in F.MODELS:
        heard = F.rows(folder / f"{F.FILE[m]}.tsv")
        times = Counter(r[1] for r in heard)
        for g, file, ref, t in heard:
            if times[file] > 1: continue  # 两段录音撞了名字，文字对不上
            texts.setdefault(file, {})[m] = F.raw(m, t); group[file] = file.split("-")[0]
            if file not in refs: refs[file] = reference(ref)
    dA = {}
    for pair, file, ds in F.rows(folder / "disputes.tsv"):
        dA[pair, file] = [None if d == "-" else float(d) for d in ds.split(" ")]
    seconds = {f: float(s) for f, s in F.rows(folder / "seconds.tsv")}
    alone = {(m, f): errors(refs[f], t) for f, ts in texts.items() for m, t in ts.items()}
    out = defaultdict(list)
    for m1, m2 in F.PAIRS:
        for file, t in texts.items():
            a, b = t[m1], t[m2]
            row = (file, group[file], len(refs[file][0]), alone[m1, file], alone[m2, file], [])
            ds = dA.get((f"{m1}>{m2}", file), [])
            if ds:
                f, s = F.units(a), F.units(b)
                rs = F.diff_regions(f[0], s[0])
                assert len(rs) == len(ds), (m1, m2, file)
                for r, d in zip(rs, ds):
                    row[5].append((F.region_features(a, b, f, s, r, d, seconds[file], len(rs), m1, m2),
                                   errors(refs[file], F.splice(a, b, f, s, [r])) - row[4]))
            out[m1, m2].append(row)
    return out


def fold(file):
    return int(hashlib.sha1(file.encode()).hexdigest()[:8], 16) % 5


def table(data):
    x, d, k, where = [], [], [], []
    for pair, rows in data.items():
        for i, row in enumerate(rows):
            for f, more in row[5]:
                x.append(f); d.append(more); k.append(fold(row[0])); where.append((pair, i))
    return np.array(x), np.array(d), np.array(k), where


def fit(x, d):
    weight = np.where(d == 0, TIE, np.abs(d))
    return HistGradientBoostingClassifier(max_iter=200, learning_rate=.06, max_leaf_nodes=16, min_samples_leaf=60, l2_regularization=2.0,
                                          random_state=0, early_stopping=False).fit(x, d < 0, sample_weight=weight)


def probability(model, x):
    """fusion-model.json 的算法（FusionModel.probability）。"""
    total = np.full(len(x), model["baseline"])
    for t in model["trees"]:
        f, th, l, r, v, leaf = (np.array(t[k]) for k in ("f", "t", "l", "r", "v", "leaf"))
        i = np.zeros(len(x), int)
        while True:
            go = np.flatnonzero(leaf[i] == 0)
            if not len(go): break
            j = i[go]
            i[go] = np.where(x[go, f[j]] <= th[j], l[j], r[j])
        total += v[i]
    return 1 / (1 + np.exp(-total))


def export(model, threshold):
    trees = []
    for (t,) in model._predictors:
        n = t.nodes
        trees.append({"f": n["feature_idx"].tolist(), "t": [round(float(v), 6) if not leaf else 0.0 for v, leaf in zip(n["num_threshold"], n["is_leaf"])],
                      "l": n["left"].tolist(), "r": n["right"].tolist(), "v": [round(float(v), 7) for v in n["value"]], "leaf": n["is_leaf"].tolist()})
    return {"version": 2, "kind": "gbdt-binary", "output": "P(这一处换回前一个结果更对)；> threshold 就换回", "threshold": threshold,
            "features": F.NAMES + ["f_" + m for m in F.MODELS] + ["s_" + m for m in F.MODELS], "models": F.MODELS,
            "baseline": float(model._baseline_prediction[0, 0]), "trees": trees}


def tell(data, where, d, p, threshold):
    """每一对融合以后的字错率：各处分开换，错字的变化直接相加。{对: (前一个, 后一个, 融合, 变好的句, 变坏的句)}"""
    change = defaultdict(int)
    for w, more, q in zip(where, d, p):
        if q > threshold: change[w] += more
    out = {}
    for pair, rows in data.items():
        n = sum(r[2] for r in rows); c = [change.get((pair, i), 0) for i in range(len(rows))]
        out[pair] = (*(round(100 * v / n, 2) for v in (sum(r[3] for r in rows), sum(r[4] for r in rows), sum(r[4] for r in rows) + sum(c))),
                     sum(v < 0 for v in c), sum(v > 0 for v in c))
    return out


def golden(folder, model, path):
    """给两端的测试：每一对取几句，写明每一处的特征、概率、换不换回和最后的文字。"""
    folder, cases = Path(folder), []
    texts, seconds = {}, {f: float(s) for f, s in F.rows(folder / "seconds.tsv")}
    for m in F.MODELS:
        heard = F.rows(folder / f"{F.FILE[m]}.tsv"); times = Counter(r[1] for r in heard)
        texts[m] = {file: F.raw(m, t) for _, file, _, t in heard if times[file] == 1}
    taken = defaultdict(int)
    for pair, file, ds in sorted(F.rows(folder / "disputes.tsv"), key=lambda r: hashlib.sha1((r[0] + r[1]).encode()).hexdigest()):
        m1, m2 = pair.split(">")
        if taken[pair] >= 22 or file not in texts[m2] or len(texts[m2][file]) > 60: continue
        taken[pair] += 1
        a, b = texts[m1][file], texts[m2][file]
        f, s = F.units(a), F.units(b); rs = F.diff_regions(f[0], s[0]); keep, regions = [], []
        for r, d in zip(rs, ds.split(" ")):
            d = None if d == "-" else float(d)
            x = F.region_features(a, b, f, s, r, d, seconds[file], len(rs), m1, m2)
            q = float(probability(model, np.array([x]))[0])
            regions.append({"r": list(r), "dA": d, "features": x, "p": round(q, 7), "back": q > model["threshold"]})
            if q > model["threshold"]: keep.append(r)
        cases.append({"first_model": m1, "second_model": m2, "dur": seconds[file], "first": a, "second": b, "regions": regions,
                      "out": F.splice(a, b, f, s, keep)})
    Path(path).write_text(json.dumps({"note": "金标准：同一 first/second/dA 下，各处 p 与是否换回、最终 out 必须一致（p 误差 < 1e-5）。regions 是 "
        "[f0,f1,s0,s1]，单位 = 每个字母或数字字符。由 tools/speech_lab/public_speech/fit.py 写出，文字是模型听公开录音的结果。",
        "threshold": model["threshold"], "cases": cases}, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")


def main():
    data = load(sys.argv[1]); now = json.load(open(sys.argv[2], encoding="utf-8"))
    x, d, k, where = table(data)
    print(len(x), "处分歧，换了更对", int((d < 0).sum()), "更错", int((d > 0).sum()))
    p = np.zeros(len(x))
    for f in range(5): p[k == f] = fit(x[k != f], d[k != f]).predict_proba(x[k == f])[:, 1]
    old = probability(now, x)
    best = min((sum(r[2] for r in tell(data, where, d, p, t).values()), t) for t in (.44, .46, .48, .5, .52, .54, .56, .58, .6))[1]
    print("门槛", best)
    a, b = tell(data, where, d, old, now["threshold"]), tell(data, where, d, p, best)
    for pair in data:
        print(f"{pair[0]}>{pair[1]}: 单独 {a[pair][0]} / {a[pair][1]}，融合 现在 {a[pair][2]}（{a[pair][3]} 好 {a[pair][4]} 坏）→ 重新训练 {b[pair][2]}（{b[pair][3]} / {b[pair][4]}）")
    print("POLICY", json.dumps({"models": {m: round(100 * sum(r[i] for r in rows) / sum(r[2] for r in rows), 2) for m, rows, i in
                     [(q[0], rows, 3) for q, rows in data.items()] + [(q[1], rows, 4) for q, rows in data.items()]},
                     "pairs": {f"{q[0]}>{q[1]}": (float(b[q][2]), float(b[q][1])) for q in data}}))
    for g in ("fleurs", "aishell", "cv", "ascend", "wild"):
        part = {q: [r if r[1].startswith(g) else (*r[:2], 0, 0, 0, r[5]) for r in rows] for q, rows in data.items() if q in (("xstream", "sensevoice"), ("sensevoice", "xasr"), ("paraformer", "sensevoice"))}
        keep = [i for i, w in enumerate(where) if w[0] in part and part[w[0]][w[1]][2]]
        if not keep: continue
        sub = [where[i] for i in keep]
        u, v = tell(part, sub, d[keep], old[keep], now["threshold"]), tell(part, sub, d[keep], p[keep], best)
        print(g, {f"{q[0]}>{q[1]}": (u[q][0], u[q][1], u[q][2], v[q][2]) for q in part})
    if len(sys.argv) > 3:
        made = export(fit(x, d), best)
        Path(sys.argv[3]).write_text(json.dumps(made, ensure_ascii=False, separators=(",", ":")), encoding="utf-8")
        golden(sys.argv[1], json.loads(Path(sys.argv[3]).read_text(encoding="utf-8")), sys.argv[4])
        print("写好", sys.argv[3], "和 sklearn 差", float(np.abs(probability(made, x[:3000]) - probability(json.loads(Path(sys.argv[3]).read_text()), x[:3000])).max()))


if __name__ == "__main__":
    main()
