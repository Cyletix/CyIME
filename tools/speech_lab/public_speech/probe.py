"""看看几份公开中文录音在不在、什么许可、多大。"""
import json, urllib.request

def get(url):
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "curl/8"}), timeout=60) as r:
            return r.read()
    except Exception as e:
        return str(e).encode()

for q in ("aishell", "common_voice zh", "common_voice_1", "alimeeting", "kespeech", "wenetspeech", "magicdata", "thchs", "primewords", "st-cmds", "aidatatang", "aishell4", "speechio", "chinese asr test"):
    try:
        for d in json.loads(get("https://huggingface.co/api/datasets?limit=25&search=" + urllib.request.quote(q))):
            lic = [t for t in d.get("tags", []) if t.startswith("license")]
            print("Q", q, "|", d["id"], lic, "gated" if d.get("gated") else "", d.get("downloads"))
    except Exception as e:
        print("Q", q, e)
for i in ("google/fleurs", "AISHELL/AISHELL-1", "AudioLLMs/aishell_1_zh_test", "fsicoli/common_voice_19_0", "fixie-ai/common_voice_17_0", "yuekai/aishell"):
    try:
        d = json.loads(get(f"https://huggingface.co/api/datasets/{i}?blobs=true"))
        print("D", i, d.get("gated"), [t for t in d.get("tags", []) if "license" in t])
        for f in d.get("siblings", []):
            n = f["rfilename"]
            if ("test" in n and ("zh" in n or "cmn" in n or "aishell" in i.lower())) or n.endswith(".md"): print("   ", n, f.get("size"))
    except Exception as e:
        print("D", i, e)
for u in ("https://www.openslr.org/33/", "https://www.openslr.org/93/", "https://www.openslr.org/119/", "https://www.openslr.org/123/"):
    print("O", u, len(get(u)))
