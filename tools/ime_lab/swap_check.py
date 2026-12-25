"""一句里两个键打反、正好跨在两个字中间（上一个字的最后一键和下一个字的第一键），停一下首选要自己变回来；打对的不许变。
九键、14 键、26 键，真引擎，约一分钟。

2026-12-26。以前只认一个音节里面的打反，跨在两个字中间的一概找不到：九键打反的句子三分之一是这种，双拼一半。
  跨字打反    停一下排第一（t9_crossed_swap.h）
  字内打反    照旧排第一（translator/cyime_pause_swap_cost）
  打对的      首选不变

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/swap_check.py 工作目录 [-v]
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。落点都在键的正中。
"""
from __future__ import annotations

import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SIM = ROOT / "tools/ime_lab/touch_sim"
sys.path.insert(0, str(SIM))
import gen_merged  # noqa: E402
import sim  # noqa: E402

LAYOUTS = {"九键": "t9_pinyin", "14键": "pinyin_14jian", "26键": "rime_ice"}
# 「|」前后两个字母打反；没写布局的三种都要对。
SWAPPED = [("mingtian xiawu yiqi qu kan|dianying", "明天下午一起去看电影", ""), ("wo xiang|gei ta da ge dianhua", "我想给他打个电话", ""),
           ("zhe jia canting|de fuwu hen hao", "这家餐厅的服务很好", "九键 26键"), ("ni shenme shihou|huijia chifan", "你什么时候回家吃饭", "九键 26键"),
           ("women zhoumo|qu pashan ba", "我们周末去爬山吧", "14键 26键"), ("wo jintian|meiyou qu shangban", "我今天没有去上班", ""),
           ("qing bang|wo ding yi ge fangjian", "请帮我订一个房间", "九键 26键"), ("ni zhidao|ta zhu zai nali ma", "你知道他住在哪里吗", "九键"),
           ("xiage yue|women yiqi chuqu wan", "下个月我们一起出去玩", ""),
           ("mingtian xiawu yiqi qu kan dianyi|ng", "明天下午一起去看电影", ""), ("zhe jia canting de fuwu he|n hao", "这家餐厅的服务很好", "")]


def cases(layout: str, schema: str) -> list[list[str]]:
    if layout == "26键":
        meta = json.loads((SIM / "plan/meta.json").read_text(encoding="utf-8"))
        centers = {k: tuple(v) for k, v in meta["centers"].items()}
        code = {c: c for c in centers}
        tap = lambda k: sim.touch_entry(*centers[k], k, centers, 0.26, 9.2, 4.6)
    else:
        boxes, code = gen_merged.layout("t9" if schema == "t9_pinyin" else "k14")
        near = gen_merged.neighbors(boxes)
        tap = lambda k: gen_merged.entry(*gen_merged.center(boxes[k]), k, boxes, near, 0.26, 9.2, 4.6)
    rows = []
    for spelt, text, where in SWAPPED:
        if where and layout not in where:
            continue
        letters = spelt.replace(" ", "")
        at = letters.index("|")
        keys = [code[c] for c in letters.replace("|", "")]
        swapped = keys[:at - 1] + [keys[at], keys[at - 1]] + keys[at + 1:]
        if keys[at] == keys[at - 1]:
            continue  # 这种布局上是同一个键，打反了也一样
        for kind, typed in (("打反", swapped), ("打对", keys)):
            rows.append([f"{layout}{kind}{len(rows)}", "".join(typed), text, ";".join(tap(k) for k in typed), "".join(keys), ""])
    return rows


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    if sys.argv[1] == "--cases":  # 只写用例，给 memory_check.sh 用
        for layout, schema in LAYOUTS.items():
            Path(sys.argv[2], f"swap-{schema}.tsv").write_text("".join("\t".join(r) + "\n" for r in cases(layout, schema)), encoding="utf-8")
        return 0
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    libraries = ":".join(json.loads((work / "paths.json").read_text(encoding="utf-8")).values())
    env = dict(os.environ, LC_ALL="C.UTF-8", LD_LIBRARY_PATH=libraries)
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run = Path(directory)
        (run / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run / "classes"), str(ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(ROOT / "tools/ime_lab/host_replay/MergedTouchProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for layout, schema in LAYOUTS.items():
            rows = cases(layout, schema)
            source, out, user = run / f"{schema}.tsv", run / f"{schema}.out", run / f"user-{schema}"
            source.write_text("".join("\t".join(r) + "\n" for r in rows), encoding="utf-8")
            shutil.copytree(work / "tpl", user, symlinks=True)
            near = subprocess.run([sys.executable, "-I", str(SIM / "gen_merged.py"), "neighbors", "k14"] if layout == "14键" else
                                  [sys.executable, "-I", str(SIM / "sim.py"), "neighbors", str(SIM / "geom.json")], check=True, capture_output=True, text=True).stdout.strip()
            subprocess.run(["java", "-Xmx1g", "-Dfile.encoding=UTF-8", "-cp", str(run / "classes"), "MergedTouchProbe", libraries.split(":")[0], str(user),
                            str(source), str(out), schema, "-" if layout == "九键" else near, "touch"], check=True, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            got = {f[0]: f for f in (line.split("\t") for line in out.read_text(encoding="utf-8").split("\n")) if len(f) > 4}
            for row in rows:
                count += 1
                first = got[row[0]][4] if row[0] in got else "（没有结果）"
                if first != row[2]:
                    bad += 1
                    print(f"{row[0]} {row[1]} 出「{first}」，应为「{row[2]}」")
                elif "-v" in sys.argv:
                    print(row[0], row[1], first, sep="\t")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
