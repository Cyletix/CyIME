"""「的、得、地」打头的一段：前面的字已经上屏，接着打（做｜得很好、慢慢｜地走过来、买到｜的手机）。一个词一个词打的人常这样。

从别的几套题里切：读 de 的字前面的都算已经打好，从它起最多打六个字、至少两个字。得、地 取自 PARTICLE.tsv（build_particle_set.py，
写着 得、地 的都对；字幕常把它们写成 的，所以字幕里的 的 不算数），的 取自 FORMAL.tsv（build_formal_set.py，编辑过的文字）。只用来量。
正式文体里「住所地、仲裁地」的 地 也读成了 de，不该算，看 地 的数时只看改前改后的差。

    python3 -I build_de_piece_set.py PARTICLE.tsv FORMAL.tsv OUT.tsv        # group 是那个字
"""
import hashlib
import sys

MOST = 6
OTHERS = 0.4  # 的 留多少（哈希挑）


def main():
    rows, seen = [], set()
    for path, wanted in ((sys.argv[1], "得地"), (sys.argv[2], "的")):
        for line in open(path, encoding="utf-8").read().split("\n")[1:]:
            f = line.split("\t")
            if len(f) < 5:
                continue
            text, reading = f[3], f[4].split("'")
            if len(reading) != len(text):
                continue
            for at in range(1, len(text) - 1):
                if text[at] not in wanted or reading[at] != "de":
                    continue
                key = (text[:at], text[at:at + MOST])
                digest = int(hashlib.sha256("|".join(key).encode()).hexdigest()[:8], 16) / 2**32
                if key in seen or (wanted == "的" and digest >= OTHERS):
                    continue
                seen.add(key)
                rows.append((f[1], text[at], key[1], "'".join(reading[at:at + MOST]), key[0]))
    with open(sys.argv[3], "w", encoding="utf-8", newline="\n") as out:
        out.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            out.write(f"de{n:05d}\t" + "\t".join(row) + "\n")
    print(len(rows), {c: sum(r[1] == c for r in rows) for c in "得地的"})


if __name__ == "__main__":
    main()
