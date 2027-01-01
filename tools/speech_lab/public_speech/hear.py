"""一个识别模型把 clips.py 备好的录音全听一遍：hear.py 模型 录音目录 结果.tsv。安装包里用的同一份模型文件（SpeechModelCatalog.kt）。"""
import csv, multiprocessing, os, subprocess, sys, time
from pathlib import Path

import numpy as np
import sherpa_onnx as so
import soundfile as sf

UP = "https://github.com/k2-fsa/sherpa-onnx/releases/download/asr-models/"
OURS = "https://github.com/Cyletix/CyIME/releases/download/models/"


def get(url, to):
    if not Path(to).exists():
        subprocess.run(["curl", "-fsSL", "--retry", "5", "-o", to, url], check=True)
    return to


def archive(name):
    if Path(name).exists():
        return name + "/"
    get(UP + name + ".tar.bz2", name + ".tar.bz2")
    subprocess.run(["tar", "xf", name + ".tar.bz2"], check=True)
    Path(name + ".tar.bz2").unlink()
    return name + "/"


def pick(folder, part=0, parts=1):
    """这台机器听的那一份；ONLY=组名开头，只听那几组（录音备好了只想补听一部分时）。"""
    rows = csv.reader(open(Path(folder) / "clips.tsv", encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE)
    return [r for r in rows if r[0].startswith(os.environ.get("ONLY", ""))][int(part)::int(parts)]


def load(model):
    if model == "xasr":  # 说完一整句再听
        d = archive("sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03")
        return so.OfflineRecognizer.from_transducer(encoder=d + "encoder-epoch-99-avg-1.int8.onnx", decoder=d + "decoder-epoch-99-avg-1.onnx",
            joiner=d + "joiner-epoch-99-avg-1.int8.onnx", tokens=d + "tokens.txt", num_threads=1), False
    if model == "xstream":  # 边说边出字
        d = archive("sherpa-onnx-x-asr-480ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05")
        return so.OnlineRecognizer.from_transducer(encoder=d + "encoder.int8.onnx", decoder=d + "decoder.onnx", joiner=d + "joiner.int8.onnx",
            tokens=d + "tokens.txt", num_threads=1, enable_endpoint_detection=False), True
    if model == "sense":
        p = "sensevoice-multilingual-int8-2365baeacb50-"
        return so.OfflineRecognizer.from_sense_voice(model=get(OURS + p + "model.int8.onnx", "sv.onnx"), tokens=get(OURS + p + "tokens.txt", "sv.txt"),
            language="zh", use_itn=True, num_threads=1), False
    if model == "para":
        p = "paraformer-zh-en-int8-8e40c43232a1-"
        return so.OnlineRecognizer.from_paraformer(encoder=get(OURS + p + "encoder.int8.onnx", "pe.onnx"), decoder=get(OURS + p + "decoder.int8.onnx", "pd.onnx"),
            tokens=get(OURS + p + "tokens.txt", "p.txt"), num_threads=1, enable_endpoint_detection=False), True
    if model == "zip":
        d = archive("sherpa-onnx-streaming-zipformer-zh-int8-2025-06-30")
        return so.OnlineRecognizer.from_transducer(encoder=d + "encoder.int8.onnx", decoder=d + "decoder.onnx", joiner=d + "joiner.int8.onnx",
            tokens=d + "tokens.txt", num_threads=1, enable_endpoint_detection=False), True
    if model == "qwen3":
        d = archive("sherpa-onnx-qwen3-asr-0.6B-int8-2026-03-25")
        return so.OfflineRecognizer.from_qwen3_asr(conv_frontend=d + "conv_frontend.onnx", encoder=d + "encoder.int8.onnx",
            decoder=d + "decoder.int8.onnx", tokenizer=d + "tokenizer", num_threads=2, max_new_tokens=512, max_total_len=768), False
    raise SystemExit("不认识 " + model)


def listen(model, folder, rows):
    r, streams = load(model)
    said = []
    for group, file, text, _ in rows:
        x, _ = sf.read(Path(folder) / file, dtype="float32")
        s = r.create_stream()
        if streams:
            for i in range(0, len(x), 1600):  # 一次送 0.1 秒，和说话时一样
                s.accept_waveform(16000, x[i:i + 1600])
                while r.is_ready(s):
                    r.decode_stream(s)
            s.accept_waveform(16000, np.zeros(12800, np.float32))
            s.input_finished()
            while r.is_ready(s):
                r.decode_stream(s)
            t = r.get_result(s)
        else:
            s.accept_waveform(16000, x)
            r.decode_stream(s)
            t = s.result.text
        said.append(f"{group}\t{file}\t{text}\t{' '.join(str(t).split())}\n")
    return said


def main(model, folder, out, part=0, parts=1):
    rows = pick(folder, part, parts)
    load(model)  # 先下好模型，四个进程再各开一份
    began = time.time()
    n = int(os.environ.get("HEAR_PROCESSES", 2 if model == "qwen3" else 4))  # 千问一份一个多 GB
    with multiprocessing.get_context("spawn").Pool(n) as pool:
        parts = pool.starmap(listen, [(model, folder, rows[k::n]) for k in range(n)])
    with open(out, "w", encoding="utf-8") as g:
        for i in range(len(rows)):
            g.write(parts[i % n][i // n])
    print(model, "听了", round(sum(float(r[3]) for r in rows)), "秒录音，用", round(time.time() - began), "秒")


if __name__ == "__main__":
    main(*sys.argv[1:6])
