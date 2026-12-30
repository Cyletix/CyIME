"""九键、14 键打到一半的词，选过以后还在不在前几个：真引擎，约半分钟。

2026-12-30：九键 63448 新装首选「美国」（最后一个键还没打），选过两次打全了的「美股」以后「美国」掉到第 50，再选它多少次都回不来；
6232 选过「马达」以后「麻烦」整个没有。14 键 QOmE 新装第三是「我们」，选过三次「我么」以后整个没有。原因两处：候选整理只给
打全了的那句留第二的位置；14 键停一下只要首选是选过的词，就不再补没打完的词。
每条：新装看一眼，把短的词选三次，再看一眼。没打完的词新装排在前几个，选过以后九键要在前两个、14 键要在前三个。
14 键最后一个字只打声母的词，选了首选，它还得是首选。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/half_typed_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。装着的模型新装就不把它放前面的那条量不了，不算没过，会写明。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

# 打的字母（少最后一个）、打全了的短词（可以几个，依次各选三次）、没打完的词。
NINE = [("meigu", "美股", "美国"), ("xiexi", "这一", "谢谢"), ("zhida", "直达", "知道"), ("mafa", "马达", "麻烦"), ("gongzu", "公寓", "工作"),
        ("biere", "别惹", "别人"), ("pinggu", "评估", "苹果"), ("yanjin", "严谨", "眼睛"), ("yinyu", "心虚", "音乐"),
        ("daji", "打击 大力", "大家"), ("manma", "难吗 谩骂", "慢慢"), ("zheyan", "写完 遮掩", "这样"),
        ("qingkuangyic", "情况异常", "情况异常")]  # 选的就是它自己，以前选一次掉到第 64
FOURTEEN = [("wome", "我么 我呢", "我们"), ("rugu", "入股", "如果"), ("haoxian", "好险", "好像"), ("biere", "别惹", "别人"), ("houla", "够啦", "后来"),
            ("zaoshan", "凿山", "早上"), ("tuijia", "腿甲", "推荐")]
# 14 键：最后一个字只打声母，选的就是首选，选过以后还得是首选（2026-12-30：选一次「吉林省」，首选成了「库露娜」，它自己第 10）。
FIRST = [("jilins", "吉林省", "吉林省"), ("shejis", "设计师", "设计师"), ("ziranh", "自然会", "自然会"), ("niur", "牛肉", "牛肉"), ("yaor", "要让", "要让")]
PLACES = (("九键", 2, NINE), ("14键", 3, FOURTEEN), ("14键", 1, FIRST))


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
        for number, (name, most, cases) in enumerate(PLACES):
            schema, keys = LAYOUTS[name]
            rows = []
            for code, short, word in cases:
                typed = keys(code)
                rows += [f"M\t新装\t{typed}\t{word}", *(f"R\t3\t{typed}\t{one}" for one in short.split()), f"M\t选过\t{typed}\t{word}"]
            each = run_dir / str(number)
            each.mkdir()
            (each / "classes").symlink_to(run_dir / "classes")
            done = probe.run(work, each, schema, "\n".join(rows) + "\n")
            for (code, short, word), fresh, after in zip(cases, done[::2], done[1::2]):
                if not 1 <= int(fresh[4]) <= most:
                    print(f"量不了：{name} {fresh[2]} 新装「{word}」在第 {fresh[4]}")
                    continue
                count += 1
                if not 1 <= int(after[4]) <= most:
                    bad += 1
                    print(f"没过：{name} {after[2]} 选过三次「{short}」以后「{word}」在第 {after[4]}，应在前 {most}：{after[5]}")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
