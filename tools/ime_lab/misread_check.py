"""照误读、口语读音打的词的固定检查：26 键、14 键、九键，真引擎，约一分钟（2026-12-26）。

词和规则在 tools/dictionaries/misread/。看两件事：
  打得出      东莞 dong wan、着急 zhuo ji、这个 zhei ge 这些排在前几个；写进句子里是首选
  不碍事      撞上同一串键的常用词、读对的那个还是第一（化学 / 滑雪这类不受影响）

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/misread_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。2026-12-26 改前 54 / 92 条对，改后全过。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

# 打的拼音、字、最多排第几（26 键、14 键、九键）。
WORDS = [("zheige", "这个", (1, 1, 1)), ("dongwan", "东莞", (1, 1, 2)), ("zhanshi", "暂时", (5, 5, 10)), ("dusai", "堵塞", (2, 2, 3)),
         ("dianfen", "淀粉", (1, 1, 1)), ("dingfen", "淀粉", (2, 2, 2)), ("shuoliao", "塑料", (2, 2, 3)), ("jiepao", "解剖", (3, 5, 5)),
         ("duicheng", "对称", (3, 5, 5)), ("yiba", "尾巴", (5, 8, 15)), ("shenchuan", "深圳", (3, 3, 5)), ("youhuijuan", "优惠券", (1, 1, 2)),
         # 雾凇自己收的、原来没写词频的：九键上翻不到。
         ("jiaose", "角色", (1, 1, 3)), ("zhujiao", "主角", (4, 8, 10)), ("niantie", "粘贴", (1, 2, 3)), ("nuanhe", "暖和", (1, 2, 3)), ("faxiao", "发酵", (3, 7, 15))]
LINES = [("mingtianqudongwanchuchai", "明天去东莞出差"), ("jintiantianqihennuanhe", "今天天气很暖和"), ("fuzhiniantieyixia", "复制粘贴一下"), ("biezhuojimanmanlai", "别着急慢慢来"),
         ("zheigeduoshaoqian", "这个多少钱"), ("xiashuidaodusaile", "下水道堵塞了")]
# 读对的句子：里面有一段正好是误读（zhan ting 也是 暂停），两个模型更喜欢误读那个词也不让它排第一（2026-12-27）。九键同一串键另有读法，不看。
# 词典本来就收的口语音（哪 nei）不算误读，不能被扣（tasks-chinese.gradle.kts 的 spokenReadings）。
RIGHT = [("yilouyoushangxialiangcengzhanting", "一楼有上下两层展厅"), ("jiudianneijiahao", "酒店哪家好")]
# 两个模型分不出是读对还是误读的：误读那句排第一时，同一句读对的必须紧跟在第二（2026-12-27）。17 MB 那档模型上误读的多半不排第一，
# 34 MB 那档（t9_rerank-r6-pro.onnx）三句都排第一。九键同一串键另有读法（小厅、消停），不看。
NEXT = [("tayousancengzhanting", "它有三层暂停", "它有三层展厅"), ("tayoulianggezhanting", "它有两个暂停", "它有两个展厅"),
        ("talimianyouliangcengzhanting", "它里面有两层暂停", "它里面有两层展厅")]
# 读对的、撞键的常用词还在第一。
KEPT = [("zhanshi", "展示", (1, 1, 0)), ("chengjiu", "成就", (1, 1, 1)), ("jijie", "季节", (1, 0, 0)), ("tongpao", "同袍", (1, 1, 1)),
        ("duicheng", "堆成", (1, 1, 1)), ("naohua", "脑花", (1, 1, 0)), ("zipao", "紫袍", (1, 1, 0)),
        ("canghuang", "仓皇", (1, 1, 1)), ("xiaoting", "消停", (1, 0, 1)), ("buganjieshiba", "不敢接是吧", (1, 0, 0)), ("fangbiandingfang", "方便订房", (1, 0, 0)),
        ("huangpo", "荒坡", (1, 0, 1)), ("neige", "那个", (2, 6, 0)), ("side", "死得", (5, 0, 0))]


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
        for index, (name, (schema, keys)) in enumerate(LAYOUTS.items()):
            rows = ["C\t"] + [f"M\t{most[index]}\t{keys(code)}\t{text}" for code, text, most in WORDS + KEPT if most[index]]
            rows += [f"M\t1\t{keys(code)}\t{text}" for code, text in LINES]
            rows += [f"M\t1\t{keys(code)}\t{text}" for code, text in RIGHT if name != "九键"]
            wrong = {keys(code): (misread, right) for code, misread, right in NEXT if name != "九键"}
            rows += [f"M\tnext\t{code}\t{misread}" for code, (misread, _) in wrong.items()]
            for _, most, code, word, place, first in probe.run(work, run_dir, schema, "\n".join(rows) + "\n"):
                count += 1
                if most == "next":
                    shown, right = first.split(" | "), wrong[code][1]
                    if shown[0] == word and shown[1:2] != [right]:
                        bad += 1
                        print(f"{name} {code} 首选是照误读读的「{word}」，第二应是「{right}」：{first}")
                    continue
                if not 1 <= int(place) <= int(most):
                    bad += 1
                    print(f"{name} {code} 的「{word}」排第 {place}，应在前 {most}：{first}")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
