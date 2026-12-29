#!/usr/bin/env python3
"""已经发出去的版本里写死的下载地址，现在还下得到吗。只读，不上传任何东西。

  python3 scripts/store/check_downloads.py 1.16.13 1.16.14 HEAD

发版以后改不了用户手机里的地址：挪动、删掉魔搭或 GitHub Release 上的文件，老版本的那条线路就断了。
对每个版本（git 标签或提交）把模型目录、语音模型目录、商店目录里的地址全找出来：
  - 魔搭 Cyletix/cyime-model、GitHub Release `models`：和线上文件清单比名字、大小、sha256；
  - 别的站点：只请求开头一个字节，看状态和总长度。
一个文件的全部线路都断了 → 「下不到」，退出码 1。只断了一部分 → 「少一条线路」，国内线路断了另外写明。
国内线路断了的，sync_modelscope.py legacy 能把老位置补回来。
"""
from __future__ import annotations

import json
import re
import subprocess
import sys
import urllib.error
import urllib.request
from concurrent.futures import ThreadPoolExecutor

REPO = "Cyletix/CyIME"
RELEASE = f"https://github.com/{REPO}/releases/download/models/"
SPACE = "https://www.modelscope.cn/models/Cyletix/cyime-model/resolve/master/"
LISTING = "https://www.modelscope.cn/api/v1/models/Cyletix/cyime-model/repo/files?Revision=master&Recursive=true"
SOURCES = ("app/src/main/java/com/kingzcheung/xime/model/BuiltinModelCatalog.kt",
           "app/src/main/java/com/kingzcheung/xime/model/CandidateModelCatalog.kt",
           "app/src/main/java/com/kingzcheung/xime/speech/SpeechModelCatalog.kt")
STORES = ("store/models/index.yaml", "store/plugins/index.yaml", "store/rimes/index.yaml")
DOMESTIC = ("https://www.modelscope.cn/", "https://modelscope.cn/", "https://hf-mirror.com/")


def show(ref: str, path: str) -> str:
    done = subprocess.run(["git", "show", f"{ref}:{path}"], capture_output=True)
    return done.stdout.decode("utf-8") if done.returncode == 0 else ""


def balanced(text: str, start: int) -> str:
    """从 start 处的左括号到配对的右括号；字符串里的括号不算。"""
    depth, quoted, i = 0, False, start
    while i < len(text):
        ch = text[i]
        if quoted:
            if ch == "\\":
                i += 1
            elif ch == '"':
                quoted = False
        elif ch == '"':
            quoted = True
        elif ch == "(":
            depth += 1
        elif ch == ")":
            depth -= 1
            if depth == 0:
                return text[start + 1:i]
        i += 1
    raise ValueError("括号没有配对")


def catalog_files(text: str) -> list[dict]:
    """Kotlin 模型目录里的每个文件：名字、sha256、大小、全部线路。"""
    text = re.sub(r"(?m)^\s*//.*$", "", text)
    names = {"DownloadMirrors.CYIME_MODELSCOPE": SPACE}
    names.update(re.findall(r'\bval (\w+)\s*=\s*"([^"]+)"', text))
    # "$base/文件名" 这种写法。
    text = re.sub(r"\$\{?(\w+)\}?", lambda m: names.get(m.group(1), m.group()), text)
    def plain(match):
        return '"' + names[match.group(1)] + match.group(2) + '"' if match.group(1) in names else match.group()
    text = re.sub(r'([A-Za-z_][\w.]*)\s*\+\s*"([^"]*)"', plain, text)
    # 停用的版本（retired = true）不再给人下载，地址断了不算；它们只用来认出手机上已有的文件。
    kept, at = "", 0
    for call in re.finditer(r"\bModelVersion\(", text):
        body = balanced(text, call.end() - 1)
        if re.search(r"\bretired\s*=\s*true\b", body.split("files =", 1)[0]):
            kept += text[at:call.end()]
            at = call.end() + len(body)
    text = kept + text[at:]
    found = []
    for call in re.finditer(r"\bModelFile\(", text):
        body = balanced(text, call.end() - 1)
        urls = re.findall(r'"(https?://[^"]+)"', body)
        sha = re.search(r'"([0-9a-f]{64})"', body)
        size = re.search(r"\b(\d+)L\b", body)
        name = re.search(r'"([^"]+)"', body)
        found.append({"name": name.group(1) if name else body[:60], "sha": sha.group(1) if sha else None,
                      "size": int(size.group(1)) if size else None, "urls": urls, "raw": body[:160]})
    # 整包下载的（downloadUrl / archiveUrl + archiveMirrors）
    for call in re.finditer(r"\bModelVersion\(", text):
        body = balanced(text, call.end() - 1)
        body = re.sub(r"\bModelFile\((?:[^()]|\([^()]*\))*\)", "", body)
        urls = re.findall(r'"(https?://[^"]+)"', body)
        if urls:
            sha = re.search(r'"([0-9a-f]{64})"', body)
            found.append({"name": urls[0].rsplit("/", 1)[1], "sha": sha.group(1) if sha else None, "size": None,
                          "urls": urls, "raw": body[:160]})
    return found


