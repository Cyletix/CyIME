"""SenseVoice 听每一小段（60 毫秒）时最像的几个字：frames.py 录音目录 结果.bin。和 App 里的 SenseVoiceCtc.kt 同一个算法、同一份模型，
给「换个同音字，声音上差多少」用。一句一行：编号、帧数、去掉静音帧后每帧的 帧号、静音分、前 20 个 token 和分（ln P × −1000）。"""
import csv, struct, sys
from pathlib import Path

import kaldi_native_fbank as knf
import numpy as np
import onnxruntime as ort
import soundfile as sf

from hear import OURS, get

KEEP = 20  # 和 SenseVoiceCtc.kt 的 TOP_K 一样


def main(folder, out, part=0, parts=1):
    p = "sensevoice-multilingual-int8-2365baeacb50-"
    options = ort.SessionOptions(); options.intra_op_num_threads = 4
    s = ort.InferenceSession(get(OURS + p + "model.int8.onnx", "sv.onnx"), options)
    get(OURS + p + "tokens.txt", "sv.txt")
    meta = s.get_modelmeta().custom_metadata_map
    shift, scale = (np.array([float(v) for v in meta[k].split(",") if v.strip()], np.float32) for k in ("neg_mean", "inv_stddev"))
    lang, itn = np.array([int(meta["lang_zh"])], np.int32), np.array([int(meta["with_itn"])], np.int32)
    o = knf.FbankOptions(); o.frame_opts.dither = 0; o.frame_opts.window_type = "hamming"; o.frame_opts.samp_freq = 16000
    o.mel_opts.num_bins = 80; o.frame_opts.snip_edges = True
    with open(Path(folder) / "clips.tsv", encoding="utf-8") as f, open(out, "wb") as g:
        for _, file, _, _ in list(csv.reader(f, delimiter="\t", quoting=csv.QUOTE_NONE))[int(part)::int(parts)]:
            x, _ = sf.read(Path(folder) / file, dtype="float32")
            b = knf.OnlineFbank(o); b.accept_waveform(16000, (x * 32768).tolist()); b.input_finished()
            fb = np.stack([b.get_frame(i) for i in range(b.num_frames_ready)])
            n, t = (len(fb) + 5) // 6, len(fb)
            at = np.clip(6 * np.arange(n)[:, None] + np.arange(7)[None] - 3, 0, t - 1)
            z = (fb[at].reshape(n, 560) + shift) * scale
            y = s.run(None, {"x": z[None].astype(np.float32), "x_length": np.array([n], np.int32), "language": lang, "text_norm": itn})[0][0, 4:]
            y = y - np.logaddexp.reduce(y, axis=1, keepdims=True)
            rows = [i for i in range(len(y)) if y[i, 0] < -0.02]
            name = file[:-4].encode()
            g.write(struct.pack("<B", len(name)) + name + struct.pack("<HH", len(y), len(rows)))
            for i in rows:
                top = np.argsort(-y[i])[:KEEP]
                g.write(struct.pack("<HH", i, min(65535, round(-1000 * float(y[i, 0])))) + top.astype("<u2").tobytes()
                        + np.clip(np.round(-1000 * y[i, top]), 0, 65535).astype("<u2").tobytes())


if __name__ == "__main__":
    main(*sys.argv[1:5])
