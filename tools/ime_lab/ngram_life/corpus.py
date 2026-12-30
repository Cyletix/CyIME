"""Han runs, one per line, for ngram_build from JSON lines of {"dialog": [sentence, ...]} (gzip), leaving out every run
that is also a run of an evaluation sentence (so no set is scored on text the model counted).

    python3 -I corpus.py OUT.txt EVAL_DIR IN.jsonl.gz[:copies] ...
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
    for item in sys.argv[3:]:
        path, _, copies = item.partition(":")
        copies = int(copies or 1)
        lines = []
        for line in gzip.open(path, "rt", encoding="utf-8"):
            for sentence in json.loads(line).get("dialog") or []:
                for run in HAN.findall(sentence if isinstance(sentence, str) else ""):
                    if run in held:
                        dropped += 1
                        continue
                    lines.append(run)
        for _ in range(copies):
            for run in lines:
                out.write(run + "\n")
        runs += len(lines) * copies
        chars += sum(map(len, lines)) * copies
        print(f"{path} x{copies}: {len(lines)} runs", file=sys.stderr)
print(f"{runs} runs, {chars} characters, {dropped} runs left out as evaluation text ({len(held)} held runs)")
