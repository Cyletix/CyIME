import json, urllib.request
def get(url):
    try:
        with urllib.request.urlopen(urllib.request.Request(url, headers={"User-Agent": "curl/8"}), timeout=60) as r: return r.read()
    except Exception as e: return str(e).encode()
for i in ("CAiRE/ASCEND","MagicDataTech/multi-stream-spontaneous-conversation-training-datasets_chinese","argmaxinc/ali-meetings","huseinzol05/AliMeeting-mirror","AISHELL/AISHELL-4","shenyunhang/AISHELL-4","argmaxinc/aishell-4","ggfox00000/dia-aishell4-test","TaurenMountain/Speechio-Formal","yuekai/speechio_test"):
    try:
        d = json.loads(get(f"https://huggingface.co/api/datasets/{i}?blobs=true"))
        fs=d.get("siblings", [])
        print("D", i, d.get("gated"), [t for t in d.get("tags", []) if "license" in t], len(fs), sum(f.get("size") or 0 for f in fs)//10**6,"MB")
        for f in fs[:14]: print("   ", f["rfilename"], f.get("size"))
        print("R", get(f"https://huggingface.co/datasets/{i}/raw/main/README.md").decode("utf8","replace")[:1500].replace("\n"," / "))
        print("V", get(f"https://datasets-server.huggingface.co/first-rows?dataset={i}&config=default&split=test").decode("utf8","replace")[:700])
    except Exception as e: print("D", i, e)
