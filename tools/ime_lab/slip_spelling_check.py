"""26 键全拼：字母刚好拼得成雾凇自动纠错的拼法（hzi = zhi 打反、zuh = zhu 打反、ton = tong 少打 g）时，两种读法都要在，真引擎，约十秒。

2026-12-28（#1319）。以前这类拼法和拼对的一样算，前一个字只打声母的读法整个被挡掉：hzi 只出「只、知、之」，「孩子」哪一页都没有。
现在按「手滑」打折（SpellingProperties::IsSlip）。
  只打声母    孩子 hzi、还在 hzai、组合 zuh：排第一；几个声母差不多常用的，前两个里要有
  真打反了    知道 hzidao、中国 zhognguo、明白 mignbai：照旧排第一
  少打一个 g  送给 songei、各种各样 gezhongeyang：照旧排第一。字母照字面也读得全（送诶、恶样），以前改的时候差点把这一种整个删掉
  省着打      东西 doxi、用户 yonhu：照旧排第一
  选过几次    只 hzi、桌 hzuo、冷 len：单个字让出了首位，选五次以内要回得来（以前选九次也回不来）

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/slip_spelling_check.py 工作目录 [-v]
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

import mixed_word_check as probe

FIRST = {"只打声母": "hzi 孩子|hzai 还在|hzuo 合作|zuh 组合|wodehzi 我的孩子|hziyijingshuile 孩子已经睡了",
         "真打反了": "hzidao 知道|hzidaole 知道了|hsenme 什么|hsi 是|hzende 真的|zhogn 中|zhognguo 中国|mignbai 明白|dagnran 当然",
         "少打一个 g": "songei 送给|yongan 勇敢|gongao 公告|konge 空格|gezhongeyang 各种各样|zhezhonganjue 这种感觉|"
                    "putongaozhong 普通高中|zhonganmao 重感冒|woxiangsongeita 我想送给他|tenai 疼爱|xinagai 相爱",
         "省着打": "doxi 东西|lon 龙|doshi 都是|yonhu 用户|xiton 系统"}
PICKED = "hzi 只|hzuo 桌|hse 社|len 冷|hzong 种|ceh 车|zuh 住|shuzih 数值"  # 各选五次
SECOND = {"只打声母": "hse 红色|sih 似乎", "少打一个 g": "tongan 同感|dongan 动感|zhongao 忠告"}  # 首选是照字面读得全的 同安、东岸、中澳


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    lines = [f"M\t{most} {kind}\t" + "\t".join(case.split()) for most, table in ((1, FIRST), (2, SECOND))
             for kind, cases in table.items() for case in cases.split("|")]
    learned = [case.split() for case in PICKED.split("|")]
    lines += [line for code, word in learned for line in (f"R\t5\t{code}\t{word}", f"M\t1 选过五次\t{code}\t{word}")]
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(probe.ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(probe.ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for row in probe.run(work, run_dir, "rime_ice", "\n".join(lines) + "\n"):
            if row[0] != "M":
                continue
            _, label, code, word, place, first = row
            most, kind = label.split(" ", 1)
            count += 1
            wrong = not 1 <= int(place) <= int(most)
            bad += wrong
            if wrong or "-v" in sys.argv:
                print(f"{kind}：打 {code} 要「{word}」，排第 {place}（应在前 {most}），前几个 {first}")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or count != len(lines) - len(learned) else 0


if __name__ == "__main__":
    raise SystemExit(main())
