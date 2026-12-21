# Build a flat Rime user dir like the app/ChatReplay: assets/rime/*, then rime_ice and rime_chinese flattened, models, default.custom.yaml restricted to rime_ice.
import os, re, shutil, sys
from pathlib import Path
repo, ice, models, out = map(Path, sys.argv[1:5])
if out.exists(): shutil.rmtree(out)
out.mkdir(parents=True)
base = repo / "app/src/main/assets"
for p in sorted((base / "rime").rglob("*")):
    rel = p.relative_to(base / "rime")
    if p.is_file() and not any(x.startswith(".") for x in rel.parts):
        (out / rel).parent.mkdir(parents=True, exist_ok=True); shutil.copy2(p, out / rel)
for root in (ice, base / "rime_chinese"):
    for p in sorted(root.rglob("*")):
        if not p.is_file(): continue
        rel = p.relative_to(root).as_posix()
        if rel.endswith(".md") or rel.startswith("LICENSE") or rel.endswith(".custom.yaml"): continue
        (out / rel).parent.mkdir(parents=True, exist_ok=True); shutil.copy2(p, out / rel)
os.symlink(models / "t9_ngram-model-v10d-p1e-08.c3.lm", out / "t9_ngram.lm")
os.symlink(models / "t9_rerank-dr5-pro.onnx", out / "t9_rerank.onnx")
s = (base / "default.custom.yaml").read_text()
a = re.sub(r"(?ms)^  schema_list:\s*\n.*?(?=^  [A-Za-z_]|\Z)", "  schema_list:\n    - schema: rime_ice\n\n", s)
assert a != s
(out / "default.custom.yaml").write_text(a)
print("ok", sum(1 for _ in out.rglob("*")))
