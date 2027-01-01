"""个人词表在听写里起多大作用：公开录音里念到的人名地名，名单里有、没有，最后写对多少。user_words.py 结果目录 词表.txt

结果目录里要有 frames.tsv（frames.py 记的，只留有名字的几千段也行）、sense.tsv、para.tsv、xstream.tsv、xasr.tsv（hear.py 听的）。
录音按编号分给 120 个「人」，每人的名单是自己那些录音里念到的名字（约 60 个），另混 1000 个平常打字学到的词，其中两成是写错的同音词。
解码和融合照 App 里的做法：CtcHotwordSearch.kt、SherpaSpeechEngine.withUserWords、EvidenceFusion.fuse。要装 jieba、pypinyin、rapidfuzz。
"""
import collections, csv, hashlib, json, math, multiprocessing, random, re, sys
from pathlib import Path

import jieba
import jieba.posseg
from pypinyin import lazy_pinyin
from rapidfuzz.distance import Levenshtein

import fusion, wrong

PEOPLE, LOW = 120, -1e300
APP = Path(__file__).resolve().parents[3] / "app/src/main"
COMMON = {x.strip() for x in open(APP / "resources/speech/voice-common-words.txt", encoding="utf-8") if x[0] != "#"}
JUDGE = json.load(open(APP / "assets/speech/fusion-model.json"))
GATE, MANUAL, LEARNED = 1.0, 2.0, 1.0  # VoiceWords：SV_ACOUSTIC_GATE、SV_MANUAL_LAMBDA、SV_USER_LAMBDA


def add(a, b):
    if a < b: a, b = b, a
    return a if b < -1e200 else a + math.log1p(math.exp(b - a))


class Node:
    def __init__(self, depth): self.depth, self.next, self.fail, self.score, self.acc, self.end = depth, {}, None, 0.0, 0.0, False


class Search:
    """CtcHotwordSearch.kt。"""

    def __init__(self, words):
        self.root = Node(0)
        for ids, bonus in words:
            n = self.root
            for t in ids:
                if t not in n.next:
                    c = n.next[t] = Node(n.depth + 1); c.score, c.acc = bonus, n.acc + bonus
                n = n.next[t]
            n.end = True
        line = collections.deque(self.root.next.values())
        for c in line: c.fail = self.root
        while line:
            n = line.popleft()
            for t, c in n.next.items():
                f = n.fail
                while f and t not in f.next: f = f.fail
                c.fail = f.next[t] if f else self.root
                line.append(c)

    def step(self, node, token):
        new = node.next.get(token)
        if new: gain = new.score
        else:
            f = node.fail
            while f and token not in f.next: f = f.fail
            new = f.next[token] if f else self.root
            gain = new.acc - (0.0 if node.end else node.acc)
        return gain, (self.root if new.end and not new.next else new)

    def best(self, rows, beam=8, prune=-12.0):
        beams, last = {(): [0.0, LOW, self.root, 0.0]}, -1
        for i, _, ids, logp in rows:
            if i > last + 1:
                for b in beams.values(): b[0], b[1] = add(b[0], b[1]), LOW
            last, grown = i, {}
            seen = [(int(c), float(p)) for c, p in zip(ids, logp) if p > prune]
            for prefix, b in beams.items():
                total, tail = add(b[0], b[1]), prefix[-1] if prefix else None
                def at(key, token=None):
                    if key not in grown:
                        gain, node = (0.0, b[2]) if token is None else self.step(b[2], token)
                        grown[key] = [LOW, LOW, node, b[3] + gain]
                    return grown[key]
                for c, p in seen:
                    if c == 0: e = at(prefix); e[0] = add(e[0], total + p); continue
                    if c == tail: e = at(prefix); e[1] = add(e[1], b[1] + p)
                    e = at(prefix + (c,), c); e[1] = add(e[1], (b[0] if c == tail else total) + p)
            beams = dict(sorted(grown.items(), key=lambda x: -(add(x[1][0], x[1][1]) + x[1][3]))[:beam])
        ids, b = max(beams.items(), key=lambda x: add(x[1][0], x[1][1]) + x[1][3] - (0.0 if x[1][2] is self.root or x[1][2].end else x[1][2].acc))
        return ids, add(b[0], b[1])


def probability(x):
    total = JUDGE["baseline"]
    for t in JUDGE["trees"]:
        i = 0
        while not t["leaf"][i]: i = t["l"][i] if x[t["f"][i]] <= t["t"][i] else t["r"][i]
        total += t["v"][i]
    return 1 / (1 + math.exp(-total))


def fuse(first, second, frames, tokens, m1, m2, words):
    """EvidenceFusion.fuse：只有一个结果写出用户词的那一处用它的，别处听判定模型的。"""
    found = fusion.disputes(first, second, frames, tokens, frames[0] * .06, m1, m2)
    if not found: return second if first.strip() and second.strip() else second or first
    f, s = fusion.units(first), fusion.units(second)
    def spans(keys):
        t = "".join(k if len(k) == 1 else "\0" for k in keys)
        return [(m.start(), m.start() + len(w)) for w in words for m in re.finditer(f"(?={w})", t)]
    def touches(at, a, b): return any(x < b and a < y if a < b else x < a < y for x, y in at)
    sf, ss, keep = spans(f[0]), spans(s[0]), []
    for r, _, x in found:
        a, b = touches(sf, r[0], r[1]), touches(ss, r[2], r[3])
        if (a if a != b else probability(x) > JUDGE["threshold"]): keep.append(r)
    return fusion.splice(first, second, f, s, keep) if keep else second


