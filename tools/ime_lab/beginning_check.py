"""整句首选错了，前半句（到改对的那个词为止）要点得到，别的候选不许因此往后退、丢掉：九键、14 键、26 键，真引擎，约两分钟。

2026-12-27，做法见 sentence_beginnings.h。看三件事：
  点得到      停一下，前半句排在前几个；动手改过的整句记一条，前半句不单独成词，下次整句排第一
  不挤别人    和关掉（CYIME_BEGINNINGS=0）比，前三个候选一样（2026-12-29 起；以前是前两个，第三个常被它换掉，#1341），停一下补查的漏键、打反还在（第一次停、多打一个键再退掉以后再停）

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/beginning_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

ALL = "26键 14键 九键"
# 拼音、整句、要点得到的前半句、哪几种键盘。
SENTENCES = [("wo bu xiang qu wan hai yao tou teng xing li de wen ti", "我不想去玩还要头疼行李的问题", "我不想去玩还要头疼行李", "26键"),
             ("wo bu xiang qu wan hai yao tou teng xing ji de wen ti", "我不想去玩还要头疼星际的问题", "我不想去玩还要头疼星际", "九键")]
# 漏打一个键的句子。
DROPPED = ["women mingtian yiqi qukan dianyng", "zhege jindian zenme zou", "wo xiang zhidao dzhi", "jintin wanshang chi shenme",
           "nimen jidian xiabn", "bang wo zhao yijia cangan", "zhoumo yiqi chuqu wn", "ta shuo mingtian bu li", "qingwen fujin you jiudan ma",
           "dianhua haoma shi duosho", "wo yao ding yige fangjan", "zuijin youmeiyou kon"]


def run(work: Path, directory: Path, program: str, schema: str, script: str, beginnings: str) -> list[list[str]]:
    libraries = json.loads((work / "paths.json").read_text(encoding="utf-8"))
    user = Path(tempfile.mkdtemp(dir=directory)) / "user"
    shutil.copytree(work / "tpl", user, symlinks=True)
    (user / "script.tsv").write_text(script, encoding="utf-8")
    args = [schema, str(user / "script.tsv"), str(user / "out.tsv")] if program == "LearnScriptProbe" else \
        [str(user / "script.tsv"), str(user / "out.tsv"), schema]
    subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(directory / "classes"), program, libraries["engine"], str(user), *args],
                   check=True, cwd=user, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL,
                   env={**os.environ, "LC_ALL": "C.UTF-8", "LD_LIBRARY_PATH": ":".join(libraries.values()), "CYIME_BEGINNINGS": beginnings})
    rows = [line.split("\t") for line in (user / "out.tsv").read_text(encoding="utf-8").splitlines()]
    learned = user / "learned.txt"
    return rows + [["LEARNED", *line.split("\t")] for line in (learned.read_text(encoding="utf-8").splitlines() if learned.exists() else [])
                   if not line.startswith("#")]


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    work, bad, count, looked_up = Path(sys.argv[1]).resolve(), 0, 0, 0

    def check(right: bool, message: str) -> None:
        nonlocal bad, count
        count += 1
        if not right:
            bad += 1
            print(message)

    with tempfile.TemporaryDirectory(dir=work) as name:
        directory = Path(name)
        (directory / "classes").mkdir()
        lab = probe.ROOT / "tools/ime_lab"
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(directory / "classes"), str(lab / "android_replay/RimeEngine.java"),
                        str(lab / "host_replay/LearnScriptProbe.java"), str(lab / "host_replay/PauseTwiceProbe.java")],
                       check=True, stderr=subprocess.DEVNULL)
        for layout, (schema, keys) in LAYOUTS.items():
            for reading, text, beginning, where in SENTENCES:
                if layout not in where:
                    continue
                code = keys(reading.replace(" ", ""))
                rows = run(work, directory, "LearnScriptProbe", schema,
                           f"M\t6\t{code}\t{beginning}\nT\t{code}\t{text}\nS\tlearned.txt\nM\t1\t{code}\t{text}\n", "3")
                places = [row for row in rows if row[0] == "M"]
                check(1 <= int(places[0][4]) <= 6, f"{layout}「{beginning}」排第 {places[0][4]}，应排前 6：{places[0][5]}")
                check(places[1][4] == "1", f"{layout} 改过一次的「{text}」排第 {places[1][4]}，应排第 1：{places[1][5]}")
                check(all(row[2] != beginning for row in rows if row[0] == "LEARNED"), f"{layout} 前半句「{beginning}」单独成了一个词")
            script = "".join(f"{i}\t{keys(line.replace(' ', ''))}\n" for i, line in enumerate(DROPPED))
            without, with_ = (run(work, directory, "PauseTwiceProbe", schema, script, n) for n in "03")
            for before, after in zip(without, with_):
                old, new = ([c.split("|") for c in row[1:]] for row in (before, after))
                check([c[0] for c in old[:3]] == [c[0] for c in new[:3]], f"{layout} {before[0]} 前三个变了：{old[:3]} → {new[:3]}")
                found = [c[0] for c in old[:8] if c[1] in ("cyime_omission", "cyime_spelling_edit")]
                looked_up += bool(found)
                check(not found or all(any(c[0] == text for c in new[:14]) for text in found),
                      f"{layout} {before[0]} 补查的读法丢了：{found}，现在 {[c[0] for c in new[:8]]}")
    check(looked_up > 5, f"只有 {looked_up} 次停顿补查到读法，题不够")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
