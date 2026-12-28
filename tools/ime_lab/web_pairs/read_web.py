"""FineWeb-2 中文部分（HuggingFaceFW/fineweb-2 的 cmn_Hani，ODC-By 1.0，Common Crawl 2013–2024，去过重）→ count_pairs 的输入。

    python3 read_web.py 第几份 一共几份 秒数 | count_pairs …

一行一篇：网站编号、制表符、正文。一个网站最多收 60 篇；色情、博彩这类垃圾网页不要。
只收像平时说话的（论坛、评论、个人网页、问答）：一百个字里至少有一个 你我您咱吗呢吧啊呀啦嘛哦。不挑的话排在前面的全是新闻套话。
"""
import collections
import re
import sys
import time
import urllib.parse
import zlib

PER_SITE = 60
SPOKEN = re.compile("[你我您咱吗呢吧啊呀啦嘛哦]")
JUNK = re.compile("成人|色情|无码|淫|口交|做爱|骚|鸡巴|肉棒|小穴|约炮|博彩|投注|赌场|百家乐|彩票|时时彩|老虎机|娱乐城|棋牌|代孕|办证|私服|壮阳|早泄")


def main():
    share, shares, deadline = int(sys.argv[1]), int(sys.argv[2]), time.time() + int(sys.argv[3])
    import pyarrow.parquet
    from huggingface_hub import HfFileSystem
    fs = HfFileSystem()
    files = sorted(fs.glob("datasets/HuggingFaceFW/fineweb-2/data/cmn_Hani/train/*.parquet"))
    sites, out, kept, junk, stiff = collections.Counter(), sys.stdout.buffer, 0, 0, 0
    mine = files[share::shares]
    for index, name in enumerate(mine):
        with fs.open(name, "rb", block_size=16 << 20) as stream:
            parquet = pyarrow.parquet.ParquetFile(stream)
            groups = range(index % 3, parquet.num_row_groups, max(1, parquet.num_row_groups // 160))
            for group in groups:
                if time.time() > deadline:
                    print("files", index, "of", len(mine), "kept", kept, "junk", junk, "stiff", stiff, file=sys.stderr)
                    return
                rows = parquet.read_row_group(group, columns=["text", "url"]).to_pydict()
                for text, url in zip(rows["text"], rows["url"]):
                    host = urllib.parse.urlsplit(url).netloc.split(":")[0].split(".")
                    if len(SPOKEN.findall(text[:20000])) * 100 < len(text[:20000]):
                        stiff += 1
                        continue
                    site = ".".join(host[-3:] if len(host) > 2 and host[-2] in ("com", "net", "org", "gov", "edu") else host[-2:])
                    sites[site] += 1
                    if sites[site] > PER_SITE:
                        continue
                    if len(JUNK.findall(text[:20000])) > 1:
                        junk += 1
                        continue
                    kept += 1
                    line = text[:20000].replace("\n", " ").replace("\t", " ").replace("\r", " ")
                    out.write(f"{zlib.crc32(site.encode()) & 0xFFFF:x}\t{line}\n".encode("utf-8", "replace"))
    print("files", len(mine), "all; kept", kept, "junk", junk, "stiff", stiff, file=sys.stderr)


if __name__ == "__main__":
    main()
