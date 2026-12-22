"""Download LCCC-base train (thu-coai/lccc on Hugging Face, MIT) as JSON lines (one dialogue each) to OUT.jsonl.gz.

    python3 -I lccc.py OUT.jsonl.gz      prints what it looked at on stderr, the file written on stdout

Tries data files in the dataset repository, then Hugging Face's Parquet conversion, then the URLs of the loading script.
"""
import gzip
import io
import json
import re
import sys
import urllib.request

REPO = "thu-coai/lccc"
API = "https://huggingface.co/api/datasets/" + REPO


def get(url):
    print("get", url, file=sys.stderr, flush=True)
    return urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "cyime-eval"}), timeout=600).read()


def base_train(name):
    return re.search(r"base", name, re.I) and re.search(r"train", name, re.I) and not re.search(r"large", name, re.I)


def write_rows(rows, out):
    n = 0
    with gzip.open(out, "wt", encoding="utf-8") as f:
        for row in rows:
            f.write(json.dumps(row, ensure_ascii=False) + "\n")
            n += 1
    print(f"{n} dialogues", file=sys.stderr)
    print(out)


def from_bytes(name, data):
    if name.endswith(".gz"):
        data = gzip.decompress(data)
    text = data.decode("utf-8")
    try:
        whole = json.loads(text)
        return whole if isinstance(whole, list) else whole.get("train", whole)
    except json.JSONDecodeError:
        return [json.loads(line) for line in text.splitlines() if line.strip()]


def main():
    out = sys.argv[1]
    files = [f["path"] for f in json.loads(get(API + "/tree/main?recursive=true")) if f.get("type") == "file"]
    print("files:", files, file=sys.stderr)
    data = [p for p in files if base_train(p) and re.search(r"\.(jsonl?|json)(\.gz)?$", p)]
    for url in [] if data else ["https://huggingface.co/datasets/silver/lccc/resolve/main/lccc_base_train.jsonl.gz"]:
        # Where the loading script of thu-coai/lccc reads LCCC-base train from (12-22); taken as it is.
        try:
            raw = get(url)
            with open(out, "wb") as f:
                f.write(raw)
            print(out)
            return
        except Exception as e:  # noqa: BLE001
            print("direct download failed:", e, file=sys.stderr)
    if data:
        return write_rows(from_bytes(data[0], get(f"https://huggingface.co/datasets/{REPO}/resolve/main/{data[0]}")), out)
    try:
        parquet = json.loads(get(API + "/parquet"))
        print("parquet:", json.dumps(parquet)[:2000], file=sys.stderr)
        urls = []
        for config, splits in (parquet.items() if isinstance(parquet, dict) else []):
            if "large" not in config and isinstance(splits, dict):
                urls += splits.get("train", [])
        if urls:
            import pyarrow.parquet as pq
            rows = []
            for url in urls:
                table = pq.read_table(io.BytesIO(get(url)))
                column = next(c for c in table.column_names if c in ("dialog", "dialogue", "conversation", "text"))
                rows += table.column(column).to_pylist()
            return write_rows(rows, out)
    except Exception as e:  # noqa: BLE001 - try the script next
        print("parquet failed:", e, file=sys.stderr)
    script = next((p for p in files if p.endswith(".py")), None)
    if script:
        text = get(f"https://huggingface.co/datasets/{REPO}/resolve/main/{script}").decode("utf-8", "replace")
        print(text, file=sys.stderr)
        for url in re.findall(r"https?://[^\s\"'{}]+", text):
            if base_train(url):
                return write_rows(from_bytes(url, get(url)), out)
    raise SystemExit("no LCCC-base train data found")


if __name__ == "__main__":
    main()
