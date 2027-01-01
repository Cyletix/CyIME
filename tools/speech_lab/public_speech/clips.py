"""公开中文录音：各取固定的一批，存成 16 kHz 单声道 wav 和一张表（组、编号、人工写的文字、秒数）。只拿来量，不进训练和安装包。

fleurs  Google FLEURS cmn_hans_cn test，朗读新闻、百科，CC-BY-4.0
aishell AISHELL-1 test，朗读短句（财经、家居、体育），Apache-2.0
cv      Common Voice 19 zh-CN test，网友各自用手机、电脑录的朗读，CC0-1.0
wild    SpeechIO 中文榜（TaurenMountain/Speechio-Formal，照原话写的那份文字）：27 类真实录音，直播、访谈、讲课、游戏解说、闲聊，CC-BY-4.0
ascend  ASCEND test，两个人随口聊天，只留全中文的句子，CC-BY-SA-4.0
yuefleurs Google FLEURS yue_hant_hk test，粤语朗读新闻、百科，CC-BY-4.0
yuecv   Common Voice 19 yue、zh-HK test，网友各自录的粤语，口语句子多，CC0-1.0
"""
import csv, hashlib, io, json, sys, tarfile, urllib.request
from pathlib import Path

import numpy as np
import pyarrow.parquet as pq
import soundfile as sf

HUB = "https://huggingface.co/datasets/"


def fetch(url, to):
    for _ in range(4):
        try:
            urllib.request.urlretrieve(HUB + url, to)
            return to
        except OSError as e:
            print("retry", url, e, file=sys.stderr)
    raise SystemExit("下不来 " + url)


def pick(name, share):
    """照编号的哈希取一部分，哪台机器都取同一批。"""
    return int(hashlib.sha1(name.encode()).hexdigest()[:8], 16) % 1000 < share


def sound(data):
    x, rate = sf.read(io.BytesIO(data), dtype="float32", always_2d=True)
    x = x.mean(axis=1)
    if rate != 16000:
        import soxr
        x = soxr.resample(x, rate, 16000)
    return x


def main(out, groups, more):
    """more：每样多取几倍（真实录音每类 130 句 × more）。"""
    out = Path(out); out.mkdir(parents=True, exist_ok=True)
    table = open(out / "clips.tsv", "w", encoding="utf-8")

    def keep(group, name, text, data, kind=""):
        x = data if isinstance(data, np.ndarray) else sound(data)
        seconds = len(x) / 16000
        if not 0.6 <= seconds <= 28 or not text.strip():
            return
        file = f"{group}{kind}-{hashlib.sha1(name.encode()).hexdigest()[:12]}.wav"
        sf.write(out / file, x, 16000, subtype="PCM_16")
        table.write(f"{group}\t{file}\t{' '.join(text.split())}\t{seconds:.2f}\n")

    if "fleurs" in groups:
        f = fetch("google/fleurs/resolve/main/parquet-data/cmn_hans_cn/test-00000-of-00001.parquet", "a.parquet")
        for i, r in enumerate(pq.read_table(f).to_pylist()):
            keep("fleurs", f"{i}-{r['path']}", r["raw_transcription"], r["audio"]["bytes"])
    if "aishell" in groups:
        for part in range(3):
            f = fetch(f"AudioLLMs/aishell_1_zh_test/resolve/main/data/test-0000{part}-of-00003.parquet", "a.parquet")
            t = pq.read_table(f)
            for i, r in enumerate(t.to_pylist()):
                name = f"{part}-{i}"
                if pick(name, 280):
                    sounds = r.get("context") or r.get("audio")
                    keep("aishell", name, r.get("answer") or r.get("text"), sounds["bytes"])
    if "cv" in groups:
        texts = {}
        with open(fetch("fsicoli/common_voice_19_0/resolve/main/transcript/zh-CN/test.tsv", "cv.tsv"), encoding="utf-8") as g:
            for r in csv.DictReader(g, delimiter="\t", quoting=csv.QUOTE_NONE):
                texts[r["path"].split("/")[-1]] = r["sentence"]
        with tarfile.open(fetch("fsicoli/common_voice_19_0/resolve/main/audio/zh-CN/test/zh-CN_test_0.tar", "cv.tar")) as g:
            for m in g:
                name = m.name.split("/")[-1]
                if m.isfile() and name in texts and pick(name, 200):
                    keep("cv", name, texts[name], g.extractfile(m).read())
    if "yuefleurs" in groups:
        shards = json.load(urllib.request.urlopen("https://huggingface.co/api/datasets/google/fleurs/tree/main/parquet-data/yue_hant_hk"))
        for path in sorted(x["path"] for x in shards if "/test-" in x["path"]):
            for i, r in enumerate(pq.read_table(fetch(f"google/fleurs/resolve/main/{path}", "a.parquet")).to_pylist()):
                keep("yuefleurs", f"{path[-20:]}-{i}-{r['path']}", r["raw_transcription"], r["audio"]["bytes"])
    if "yuecv" in groups:
        for lang in ("yue", "zh-HK"):
            texts = {}
            with open(fetch(f"fsicoli/common_voice_19_0/resolve/main/transcript/{lang}/test.tsv", "cv.tsv"), encoding="utf-8") as g:
                for r in csv.DictReader(g, delimiter="\t", quoting=csv.QUOTE_NONE):
                    texts[r["path"].split("/")[-1]] = r["sentence"]
            with tarfile.open(fetch(f"fsicoli/common_voice_19_0/resolve/main/audio/{lang}/test/{lang}_test_0.tar", "cv.tar")) as g:
                for m in g:
                    name = m.name.split("/")[-1]
                    if m.isfile() and name in texts and pick(name, 500):
                        keep("yuecv", name, texts[name], g.extractfile(m).read(), lang)
    if "wild" in groups:
        for part in range(27):
            f = fetch(f"TaurenMountain/Speechio-Formal/resolve/main/data/test-ZH{part:05d}.parquet", "a.parquet")
            t = pq.ParquetFile(f)
            share = max(1, 130 * 1000 * more // t.metadata.num_rows)
            for batch in t.iter_batches(200, columns=["idx", "audio", "original_text"]):
                for r in batch.to_pylist():
                    if pick(f"{part}-{r['idx']}", share):
                        keep("wild", f"{part}-{r['idx']}", r["original_text"], r["audio"]["bytes"], f"{part:02d}")
    if "ascend" in groups:
        for file in ["test-00000-of-00001"] + (["validation-00000-of-00001", "train-00000-of-00003"] if more > 1 else []):
            for r in pq.read_table(fetch(f"CAiRE/ASCEND/resolve/main/main/{file}.parquet", "a.parquet")).to_pylist():
                if r["language"] == "zh":
                    keep("ascend", f"{file[:4]}-{r['id']}", r["transcription"], r["audio"]["bytes"])
    table.close()


if __name__ == "__main__":
    main(sys.argv[1], sys.argv[2].split(","), int(sys.argv[3]))
