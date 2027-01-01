"""说明里写给人试的例子（「九键打 … 停一下，首选应是 …」）在现在的引擎上还成不成立：真引擎，约一分钟。

一批批改动各有各的固定检查，写进发布说明、真机试法的那一句却没人回头再打一遍；后面的改动把它改没了，照着试的人会以为根本没修。
fixtures/promised_examples.txt 一行一条，写法在文件开头。每条从新装的用户目录开始（教过的词只管它自己那一行）。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/promised_check.py 工作目录 [只跑名字里带这几个字的]
LIB=<引擎目录> 量另一份引擎。退出码 0 = 全过。模型用工作目录里的那份；例子照 67 MB v11b + r7-pro 写的，换别的模型会有几句不在。
每一下都按在键的正中，设置都是默认的：要开开关、要语音、看界面的例子不在这里。
"""
from __future__ import annotations

from concurrent.futures import ThreadPoolExecutor
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS

HERE = Path(__file__).resolve().parent
SIM = HERE / "touch_sim"
sys.path.insert(0, str(SIM))
import gen_merged  # noqa: E402
import sim  # noqa: E402

FLYPY = "double_pinyin_flypy"
KEYS = {"26": LAYOUTS["26键"], "14": LAYOUTS["14键"], "九": LAYOUTS["九键"], "小鹤": (FLYPY, lambda s: s)}


class Finger:
    """每一下都按在键的正中，和键盘交给引擎的一样：落点，和这个键盘的邻键表。"""

    def __init__(self, layout: str):
        if layout in ("26", "小鹤"):
            self.centers = {k: tuple(v) for k, v in json.loads((SIM / "plan/meta.json").read_text(encoding="utf-8"))["centers"].items()}
            self.near = ("~;" if layout == "小鹤" else "") + sim.neighbors(sim.caps(json.loads((SIM / "geom.json").read_text(encoding="utf-8"))))
        else:
            self.boxes = gen_merged.layout("k14" if layout == "14" else "t9")[0]
            self.map = gen_merged.neighbors(self.boxes)
            # 九键不交邻键表：「九键打字时纠错」默认关着。
            self.near = "" if layout == "九" else ";".join(f"{k}:{v}" for k, v in sorted(self.map.items()))

    def taps(self, keys: str) -> str:
        if hasattr(self, "centers"):
            return ";".join(sim.touch_entry(*self.centers[k.lower()], k.lower(), self.centers, 0.26, 9.2, 4.6) for k in keys)
        return ";".join(gen_merged.entry(*gen_merged.center(self.boxes[k]), k, self.boxes, self.map, 0.26, 9.2, 4.6) for k in keys)


def script(layout: str, steps: str) -> tuple[list[str], list[tuple[str, str, int]]]:
    """探针的脚本行，和每个 M 行要看的：(哪一种, 话, 最多第几)。"""
    of, lines, wanted, finger = KEYS[layout][1], [], [], Finger(layout)

    def keys(typed: str) -> str:
        head, at, rail = typed.partition("@")
        return (head if head.isdigit() else of(head)) + at + rail

    for step in (s.strip() for s in steps.split(" ; ")):
        if step == "前" or step.startswith("前 "):
            lines.append("C\t" + step[2:] if step[2:] else "E")
        elif step.startswith(("选", "段 ", "删 ")):
            how, rest = step.split(" ", 1)
            typed, text = rest.split("=", 1)
            lines.append({"选": "T\t", "段": "B\t", "删": "D\t"}.get(how, f"R\t{how[2:]}\t") + keys(typed) + "\t" + text
                         + ("\t" + finger.taps(keys(typed)) if how == "选" else ""))
        else:
            typed, kind, text, most = re.fullmatch(r"([A-Za-z0-9]+(?:@[a-z]+)?)([=!~])([^@]+?)(?:@(\d+))?", step).groups()
            # 改过编码（点左栏）、打了大写的不带落点。
            plain = "@" not in typed and typed == typed.lower()
            lines.append(f"M\t{len(wanted)}\t{keys(typed)}\t{text}" + ("\t" + finger.taps(keys(typed)) if plain else ""))
            wanted.append((kind, text, int(most or 1)))
    return lines, wanted