def store_files(text: str) -> list[dict]:
    import yaml
    found = []
    def walk(node):
        if isinstance(node, dict):
            urls = [v for k, v in node.items() if isinstance(v, str) and k in ("url", "downloadUrl", "archiveUrl", "packageUrl")
                    and v.startswith("http")]
            urls += [v for v in node.get("mirrors") or [] if isinstance(v, str)]
            if urls:
                sha = node.get("sha256")
                found.append({"name": str(node.get("name") or urls[0].rsplit("/", 1)[1]), "sha": sha, "raw": "",
                              "size": node.get("sizeBytes"), "urls": urls})
            for value in node.values():
                walk(value)
        elif isinstance(node, list):
            for value in node:
                walk(value)
    walk(yaml.safe_load(text) if text else None)
    return found


def shipped(ref: str) -> list[dict]:
    """这个版本写死的全部文件。"""
    files = [f for path in SOURCES for f in catalog_files(show(ref, path))]
    files += [f for path in STORES for f in store_files(show(ref, path))]
    if len(files) < 50:
        sys.exit(f"{ref} 只读出 {len(files)} 个文件，多半是没有这个版本，或者目录的写法变了")
    return files


def legacy_copies(refs: list[str], space: dict[str, tuple[int, str | None]]) -> tuple[dict[str, str], list[str]]:
    """老版本要、魔搭上没有的位置 → 现在放着同一份内容的位置；内容也找不到的另列。"""
    where: dict[str, str] = {}
    for path, (_size, sha) in sorted(space.items(), key=lambda x: (x[0].startswith("store/"), x[0])):
        if sha:
            where.setdefault(sha.lower(), path)
    copies, lost = {}, []
    for f in (f for ref in refs for f in shipped(ref)):
        for url in f["urls"]:
            path = url[len(SPACE):]
            if not url.startswith(SPACE) or path in space or path in copies or path in lost:
                continue
            source = where.get((f["sha"] or "").lower())
            if source:
                copies[path] = source
            else:
                lost.append(path)
    return copies, lost


def fetch(url: str, **headers) -> tuple[int, dict, bytes]:
    request = urllib.request.Request(url, headers={"User-Agent": "CyIME-download-check", **headers})
    with urllib.request.urlopen(request, timeout=60) as answer:
        return answer.status, dict(answer.headers), answer.read(1 << 24)


def released() -> dict[str, tuple[int, str | None]]:
    import os
    token = {"Authorization": "Bearer " + os.environ["GITHUB_TOKEN"]} if os.environ.get("GITHUB_TOKEN") else {}
    tag = json.loads(fetch(f"https://api.github.com/repos/{REPO}/releases/tags/models", **token)[2])
    files, page = {}, 1
    while True:
        part = json.loads(fetch(f"https://api.github.com/repos/{REPO}/releases/{tag['id']}/assets?per_page=100&page={page}", **token)[2])
        for a in part:
            files[a["name"]] = (a["size"], (a.get("digest") or "").removeprefix("sha256:") or None)
        if len(part) < 100:
            return files
        page += 1


def hosted() -> dict[str, tuple[int, str | None]]:
    data = json.loads(fetch(LISTING)[2])
    files = data["Data"]["Files"]
    return {f["Path"]: (f.get("Size"), f.get("Sha256") or None) for f in files if f.get("Type") != "tree"}


def probe(url: str) -> tuple[bool, int | None, str]:
    problem = ""
    for _ in range(3):
        try:
            status, headers, _body = fetch(url, Range="bytes=0-0")
            total = headers.get("Content-Range", "").rpartition("/")[2] or (headers.get("Content-Length") if status == 200 else None)
            return True, int(total) if total and str(total).isdigit() else None, str(status)
        except urllib.error.HTTPError as exc:
            problem = f"HTTP {exc.code}"
            if exc.code in (404, 410, 403):
                break
        except Exception as exc:  # 超时、断线：再试
            problem = f"{type(exc).__name__} {exc}"
    return False, None, problem


