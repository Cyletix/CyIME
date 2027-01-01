"""X-ASR 带个人词表听一遍：words.py 名字 录音目录 结果.tsv 第几份 共几份。名字 = own20 / other20 / own35 / other35：
own 用这一段所属的人自己的词表（people.tsv、who.tsv，里面有这段念到的名字），other 用下一个人的（念不到，量会不会平白改错）；
后面两位是每字加几分 ×10（App 现在用户词 2.0）。解法照 SherpaSpeechEngine.createXasr：modified_beam_search + bpe。"""
import csv, multiprocessing, sys, time
from pathlib import Path

import numpy as np
import sentencepiece
import sherpa_onnx as so
import soundfile as sf

from hear import archive

HERE = Path(__file__).parent


def load():
    d = archive("sherpa-onnx-x-asr-zipformer-transducer-zh-en-punct-int8-2026-06-03")
    if not Path("bpe.vocab").exists():
        sp = sentencepiece.SentencePieceProcessor(model_file=d + "bpe.model")
        Path("bpe.vocab").write_text("".join(f"{sp.id_to_piece(i)}\t{sp.get_score(i)}\n" for i in range(sp.get_piece_size())), encoding="utf-8")
    return so.OfflineRecognizer.from_transducer(encoder=d + "encoder-epoch-99-avg-1.int8.onnx", decoder=d + "decoder-epoch-99-avg-1.onnx",
        joiner=d + "joiner-epoch-99-avg-1.int8.onnx", tokens=d + "tokens.txt", num_threads=1, decoding_method="modified_beam_search",
        modeling_unit="bpe", bpe_vocab="bpe.vocab", hotwords_score=1.5)


def lists():
    return {int(a): b.split() for a, b in (l.rstrip("\n").split("\t") for l in open(HERE / "people.tsv", encoding="utf-8"))}


def who():
    return {a: int(b) for a, b in (l.rstrip("\n").split("\t") for l in open(HERE / "who.tsv", encoding="utf-8"))}


def listen(name, folder, rows):
    own, score = name.startswith("own"), int(name[-2:]) / 10
    people, mine, r, said = lists(), who(), load(), []
    hot = {u: "\n".join(" ".join(w) + f" :{score}" for w in ws) for u, ws in people.items()}
    for group, file, text, _ in rows:
        x, _ = sf.read(Path(folder) / file, dtype="float32")
        u = mine[file] if own else (mine[file] + 1) % len(people)
        s = r.create_stream(hotwords=hot[u])
        s.accept_waveform(16000, x if len(x) >= 1440 else np.pad(x, (0, 1440 - len(x))))
        r.decode_stream(s)
        said.append(f"{group}\t{file}\t{text}\t{' '.join(s.result.text.split())}\n")
    return said


def main(name, folder, out, part, parts):
    mine = who()
    rows = [r for r in csv.reader(open(Path(folder) / "clips.tsv", encoding="utf-8"), delimiter="\t", quoting=csv.QUOTE_NONE) if r[1] in mine]
    rows = rows[int(part)::int(parts)]
    load()
    began = time.time()
    with multiprocessing.get_context("spawn").Pool(4) as pool:
        got = pool.starmap(listen, [(name, folder, rows[k::4]) for k in range(4)])
    with open(out, "w", encoding="utf-8") as g:
        for i in range(len(rows)):
            g.write(got[i % 4][i // 4])
    print(name, len(rows), "段", round(time.time() - began), "秒")


if __name__ == "__main__":
    main(*sys.argv[1:6])