def plain_text(text): return re.sub(r"[（(][^）)]*[)）]", "", text)


def prepare(folder, vocabulary):
    g = globals()
    jieba.setLogLevel(60); jieba.initialize()
    g["tokens"] = fusion.Tokens(vocabulary)
    g["pieces"] = [a if a and b.isdigit() else x for x in open(vocabulary, encoding="utf-8").read().split("\n") for a, _, b in [x.rpartition(" ")]]
    g["frames"] = fusion.read_frames(Path(folder) / "frames.tsv")
    g["heard"] = {m: {r[1]: fusion.raw(m, r[3]) for r in fusion.rows(Path(folder) / f"{fusion.FILE[m]}.tsv")} for m in ("paraformer", "xstream", "xasr")}
    table = fusion.rows(Path(folder) / "sense.tsv")
    g["refs"] = {r[1]: plain_text(r[2]) for r in table}
    g["names"], g["lists"], rare = {}, collections.defaultdict(dict), collections.Counter()
    fine = lambda w: re.fullmatch("[\u4e00-\u9fff]{2,6}", w) and w not in COMMON
    learnable = lambda w: fine(w) and w[0] not in "我你他她它这那是有在就要用把被给和也都很太还又再才" and w[-1] not in "的了呢吗吧啊么着过它他她我你这那是有在把被给得地"
    for file, ref in refs.items():
        mine = list(dict.fromkeys(w for w, p in jieba.posseg.cut(ref) if p[:2] in ("nr", "ns", "nt", "nz") and fine(w)))
        if mine and file in frames:
            names[file] = mine
            lists[owner(file)].update(dict.fromkeys(mine))
        elif not mine:
            ws = list(jieba.cut(ref))
            rare.update(w for a, b in zip(ws, ws[1:] + [""]) for w in (a, a + b) if learnable(w))
    g["habits"] = [w for w, _ in sorted(rare.items(), key=lambda x: (-x[1], x[0]))]
    g["sounds"] = collections.defaultdict(list)
    for w, n in jieba.dt.FREQ.items():
        if n and re.fullmatch("[\u4e00-\u9fff]{2,4}", w): sounds[tuple(lazy_pinyin(w))].append(w)


def owner(file): return int(hashlib.sha1(("u" + file).encode()).hexdigest()[:8], 16) % PEOPLE


def person(u):
    r, out = random.Random(u), []
    typed = r.sample(habits[:3000], 400) + r.sample(habits[3000:], 400)
    for w in r.sample(habits[:3000], 200):
        same = [x for x in sounds[tuple(lazy_pinyin(w))] if x != w and x not in COMMON]
        if same: typed.append(r.choice(same))
    code = lambda w: [tokens.one(c) for c in w]
    known = lambda ws: [w for w in dict.fromkeys(ws) if None not in code(w)]
    mine, others = list(lists[u]), list(lists[(u + 1) % PEOPLE])
    nothing = Search([])
    for case, manual, learned in (("没有名单", [], []), ("手工加的", mine, typed), ("平常打过的", [], mine + typed), ("名单里的都没念到", others, typed)):
        manual = known(manual); learned = [w for w in known(learned) if w not in set(manual)]
        search = Search([(code(w), MANUAL) for w in manual] + [(code(w), LEARNED) for w in learned])
        for file in (f for f in names if owner(f) == u):
            rows = frames[file][1]
            show = lambda ids: "".join(pieces[i] for i in ids).replace("\u2581", " ").strip()
            (a, sa), (b, sb) = nothing.best(rows), search.best(rows)
            heard_text, sense = show(a), show(b)
            if a != b and sa - sb > GATE + sum(max(0, sense.count(w) - heard_text.count(w)) * len(w) * MANUAL for w in manual): sense = heard_text
            for m in heard:
                x = heard[m][file]
                text = fuse(sense, x, frames[file], tokens, "sensevoice", m, manual + learned) if m == "xasr" else fuse(x, sense, frames[file], tokens, m, "sensevoice", manual + learned)
                want = wrong.said(refs[file])
                out.append((m, case, min(Levenshtein.distance(p, q) for p in want for q in wrong.said(text)), len(want[0]),
                            sum(w in text.replace(" ", "") for w in names[file]), len(names[file])))
    return out


if __name__ == "__main__":
    with multiprocessing.Pool(initializer=prepare, initargs=sys.argv[1:3]) as pool:
        total = collections.defaultdict(lambda: [0, 0, 0, 0])
        for part in pool.imap_unordered(person, range(PEOPLE)):
            for m, case, *n in part: total[m, case] = [a + b for a, b in zip(total[m, case], n)]
    for (m, case), (e, n, hit, k) in sorted(total.items()):
        print(f"{'SenseVoice + X-ASR' if m == 'xasr' else m + ' + SenseVoice'}\t{case}\t名字写对 {hit / k:.1%}（{k}）\t字错率 {e / n:.2%}")
