"""把以前那次记下的逐帧结果（frames.py）里 who.tsv 有的几千段挑出来：keep_frames.py frames.N.tsv 出.bin。在自己机器上反复试参数用。"""
import struct, sys
from pathlib import Path

mine = {l.split("\t")[0][:-4] for l in open(Path(__file__).parent / "who.tsv", encoding="utf-8")}
d, at, n = Path(sys.argv[1]).read_bytes(), 0, 0
with open(sys.argv[2], "wb") as g:
    while at < len(d):
        start, k = at, d[at]
        name = d[at + 1:at + 1 + k].decode(); at += 1 + k
        rows = struct.unpack_from("<HH", d, at)[1]; at += 4 + 84 * rows
        if name in mine:
            g.write(d[start:at]); n += 1
print(n, "段")
