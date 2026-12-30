"""逐字选出来的词，长按删除一次就和没选过一样：26 键、14 键、九键，真引擎，约一分钟。

2026-12-30。逐字选「刘紫陌」时，除了整个词，还按前面的字记下「刘后面是紫、刘紫后面是陌」，人名又替「皓宇」这种名字记一次。
忘掉只删整个词的话，它马上又拼回来，再删也没用。每个词看四步的名次：没选过、逐字选过两次、删一次、（人名）只打名字。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/forget_check.py 工作目录 [-v] [--picks N]
--picks：每个词逐字选几次再删（默认 2，要和没选过一样）。多于 2 次时只要求删一次以后不再排第一、只打名字回到原样：
选过四次以上的人名以前删一次还会拼回来（2026-12-30）。
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

# 编码、逐字选的几段、（人名）只打名字的编码和那个名字
WORDS = [("chenhaoyu", "陈 皓 宇", "haoyu", "皓宇"), ("liuzimo", "刘 紫 陌", "zimo", "紫陌"),
         ("wangyuchen", "王 煜 晨", "yuchen", "煜晨"), ("lijingxuan", "李 璟 萱", "jingxuan", "璟萱"),
         ("xiaomajiu", "小 马 酒", "", ""), ("dajiangyou", "大 酱 油", "jiangyou", "酱油")]


def main() -> int:
    args = [a for a in sys.argv[1:] if a != "-v"]
    picks = 2
    if "--picks" in args:
        at = args.index("--picks")
        picks = int(args[at + 1])
        del args[at:at + 2]
    if len(args) != 1:
        raise SystemExit(__doc__)
    work, bad, count, skipped = Path(args[0]).resolve(), 0, 0, []
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(probe.ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(probe.ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for name, (schema, keys) in LAYOUTS.items():
            rows = []
            for code, parts, rest, given in WORDS:
                look = [f"M\t看\t{keys(code)}\t{parts.replace(' ', '')}"] + ([f"M\t名\t{keys(rest)}\t{given}"] if rest else [])
                pick = f"B\t{keys(code)}\t{parts}"
                rows += look + [pick] * picks + look + [f"D\t{keys(code)}\t{parts.replace(' ', '')}"] + look
            # 自己单独选过的名字不跟着忘
            alone = f"B\t{keys('haoyu')}\t皓宇"
            look = f"M\t名\t{keys('haoyu')}\t皓宇"
            rows += [alone, alone, alone, look, f"B\t{keys('chenhaoyu')}\t陈 皓 宇", f"D\t{keys('chenhaoyu')}\t陈皓宇", look]
            probe.run(work, run_dir, schema, "\n".join(rows) + "\n")
            done = [line.split("\t") for line in (run_dir / f"{schema}.out").read_text(encoding="utf-8").splitlines()]
            if "-v" in sys.argv:
                print("\n".join("\t".join(line) for line in done))
            at = 0
            for code, parts, rest, given in WORDS:
                n, text = 2 if rest else 1, parts.replace(" ", "")
                part = done[at:at + 3 * n + picks + 1]
                at += 3 * n + picks + 1
                if not all(line[3] for line in part if line[0] == "B"):
                    skipped.append(f"{name} {text}")  # 这种键盘的列表里没有那个单字
                    continue
                places = [int(line[4]) for line in part if line[0] == "M"]
                fresh, learned, after = places[:n], places[n:2 * n], places[2 * n:]
                back = next(line[3] for line in part if line[0] == "D")
                count += 1
                # 选过很多次时，单独选过的 酒、马 这些单字自己也学到了，整句可能还拼得出来：只要求它不再排第一，名字照旧要回到原样
                right = after == fresh if picks <= 2 else (after[0] != 1 or fresh[0] == 1) and after[1:] == fresh[1:]
                bad += not right
                print(f"{'过  ' if right else '没过'} {name} {text}：没选过 {fresh}，选过 {learned}，删一次（返回 {back}）{after}")
            tail = done[at:]
            if all(line[3] for line in tail if line[0] == "B"):
                count += 1
                before, after = (int(line[4]) for line in tail if line[0] == "M")
                right = 0 < after <= before
                bad += not right
                print(f"{'过  ' if right else '没过'} {name} 自己单独选过的 皓宇：第 {before}，选过又删掉 陈皓宇 以后第 {after}")
    print(f"{count - bad} / {count} 条对" + (f"；选不到单字、没比的：{'、'.join(skipped)}" if skipped else ""))
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
