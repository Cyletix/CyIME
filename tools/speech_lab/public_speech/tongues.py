"""听得出是粤语还是普通话吗：tongues.py 录音目录 结果.tsv [第几份 共几份]。和 App 同一份 SenseVoice，每句分别按普通话、按粤语、自动判断各解一遍，
记下每遍的字、每遍开头那一帧觉得是哪种语言（ln P × 1000：zh yue en ja ko nospeech）。另外只听开头 1、2、3 秒再判断一次，看话短时认不认得准。
一行：组、录音、人工文字、秒数、三遍的字、三遍的语言分、开头 1/2/3 秒的语言分（zh 提示、auto 提示）。"""
import csv, sys
from pathlib import Path

import kaldi_native_fbank as knf
import numpy as np
import onnxruntime as ort
import soundfile as sf

from hear import OURS, get

TAGS = ["zh", "yue", "en", "ja", "ko", "nospeech"]


def main(folder, out, part=0, parts=1):
    p = "sensevoice-multilingual-int8-2365baeacb50-"
    options = ort.SessionOptions(); options.intra_op_num_threads = 4
    s = ort.InferenceSession(get(OURS + p + "model.int8.onnx", "sv.onnx"), options)
    tokens = [line.rsplit(" ", 1)[0] for line in open(get(OURS + p + "tokens.txt", "sv.txt"), encoding="utf-8").read().splitlines()]
    tags = [tokens.index(f"<|{t}|>") for t in TAGS]
    meta = s.get_modelmeta().custom_metadata_map
    print({k: v for k, v in meta.items() if len(v) < 40})
    shift, scale = (np.array([float(v) for v in meta[k].split(",") if v.strip()], np.float32) for k in ("neg_mean", "inv_stddev"))
    lang = {k: np.array([int(meta["lang_" + k])], np.int32) for k in ("zh", "yue", "auto")}
    itn = np.array([int(meta["with_itn"])], np.int32)
    o = knf.FbankOptions(); o.frame_opts.dither = 0; o.frame_opts.window_type = "hamming"; o.frame_opts.samp_freq = 16000
    o.mel_opts.num_bins = 80; o.frame_opts.snip_edges = True

    def run(x, language):
        b = knf.OnlineFbank(o); b.accept_waveform(16000, (x * 32768).tolist()); b.input_finished()
        fb = np.stack([b.get_frame(i) for i in range(b.num_frames_ready)])
        n, t = (len(fb) + 5) // 6, len(fb)
        at = np.clip(6 * np.arange(n)[:, None] + np.arange(7)[None] - 3, 0, t - 1)
        z = (fb[at].reshape(n, 560) + shift) * scale
        y = s.run(None, {"x": z[None].astype(np.float32), "x_length": np.array([n], np.int32), "language": lang[language], "text_norm": itn})[0][0]
        y = y - np.logaddexp.reduce(y, axis=1, keepdims=True)
        ids = y[4:].argmax(axis=1)
        text = "".join(tokens[c] for i, c in enumerate(ids) if c and (i == 0 or c != ids[i - 1])).replace("▁", " ").strip()
        # 整句解得顺不顺：每帧最像的那个字的 ln P 平均。
        return text, ",".join(str(round(1000 * float(y[0, t]))) for t in tags) + f",{round(1000 * float(y[4:].max(axis=1).mean()))}"

    rows = list(csv.reader(open(Path(folder) / "clips.tsv", encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE))[int(part)::int(parts)]
    with open(out, "w", encoding="utf-8") as g:
        for group, file, text, seconds in rows:
            x, _ = sf.read(Path(folder) / file, dtype="float32")
            full = [run(x, k) for k in ("zh", "yue", "auto")]
            loud = np.flatnonzero(np.abs(x) > 0.05 * max(1e-4, np.abs(x).max()))
            y = x[max(0, loud[0] - 1600):] if len(loud) else x
            head = [run(y[:16000 * k], m)[1] if len(y) > 16000 * k else "" for k in (1, 2, 3) for m in ("zh", "auto")]
            g.write("\t".join([group, file, text, seconds, *(f[0] for f in full), *(f[1] for f in full), *head]) + "\n")


if __name__ == "__main__":
    main(*sys.argv[1:5])
