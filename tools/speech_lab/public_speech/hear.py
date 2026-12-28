"""一个识别模型把 clips.py 备好的录音全听一遍：hear.py 模型 录音目录 结果.tsv。安装包里用的同一份模型文件（SpeechModelCatalog.kt）。"""
import csv, subprocess, sys, time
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
    get(UP + name + ".tar.bz2", "m.tar.bz2")
    subprocess.run(["tar", "xf", "m.tar.bz2"], check=True)
    return name + "/"


def load(model):
    if model == "xasr":  # 说完一整句再听
        d = archive("sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03")
        return so.OfflineRecognizer.from_transducer(encoder=d + "encoder-epoch-99-avg-1.int8.onnx", decoder=d + "decoder-epoch-99-avg-1.onnx",
            joiner=d + "joiner-epoch-99-avg-1.int8.onnx", tokens=d + "tokens.txt", num_threads=4), False
    if model == "xstream":  # 边说边出字
        d = archive("sherpa-onnx-x-asr-480ms-streaming-zipformer-transducer-zh-en-punct-int8-2026-06-05")
        return so.OnlineRecognizer.from_transducer(encoder=d + "encoder.int8.onnx", decoder=d + "decoder.onnx", joiner=d + "joiner.int8.onnx",
            tokens=d + "tokens.txt", num_threads=4, enable_endpoint_detection=False), True
    if model == "sense":
        p = "sensevoice-multilingual-int8-2365baeacb50-"
        return so.OfflineRecognizer.from_sense_voice(model=get(OURS + p + "model.int8.onnx", "sv.onnx"), tokens=get(OURS + p + "tokens.txt", "sv.txt"),
            language="zh", use_itn=True, num_threads=4), False
    if model == "para":
        p = "paraformer-zh-en-int8-8e40c43232a1-"
        return so.OnlineRecognizer.from_paraformer(encoder=get(OURS + p + "encoder.int8.onnx", "pe.onnx"), decoder=get(OURS + p + "decoder.int8.onnx", "pd.onnx"),
            tokens=get(OURS + p + "tokens.txt", "p.txt"), num_threads=4, enable_endpoint_detection=False), True
    raise SystemExit("不认识 " + model)


def main(model, folder, out):
    r, streams = load(model)
    began, heard = time.time(), 0.0
    with open(Path(folder) / "clips.tsv", encoding="utf-8") as f, open(out, "w", encoding="utf-8") as g:
        for group, file, text, seconds in csv.reader(f, delimiter="\t", quoting=csv.QUOTE_NONE):
            x, _ = sf.read(Path(folder) / file, dtype="float32")
            s = r.create_stream()
            if streams:
                for i in range(0, len(x), 1600):
                    s.accept_waveform(16000, x[i:i + 1600])
                    while r.is_ready(s):
                        r.decode_stream(s)
                s.accept_waveform(16000, np.zeros(12800, np.float32))
                s.input_finished()
                while r.is_ready(s):
                    r.decode_stream(s)
                said = r.get_result(s)
            else:
                s.accept_waveform(16000, x)
                r.decode_stream(s)
                said = s.result.text
            heard += float(seconds)
            g.write(f"{group}\t{file}\t{text}\t{' '.join(str(said).split())}\n")
    print(model, "听了", round(heard), "秒录音，用", round(time.time() - began), "秒")


if __name__ == "__main__":
    main(*sys.argv[1:4])
