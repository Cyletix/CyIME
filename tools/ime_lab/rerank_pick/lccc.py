"""Download LCCC-base train (thu-coai/lccc on Hugging Face, MIT) to OUT: python3 -I lccc.py OUT"""
import json
import re
import sys
import urllib.request

API = "https://huggingface.co/api/datasets/thu-coai/lccc"


def main():
    info = json.load(urllib.request.urlopen(API + "/tree/main?recursive=true"))
    files = [(f["path"], f.get("size", 0)) for f in info if f.get("type") == "file"]
    print("\n".join(f"{p}\t{s}" for p, s in files), flush=True)
    pick = [p for p, _ in files if re.search(r"base", p, re.I) and re.search(r"train", p, re.I) and re.search(r"\.(jsonl?|json)(\.gz)?$", p)]
    if not pick:
        raise SystemExit("no LCCC-base train file in the list above")
    url = "https://huggingface.co/datasets/thu-coai/lccc/resolve/main/" + pick[0]
    print("download", url, flush=True)
    urllib.request.urlretrieve(url, sys.argv[1] + (".gz" if pick[0].endswith(".gz") else ""))
    print(sys.argv[1] + (".gz" if pick[0].endswith(".gz") else ""))


if __name__ == "__main__":
    main()
