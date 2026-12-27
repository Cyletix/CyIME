"""最后选的那个词，键盘收起以后进程被系统收掉也记得住：26 键、14 键、九键，真引擎，约一分钟。

2026-12-28：字母键盘上屏时学到的先留在内存里，等下一个键才写进库（上屏后三秒内退格要能退回它）。发完一条、收起键盘，
系统这时收掉输入法，最后那次选的就没了，下次打还是老样子。九键当场就写。现在收起键盘、熄屏时写（RimeEngine.saveLearning）。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/saved_learning_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。`--not-put-away`：不收键盘就收掉进程，看丢了什么。
"""
from __future__ import annotations

from pathlib import Path
import json
import os
import shutil
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe
from unlearn_check import entries

# 先选的两次写进去了，最后一次选的是要看的。
PICKS = [("quanli", "权利"), ("women", "我们"), ("zige", "资格")]
LASTS = [PICKS[-1], ("mingtianxiawuyiqichifan", "明天下午一起吃饭"), ("qiuyuheng", "邱禹珩")]  # 词、整句、一个字一个字选出来的名字


def main() -> int:
    arguments = [a for a in sys.argv[1:] if not a.startswith("--")]
    if len(arguments) != 1:
        raise SystemExit(__doc__)
    work, bad, count = Path(arguments[0]).resolve(), 0, 0
    away = [] if "--not-put-away" in sys.argv else ["H"]
    libraries = json.loads((work / "paths.json").read_text(encoding="utf-8"))
    env = {**os.environ, "LC_ALL": "C.UTF-8", "LD_LIBRARY_PATH": ":".join(libraries.values())}
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(probe.ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(probe.ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)

        def session(schema: str, rows: list[str]) -> None:
            script = run_dir / "script.tsv"
            script.write_text("\n".join(rows) + "\n", encoding="utf-8")
            subprocess.run(["java", "-Xmx2g", "-Dfile.encoding=UTF-8", "-cp", str(run_dir / "classes"), "LearnScriptProbe",
                            libraries["engine"], str(run_dir / schema), schema, str(script), str(run_dir / "out")],
                           env=env, check="X" not in rows, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)

        for name, (schema, keys) in LAYOUTS.items():
            for last in LASTS:
                shutil.rmtree(run_dir / schema, ignore_errors=True)
                shutil.copytree(work / "tpl", run_dir / schema, symlinks=True, ignore=shutil.ignore_patterns("*.userdb"))
                shot = run_dir / "shot.txt"
                session(schema, [f"T\t{keys(code)}\t{text}" for code, text in [*PICKS[:-1], last]] + away + ["X"])
                session(schema, [f"S\t{shot}"])
                known = {key.split("\t")[1] for key in entries(shot)}
                count += 1
                lost = [text for _, text in [*PICKS[:-1], last] if text not in known]
                if lost:
                    bad += 1
                    print(f"{name}：没记住 {'、'.join(lost)}（最后选的是「{last[1]}」）")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
