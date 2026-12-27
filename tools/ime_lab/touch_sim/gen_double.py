"""双拼的按键落点用例，26 键和乱序十七（17 键）都行；gen2.py 只会小鹤的 26 键。

    python3 -I gen_double.py KEYS.tsv CODES.tsv SCHEMA MODE OUT.tsv [SEED]

KEYS：public_eval/keys.py 写的；CODES：double_schemas/write.sh 写的编码表。MODE：clean 全打对（落点仍散开）| slip 手指落在哪算哪 |
wrong 一个键端端正正按成旁边的 | drop 漏一个 | extra 多一个（一半是同一个键按重）| swap 打反两个。
写出 MergedTouchProbe 的用例，和 OUT.tsv.near：交给引擎的键位表。App 默认关着「双拼邻键纠错」，交的时候前面带 "~;"。
键位照 KeyboardLayout 排：乱序十七三排 6/6/5，第三排右边是 1.4 格宽的删除键。带 ing 在分号上的句子跳过。
"""
import os
import random
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import sim  # noqa: E402

SPREAD = 0.2592


def board(schema):
    """每个键的框，和量落点用的键距、行距。"""
    if "lxsq17" in schema:
        rows, widths, left, height = ["hszbxm", "ldywjn", "cqgft"], [1000 / 6, 1000 / 6, 1000 / 6.4], [0, 0, 0], 150
    else:
        rows, widths, left, height = ["qwertyuiop", "asdfghjkl", "zxcvbnm"], [100] * 3, [0, 50, 150], 135
        if "microsoft" in schema:
            rows[1], left[1] = rows[1] + ";", 0
    return rows, widths, left, height


def main():
    keys, codes, schema, mode, out = sys.argv[1:6]
    seed = sys.argv[6] if len(sys.argv) > 6 else "7"
    rows, widths, left, height = board(schema)
    boxes = {c: (left[i] + j * widths[i], i * height, widths[i] * 0.94, height * 0.9)
             for i, row in enumerate(rows) for j, c in enumerate(row) if c != ";"}
    middle = {c: (x + w / 2, y + h / 2) for c, (x, y, w, h) in boxes.items()}
    sim.PX, sim.PY = widths[0], height
    near = sim.neighbors(boxes)
    for part in near.split(";"):
        sim._near[part[0]] = part[2:]
    open(out + ".near", "w").write(near)

    def hit(x, y):
        i = int(y // height)
        if not 0 <= i < 3 or x < left[i]:
            return None
        j = int((x - left[i]) // widths[i])
        return rows[i][j] if j < len(rows[i]) and rows[i][j] != ";" else None

    code = {}
    for line in open(codes, encoding="utf-8"):
        name, syllable, value = line.rstrip("\n").split("\t")
        if name == schema:
            code[syllable] = value
    with open(out, "w", encoding="utf-8") as f:
        for line in list(open(keys, encoding="utf-8"))[1:]:
            row = line.rstrip("\n").split("\t")
            meant = list("".join(code[s] for s in row[2].split("'")))
            if ";" in meant:
                continue
            rng, aimed = random.Random(row[0] + seed), meant[:]
            i = rng.randrange(1, len(meant))
            if mode == "wrong":
                aimed[i] = rng.choice(sorted(sim.near(aimed[i])))
            elif mode == "drop":
                del aimed[i]
            elif mode == "extra":
                aimed.insert(i, aimed[i - 1] if rng.random() < .5 else rng.choice(sorted(sim.near(aimed[i - 1]))))
            elif mode == "swap":
                i = rng.choice([j for j in range(1, len(meant)) if meant[j] != meant[j - 1]])
                aimed[i - 1], aimed[i] = aimed[i], aimed[i - 1]
            taps = []
            for c in aimed:
                while True:
                    x, y = rng.gauss(middle[c][0], SPREAD * sim.PX), rng.gauss(middle[c][1], SPREAD * sim.PY)
                    key = hit(x, y)
                    if key and (mode == "slip" or key == c):
                        break
                taps.append((x, y, key))
            f.write("\t".join([row[0], "".join(k for *_, k in taps), row[1],
                               ";".join(sim.touch_entry(x, y, k, middle, .26, 9.2) for x, y, k in taps), "".join(meant), ""]) + "\n")


if __name__ == "__main__":
    main()
