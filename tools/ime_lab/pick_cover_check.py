"""选了前半句，选掉的键对不对：14 键（合并键）整句打完，选开头那个词，它要盖住自己的每个键，剩下的前几个候选里有下半句的开头。真引擎，约半分钟。

2026-12-29。14 键的方案收了「省写」（dou 打 do、yong 打 yon），整句又可能把下一个键接成纠错读的字。引擎「整句第一个词的读法
另外再拿来当词」那一步（prefer_sentence_prefix），照着整句把 往哪走 改成只盖 QABGBAZO 八个键（走 读成省写 zo），选了它剩下
UTUBU，一步 哪一页都没有。现在只有整句把那个词也读全了，才照整句的分法（嗯还有 的 嗯 en 照旧）。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/pick_cover_check.py 工作目录 [-v]
退出码 0 = 全过。
"""
from __future__ import annotations

import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[1].parent
# 方案、整串键、前半句的词、它该盖几个键、剩下的字。14 键：Q=qw E=er T=ty U=ui O=op A=as D=df G=gh J=jk Z=zx C=cv B=bn，l、m 单独。
CASES = [
    ("pinyin_14jian", "QABGBAZOUTUBU", "往哪走", 9, "一步"),          # wang na zou | yi bu
    ("pinyin_14jian", "EEQUEDOUAGUmEUBC", "而且都", 8, "是美女"),         # er qie dou | shi mei nv
    ("pinyin_14jian", "TEBUTOBGlUTA", "也不用", 8, "理他"),           # ye bu yong | li ta
    ("pinyin_14jian", "QOmEBDOUAGUQOmEB", "我们都", 8, "是我们"),         # wo men dou | shi wo men
]


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    work, bad = Path(sys.argv[1]).resolve(), 0
    libraries = ":".join(json.loads((work / "paths.json").read_text(encoding="utf-8")).values())
    env = dict(os.environ, LC_ALL="C.UTF-8", LD_LIBRARY_PATH=libraries)
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run = Path(directory)
        user = run / "user"
        shutil.copytree(work / "tpl", user, symlinks=True)
        (run / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run / "classes"), str(ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(ROOT / "tools/ime_lab/host_replay/PickCoverProbe.java")], check=True, stderr=subprocess.DEVNULL)
        source, out = run / "cases.tsv", run / "out.tsv"
        source.write_text("".join("\t".join(map(str, case)) + "\n" for case in CASES), encoding="utf-8")
        subprocess.run(["java", "-Xmx1g", "-Dfile.encoding=UTF-8", "-cp", str(run / "classes"), "PickCoverProbe", libraries.split(":")[0], str(user),
                        str(source), str(out)], check=True, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
        lines = out.read_text(encoding="utf-8").splitlines()
    for line in lines:
        schema, keys, word, want, rest, end, next_at = line.split("\t")
        ok = int(end) == int(want) and 0 <= int(next_at) < 5
        bad += not ok
        if not ok or "-v" in sys.argv:
            print(f"{'对' if ok else '不对'}\t{schema} {keys}：选「{word}」盖到 {end}（应 {want}），「{rest}」的开头在第 {next_at} 个")
    print(f"{len(lines) - bad} / {len(lines)} 条对")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
