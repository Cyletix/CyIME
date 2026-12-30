"""九键整句召回：正确的句子没进停顿时可挑的那批，丢在哪一步（搜得不够宽，还是词组模型本来就更喜欢错的）。

    python3 -I life_recall.py KEYS.tsv BASE_OUT[,..] BASE_POOL[,..] WIDE_OUT[,..] WIDE_POOL[,..] MODEL.lm [--schema t9_pinyin] [--list 40]

BASE 是照安装包的设置跑的，WIDE 是同一个引擎把 sentence_beam、dictionary_beam、source_budget、pool_budget、
sentence_max_candidates、search_* 都放宽几倍再跑的（public_eval/run.sh，POOL=1）。KEYS 是 keys.py 的输出。

分三类：
- 进了：照安装包的设置，正确答案就在可挑的里面
- 放宽才进：搜得不够宽。记下放宽后它按词组模型排第几
- 没有整理：停一下没有拼整句来挑（词组模型的首选领先太多），分首选对不对
- 放宽也没有：再用词组模型（MODEL.lm，和引擎同一份）给正确的句子和放宽后词组模型的第一句各打一次分（ngram_query.py，按词组模型
  自己的切词），正确的句子分更低的是「模型更喜欢错的」，更高的是「搜不到」（词典里没有那样的切法、读音或每段的候选被截掉）
只读，不改引擎。数字只是分类，改不改看引擎跑出来的首选。
"""
import argparse
import sys
from collections import Counter, defaultdict
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "ngram"))
sys.path.insert(0, str(HERE))
from ngram_query import Model  # noqa: E402

MAX_WORD = 6


def load_pools(paths):
    pools = {}
    for path in paths.split(","):
        for line in open(path, encoding="utf-8", errors="replace"):
            f = line.rstrip("\n").split("\t")
            if len(f) != 7:
                continue
            if f[1] == "0":  # the same keys refined again: the last time counts
                pools[f[0]] = []
            pools.setdefault(f[0], []).append((float(f[2]), f[5], f[6].split(" ")))
    return pools


def load_out(paths, schema):
    rows = {}
    for path in paths.split(","):
        for line in open(path, encoding="utf-8"):
            f = line.rstrip("\n").split("\t")
            if len(f) >= 9 and f[0] == schema:
                rows[f[1]] = (f[2], int(f[4]), f[5])
    return rows


def lm_score(model, words):
    ids = [model.id(w) for w in words]
    total = model.ml(ids[0]) if ids[0] is not None else model.unseen_ml
    for k in range(1, len(words)):
        total += model.logp(ids[k - 1], ids[k]) if k == 1 else model.logp3(ids[k - 2], ids[k - 1], ids[k])
    return total


def best_words(model, text):
    """The word sequence of `text` the model itself likes best (trigram Viterbi over its own words, up to MAX_WORD long)."""
    n = len(text)
    # state: (end, last id, previous id) → (score, words); beam per end keeps it small
    states = {0: {(None, None): (0.0, [])}}
    for end in range(1, n + 1):
        here = {}
        for start in range(max(0, end - MAX_WORD), end):
            word = text[start:end]
            ident = model.id(word)
            if ident is None and end - start > 1:
                continue
            for (last, prev), (score, words) in states.get(start, {}).items():
                if not words:
                    step = model.ml(ident) if ident is not None else model.unseen_ml
                elif len(words) == 1:
                    step = model.logp(last, ident)
                else:
                    step = model.logp3(prev, last, ident)
                key = (ident, last)
                value = (score + step, words + [word])
                if key not in here or value[0] > here[key][0]:
                    here[key] = value
        states[end] = dict(sorted(here.items(), key=lambda kv: -kv[1][0])[:24])
    return max(states[n].values(), key=lambda v: v[0])


def diff_spans(want, got):
    """Runs of differing characters of two equally long strings: [('空腹', '空府'), ...]."""
    spans, k = [], 0
    while k < len(want):
        if want[k] == got[k]:
            k += 1
            continue
        j = k
        while j < len(want) and want[j] != got[j]:
            j += 1
        spans.append((want[k:j], got[k:j]))
        k = j
    return spans


