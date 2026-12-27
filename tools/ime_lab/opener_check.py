"""一句话开头叫人、应一声，后面没打逗号的固定检查：妈你吃了吗、行了别说了。26 键、14 键、九键，真引擎，约一分钟（2026-12-28）。

整句模型是照标点切开的句子训的，几乎没见过「妈」后面紧跟着「你」，以前 26 键打 manichilema 首选是「吗你吃了吗」。现在这样的句子
也照「妈，你吃了吗」分开读一遍（librime-t9/src/clause_opener.h）。
  开头认得    首选就是它，不是同音、同键的别的字（吗你吃了吗、嘤嘤嘤可以了、为你好）
  不碍事      开头的键和它们一样的平常句照旧：哪个更便宜、的附近有酒店吗、十二月二十八号到期

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/opener_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

ALL = "26键 14键 九键"
# 前文（空：另起一句，写成一个空格，探针把空的当成不知道）、打的拼音、首选该是、看哪几种键盘。
CASES = [
    ("", "ma ni chi le ma", "妈你吃了吗", "26键 14键"), ("", "ma wo dao le", "妈我到了", "26键"), ("", "ma wo xiang chi hong shao rou", "妈我想吃红烧肉", "26键 14键"),
    ("", "ba ni zai na", "爸你在哪", "26键"), ("好的，", "ma ni chi le ma", "妈你吃了吗", "26键 14键"),
    ("", "xing xing xing wo zhi dao le", "行行行我知道了", ALL), ("", "xing le bie shuo le", "行了别说了", ALL),
    ("", "en en zhi dao le", "嗯嗯知道了", ALL), ("", "en en hao de", "嗯嗯好的", ALL),
    # 开头的键一样、不是叫人也不是应答的。
    ("", "na ge geng pian yi", "哪个更便宜", "26键"), ("", "de fu jin you jiu dian ma", "的附近有酒店吗", "14键"), ("", "shi er yue er shi ba hao dao qi", "十二月二十八号到期", ALL),
    ("", "xing le gei wo da dian hua", "醒了给我打电话", "26键"), ("", "hai cha yi ge qian ming", "还差一个签名", ALL), ("", "hai cha shi fen zhong xia ban", "还差十分钟下班", ALL),
    ("", "hai cha yi ge mei dao", "还差一个没到", ALL), ("", "wu wu de hua jiu qian zi", "无误的话就签字", "26键"), ("", "qu qu kuai di", "去取快递", "14键"),
    ("", "wo zhi dao le", "我知道了", ALL), ("", "ming tian wo men yi qi qu", "明天我们一起去", ALL),
    ("", "zhe shi wo men jia de cai", "这是我们家的菜", ALL)]


def main() -> int:
    if len(sys.argv) < 2:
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
            for before, reading, text, where in CASES:
                if name in where:
                    rows += [f"C\t{before or ' '}", f"M\t1\t{keys(reading.replace(' ', ''))}\t{text}"]
            for row in probe.run(work, run_dir, schema, "\n".join(rows) + "\n"):
                count += 1
                if row[4] != "1":
                    bad += 1
                    print(f"{name} {row[2]} 的「{row[3]}」排第 {row[4]}：{row[5]}")
                elif "-v" in sys.argv:
                    print(name, *row[2:], sep="\t")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
