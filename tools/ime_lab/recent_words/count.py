"""数词库里的两字词近几年在网页上写了多少次（只数次数，不留原文）。在公开仓库的免费机器上跑，见 .github/workflows/recent-words.yml。

起因：九键、14 键单打「携程、民宿、智齿、运维」，首选是「写成、民俗、支持、云为」。词库的词频和聊天语料多停在 2020 年以前。
语料：FineWeb-2 的 cmn_Hani 部分（HuggingFaceFW/fineweb-2，ODC-By 1.0，Common Crawl 2013–2024，去过重、滤过垃圾）。

    python3 count.py 仓库 第几份 一共几份 秒数 输出.tsv.xz

一行一个词：词、近年（2021 起）篇数、近年口语句里的次数、以前（2019 止）篇数、以前口语句里的次数。
- 篇数：一篇里出现多少次都算一次，免得一个网站一直写自己的名字
- 口语句：带 你我您咱 或 吗呢吧啊呀啦嘛哦 的句子，网页里最像平时打字的那些
- 一个网站最多收 200 篇
"""
import collections
import gzip
import lzma
import multiprocessing
import re
import sys
import time
import urllib.parse
from pathlib import Path

HAN = re.compile("[一-鿿]{2,4}")
SENTENCE = re.compile("[一-鿿，、]+")
SPOKEN = re.compile("[你我您咱吗呢吧啊呀啦嘛哦]")
PER_SITE = 200


def words(repo):
    """{词: 权重}：雾凇的词和构建时往上提的几张表里的两到四字词。"""
    found, data = {}, Path(repo) / "app/data"
    tables = [gzip.open(data / f"rime_ice_{name}_weights.tsv.gz", "rt", encoding="utf-8") for name in ("base", "ext")]
    tables += [open(data / f"cyime_{name}.tsv", encoding="utf-8") for name in
               ("restored_words", "domain_terms", "user_fixes", "spoken_phrases", "chat_floor", "new_words")]
    for table in tables:
        for line in table:
            fields = line.rstrip("\n").split("\t")
            if len(fields) >= 3 and HAN.fullmatch(fields[0]) and fields[2].isdigit():
                found[fields[0]] = max(found.get(fields[0], 0), int(fields[2]))
    return found


def prepare(repo):
    global WANTED, jieba
    import jieba
    jieba.setLogLevel(60)
    jieba.initialize()
    known = words(repo)
    # jieba 的词频停在十多年前（民宿 4 次）：两三个字的照雾凇的权重折算，只往上提。四个字的不加（一家民宿 会整个切成一个词）。
    both = [w for w in known if jieba.dt.FREQ.get(w) and known[w] > 100]
    ratio = sorted(jieba.dt.FREQ[w] / known[w] for w in both)[len(both) // 2]
    for word, weight in known.items():
        if len(word) < 4 and max(3, int(weight * ratio)) > (jieba.dt.FREQ.get(word) or 0):
            jieba.add_word(word, max(3, int(weight * ratio)))
    WANTED = {w for w in known if len(w) == 2}


def count(batch):
    """[(是不是近年, 正文)] → 次数表。"""
    out = [collections.Counter() for _ in range(4)]
    chars = [0, 0]
    for recent, text in batch:
        seen, talk = set(), collections.Counter()
        for match in SENTENCE.finditer(text):
            sentence = match.group()
            if len(sentence) < 4:
                continue
            pieces = [w for w in jieba.cut(sentence, HMM=False) if w in WANTED]
            seen.update(pieces)
            if SPOKEN.search(sentence):
                talk.update(pieces)
        base = 0 if recent else 2
        chars[0 if recent else 1] += len(text)
        out[base].update(seen)
        for word, n in talk.items():
            out[base + 1][word] += min(n, 3)
    return out, chars


def batches(share, shares, deadline):
    import pyarrow.parquet
    from huggingface_hub import HfFileSystem
    fs = HfFileSystem()
    files = sorted(fs.glob("datasets/HuggingFaceFW/fineweb-2/data/cmn_Hani/train/*.parquet"))
    print(len(files), "files", files[:2], flush=True)
    mine = files[share::shares]
    sites, batch = collections.Counter(), []
    for name in mine:
        with fs.open(name, "rb", block_size=16 << 20) as stream:
            parquet = pyarrow.parquet.ParquetFile(stream)
            for group in range(0, parquet.num_row_groups, max(1, parquet.num_row_groups // 40)):
                if time.time() > deadline:
                    return
                rows = parquet.read_row_group(group, columns=["text", "url", "date"]).to_pydict()
                for text, url, date in zip(rows["text"], rows["url"], rows["date"]):
                    year = int(str(date)[:4] or 0)
                    if year == 2020:
                        continue
                    site = ".".join(urllib.parse.urlsplit(url).netloc.split(".")[-2:])
                    sites[site] += 1
                    if sites[site] > PER_SITE:
                        continue
                    batch.append((year > 2020, text[:20000]))
                    if len(batch) == 200:
                        yield batch
                        batch = []
    if batch:
        yield batch


def main():
    repo, share, shares, seconds, output = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), int(sys.argv[4]), sys.argv[5]
    total, chars, documents = [collections.Counter() for _ in range(4)], [0, 0], 0
    with multiprocessing.Pool(multiprocessing.cpu_count(), prepare, (repo,)) as pool:
        for out, n in pool.imap_unordered(count, batches(share, shares, time.time() + seconds)):
            for a, b in zip(total, out):
                a.update(b)
            chars = [chars[0] + n[0], chars[1] + n[1]]
            documents += 200
            if documents % 20000 == 0:
                print(documents, chars, flush=True)
    print("documents", documents, "characters recent / before", chars, "words", [len(t) for t in total])
    with lzma.open(output, "wt", encoding="utf-8") as stream:
        stream.write(f"# {documents} {chars[0]} {chars[1]}\n")
        for word in sorted(set().union(*total)):
            stream.write("\t".join([word] + [str(t[word]) for t in total]) + "\n")


if __name__ == "__main__":
    main()
