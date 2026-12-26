"""没打全的词停一下也看前面的字：26 键、14 键、九键，真引擎，约一分钟（2026-12-27）。

一个词一个词打的人多半不打全：明天 只打 mingt、mt。以前这样打停多久首选都是最常用的那个，前面的字一点不看。看三件事：
  看前文      同样几个键，前面的字不同，首选跟着变；儿化只打一个 r 的（那儿 nar、事儿 shir）也一样
  不碍事      打全的词照旧排第一；没有前文时照旧；两种都通的不换（习惯了盲打的）
  学得会      选过三次的，在同一处、在别处再打都还是它

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/initials_check.py 工作目录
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
# 前面的字、打的、想要的、哪几种键盘。
AFTER = [("这两天都没有", "shij", "时间", ALL), ("我在银行", "shangb", "上班", ALL), ("我们学校的", "laos", "老师", ALL),
         ("今天我请你", "chif", "吃饭", "26键"), ("外面下雨了记得带", "yus", "雨伞", "26键 九键"), ("晚上一起去看", "diany", "电影", ALL), ("他昨天感冒去了", "yiy", "医院", ALL),
         ("这道题我不", "zhid", "知道", ALL), ("上课要认真听", "laos", "老师", "26键 14键"), ("我大学学的是", "jinr", "金融", "26键 14键"), ("帮我倒一杯", "kaf", "咖啡", "26键 14键"),
         ("今天我请你", "cf", "吃饭", "26键"), ("晚上一起去看", "dy", "电影", "26键 14键"), ("我们学校的", "ls", "老师", "26键"), ("他昨天感冒去了", "yy", "医院", "26键 14键"),
         ("这两天都没有", "sj", "时间", "26键 14键"), ("你到底有什么", "shir", "事儿", "26键"), ("钥匙就放", "zainar", "在那儿", ALL), ("你家住", "zainar", "在哪儿", ALL)]
KEPT = [("我明天要去", "shanghai", "上海", ALL), ("这是我的", "shouji", "手机", ALL), ("我想吃", "pingguo", "苹果", ALL), ("我们一起", "chifan", "吃饭", ALL),
        ("这家店的", "pingfen", "评分", ALL), ("我们去", "canguan", "餐馆", ALL)]
NOTHING = [("wm", "我们", "26键"), ("shenm", "什么", "26键 14键"), ("zenm", "怎么", "26键 14键"), ("women", "我们", ALL)]
# 选过三次的（前面的字、打的、选哪个，首选本来是别的），再在同一处、别处打。
LEARN = [("晚上一起去看", "dy", "钓鱼", "好的那我们就", "26键 14键"), ("我在公司", "kh", "客户", "好的那我们就", "26键 14键"), ("我们明天", "jh", "计划", "他说的是", "26键 14键")]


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
            for before, code, text, where in AFTER + KEPT:
                if name in where:
                    rows += [f"C\t{before}", f"M\t{before}\t{keys(code)}\t{text}"]
            rows.append("C")
            rows += [f"M\t\t{keys(code)}\t{text}" for code, text, where in NOTHING if name in where]
            for before, code, text, elsewhere, where in LEARN:
                if name in where:
                    rows += [f"C\t{before}", f"R\t3\t{keys(code)}\t{text}", f"M\t{before}\t{keys(code)}\t{text}",
                             f"C\t{elsewhere}", f"M\t{elsewhere}\t{keys(code)}\t{text}"]
            for _, before, code, word, place, first in probe.run(work, run_dir, schema, "\n".join(rows) + "\n"):
                count += 1
                if place != "1":
                    bad += 1
                if place != "1" or "-v" in sys.argv:
                    print(f"{name} {before}【{word}】打 {code}：排第 {place}，前几个 {first}")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
