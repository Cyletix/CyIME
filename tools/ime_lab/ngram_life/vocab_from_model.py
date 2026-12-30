"""Words for the added model: every dictionary word (the deployed *.dict.yaml tables) that the base word model has,
with the base model's own frequency as the first segmentation guess, so the added model cuts text into the same units.

    python3 -I vocab_from_model.py BASE.lm DICT_DIR OUT.tsv
"""
import math
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "ngram"))
from ngram_query import Model  # noqa: E402

HAN = re.compile(r"[㐀-䶿一-鿿〇]{1,12}")

model = Model(sys.argv[1])
seen = {}
tables = sorted(Path(sys.argv[2]).rglob("*.dict.yaml"))
for path in tables:
    body = False
    for line in open(path, encoding="utf-8", errors="replace"):
        if line.startswith("..."):
            body = True
            continue
        if not body or line.startswith("#"):
            continue
        text = line.split("\t", 1)[0].strip()
        if text in seen or not HAN.fullmatch(text):
            continue
        ident = model.id(text)
        seen[text] = None if ident is None else model.ml(ident)
kept = {w: v for w, v in seen.items() if v is not None}
with open(sys.argv[3], "w", encoding="utf-8") as out:
    for w, ml in sorted(kept.items()):
        out.write(f"{w}\t{max(1, round(math.exp(ml) * 1e9))}\n")
print(f"{len(tables)} tables, {len(seen)} words, {len(kept)} in the base model (model words {model.words})")
