"""Build the public evaluation set of clauses that open with a call or an answer whose comma was left out: 妈你吃了吗, 行了快睡.

Source: the subtitles of CPED (Apache-2.0, see build_spoken_set.py; measurement only). Where a line begins with one to
three Han characters and a pause, they are joined with the clause after it, the way people type in a chat. The text before
is known and empty: the first thing typed in the box.

    python3 -I build_opener_set.py CPED_REPO DICT_DIR OUT_DIR

Writes OUT_DIR/opener-cases.tsv: id, half, group, text, pinyin, context. The group is how many characters the first part has.
"""
import csv
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_set import HAN, contextual_reading, dictionary_reading, half, readings  # noqa: E402
from build_spoken_set import names  # noqa: E402

LINE = re.compile(rf"^([{HAN}]{{1,3}})[ ，,、！!。]+([{HAN}]{{2,13}})(?![0-9A-Za-z{HAN}])")


def main():
    repo, dict_dir, out_dir = Path(sys.argv[1]), Path(sys.argv[2]), Path(sys.argv[3])
    words, chars = readings(dict_dir / "cn_dicts" if (dict_dir / "cn_dicts").is_dir() else dict_dir)
    named = re.compile("|".join(sorted(map(re.escape, names(repo)), key=len, reverse=True)))
    seen, rows = set(), []
    for part in ("train", "valid", "test"):
        with open(repo / f"data/CPED/{part}_split.csv", encoding="utf-8-sig", newline="") as f:
            for r in csv.DictReader(f):
                m = LINE.match(r["Utterance"].strip())
                if not m or m.group(1) + m.group(2) in seen:
                    continue
                first, rest = m.groups()
                seen.add(first + rest)
                if named.search(first + rest):
                    continue
                read = [dictionary_reading(x, words, chars) for x in (first, rest)]
                if None in read or read != [contextual_reading(first), contextual_reading(rest)]:
                    continue
                rows.append((half(first + rest), str(len(first)), first + rest, "'".join(read[0] + read[1]), ""))
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "opener-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            f.write(f"op{n:05d}\t" + "\t".join(row) + "\n")
    print(len(rows), "opener cases")


if __name__ == "__main__":
    main()
