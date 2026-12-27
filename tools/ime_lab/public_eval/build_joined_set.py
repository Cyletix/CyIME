"""Build the public evaluation set of two clauses typed in one go, the comma between them left out: 我到了你在哪, 吃饭了吗我刚下班.

Source: the subtitles of CPED (Apache-2.0, see build_spoken_set.py; measurement only). Two neighbouring runs of 3-9 Han
characters of one line are joined. Every pair is there three times, under ids that differ in the first letter: j the two
together, a the first alone, b the second after the first and a comma. a and b both right is what j could reach if the
engine knew where the comma was.

    python3 -I build_joined_set.py CPED_REPO DICT_DIR OUT_DIR

Writes OUT_DIR/joined-cases.tsv: id, half, group, text, pinyin, context; the group of j is the length of the first clause.
"""
import csv
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_set import HAN, contextual_reading, dictionary_reading, half, readings  # noqa: E402
from build_spoken_set import names  # noqa: E402

RUN = rf"[{HAN}]{{3,9}}"
PAIR = re.compile(rf"(?<![0-9A-Za-z{HAN}])({RUN})[ ，,。！!？?、；;…~]+(?=({RUN})(?![0-9A-Za-z{HAN}]))")


def main():
    repo, dict_dir, out_dir = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
    words, chars = readings(dict_dir / "cn_dicts" if (dict_dir / "cn_dicts").is_dir() else dict_dir)
    named = re.compile("|".join(sorted(map(re.escape, names(repo)), key=len, reverse=True)))
    seen, rows = set(), []
    for part in ("train", "valid", "test"):
        with open(repo / f"data/CPED/{part}_split.csv", encoding="utf-8-sig", newline="") as f:
            for r in csv.DictReader(f):
                for m in PAIR.finditer(r["Utterance"].strip()):
                    first, rest = m.groups()
                    if first + rest in seen or named.search(first + "|" + rest):
                        continue
                    seen.add(first + rest)
                    read = [dictionary_reading(x, words, chars) for x in (first, rest)]
                    if None in read or read != [contextual_reading(first), contextual_reading(rest)]:
                        continue
                    rows.append((half(first + rest), first, rest, "'".join(read[0]), "'".join(read[1])))
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "joined-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, (part, first, rest, one, two) in enumerate(rows):
            f.write(f"j{n:05d}\t{part}\t{len(first)}\t{first}{rest}\t{one}'{two}\t\n")
            f.write(f"a{n:05d}\t{part}\ta\t{first}\t{one}\t\n")
            f.write(f"b{n:05d}\t{part}\tb\t{rest}\t{two}\t{first}，\n")
    print(len(rows), "pairs")


if __name__ == "__main__":
    main()
