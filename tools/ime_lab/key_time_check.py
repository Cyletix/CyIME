"""有没有哪一类句子，每个键都特别慢：真引擎，约一分钟（2026-12-29）。

起因：九键句子开头是「再、在、外」、候选不到一页时，每个键多花 26 毫秒（平常 4 毫秒），整句都卡。平常看的中位、最慢 5%
看不出来：一千多句里只有几句这样。这里先打几句平常的当尺子，再打 INPUTS，哪个键比尺子里最慢的键还慢 TIMES 倍就不过；
每个键打几遍取最快的一遍，机器忙也不会误报。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/key_time_check.py 工作目录                 固定的几串，退出码 0 = 全过
    python3 tools/ime_lab/key_time_check.py 工作目录 CASES 句数       从 public_eval 的题里抽，列出最慢的，找新的一类
只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

import json
import os
from pathlib import Path
import random
import shutil
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS

HERE = Path(__file__).resolve().parent
TIMES, ROUNDS = 3, 5
RULER = ["womenmingtianyiqiquchifan", "zhegedongxiduoshaoqian", "nishenmeshihouhuilai", "jintiandetianqizhenbucuo"]
INPUTS = ["zaiyebuyongzhaojianzhile", "zaishuowogenshimuwomenliangshidongbeilaoxiang", "zaihaiyangguanlitamenshilinju",
          "wailaideheshanghuinianjing", "zairangmatingtingxintiao", "waimiannaxiehushi"]


def measure(work: Path, directory: Path, layout: str, sentences: list[str], rounds: int) -> list[tuple[str, list[float]]]:
    schema, keys = LAYOUTS[layout]
    user, paths = directory / schema, json.loads((work / "paths.json").read_text(encoding="utf-8"))
    shutil.copytree(work / "tpl", user, symlinks=True, ignore=shutil.ignore_patterns("*.userdb"))
    given, out = directory / f"{schema}.in", directory / f"{schema}.out"
    given.write_text("".join(keys(s) + "\n" for s in sentences), encoding="utf-8")
    env = {**os.environ, "LC_ALL": "C.UTF-8", "LD_LIBRARY_PATH": ":".join(paths.values())}
    subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(directory / "classes"), "KeyTimeProbe", paths["engine"], str(user), schema,
                    str(given), str(out), str(rounds)], env=env, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    rows = [line.split("\t") for line in out.read_text(encoding="utf-8").splitlines()]
    return [(s, [int(t) / 1000 for t in row[1].split()]) for s, row in zip(sentences, rows)]


def main() -> int:
    if len(sys.argv) not in (2, 4):
        raise SystemExit(__doc__)
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    with tempfile.TemporaryDirectory(dir=work) as name:
        directory = Path(name)
        (directory / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(directory / "classes"),
                        str(HERE / "android_replay/RimeEngine.java"), str(HERE / "host_replay/KeyTimeProbe.java")], check=True, stderr=subprocess.DEVNULL)
        if len(sys.argv) == 4:
            cases = [line.split("\t") for line in open(sys.argv[2], encoding="utf-8")]
            picked = random.Random(5).sample(cases, min(int(sys.argv[3]), len(cases)))
            for layout in LAYOUTS:
                rows = measure(work, directory, layout, [row[4].replace("'", "") for row in picked], 2)
                texts = {row[4].replace("'", ""): row[3] for row in picked}
                rows.sort(key=lambda row: -sorted(row[1])[len(row[1]) * 3 // 4])
                every = sorted(t for _, times in rows for t in times)
                print(f"{layout} {len(rows)} 句，每键中位 {every[len(every) // 2]:.1f}、最慢 1% {every[len(every) * 99 // 100]:.1f} 毫秒；最慢的句子：")
                for sentence, times in rows[:12]:
                    print(f"  {texts[sentence]}  四分之一的键超过 {sorted(times)[len(times) * 3 // 4]:.0f} 毫秒，最慢 {max(times):.0f}")
            return 0
        for layout in LAYOUTS:
            rows = measure(work, directory, layout, RULER + INPUTS, ROUNDS)
            limit = TIMES * max(t for _, times in rows[:len(RULER)] for t in times)
            for sentence, times in rows[len(RULER):]:
                count += 1
                if max(times) > limit:
                    bad += 1
                    print(f"{layout} {sentence}：{sum(t > limit for t in times)} 个键超过 {limit:.0f} 毫秒，最慢 {max(times):.0f}")
    print(f"{count - bad} / {count} 句过")
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
