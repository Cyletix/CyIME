"""「两个识别结果逐处融合」的判定模型怎么训练、怎么导出（App 里是 EvidenceFusion.kt，电脑版同一份 fusion-model.json）。

对齐、拼接、声音分、特征和 Kotlin 那边逐项相同，EvidenceFusionTest 用这里导出的金标准样例核对。
"""
import csv, json, math, struct, unicodedata
from pathlib import Path

import numpy as np

MODELS = ["paraformer", "zipformer", "xstream", "sensevoice", "xasr", "qwen3"]
FILE = {"paraformer": "para", "zipformer": "zip", "xstream": "xstream", "sensevoice": "sense", "xasr": "xasr", "qwen3": "qwen3"}
NAMES = ["ins", "del", "sub", "fn", "sn", "latf", "lats", "dig", "fil", "dA", "dApc", "dAnone", "dur", "rate", "pos", "nregs"]
FILLERS = "嗯啊呃哦呀吧呢嘛哈唉诶额"
MARKS = "，。？！、；：,.?!;: "


def units(text):
    """每个字母或数字字符一个单位：(写法, 起, 止)。"""
    keys, at = [], []
    for i, c in enumerate(text):
        k = unicodedata.normalize("NFKC", c).lower()
        if k and unicodedata.category(k[0])[0] in "LN":
            keys.append(k); at.append((i, i + 1))
    return keys, at


def diff_regions(a, b):
    n, m = len(a), len(b)
    d = np.zeros((n + 1, m + 1), int).tolist()
    for i in range(n + 1): d[i][0] = i
    for j in range(m + 1): d[0][j] = j
    for i in range(1, n + 1):
        x, y, z = d[i - 1], d[i], a[i - 1]
        for j in range(1, m + 1):
            y[j] = min(x[j] + 1, y[j - 1] + 1, x[j - 1] + (z != b[j - 1]))
    ops, i, j = [], n, m
    while i or j:
        if i and j and d[i][j] == d[i - 1][j - 1] + (a[i - 1] != b[j - 1]):
            ops.append("=" if a[i - 1] == b[j - 1] else "S"); i -= 1; j -= 1
        elif i and d[i][j] == d[i - 1][j] + 1:
            ops.append("D"); i -= 1
        else:
            ops.append("I"); j -= 1
    out, ai, bi, start = [], 0, 0, None
    for op in reversed(ops):
        if op == "=":
            if start: out.append((start[0], ai, start[1], bi)); start = None
            ai += 1; bi += 1
            continue
        start = start or (ai, bi)
        ai += op in "SD"; bi += op in "SI"
    if start: out.append((start[0], ai, start[1], bi))
    return out


def alpha(c):
    return "a" <= c <= "z" or "A" <= c <= "Z"


def splice(first, second, f, s, keep):
    """second 里把 keep 这几处换回 first 的写法。"""
    out, pos = "", 0
    for f0, f1, s0, s1 in sorted(keep, key=lambda r: r[2]):
        if s1 > s0:
            a0, a1 = s[1][s0][0], s[1][s1 - 1][1]
        else:
            a0 = a1 = s[1][s0][0] if s0 < len(s[0]) else len(second.rstrip(MARKS))
        piece = first[f[1][f0][0]:f[1][f1 - 1][1]] if f1 > f0 else ""
        out += second[pos:a0]
        if piece and out and alpha(out[-1]) and alpha(piece[0]): piece = " " + piece
        if piece and a1 < len(second) and alpha(second[a1]) and alpha(piece[-1]): piece += " "
        out += piece; pos = a1
    return out + second[pos:]


class Tokens:
    """SenseVoice 的词表：文字 → token（SenseVoiceCtc.encodeText）。"""

    def __init__(self, path):
        self.ids = {}
        for i, line in enumerate(open(path, encoding="utf-8").read().split("\n")):
            a, _, b = line.rpartition(" ")
            self.ids.setdefault(a if a and b.isdigit() else line, i)

    def one(self, c):
        x = self.ids.get(c)
        return x if x is not None else self.ids.get("\u2581" + c)

    def word(self, w):
        out, i = [], 0
        while i < len(w):
            for n in range(min(12, len(w) - i), 0, -1):
                p = w[i:i + n]
                x, y = self.ids.get("\u2581" + p), self.ids.get(p)
                hit = (x if x is not None else y) if i == 0 else (y if y is not None else x)
                if hit is not None: break
            if hit is None: return None
            out.append(hit); i += n
        return out

    def encode(self, text):
        out, i = [], 0
        while i < len(text):
            c = text[i]
            if c.isspace(): i += 1; continue
            if alpha(c):
                j = i
                while j < len(text) and (alpha(text[j]) or text[j] == "'"): j += 1
                w = self.word(text[i:j].lower())
                if w is None: return None
                out += w; i = j; continue
            x = self.one(c)
            if x is None: return None
            out.append(x); i += 1
        return out


def read_frames(path):
    """frames.py 记的：{录音: (帧数, [(帧号, 静音分, 前 20 个 token, 分)])}。"""
    d, at, out = Path(path).read_bytes(), 0, {}
    while at < len(d):
        n = d[at]; name = d[at + 1:at + 1 + n].decode(); at += 1 + n
        total, k = struct.unpack_from("<HH", d, at); at += 4
        rows = []
        for _ in range(k):
            i, b = struct.unpack_from("<HH", d, at)
            rows.append((i, -b / 1000, np.frombuffer(d, "<u2", 20, at + 4), np.frombuffer(d, "<u2", 20, at + 44) / -1000.0))
            at += 84
        out[name + ".wav"] = (total, rows)
    return out


