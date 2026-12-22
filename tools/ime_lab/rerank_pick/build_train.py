"""Training clauses for teaching the sentence rerank model to pick (README.md here): LCCC-base train utterances
(thu-coai/lccc, MIT), cut and checked exactly like the public evaluation set (public_eval/build_set.py), so the
gold pinyin is not a polyphone guess. Clauses that are also in the evaluation set are left out.

    python3 -I build_train.py LCCC_TRAIN.jsonl[.gz] DICT_DIR EVAL_CASES.tsv OUT_DIR [--max 12000] [--every 7]

LCCC rows are dialogues (a JSON list of utterances, words separated by spaces). OUT_DIR/cases.tsv has the columns
of build_set.py with half "train" (id, half, group, text, pinyin).
"""
import argparse
import gzip
import json
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE.parent / "public_eval"))
sys.path.insert(0, str(HERE.parent / "ngram"))
from build_set import MAX_CHARS, MIN_CHARS, RUN, contextual_reading, dictionary_reading  # noqa: E402
from prepare_data import readings  # noqa: E402


def dialogues(path):
    opener = gzip.open if str(path).endswith(".gz") else open
    with opener(path, "rt", encoding="utf-8") as f:
        first = f.readline()
        try:
            row = json.loads(first)
        except json.JSONDecodeError:  # one JSON array of dialogues over many lines
            f.seek(0)
            yield from json.load(f)
            return
        f.seek(0)
        for line in f:
            if line.strip():
                row = json.loads(line)
                yield row.get("dialog", row) if isinstance(row, dict) else row


def main():
    p = argparse.ArgumentParser()
    p.add_argument("lccc")
    p.add_argument("dict_dir")
    p.add_argument("eval_cases")
    p.add_argument("out")
    p.add_argument("--max", type=int, default=12000)
    p.add_argument("--every", type=int, default=7)
    a = p.parse_args()
    dict_dir = Path(a.dict_dir)
    words, chars = readings(dict_dir / "cn_dicts" if (dict_dir / "cn_dicts").is_dir() else dict_dir)
    held = {l.split("\t")[3] for l in open(a.eval_cases, encoding="utf-8") if l.count("\t") >= 4}
    seen, rows = set(held), []
    stats = {"dialogues": 0, "clauses": 0, "in_eval_or_seen": 0, "no_reading": 0, "reading_disagrees": 0}
    for index, dialog in enumerate(dialogues(a.lccc)):
        if index % a.every:
            continue
        stats["dialogues"] += 1
        for utterance in dialog:
            for run in RUN.findall(utterance.replace(" ", "")):
                if not MIN_CHARS <= len(run) <= MAX_CHARS:
                    continue
                stats["clauses"] += 1
                if run in seen:
                    stats["in_eval_or_seen"] += 1
                    continue
                seen.add(run)
                mine = dictionary_reading(run, words, chars)
                if mine is None:
                    stats["no_reading"] += 1
                    continue
                if mine != contextual_reading(run):
                    stats["reading_disagrees"] += 1
                    continue
                rows.append((run, "'".join(mine)))
        if len(rows) >= a.max:
            break
    out = Path(a.out)
    out.mkdir(parents=True, exist_ok=True)
    with open(out / "cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\n")
        for k, (run, pinyin) in enumerate(rows[:a.max], 1):
            f.write(f"lc{k:06}\ttrain\tlccc\t{run}\t{pinyin}\n")
    stats["kept"] = min(len(rows), a.max)
    print(json.dumps(stats, ensure_ascii=False))


if __name__ == "__main__":
    main()
