"""打错一个词、退格删掉、原样重打（#1437）：首选从打完那一下起就定下来，停一下不再换。真引擎，约两分钟。

2027-01-01（1.16.14 的毛病）：刚删掉的那个先排第一，停一下才挪到第二，看着就是跳了一下。
每条：光标前的字，拼音，刚删掉的。删掉的先在同一处照候选上屏一遍，学习开着，和真用时一样；再重打。看三样：
  1. 打完那一下的首选和停一下以后一样；
  2. 刚删掉的没有从候选里消失（删过头的人要它），在前三个里；
  3. 它后面或前面还有别的整句可选，不是只剩它一个；
  4. 重打出来的又不对、再删再打：第一次删掉的那个不回到第一。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/retype_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

ROOT = Path(__file__).resolve().parents[2]
SCHEMAS = ("t9_pinyin", "pinyin_14jian", "rime_ice")
CASES = [
    ("我们下午去", "can guan", "参观"),
    ("我们下午去", "can guan", "餐馆"),
    ("你有", "shi jian", "事件"),
    ("这个", "jia ge", "价格"),
    ("帮我查一下", "di zhi", "地质"),
    ("我知道", "ta shi", "他是"),
    ("这首歌还", "hen hao", "很好"),
    ("附近有", "can guan ma", "餐馆吗"),
    ("您推荐的", "jing dian ma", "景点吗"),
    ("酒店的", "ping fen gao ma", "评分高吗"),
    ("还想在酒店周边找", "yi ge ren jin", "一个人进"),
    ("昨天", "ta gei wo da dian hua", "他给我打电话"),
    # 前面没字的空框、刚打完标点（2027-01-02：上面每条都有前文，没照出来：这里停下来本来不挑词，删掉重打还是跳）。
    ("", "shi jian", "时间"),
    ("", "di zhi", "地址"),
    ("", "shou dao", "收到"),
    ("", "zai jia", "在家"),
    ("好的，", "jia ge", "价格"),
    ("好的，", "zuo wan", "昨晚"),
    # 发完一条、空框里打的头一个词：前文是上一条消息（PreviousMessage.kt）。键盘删光以后要给一字不差的同一份，这里只查引擎这一半。
    ("晚上几点到\x1d", "shi jian", "时间"),
    ("你把定位发我\x1d", "di zhi", "地址"),
    ("东西放门口了\x1d", "shou dao", "收到"),
    ("今天还去公司吗\x1d", "zai jia", "在家"),
]


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    work, bad, seen, led = Path(sys.argv[1]).resolve(), 0, 0, set()
    libraries = json.loads((work / "paths.json").read_text(encoding="utf-8"))
    env = {**os.environ, "LC_ALL": "C.UTF-8", "LD_LIBRARY_PATH": ":".join(libraries.values())}
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run = Path(directory)
        classes, user, lab = run / "classes", run / "user", ROOT / "tools/ime_lab"
        classes.mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(classes), str(lab / "android_replay/RimeEngine.java"),
                        str(lab / "host_replay/T9MixedLearnProbe.java"), str(lab / "public_eval/SentenceEvalProbe.java")],
                       check=True, stderr=subprocess.DEVNULL)
        rows = ["id\ttext\tpinyin\tflypy\tgroup\tcontext"]
        for number, (before, pinyin, removed) in enumerate(CASES):
            syllables = pinyin.split()  # 双拼那一列这里用不上，只看长度。
            rows.append(f"{number}\t{removed}\t{chr(39).join(syllables)}\t{'xx' * len(syllables)}\t-\t{before}\x1c\x1c{removed}")
        (run / "cases.tsv").write_text("\n".join(rows) + "\n", encoding="utf-8")
        for schema, twice in [(name, more) for name in SCHEMAS for more in (False, True)]:
            shutil.copytree(work / "tpl", user, symlinks=True)
            result = subprocess.run(["java", "-Xmx1g", "-Dremoved.learned=true", "-Dstages=true", "-Dpause.each=true", f"-Dremoved.twice={str(twice).lower()}",
                                     "-Dfile.encoding=UTF-8", "-cp", str(classes),
                                     "SentenceEvalProbe", libraries["engine"], str(user), str(run / "cases.tsv"),
                                     str(run / "out.tsv"), schema, "0/1"], env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            shutil.rmtree(user)
            if result.returncode:
                raise SystemExit(result.stdout.decode("utf-8", "replace")[-2000:])
            for line, (before, pinyin, removed) in zip((run / "out.tsv").read_text(encoding="utf-8").splitlines(), CASES, strict=True):
                row = line.split("\t")
                at_once, paused, top = row[-1], row[5], row[6].split("|")
                whole = [text for text in top[:3] if len(text) == len(removed)]
                if twice:
                    seen += 1
                    wrong = at_once == removed or paused == removed
                    # 本来就没换（两个模型都认定是它）的，第二次删的还是它，不算。
                    kept = before + pinyin + schema in led
                    bad += wrong and not kept
                    if wrong and not kept:
                        print(f"{schema} {before}【{pinyin}】删掉 {removed}、又删掉重打出来的：打完 {at_once}，停后 {row[6]}  ← 第一次删掉的又排第一")
                    continue
                if paused == removed:
                    led.add(before + pinyin + schema)
                wrong = [why for why, yes in (("停一下首选换了", at_once != paused), ("删掉的不在前三个里", removed not in top[:3]),
                                              ("没有别的可选", len(whole) < 2)) if yes]
                seen += 1
                bad += bool(wrong)
                if wrong or "-v" in sys.argv:
                    print(f"{schema} {before}【{pinyin}】删掉 {removed}：打完 {at_once}，停后 {row[6]}{'  ← ' if wrong else ''}{'，'.join(wrong)}")
    print(f"{seen - bad} / {seen} 条对")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
