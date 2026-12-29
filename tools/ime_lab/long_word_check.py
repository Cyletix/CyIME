"""单打三个字以上的词的固定检查：26 键、14 键、九键，真引擎，约一分钟（2026-12-27）。

  词在前      反对党、微信支付 这些词典里有的词，不被临时拼出来的话（但对方）或少见的同音词（微信之父）顶掉
  不碍事      一段话的开头常说的（公司是）、人名（李建平）、标点后面的（下雨，但对方）照旧

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/long_word_check.py 工作目录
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
# 前文（None：什么都没有）、打的拼音、第一个该是、看哪几种键盘。
CASES = [
    (None, "huiminjie", "回民街", ALL), (None, "zuobiaozhou", "坐标轴", LETTERS),
    (None, "wushenqi", "乌审旗", ("26键",)), (None, "enshishi", "恩施市", ("26键",)), (None, "zhinengti", "智能体", ("14键", "九键")),
    (None, "basike", "巴斯克", NINE), (None, "zhongnanhai", "中南海", NINE), (None, "xiuxishi", "休息室", NINE), (None, "zongzhihui", "总指挥", NINE),
    (None, "ganlanyou", "橄榄油", NINE), (None, "lvlibiao", "履历表", NINE), (None, "ganxibao", "干细胞", NINE),
    (None, "duodeduo", "多得多", NINE), (None, "shisange", "十三个", NINE),
    # 读音一样的，更常说的在前。
    (None, "weixinzhifu", "微信支付", LETTERS), (None, "feierzijiang", "菲尔兹奖", LETTERS), (None, "neimenggugaoyuan", "内蒙古高原", LETTERS),
    # 四个字的成语、常用词打全了，停一下不被「最后一个字才打了头一个键」的句子换掉（等你一起回、可不可以给，2026-12-28）。
    (None, "fengmiyishi", "风靡一时", NINE), (None, "lebukezhi", "乐不可支", NINE), (None, "feiyangbahu", "飞扬跋扈", NINE),
    (None, "chuantongyiqi", "串通一气", NINE), (None, "kuxinguyi", "苦心孤诣", NINE),
    # 照旧的：开头常说的、人名、标点后面。
    (None, "gongsishi", "公司是", LETTERS), (None, "yuyanshi", "语言是", LETTERS), (None, "lijianping", "李建平", NINE), (None, "liyuxin", "李雨欣", NINE),
    ("今天下雨，", "danduifang", "但对方", NINE)]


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
            rows = []
            for before, code, word, where in CASES:
                if name in where:
                    rows += [f"C\t{before or ''}", f"M\t1\t{keys(code)}\t{word}"]
            for _, _, code, word, place, first in probe.run(work, run_dir, schema, "\n".join(rows) + "\n"):
                count += 1
                if place != "1":
                    bad += 1
                    print(f"{name} {code} 的「{word}」排第 {place}：{first}")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
