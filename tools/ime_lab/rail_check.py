"""九键在左栏点过读音，停一下后面的整句、词仍要是想打的那个：真引擎，约半分钟。

2026-12-25。以前点了读音编码里就有了字母（qing'426789），拼句那一步当成不是九键：两个模型不挑整句，也不看前文，
本来对的长句点一下就变错（请告诉我这个景点的评分 → 这个经典的……）。
  M  打完、点前 N 个字的读音、停一下，排第一
  剩  点前 0～2 个字的读音，再点一个只盖住一部分的候选，剩下的键一个不多一个不少（2026-12-27，RailPickProbe.java）
  读  点前 1～3 个字的读音，前 30 个候选没有停在点过的读音中间的，点停在前面某个读音末尾的，后面点过的读音都还在（2026-12-27，RailMatchProbe.java）
  改  光标移回编码中间改过一个键，再点前一截的候选，后面的键都在，退格一次撤得回来（同一个程序）
  列  左栏列的读音，按着的键拼得出来；开着「九键打字时纠错」时只许差按偏的那一个键，而且按偏的词的读音要在（2026-12-29，RailListProbe.java）
  声  剩下的键以 94、24、74 开头时左栏有 zh、ch、sh，点了以后要的词在、选了剩下的键对（#1399，2026-12-31，RailInitialProbe.java）

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/rail_check.py 工作目录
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
# 点几个读音，前面的字（没有写 -），想打的，拼音。
CASES = [
    (1, "", "请告诉我这个景点的评分是多少", "qing gao su wo zhe ge jing dian de ping fen shi duo shao"),
    (1, "", "明天女儿放学有点时间", "ming tian nv er fang xue you dian shi jian"),
    (1, "", "家里来人了", "jia li lai ren le"),
    (1, "", "价格是多少", "jia ge shi duo shao"),
    (1, "", "能不能帮我找个酒店住宿", "neng bu neng bang wo zhao ge jiu dian zhu su"),
    (3, "", "之间的景点游玩", "zhi jian de jing dian you wan"),
    (3, "", "我跟男朋友想出去游玩", "wo gen nan peng you xiang chu qu you wan"),
    (1, "可以游玩的", "时间是", "shi jian shi"),
    (1, "这家", "店还", "dian hai"),
    (1, "倒是", "有呢", "you ne"),
    (1, "推荐一家餐馆", "用餐", "yong can"),
    # 儿化只打一个 r（2026-12-26）：点了前面的读音，后面数字的「这儿」照样算打全。
    (1, "", "在这儿等我", "zai zher deng wo"),
    (1, "", "我一会儿去", "wo yi huir qu"),
]

# 剩下的键（中间有一个字只打声母）：以前选「参观商」「推荐中」多留一个 4，「长安」多吃两个键，「我的偶像」把后面的键全丢了。
LEFT = ["can guan ping fen k yi da dao", "tui jian yi jia ren j xiao fei shi", "di yi y you dao de", "wo dou y xiu mei shui le",
        "can guan y shi liang ge", "ta dao ni men j wen shen me zui", "jia ge y xie gui"]

# 读音对得上：以前点了 gan、jue 还列「柑橘 gan ju」，点 que、shi、hen 后选「去恶 qu e」把 shi 也吃掉。
MATCH = ["gan jue fen shu you dian di", "que shi hen duo", "ting shuo guo de", "bu yuan de di fang", "liao jie ta de fen si",
         "wo song ni hui jia"]

# 左栏列什么。1.16.14 把每个候选的第一个音节都放上来：打「我们」最上面是 yong、zong，打 smshi 最上面是 shen，点下去吃掉后面的键。
LIST = ["wo men|我们", "tu dou|土豆", "zhu dong|主动", "gu ding|固定", "hu die|蝴蝶", "ao men|澳门", "ni hao|你好", "jin tian|今天",
        "s m s hi|什么时候", "s bu s|是不是", "z h r m g h g|中华人民共和国", "w z bu zhi dao|我真不知道", "x z q na li|现在去哪里"]
# 开着打字时纠错：按偏一个键打出来、首选就是那个词的，它的读音要在左栏。
SLIPPED = [("95424", "我还", "wo|2"), ("733546", "森林", "sen|3"), ("466558", "工具", "gong|4"), ("845634", "天地", "tian|4"),
           ("976934", "因为", "yin|3"), ("866558", "痛苦", "tong|4"), ("29649426", "从小", "cong|4")]

# zh、ch、sh 两个键当一个声母（#1399）：键、依次点的读音、要的词、选了以后该剩的键（- 没有）。以前左栏没有 sh，点了选「我是」还剩一个 4。
INITIALS = [("9674", "wo'sh", "我是", "-"), ("9674", "wo'sh", "我说", "-"), ("967494", "wo'sh'zh", "我说着", "-"),
            ("967494", "wo'sh'zh", "我是", "94"), ("967494", "wo'sh'zh", "我", "7494"), ("7496", "sh'wo", "是我", "-"),
            ("9474", "zh'sh", "真是", "-"), ("2474", "ch'sh", "出手", "-"), ("42674", "hao'sh", "好事", "-"),
            ("426749484", "hao'sh'zh", "好事", "9484"), ("74", "sh", "是", "-")]


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    work, bad = Path(sys.argv[1]).resolve(), 0
    libraries = json.loads((work / "paths.json").read_text(encoding="utf-8"))
    env = {**os.environ, "LC_ALL": "C.UTF-8", "LD_LIBRARY_PATH": ":".join(libraries.values())}
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run = Path(directory)
        classes = run / "classes"
        classes.mkdir()
        lab = ROOT / "tools/ime_lab"
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(classes), str(lab / "android_replay/RimeEngine.java"),
                        str(lab / "host_replay/T9MixedLearnProbe.java"), str(lab / "public_eval/SentenceEvalProbe.java")],
                       check=True, stderr=subprocess.DEVNULL)
        for count in sorted({case[0] for case in CASES}):
            cases = [case for case in CASES if case[0] == count]
            rows = ["id\ttext\tpinyin\tflypy\tgroup\tcontext"]
            for number, (_, before, text, pinyin) in enumerate(cases):
                syllables = pinyin.split()  # 双拼那一列九键用不上，只看长度。
                rows.append(f"{number}\t{text}\t{chr(39).join(syllables)}\t{'xx' * len(syllables)}\t-\t{before}")
            (run / "cases.tsv").write_text("\n".join(rows) + "\n", encoding="utf-8")
            user = run / "user"
            shutil.copytree(work / "tpl", user, symlinks=True)
            result = subprocess.run(["java", "-Xmx1g", f"-Drail.count={count}", "-Dfile.encoding=UTF-8", "-cp", str(classes),
                                     "SentenceEvalProbe", libraries["engine"], str(user), str(run / "cases.tsv"),
                                     str(run / "out.tsv"), "t9_pinyin", "0/1"], env=env, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            shutil.rmtree(user)
            if result.returncode:
                raise SystemExit(result.stdout.decode("utf-8", "replace")[-2000:])
            for line, case in zip((run / "out.tsv").read_text(encoding="utf-8").splitlines(), cases, strict=True):
                row = line.split("\t")
                if row[10] != "1":
                    bad += 1
                    print(f"{case[1]}｜{case[2]}：点了 {count} 个读音，排第 {row[10]}，首选 {row[11]}（{row[12]}）")
                elif "-v" in sys.argv:
                    print(count, case[1], case[2], row[12], sep="\t")
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-cp", str(classes), "-d", str(classes), str(lab / "host_replay/RailPickProbe.java")],
                       check=True, stderr=subprocess.DEVNULL)
        user = run / "user"
        shutil.copytree(work / "tpl", user, symlinks=True)
        digits = lambda letters: "".join("22233344455566677778889999"[ord(c) - 97] for c in letters)
        (run / "left.tsv").write_text("".join(f"{digits(line.replace(' ', ''))}\t{line.replace(' ', chr(39))}\n" for line in LEFT), encoding="utf-8")
        result = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(classes), "RailPickProbe", libraries["engine"], str(user),
                                 str(run / "left.tsv")], env=env, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        rows = result.stdout.decode("utf-8", "replace").splitlines()
        total = next((row.split() for row in rows if row.startswith("TOTAL ")), None)
        if not total or int(total[1]) < 100:
            raise SystemExit("剩下的键那几条没跑完")
        print(*[row for row in rows if row.startswith("BAD ")][:10], f"剩下的键：{int(total[1]) - int(total[3])} / {total[1]} 条对", sep="\n")
        left_wrong = int(total[3])
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-cp", str(classes), "-d", str(classes), str(lab / "host_replay/RailMatchProbe.java")],
                       check=True, stderr=subprocess.DEVNULL)
        shutil.rmtree(user)
        shutil.copytree(work / "tpl", user, symlinks=True)
        (run / "match.tsv").write_text("".join(f"{digits(line.replace(' ', ''))}\t{line.replace(' ', chr(39))}\n" for line in MATCH), encoding="utf-8")
        result = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(classes), "RailMatchProbe", libraries["engine"], str(user),
                                 str(run / "match.tsv")], env=env, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        rows = result.stdout.decode("utf-8", "replace").splitlines()
        total = next((row.split() for row in rows if row.startswith("TOTAL ")), None)
        if not total or int(total[2]) < 200:
            raise SystemExit("读音对得上那几条没跑完")
        print(*[row for row in rows if row.startswith(("INSIDE ", "LEFT "))][:10],
              f"候选停在读音中间：{total[4]} / {total[2]}；点前面的读音，剩下的不对：{total[10]} / {total[8]}", sep="\n")
        print(*[row for row in rows if row.startswith(("SHORT ", "FLICK ", "EDITED "))], f"编码中间改过再选前一截，后面的键不对：{total[16]} / {total[14]}", sep="\n")
        left_wrong += int(total[4]) + int(total[10]) + int(total[12]) + int(total[16])
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-cp", str(classes), "-d", str(classes), str(lab / "host_replay/RailListProbe.java")],
                       check=True, stderr=subprocess.DEVNULL)
        typed = [(digits(letters.replace(" ", "")), word, "-") for letters, word in (case.split("|") for case in LIST)]
        for neighbor, cases in (("false", typed), ("true", typed + SLIPPED)):
            shutil.rmtree(user)
            shutil.copytree(work / "tpl", user, symlinks=True)
            (run / "list.tsv").write_text("".join("\t".join(case) + "\n" for case in cases), encoding="utf-8")
            result = subprocess.run(["java", f"-Dneighbor={neighbor}", "-Dfile.encoding=UTF-8", "-cp", str(classes), "RailListProbe", libraries["engine"],
                                     str(user), str(run / "list.tsv")], env=env, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
            rows = result.stdout.decode("utf-8", "replace").splitlines()
            total = next((row.split() for row in rows if row.startswith("TOTAL ")), None)
            if not total or int(total[1]) != len(cases):
                raise SystemExit("左栏列的读音那几条没跑完")
            print(*[row for row in rows if row.startswith(("ODD ", "MISS "))],
                  f"左栏的读音（打字时纠错{'开' if neighbor == 'true' else '关'}）：对不上的 {total[3]}，该有没有的 {total[5]} / {total[1]}", sep="\n")
            left_wrong += int(total[3]) + int(total[5])
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-cp", str(classes), "-d", str(classes), str(lab / "host_replay/RailInitialProbe.java")],
                       check=True, stderr=subprocess.DEVNULL)
        shutil.rmtree(user)
        shutil.copytree(work / "tpl", user, symlinks=True)
        (run / "initials.tsv").write_text("".join("\t".join(case) + "\n" for case in INITIALS), encoding="utf-8")
        result = subprocess.run(["java", "-Dfile.encoding=UTF-8", "-cp", str(classes), "RailInitialProbe", libraries["engine"], str(user),
                                 str(run / "initials.tsv")], env=env, stdout=subprocess.PIPE, stderr=subprocess.DEVNULL)
        rows = result.stdout.decode("utf-8", "replace").splitlines()
        total = next((row.split() for row in rows if row.startswith("TOTAL ")), None)
        if not total or int(total[1]) != len(INITIALS):
            raise SystemExit("zh、ch、sh 那几条没跑完")
        print(*[row for row in rows if row.startswith("BAD ")], f"左栏的 zh、ch、sh：{int(total[1]) - int(total[3])} / {total[1]} 条对", sep="\n")
        left_wrong += int(total[3])
    print(f"{len(CASES) - bad} / {len(CASES)} 条对")
    bad += left_wrong
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
