"""网页原文里洗稿、广告太多（filter_pages.py 去不干净）。换个来源：拿网页里讲过日子的页的开头一句当引子，让 Qwen2.5（Apache-2.0）
接着往下写，写出来的通顺、没有乱换的词，再当训练文字。写法和 web_life.py 的输出一样：一行一页 {"dialog": [一句, …]}。

    python3 gen_qwen.py PAGES.jsonl.gz OUT.jsonl.gz --share K --shares N [--model Qwen/Qwen2.5-1.5B] [--minutes 100]

- 引子：PAGES（web_life.py / filter_pages.py 写的）每页第一句里取 8–30 个字，只要汉字和中文标点；第 K 份（共 N 份）。
- 每个引子接着写 --new 个词元（top-p 0.9、温度 0.8），只留写出来的部分（引子不要），按句切开，汉字少于一半的句子不要，
  一页少于三句不要。到 --minutes 就停，已写的照样留下。
- 也只在那次运行的机器上和附件里，不进仓库、不进安装包。
"""
import argparse
import gzip
import json
import re
import sys
import time

SENT = re.compile(r"[^。！？!?；;…\n]+[。！？!?；;…]*")
HAN = re.compile("[\u3400-\u4dbf\u4e00-\u9fff]")
KEEP = re.compile("[\u3400-\u4dbf\u4e00-\u9fff，。！？、：；“”‘’（）]+")


def prompts(path, share, shares):
    with gzip.open(path, "rt", encoding="utf-8") as f:
        for i, line in enumerate(f):
            if i % shares != share or not line.strip():
                continue
            page = json.loads(line).get("dialog") or []
            head = "".join(KEEP.findall(page[0]))[:30] if page else ""
            if len(HAN.findall(head)) >= 8:
                yield head


def split(text):
    out = []
    for m in SENT.finditer(text):
        s = re.sub(r"\s+", "", m.group())
        if 2 <= len(s) <= 80 and len(HAN.findall(s)) * 2 >= len(s):
            out.append(s)
    return out[:-1] if out and not re.search("[。！？!?…]$", out[-1]) else out  # the last one is usually cut off


def main():
    p = argparse.ArgumentParser()
    p.add_argument("pages"); p.add_argument("out")
    p.add_argument("--share", type=int, default=0); p.add_argument("--shares", type=int, default=1)
    p.add_argument("--model", default="Qwen/Qwen2.5-1.5B")
    p.add_argument("--minutes", type=float, default=100)
    p.add_argument("--batch", type=int, default=24)
    p.add_argument("--new", type=int, default=160)
    a = p.parse_args()
    import torch
    from transformers import AutoModelForCausalLM, AutoTokenizer
    torch.manual_seed(20261230 + a.share)
    tok = AutoTokenizer.from_pretrained(a.model)
    tok.padding_side = "left"
    if tok.pad_token is None:
        tok.pad_token = tok.eos_token
    model = AutoModelForCausalLM.from_pretrained(a.model, torch_dtype=torch.bfloat16)
    model.eval()
    started, pages, made = time.time(), 0, 0
    batch = []
    with gzip.open(a.out, "wt", encoding="utf-8") as out:
        for head in prompts(a.pages, a.share, a.shares):
            batch.append(head)
            if len(batch) < a.batch:
                continue
            enc = tok(batch, return_tensors="pt", padding=True)
            with torch.no_grad():
                gen = model.generate(**enc, max_new_tokens=a.new, do_sample=True, top_p=0.9, temperature=0.8,
                                     repetition_penalty=1.1, pad_token_id=tok.pad_token_id)
            for row in gen[:, enc["input_ids"].shape[1]:]:
                page = split(tok.decode(row, skip_special_tokens=True))
                if len(page) >= 3:
                    out.write(json.dumps({"dialog": page}, ensure_ascii=False) + "\n")
                    pages += 1
                    made += sum(len(s) for s in page)
            batch = []
            spent = time.time() - started
            print(f"{pages} pages, {made} characters, {made / spent:.0f}/s", flush=True)
            if spent > a.minutes * 60:
                break
    print(f"share {a.share}: {pages} pages, {made} characters in {time.time() - started:.0f}s", file=sys.stderr, flush=True)


if __name__ == "__main__":
    main()
