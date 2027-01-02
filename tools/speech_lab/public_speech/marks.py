"""只用「X-ASR 流式」、没有第二遍的人：中间停顿时流要不要断开，标点出在哪（#1441）。

marks.py 录音目录 结果.tsv 第几份 共几份
几段录音接成一次语音输入，中间停 1.2～2 秒；切段照 SpeechSegmenter.kt（1 秒停顿切，满 12 秒碰上小停顿切，14 秒硬切）。
  断开  每段结束就收流，下一段重新开始（1.16.14）
  接着  停顿处流不断，也不补静音（停顿本身够长，字已经出来了；没出来的跟着下一段出）
  接着补 停顿处流不断，补 1 秒静音把字催出来
  接着60 同「接着」，满 60 秒才找小停顿切（1.16.14 是 12 秒），切了就断流
  补0.5 同「接着60」，停顿处补 0.5 秒静音；补后面的数字是秒
每行：组、第几次、办法、人工写的、认出来的（⏸ 是停顿切的地方，⏹ 是说到上限切的地方）、实际算了多少秒声音。
"""
import csv, hashlib, multiprocessing, os, sys
from pathlib import Path

import numpy as np
import sherpa_onnx as so
import soundfile as sf

from hear import archive, get, load

WAYS = os.environ.get("WAYS", "断开 接着 接着补 接着60").split()
RESET_AFTER = 60  # 秒：接着说超过这么久，下一个停顿处断一次


class Energy:
    """SpeechEnergyGate"""
    def __init__(self):
        self.recent, self.floor, self.contrast, self.frames, self.unvoiced = [], 1e-4, 0.0, 0, 0

    def quiet(self, rms, vad, speaking):
        self.recent = (self.recent + [rms])[-125:]
        self.frames += 1
        self.unvoiced = self.unvoiced + 1 if not vad and not speaking else 0
        if len(self.recent) >= 16 and self.frames % 8 == 0:
            s = sorted(self.recent)
            low, high = s[int((len(s) - 1) * .15)], s[int((len(s) - 1) * .85)]
            target = min(high * .24, low + (high - low) * .15) if high > max(low * 2.5, 4e-4) else 0
            self.contrast = self.contrast * .65 + target * .35
            if self.unvoiced >= 16:
                t = sorted(self.recent[-16:])
                if t[13] <= max(2e-4, t[2] * 1.5):
                    self.floor = self.floor * .75 + t[8] * .25
        return rms < min(.5, max(1e-4, self.floor * 1.6, self.contrast))


def regions(x, vad, most=12000):
    """SpeechSegmenter，minimumPause 1000、上限 most：[(起, 止, 怎么切的)]"""
    vad.reset()
    gate, out, pre, start, quiet_run = Energy(), [], 0, None, 0
    at = 0
    while at < len(x):
        pcm = x[at:at + 512]
        vad.accept_waveform(np.pad(pcm, (0, 512 - len(pcm))))
        active = vad.is_speech_detected()
        while not vad.empty():
            vad.pop()
        q = gate.quiet(float(np.sqrt(np.mean(pcm.astype(np.float64) ** 2))), active, start is not None)
        quiet = not active or not pcm.any() or q
        at += len(pcm)
        if start is None:
            pre = min(pre + 1, 32)
            if quiet:
                continue
            start, quiet_run, pre = max(out[-1][1] if out else 0, at - pre * 512), 0, 0
        else:
            quiet_run = quiet_run + 1 if quiet else 0
        n = at - start
        why = "⏸" if quiet_run * 32 >= 1000 or n >= most * 16 and quiet_run >= 8 else "⏹" if n >= (most + 2000) * 16 else ""
        if why:
            out.append((start, at, why)); start = None; pre = 0
    if start is not None:
        out.append((start, len(x), ""))
    return out


def decode(r, x, cuts, way):
    """认出来的字，切开的地方放记号。"""
    s, text, done, cost, since = r.create_stream(), "", 0, 0, 0

    def feed(a):
        nonlocal cost, since
        cost += len(a); since += len(a)
        for i in range(0, len(a), 1600):
            s.accept_waveform(16000, a[i:i + 1600])
            while r.is_ready(s):
                r.decode_stream(s)

    for a, b, why in cuts:
        feed(x[a:b])
        cut = way == "断开" or not why or why == "⏸" and since >= RESET_AFTER * 16000
        if cut or why == "⏸" and way.startswith(("接着补", "补")):
            feed(np.zeros(int(16000 * float(way[1:] if way[0] == "补" and not cut else 1)), np.float32))
        if cut:
            s.input_finished()
            while r.is_ready(s):
                r.decode_stream(s)
        now = str(r.get_result(s))
        text += now[done:] + why
        done = len(now)
        if cut:
            s, done, since = r.create_stream(), 0, 0
    return " ".join(text.split()), cost / 16000


