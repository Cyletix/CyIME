"""照误读、口语读音打的整句评测题：从已有的题（build_set.py 的 cases.tsv、build_spoken_set.py 的 spoken-cases.tsv）改打法，字不变。

app/data/cyime_misread.tsv 里的词（东莞 dong wan、着急 zhuo ji、这个 zhei ge）在句子里出现时，这个词照误读打，别的字照原来的打；
一句只换一处。每个词每种读法最多 LIMIT 句（按文字的哈希挑，稳定），免得「这个」占掉一大半。只用来量，不进词库、训练文本或安装包。

    python3 -I build_misread_set.py MISREAD.tsv OUT.tsv CASES.tsv...

反过来的题（--right）：句子照规范读音打，字不变，里面有一段正好和哪个误读是同一串键（两层展厅 的 zhan ting，暂停 也被读成这样）。
读对的该在前，看误读的词有没有抢走首选。--digits：按九键的数字撞（音节数一样、每个音节的数字一样），不加按拼音撞。

    python3 -I build_misread_set.py --right [--digits] MISREAD.tsv OUT.tsv CASES.tsv...

输出 id half group text pinyin，group 是那个词（--right 时是会来抢的那个误读词）。
"""
import collections
import hashlib
import sys

LIMIT = 12
DIGIT = str.maketrans("abcdefghijklmnopqrstuvwxyz", "22233344455566677778889999")


def right(table, out, sources, digits):
    """The sentences typed right that hold the keys of a misreading where they have other words."""
    keys = (lambda code: tuple(s.translate(DIGIT) for s in code)) if digits else tuple
    misread = collections.defaultdict(set)
    for line in open(table, encoding="utf-8"):
        if not line.startswith("#"):
            text, code, _ = line.rstrip("\n").split("\t")
            misread[keys(code.split())].add(text)
    longest = max(map(len, misread))
    found, seen = collections.defaultdict(list), set()
    for source in sources:
        for line in open(source, encoding="utf-8").read().split("\n")[1:]:
            r = line.split("\t")
            if len(r) < 5 or r[3] in seen or len(r[3]) < 4:
                continue
            seen.add(r[3])
            typed = keys(r[4].split("'"))
            if len(typed) != len(r[3]):
                continue
            for n in range(1, longest + 1):
                for at in range(len(typed) - n + 1):
                    words = misread.get(typed[at:at + n], ())
                    if words and r[3][at:at + n] not in words:
                        found["/".join(sorted(words)), typed[at:at + n]].append((r[1], r[3], r[4]))
    count, taken = 0, set()
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\n")
        for (word, _), rows in sorted(found.items()):
            rows = sorted(set(rows) - taken, key=lambda row: hashlib.sha256(("misread" + row[1]).encode()).digest())[:LIMIT]
            taken.update(rows)
            for half, text, pinyin in rows:
                count += 1
                f.write(f"r{count:05}\t{half}\t{word}\t{text}\t{pinyin}\n")
    print(count, "cases,", len(found), "readings")


def main():
    options = {a for a in sys.argv[1:] if a.startswith("--")}
    table, out, *sources = [a for a in sys.argv[1:] if not a.startswith("--")]
    if options - {"--right", "--digits"}:
        raise SystemExit(__doc__)
    if "--right" in options:
        return right(table, out, sources, "--digits" in options)
    words = collections.defaultdict(list)
    for line in open(table, encoding="utf-8"):
        if not line.startswith("#"):
            text, code, _ = line.rstrip("\n").split("\t")
            words[text].append(code.split())
    longest = max(map(len, words))
    found, seen = collections.defaultdict(list), set()
    for source in sources:
        for line in open(source, encoding="utf-8").read().split("\n")[1:]:
            r = line.split("\t")
            if len(r) < 5 or r[3] in seen or len(r[3]) < 4:
                continue
            seen.add(r[3])
            text, syllables = r[3], r[4].split("'")
            at = 0
            while at < len(text):
                n = next((n for n in range(min(longest, len(text) - at), 1, -1) if text[at:at + n] in words), 0)
                for code in words.get(text[at:at + n], []) if n else []:
                    if code != syllables[at:at + n]:
                        found[text[at:at + n], " ".join(code)].append((r[1], text, syllables[:at] + code + syllables[at + n:]))
                at += n or 1
    count = 0
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\n")
        for (word, code), rows in sorted(found.items()):
            rows.sort(key=lambda row: hashlib.sha256(("misread" + row[1]).encode()).digest())
            for half, text, syllables in rows[:LIMIT]:
                count += 1
                f.write(f"m{count:05}\t{half}\t{word}\t{text}\t{chr(39).join(syllables)}\n")
    print(count, "cases,", len(found), "readings")


if __name__ == "__main__":
    main()