def java(work: Path, run_dir: Path, options: list[str], arguments: list[str]) -> None:
    libraries = json.loads((work / "paths.json").read_text(encoding="utf-8"))
    engine = os.environ.get("LIB", libraries["engine"])
    done = subprocess.run(["java", "-Xmx1g", "-Dfile.encoding=UTF-8", *options, "-cp", f"{run_dir / 'classes'}:{work / 'classes'}"]
                          + [engine if x == "ENGINE" else x for x in arguments], capture_output=True, text=True,
                          env={**os.environ, "LC_ALL": "C.UTF-8", "LD_LIBRARY_PATH": engine + ":" + libraries["onnxruntime"]})
    if done.returncode:
        raise SystemExit(done.stdout[-1500:] + done.stderr[-1500:])


def one(work: Path, run_dir: Path, number: int, case: list[str]) -> list[str]:
    name, layout, steps = case
    schema, (lines, wanted) = KEYS[layout][0], script(layout, steps)
    user, source, result = run_dir / f"user{number}", run_dir / f"{number}.tsv", run_dir / f"{number}.out"
    shutil.copytree(run_dir / "flypy" if schema == FLYPY else work / "tpl", user, symlinks=True, ignore=shutil.ignore_patterns("*.userdb"))
    source.write_text("\n".join(lines) + "\n", encoding="utf-8")
    java(work, run_dir, [f"-Dneighbors={Finger(layout).near}"], ["LearnScriptProbe", "ENGINE", str(user), schema, str(source), str(result)])
    shutil.rmtree(user)
    out = [x.split("\t") for x in result.read_text(encoding="utf-8").splitlines()]
    wrong = []
    for row in out:
        if (row[0] == "T" and not row[3]) or (row[0] == "B" and not row[3]) or (row[0] == "R" and row[4] == "ok=0") or (row[0] == "D" and row[3] == "-1"):
            wrong.append(f"{name}（{layout}）：{row[-2] if row[0] == 'T' else row[2]} 没选上，这一条没量成")
    for row in (r for r in out if r[0] == "M"):
        (kind, text, most), at = wanted[int(row[1])], int(row[4])
        if at != 1 if kind == "!" else at > 0 if kind == "~" else 0 < at <= most:
            continue
        need = {"!": "不该排第一", "~": "应翻得到"}.get(kind) or ("应是首选" if most == 1 else f"应在前 {most} 个")
        wrong.append(f"{name}（{layout}）：{row[2]} 「{text}」{need}，现在在第 {at or '（没有）'}；前五：{row[5]}")
    return wrong


def main() -> int:
    if len(sys.argv) not in (2, 3):
        raise SystemExit(__doc__)
    work, only = Path(sys.argv[1]).resolve(), sys.argv[2] if len(sys.argv) > 2 else ""
    rows = [line.split(" | ") for line in (HERE / "fixtures/promised_examples.txt").read_text(encoding="utf-8").splitlines()
            if line and not line.startswith("#")]
    rows = [[x.strip() for x in row] for row in rows if only in row[0]]
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"), str(HERE / "android_replay/RimeEngine.java"),
                        str(HERE / "host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        if any(row[1] == "小鹤" for row in rows):  # 备好的目录里没有小鹤，加上再部署一次
            user = run_dir / "flypy"
            shutil.copytree(work / "tpl", user, symlinks=True, ignore=shutil.ignore_patterns("*.userdb", "build"))
            settings = user / "default.custom.yaml"
            settings.write_text(settings.read_text(encoding="utf-8").replace(
                "    - schema: rime_ice\n", f"    - schema: rime_ice\n    - schema: {FLYPY}\n"), encoding="utf-8")
            java(work, run_dir, [], ["SeedReplay", "ENGINE", str(user), "deploy"])
        with ThreadPoolExecutor(max_workers=os.cpu_count() or 2) as pool:
            results = list(pool.map(lambda x: one(work, run_dir, *x), enumerate(rows)))
    for wrong in results:
        for line in wrong:
            print(line)
    bad = sum(bool(x) for x in results)
    print(f"{len(rows) - bad} / {len(rows)} 条成立")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
