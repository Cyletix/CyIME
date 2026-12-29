"""停在一个字中间（只打了它的头一个键），停一下首选前面的字不许变；打完的整句照旧排第一：26 键、14 键、九键，真引擎，约一分钟。

2026-12-27。「然后再帮找个餐馆」打到 guan 的 g 停一下，14 键首选以前是「…找个藏」：猜的那个字拿去和按键读满的句子比，常常比输。现在照
「这个键能起头的所有字加起来」算（cyime_rime/last_key.h，方案里的 last_key_begun）。
  打到一半    首选以前面的字开头（最后那个字是猜的，不看）
  打完的      首选就是它

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/midsyllable_check.py 工作目录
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
# 最后一个音节只打一个键；要的是它前面的字。
BEGUN = [("ran hou zai bang zhao ge can g", "然后再帮找个餐", "14键"), ("wo da suan shi zuo di tie c", "我打算是坐地铁", "14键"),
         ("neng bang wo zhao yi jia y", "能帮我找一家", "14键"), ("wo men ke yi huan g", "我们可以换", "14键"),
         ("ming tian wo men yi qi qu k", "明天我们一起去", ALL), ("ni xian zai fang bian j", "你现在方便", "26键 九键")]
WHOLE = [("ni chi fan le ma", "你吃饭了吗", ALL), ("zhe shi wo men jia de cai", "这是我们家的菜", ALL), ("wo ming tian qu bei jing a", "我明天去北京啊", "26键 14键"),
         ("ta men hai mei you lai", "他们还没有来", ALL), ("jin tian de tian qi zhen hao", "今天的天气真好", ALL), ("wo zhi dao le", "我知道了", ALL),
         # 2026-12-28：您（nin）打全了，不是「你」后面又打了一个 n：以前成了「你呢」，14 键还有「你吧」。
         # 2026-12-29：14 键上「家吧」和「款啊」是同一串键，「啊」不能当成任何以这个键开头的字。
         ("gei wo tui jian yi jia ba", "给我推荐一家吧", "14键"), ("bang wo tui jian yi jia ba", "帮我推荐一家吧", "14键"),
         ("hai xiang ma fan nin", "还想麻烦您", "26键 14键"), ("you wen ti zai wen nin", "有问题再问您", "26键"), ("dou hen shi he nin", "都很适合您", "26键 14键"),
         ("wo jue de hen shi he nin", "我觉得很适合您", "26键 14键"), ("you xu yao zai zhao nin", "有需要再找您", "26键"),
         ("wo men lai dui bi n", "我们来对比吧", "14键"), ("mei fa dui bi n", "没法对比吧", "14键")]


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
            for reading, text, where in BEGUN + WHOLE:
                if name in where:
                    rows += ["C", f"M\t1\t{keys(reading.replace(' ', ''))}\t{text}"]
            begun = {text for _, text, _ in BEGUN}
            for row in probe.run(work, run_dir, schema, "\n".join(rows) + "\n"):
                count += 1
                first = row[5].split(" | ")[0]
                right = first.startswith(row[3]) and len(first) == len(row[3]) + 1 if row[3] in begun else first == row[3]
                if not right:
                    bad += 1
                    print(f"{name} {row[2]} 要「{row[3]}{'…' if row[3] in begun else ''}」：{row[5]}")
                elif "-v" in sys.argv:
                    print(name, *row[2:], sep="\t")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