def listen(folder, groups):
    r, _ = load("xstream")
    c = so.VadModelConfig()
    c.silero_vad.model = "silero_vad.onnx"
    c.silero_vad.threshold, c.silero_vad.min_silence_duration, c.silero_vad.min_speech_duration = .6, .064, .15
    c.silero_vad.max_speech_duration, c.sample_rate = 30, 16000
    vad = so.VoiceActivityDetector(c, buffer_size_in_seconds=120)
    said = []
    for name, rows in groups:
        rng = np.random.default_rng(int(hashlib.sha1(name.encode()).hexdigest()[:8], 16))
        x = []
        for i, row in enumerate(rows):
            y, _ = sf.read(Path(folder) / row[1], dtype="float32")
            if i:
                x.append(rng.normal(0, 3e-4, int(rng.uniform(1.2, 2.0) * 16000)).astype(np.float32))
            x.append(y)
        x = np.concatenate(x)
        for way in WAYS:
            t, cost = decode(r, x, regions(x, vad, 60000 if way == "接着60" or way[0] == "补" else 12000), way)
            said.append(f"{rows[0][0]}\t{name}\t{way}\t{'⏸'.join(row[2] for row in rows)}\t{t}\t{cost:.1f}\n")
    return said


def score(*files):
    """字错率（不算标点）；每句里的标点；接缝处（前后是两句话）写了什么标点。"""
    from collections import Counter, defaultdict
    from wrong import align, said as spoken
    stops, commas = set("。？！.?!"), set("，、；：,;:")
    count = defaultdict(Counter)
    rows = [l.rstrip("\n").split("\t") for f in files for l in open(f, encoding="utf-8")]
    full = Counter((r[1]) for r in rows)
    ways = len({r[2] for r in rows})
    def split(text):  # 字，和每个字后面的标点
        chars, after = [], {}
        for c in text:
            if c in stops or c in commas or c == "⏸" or c == "⏹":
                if chars: after[len(chars) - 1] = after.get(len(chars) - 1, "") + c
            else:
                one = spoken(c)[0]
                chars += one
        return chars, after
    for group, name, way, ref, hyp, cost in rows:
        if full[name] != ways:
            continue
        a, am = split(ref)
        b, bm = split(hyp)
        if not a:
            continue
        _, pairs = align(a, b)
        for who in (group, "全部"):
            c = count[who, way]
            c["字"] += len(a); c["秒"] += float(cost); c["次"] += 1
            c["错"] += sum(i is None or j is None or a[i] != b[j] for i, j in pairs)
            at = {i: j for i, j in pairs if i is not None and j is not None}
            for i, j in at.items():
                want, got = am.get(i, ""), bm.get(j, "")
                mark = "句末" if set(got) & stops else "逗号" if set(got) & commas else "没有"
                if "⏸" in want:
                    c["接缝" + mark] += 1
                    # 停顿处的空格加在 ⏸ 那里：字跟到后面去了，屏幕上就是「重大发 现」
                    c["字掉到停顿后"] += "⏸" not in got and any("⏸" in bm.get(k, "") for k in range(j - 4, j))
                else:
                    w = bool((set(want) & (stops | commas))); g = mark != "没有"
                    c["句中都有"] += w and g; c["句中多写"] += g and not w; c["句中漏写"] += w and not g
    for (who, way), c in sorted(count.items()):
        print(f"{who}\t{way}\t{c['次']} 次 {c['字']} 字\t字错率 {100 * c['错'] / c['字']:.2f}%\t接缝：句末 {c['接缝句末']} 逗号 {c['接缝逗号']} 没有 {c['接缝没有']}"
              f"\t句中标点：都有 {c['句中都有']} 多 {c['句中多写']} 漏 {c['句中漏写']}\t字掉到停顿后 {c['字掉到停顿后']}\t算了 {c['秒'] / 3600:.2f} 小时声音")


def main(folder, out, part=0, parts=1, together=4):
    rows = list(csv.reader(open(Path(folder) / "clips.tsv", encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE))
    groups = []
    for g in dict.fromkeys(r[0] for r in rows):
        mine = sorted((r for r in rows if r[0] == g), key=lambda r: r[1])
        if g == "wild":  # 同一类的接在一起
            mine.sort(key=lambda r: r[1].split("-")[0])
        groups += [(f"{g}{i}", mine[i:i + together]) for i in range(0, len(mine) - together + 1, together)]
    groups = groups[int(part)::int(parts)]
    load("xstream")
    get("https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/silero_vad.onnx", "silero_vad.onnx")
    n = int(os.environ.get("HEAR_PROCESSES", 4))
    with multiprocessing.get_context("spawn").Pool(n) as pool, open(out, "w", encoding="utf-8") as g:
        for said in pool.starmap(listen, [(folder, groups[k::n]) for k in range(n)]):
            g.writelines(said)


if __name__ == "__main__":
    score(*sys.argv[2:]) if sys.argv[1] == "score" else main(*sys.argv[1:5])
