"""地址连着打的固定检查：26 键、14 键、九键，真引擎，约一分钟（2026-12-28）。

  地址在前    苏州市虎丘区、苏州虎丘 连着打，首选就是它；写进句子里（我在……）也是
  不碍事      和地名同一串键、同一串声母的平常话照旧（见见 不成 吉安吉安，只打声母的常用词不让给地名）

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/address_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

LETTERS, NINE = ("26键", "14键"), ("九键",)
ALL = LETTERS + NINE
# 打的拼音、首选该是、看哪几种键盘。
CASES = [
    ("zhoushanshishengsixian", "舟山市嵊泗县", ALL), ("suzhoushihuqiuqu", "苏州市虎丘区", ALL), ("suzhouhuqiu", "苏州虎丘", ALL),
    ("jiangmentaishanshi", "江门台山市", ALL), ("shangraoshidexingshi", "上饶市德兴市", ALL),
    ("guangdongshengshenzhenshinanshanqu", "广东省深圳市南山区", ALL),
    ("wozaizhoushanshishengsixian", "我在舟山市嵊泗县", ("14键", "九键")), ("chengdupiduqu", "成都郫都区", LETTERS),
    # 照旧的。
    ("jianjian", "见见", ("26键",)), ("jianjian", "捐款", ("14键",)), ("women", "我们", ALL), ("shenzhen", "深圳", ALL), ("hangzhou", "杭州", ALL),
    ("jieshao", "介绍", ALL), ("bzdl", "不知道了", ("26键",)), ("mingtianjian", "明天见", ALL)]


def main() -> int:
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(probe.ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(probe.ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for name, (schema, keys) in LAYOUTS.items():
            rows = [row for code, word, where in CASES if name in where for row in ("C\t", f"M\t1\t{keys(code)}\t{word}")]
            for _, _, code, word, place, first in probe.run(work, run_dir, schema, "\n".join(rows) + "\n"):
                count += 1
                if place != "1":
                    bad += 1
                    print(f"{name} {code} 的「{word}」排第 {place}：{first}")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
