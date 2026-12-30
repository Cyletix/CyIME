"""纠错的句子不能把打对的那句挤掉：14 键，真引擎，约十秒。

2026-12-30：选过一次「数字」以后打「正如本书序言中所说」，停一下首选成了「正日本数字严重缩水」（最后一键当成打错），打对的
那句整个列表都没有。原因：纠错的句子只和 Rime 自己凑的一句（征日本数字严重所说）比，没和词组模型、整句模型挑出来的那句比。
每条先选一次某个词，再打一句打对的话，停一下它要在第一个。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/slip_lead_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。新装就不在第一的那条量不了，会写明：12-30 用 1.16.14 完整版那一对
（t9_ngram-v11b-190m-v3 + t9_rerank-r7-pro）在改前复现。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

# 先选的词（读音、字），再打的话（读音、字）。
CASES = [("shuzi", "数字", "zhengrubenshuxuyanzhongsuoshuo", "正如本书序言中所说")]


def main() -> int:
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    work, bad = Path(sys.argv[1]).resolve(), 0
    schema, keys = LAYOUTS["14键"]
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(probe.ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(probe.ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        rows = [f"M\t新装\t{keys(code)}\t{text}" for _, _, code, text in CASES]
        for word_code, word, code, text in CASES:
            rows += [f"T\t{keys(word_code)}\t{word}", "N\t1", f"M\t选过{word}\t{keys(code)}\t{text}"]
        probe.run(work, run_dir, schema, "\n".join(rows) + "\n")
        done = [line.split("\t") for line in (run_dir / f"{schema}.out").read_text(encoding="utf-8").splitlines()]
    fresh = {row[3] for row in done if row[0] == "M" and row[1] == "新装" and row[4] == "1"}
    for row in done:
        if row[0] != "M" or row[4] == "1":
            continue
        if row[3] not in fresh:  # 这一对模型新装就不出这句，量不了
            if row[1] == "新装": print(f"量不了：装着的模型新装时 {row[3]} 就不在第一")
            continue
        bad += 1
        print(f"没过：{row[1]}，{row[3]} 在第 {row[4]}，首选 {row[5].split(' | ')[0]}")
    print("过" if not bad else f"{bad} 条没过")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