def main():
    p = argparse.ArgumentParser()
    p.add_argument("keys")
    p.add_argument("base_out")
    p.add_argument("base_pool")
    p.add_argument("wide_out")
    p.add_argument("wide_pool")
    p.add_argument("model")
    p.add_argument("--schema", default="t9_pinyin")
    p.add_argument("--list", type=int, default=40)
    p.add_argument("--rerank", nargs=2, metavar=("ONNX", "VOCAB"), help="再用整句重排模型给正确的句子打分：它进来了挑不挑得中")
    p.add_argument("--weight", type=float, default=2.05, help="重排的份量（九键 t9/sentence_weight）")
    a = p.parse_args()
    text, group = {}, {}
    for line in open(a.keys, encoding="utf-8"):
        f = line.rstrip("\n").split("\t")
        if len(f) > 1 and f[0] != "id":
            text[f[0]] = f[1]
            group[f[0]] = f[4] if len(f) > 4 else ""
    base_out, wide_out = load_out(a.base_out, a.schema), load_out(a.wide_out, a.schema)
    base_pool, wide_pool = load_pools(a.base_pool), load_pools(a.wide_pool)
    model = Model(a.model)
    neural = None
    if a.rerank:
        from neural_score import Neural
        neural = Neural(*a.rerank)
    picked = Counter()
    kinds, by_group, ranks = Counter(), defaultdict(Counter), Counter()
    first_right = Counter()
    spans, examples = Counter(), defaultdict(list)
    for ident, (keys, rank, first) in sorted(base_out.items()):
        if ident not in wide_out:  # the wide run did not get to it
            continue
        want = text[ident]
        bp, wp = base_pool.get(keys, []), wide_pool.get(keys, [])
        wide_rank = wide_out.get(ident, (None, 0, ""))[1]
        first_right["改前"] += rank == 1
        first_right["放宽"] += wide_rank == 1
        if any(r[1] == want for r in bp):
            kind = "进了"
        elif any(r[1] == want for r in wp):
            kind = "放宽才进"
            place = next(j for j, r in enumerate(sorted(wp, key=lambda r: -r[0])) if r[1] == want)
            ranks[min(place // 8 * 8, 64)] += 1
        elif not bp:
            kind = "没有整理·首选对" if rank == 1 else "没有整理·首选错"
        elif not wp:
            kind = "放宽后没有整理"
        else:
            top = max(wp, key=lambda r: r[0])
            got = top[1]
            want_score, want_words = best_words(model, want)
            got_score = lm_score(model, top[2])
            kind = "放宽也没有·模型更喜欢错的" if want_score < got_score else "放宽也没有·搜不到"
            if len(got) == len(want):
                for w, g in diff_spans(want, got):
                    spans[(len(w), kind)] += 1
            note = ""
            if neural:
                # would the pause have chosen it, had it been there? word model (by MODEL.lm) + weight × sentence model,
                # against every sentence of the wide pool by the same measure
                values = neural.score([want] + [r[1] for r in wp])
                mine = want_score + a.weight * values[want]
                others = max(lm_score(model, r[2]) + a.weight * values[r[1]] for r in wp)
                won = mine > others
                picked[(kind, won)] += 1
                note = f"  重排 {values[want]:.1f} 对 {values[got]:.1f}，{'挑得中' if won else '挑不中'}"
            examples[kind].append((want, " ".join(want_words), want_score, got, " ".join(top[2]), got_score, note))
        kinds[kind] += 1
        by_group[group[ident]][kind] += 1
    n = sum(kinds.values())
    print(f"[{a.schema}] {n} 句；首选对 改前 {first_right['改前']}、放宽 {first_right['放宽']}")
    for kind in ("进了", "放宽才进", "放宽也没有·模型更喜欢错的", "放宽也没有·搜不到", "没有整理·首选对", "没有整理·首选错", "放宽后没有整理"):
        print(f"  {kind}: {kinds[kind]}（{100 * kinds[kind] / max(n, 1):.1f}%）")
    print("  放宽才进的，放宽后按词组模型排第几（每 8 名一档）：", dict(sorted(ranks.items())))
    print("  按话题（进了 / 放宽才进 / 模型更喜欢错的 / 搜不到）：")
    for g, c in sorted(by_group.items()):
        print(f"    {g}: {c['进了']} / {c['放宽才进']} / {c['放宽也没有·模型更喜欢错的']} / {c['放宽也没有·搜不到']}")
    if neural:
        print("  放宽也没有的，要是进来了（词组模型 + 份量 × 重排，和放宽后可挑的每一句比）：",
              {f"{k}·{'挑得中' if w else '挑不中'}": v for (k, w), v in sorted(picked.items())})
    print("  放宽也没有、和词组模型第一句同长时，差的几段有多长：", dict(sorted(spans.items())))
    for kind, rows in examples.items():
        print(f"  {kind} 的例子（正确 [模型切词 分] → 词组模型第一 [切词 分]）：")
        for want, ww, ws, got, gw, gs, note in rows[:a.list]:
            print(f"    {want}  [{ww} {ws:.1f}]  →  {got}  [{gw} {gs:.1f}]{note}")


if __name__ == "__main__":
    main()
