"""几份 count.py 的输出加起来：merge.py 输出.tsv.xz 输入..."""
import collections
import lzma
import sys

total, head = collections.defaultdict(lambda: [0] * 4), [0, 0, 0]
for name in sys.argv[2:]:
    for line in lzma.open(name, "rt", encoding="utf-8"):
        if line.startswith("#"):
            head = [a + int(b) for a, b in zip(head, line.split()[1:])]
            continue
        word, *counts = line.rstrip("\n").split("\t")
        total[word] = [a + int(b) for a, b in zip(total[word], counts)]
with lzma.open(sys.argv[1], "wt", encoding="utf-8", preset=9) as out:
    out.write("# %d %d %d\n" % tuple(head))
    for word, counts in sorted(total.items()):
        if sum(counts) >= 5:
            out.write("\t".join([word] + [str(c) for c in counts]) + "\n")
print("merged", head, len(total))