def log_likelihood(frames, tokens):
    """CTC 前向：这串 token 在这段录音上的 ln P。没记下的帧当作肯定是静音。"""
    total, rows = frames
    if not tokens: return float(sum(b for _, b, _, _ in rows))
    if total < len(tokens): return -math.inf
    size = 2 * len(tokens) + 1
    ext = np.zeros(size, int); ext[1::2] = tokens
    skip = np.zeros(size, bool)
    skip[3::2] = ext[3::2] != ext[1:-2:2]
    a, last, low = None, -1, -1e9
    for i, blank, ids, logp in rows:
        e = np.full(size, logp[-1])
        for k in range(20): e[ext == ids[k]] = logp[k]
        e[0::2] = blank
        if i > last + 1:
            if a is None:
                a = np.full(size, low); a[0] = 0
            else:
                v = np.full(size, low); v[0::2] = a[0::2]; v[2::2] = np.logaddexp(v[2::2], a[1::2]); a = v
        last = i
        if a is None:
            a = np.full(size, low); a[0], a[1] = e[0], e[1]
            continue
        v = a.copy(); v[1:] = np.logaddexp(v[1:], a[:-1]); v[2:] = np.where(skip[2:], np.logaddexp(v[2:], a[:-2]), v[2:])
        a = v + e
    if a is None: return -math.inf
    if total > last + 1: a[-1] = np.logaddexp(a[-1], a[-2]); a[-2] = low
    return float(np.logaddexp(a[-1], a[-2]))


def region_features(first, second, f, s, r, d, seconds, count, m1, m2):
    fn, sn = r[1] - r[0], r[3] - r[2]
    fs, ss = "".join(f[0][r[0]:r[1]]), "".join(s[0][r[2]:r[3]])
    a, both = d or 0.0, fs + ss
    low = lambda t: any("a" <= c <= "z" for c in t)
    x = [fn == 0, sn == 0, fn > 0 and sn > 0, fn, sn, low(fs), low(ss), any("0" <= c <= "9" for c in both),
         bool(both) and all(c in FILLERS for c in both), a, a / max(fn, sn, 1), d is None, seconds, len(first) / max(seconds, .1),
         r[2] / max(1, len(second)), count]
    return [float(v) for v in x] + [float(m == m1) for m in MODELS] + [float(m == m2) for m in MODELS]


def disputes(first, second, frames, tokens, seconds, m1, m2):
    """每一处分歧：(位置, dA, 特征)。"""
    if not first.strip() or not second.strip(): return []
    f, s = units(first), units(second)
    rs = diff_regions(f[0], s[0])
    if not rs: return []
    def sound(text):
        t = tokens.encode(text)
        v = None if t is None else log_likelihood(frames, t)
        return v if v is not None and math.isfinite(v) else None
    base, out = sound(second), []
    for r in rs:
        v = None if base is None else sound(splice(first, second, f, s, [r]))
        d = None if v is None else math.floor((v - base) * 1000 + .5) / 1000
        out.append((r, d, region_features(first, second, f, s, r, d, seconds, len(rs), m1, m2)))
    return out


def rows(path):
    return list(csv.reader(open(path, encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE))


# 量哪几对：前 > 后。
PAIRS = [("paraformer", "sensevoice"), ("zipformer", "sensevoice"), ("xstream", "sensevoice"), ("qwen3", "sensevoice"),
         ("paraformer", "xasr"), ("zipformer", "xasr"), ("xstream", "xasr"), ("sensevoice", "xasr"), ("qwen3", "xasr"),
         ("paraformer", "qwen3"), ("zipformer", "qwen3"), ("xstream", "qwen3"), ("sensevoice", "qwen3"), ("xasr", "qwen3"),
         ("xasr", "sensevoice")]


def raw(model, text):
    """App 里 [EvidenceFusion.fuse] 收到的写法：流式 X-ASR 去掉中文标点后面的空格（SherpaSpeechEngine.streamingText）。"""
    import re
    return re.sub(r"(?<=[，。？！、；：])\s+", "", text) if model == "xstream" else text


def one(job):
    name, seconds, texts, frames = job
    out = []
    for m1, m2 in PAIRS:
        if m1 in texts and m2 in texts:
            ds = disputes(raw(m1, texts[m1]), raw(m2, texts[m2]), frames, one.tokens, seconds, m1, m2)
            if ds: out.append(f"{m1}>{m2}\t{name}\t" + " ".join("-" if d is None else f"{d:g}" for _, d, _ in ds) + "\n")
    return "".join(out)


def begin(vocabulary):
    one.tokens = Tokens(vocabulary)


def measure(folder, vocabulary, out):
    """每一对、每一句、每一处分歧的 dA。文字另在各模型的 tsv 里，别的特征都能从文字重算。"""
    import multiprocessing
    folder = Path(folder)
    texts = {}
    for m in MODELS:
        if (folder / f"{FILE[m]}.tsv").exists():
            for _, file, _, said in rows(folder / f"{FILE[m]}.tsv"): texts.setdefault(file, {})[m] = said
    frames = read_frames(folder / "frames.tsv")
    jobs = [(f, frames[f][0] * .06, t, frames[f]) for f, t in texts.items() if f in frames]
    with open(Path(out).with_name("seconds.tsv"), "w") as g:
        g.writelines(f"{j[0]}\t{j[1]:.2f}\n" for j in jobs)
    with multiprocessing.Pool(4, begin, (vocabulary,)) as pool, open(out, "w", encoding="utf-8") as g:
        for s in pool.imap(one, jobs, 32): g.write(s)


if __name__ == "__main__":
    import sys
    measure(*sys.argv[1:4])
