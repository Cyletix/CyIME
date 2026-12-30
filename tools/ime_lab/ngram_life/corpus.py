"""Han runs, one per line, for ngram_build from JSON lines of dialogues (gzip): {"dialog": [sentence, ...]} as
rerank_life/web_life.py and gen_qwen.py write them, or a plain list of utterances as LCCC has them (word-segmented
with spaces, which are removed first). Every run that is also a run of an evaluation sentence is left out, so no set
is scored on text the model counted.

    python3 -I corpus.py OUT.txt EVAL_DIR IN.jsonl.gz ...
"""
import gzip
import json
import re
import sys
from pathlib import Path

HAN = re.compile(r"[㐀-䶿一-鿿〇]+")

held = set()
for path in Path(sys.argv[2]).glob("*.tsv"):
    for line in open(path, encoding="utf-8", errors="replace"):
        for run in HAN.findall(line):
            if len(run) >= 4:
                held.add(run)
runs = dropped = chars = 0
with open(sys.argv[1], "w", encoding="utf-8") as out:
    for path in sys.argv[3:]:
        n = 0
        for line in gzip.open(path, "rt", encoding="utf-8"):
            row = json.loads(line)
            dialog = row if isinstance(row, list) else (row.get("dialog") or row.get("dialogue") or row.get("conversation") or [])
            for sentence in dialog:
                if not isinstance(sentence, str):
                    continue
                for run in HAN.findall(sentence.replace(" ", "")):
                    if run in held:
                        dropped += 1
                        continue
                    out.write(run + "\n")
                    n += 1
                    chars += len(run)
        runs += n
        print(f"{path}: {n} runs", file=sys.stderr)
print(f"{runs} runs, {chars} characters, {dropped} runs left out as evaluation text ({len(held)} held runs)")