def main() -> int:
    github, space = released(), hosted()
    print(f"线上：GitHub models {len(github)} 个文件，魔搭 {len(space)} 个文件")
    if not github or not space:
        sys.exit("线上文件清单是空的，查不了")
    probes: dict[str, tuple[bool, int | None, str]] = {}
    versions = {}
    for ref in (a for a in sys.argv[1:] if not a.startswith("--")):
        files = shipped(ref)
        for f in files:
            f["urls"] = [u for url in f["urls"] for u in
                         ([url, url.replace("https://huggingface.co/", "https://hf-mirror.com/", 1)]
                          if url.startswith("https://huggingface.co/") else [url])]
        versions[ref] = files
    others = {u for files in versions.values() for f in files for u in f["urls"] if not u.startswith((RELEASE, SPACE))}
    with ThreadPoolExecutor(8) as pool:
        probes = dict(zip(others, pool.map(probe, others)))

    def state(f: dict, url: str) -> str:
        """空字符串是好的，否则是毛病。"""
        for prefix, table in ((RELEASE, github), (SPACE, space)):
            if url.startswith(prefix):
                there = table.get(url[len(prefix):])
                if there is None:
                    return "没有这个文件"
                if f["sha"] and there[1] and there[1].lower() != f["sha"].lower():
                    return "内容不一样"
                if f["size"] and there[0] and there[0] != f["size"]:
                    return f"大小不对 {there[0]}"
                return ""
        good, total, note = probes[url]
        if not good:
            return note
        return f"大小不对 {total}" if f["size"] and total and total != f["size"] else ""

    # 清单说没有的，再真的请求几个，别只信清单。
    missing = [u for u in dict.fromkeys(u for files in versions.values() for f in files for u in f["urls"])
               if u.startswith(SPACE) and u[len(SPACE):] not in space]
    for url in missing[:4] + missing[-4:]:
        print("清单里没有，实际请求：", url[len(SPACE):], probe(url)[2])
    for url in [SPACE + p for p in space if p.endswith("t9_rerank-v1.vocab")]:
        print("清单里有，实际请求：", url[len(SPACE):], probe(url)[2])

    if "--list" in sys.argv:
        for path, (size, sha) in sorted(space.items()):
            print("魔搭上有：", path, size, (sha or "")[:12])
    gone = 0
    for ref, files in versions.items():
        seen, dead, fewer, no_domestic, blank = set(), [], [], [], []
        for f in files:
            key = (f["name"], f["sha"], tuple(f["urls"]))
            if key in seen:
                continue
            seen.add(key)
            if not f["urls"]:
                blank.append(f["raw"])
                continue
            bad = {u: s for u in f["urls"] if (s := state(f, u))}
            line = f"{f['name']}：" + "；".join(f"{u} {s}" for u, s in bad.items())
            if len(bad) == len(set(f["urls"])):
                dead.append(line)
            elif bad:
                had = [u for u in f["urls"] if u.startswith(DOMESTIC)]
                (no_domestic if had and all(u in bad for u in had) else fewer).append(line)
        print(f"\n## {ref}：{len(seen)} 个文件，下不到 {len(dead)}，国内线路断了 {len(no_domestic)}，少一条别的线路 {len(fewer)}")
        if blank:
            print(f"  （另有 {len(blank)} 个文件在整包里，跟着整包查）")
        for title, lines in (("下不到", dead), ("国内线路断了", no_domestic), ("少一条线路", fewer)):
            for line in lines:
                print(f"  [{title}] {line}")
        gone += len(dead)
    try:
        app = json.loads(fetch(SPACE + "app/releases.json")[2])
        for release in app:
            for asset in release.get("assets", []):
                path = f"app/{release['tag_name']}/{asset['name']}"
                there = space.get(path)
                print(f"\n应用内更新（魔搭）：{path} " + ("没有这个文件" if there is None else
                      "好" if there[0] == asset.get("size") else f"大小不对 {there[0]} / {asset.get('size')}"))
    except Exception as exc:
        print("\n应用内更新（魔搭）：releases.json 读不到", exc)
    return 1 if gone else 0


if __name__ == "__main__":
    raise SystemExit(main())
