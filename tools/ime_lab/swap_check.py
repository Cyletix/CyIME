"""一句里两个键打反、正好跨在两个字中间（上一个字的最后一键和下一个字的第一键），停一下首选要自己变回来；打对的不许变。
九键、14 键、26 键、小鹤双拼，真引擎，约两分钟。

2026-12-26。以前只认一个音节里面的打反，跨在两个字中间的一概找不到：九键打反的句子三分之一是这种，双拼一半。
  跨字打反    停一下排第一（t9_crossed_swap.h）
  字内打反    照旧排第一（translator/cyime_pause_swap_cost）
  双拼漏、多  一句里漏一个键、多一个键，后面的字全错开一个键，也要排第一；打到一半（最后一个字只打了头一个键）不许当成漏键
  一句两处    两处打反、多按的（2026-12-26 起，以前一句只认一处），也要排第一
  打对的      首选不变
  开头叫一声  「啊那就…」「哦这家…」每个键都按对的，开头那个字不许当成多按的一个键丢掉（2026-12-28 以前 26 键四句里丢一句）
  长句前半截  离末尾超过 32 个键的地方按重了，也要变回来（2026-12-28 以前 14 键、双拼一概不找）

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/swap_check.py 工作目录 [-v]
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。落点都在键的正中。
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
SIM = ROOT / "tools/ime_lab/touch_sim"
sys.path.insert(0, str(SIM))
import gen_merged  # noqa: E402
import sim  # noqa: E402

LAYOUTS = {"九键": "t9_pinyin", "14键": "pinyin_14jian", "26键": "rime_ice", "双拼": "double_pinyin_flypy"}
# 双拼另外几句：种类、第几个键（从 0 数）、拼音、上屏的字。
DOUBLE = [("反", 2, "wo men ming tian xia wu yi qi qu kan dian ying", "我们明天下午一起去看电影"), ("反", 5, "qing gei wo tui jian yi jia can guan", "请给我推荐一家餐馆"),
          ("反", 4, "zhe ge zhou mo ni you kong ma", "这个周末你有空吗"), ("多", 3, "wo men ming tian xia wu yi qi qu kan dian ying", "我们明天下午一起去看电影"),
          ("多", 9, "qing gei wo tui jian yi jia can guan", "请给我推荐一家餐馆"), ("漏", 11, "qing gei wo tui jian yi jia can guan", "请给我推荐一家餐馆"),
          ("漏", 13, "wo men ming tian xia wu yi qi qu kan dian ying", "我们明天下午一起去看电影"),
          ("反反", 3, "wo men ming tian xia wu yi qi qu kan dian ying", "我们明天下午一起去看电影"), ("反反", 4, "qing gei wo tui jian yi jia can guan", "请给我推荐一家餐馆")]
HALF = [("ni shen me shi hou hui lai", "你什么时候回来"), ("wo xiang qu mai dong xi", "我想去买东西"), ("jin tian wan shang chi shen me", "今天晚上吃什么"),
        ("tian tan he gu gong", "天坛和故宫"), ("zhe jia jiu dian de jiu dian she shi shi fou", "这家酒店的酒店设施是否"), ("wo an pai hao zhu su hou da suan zhao ge neng wan", "我安排好住宿后打算找个能玩")]
# 「|」前后两个字母打反，「*」前面那个键连按了两下；没写布局的三种都要对。
SWAPPED = [("mingtian xiawu yiqi qu kan|dianying", "明天下午一起去看电影", ""), ("wo xiang|gei ta da ge dianhua", "我想给他打个电话", ""),
           ("zhe jia canting|de fuwu hen hao", "这家餐厅的服务很好", "九键 26键"), ("ni shenme shihou|huijia chifan", "你什么时候回家吃饭", "九键 26键"),
           ("women zhoumo|qu pashan ba", "我们周末去爬山吧", "14键 26键"), ("wo jintian|meiyou qu shangban", "我今天没有去上班", ""),
           ("qing bang|wo ding yi ge fangjian", "请帮我订一个房间", "九键 26键"), ("ni zhidao|ta zhu zai nali ma", "你知道他住在哪里吗", "九键"),
           ("xiage yue|women yiqi chuqu wan", "下个月我们一起出去玩", ""),
           ("mingtian xiawu yiqi qu kan dianyi|ng", "明天下午一起去看电影", ""), ("zhe jia canting de fuwu he|n hao", "这家餐厅的服务很好", ""),
           ("mingtian xiawu|yiqi qu kan|dianying", "明天下午一起去看电影", ""), ("min*gtian xiawu yiqi qu kan* dianying", "明天下午一起去看电影", ""),
           ("wo xi*ang gei ta da ge|dianhua", "我想给他打个电话", "九键 14键"), ("xi|age yue women yi*qi chuqu wan", "下个月我们一起出去玩", ""),
           ("zhe jia* canting de fuwu he|n hao", "这家餐厅的服务很好", ""),
           # 只错一处的，不许被错两处的读法换掉（您 → 你）
           ("dou zhide* nin qu kan yi kan", "都值得您去看一看", "14键"), ("ruguo xiang chi tuijia*n nin qu", "如果想吃推荐您去", "14键")]

OPENERS = [("a zhe ji jia dou ting you tese", "啊这几家都挺有特色", ""), ("a name jiudian sheshi tigong", "啊那么酒店设施提供", "九键"),
           ("o na jiu bang wo zhao yi jia", "哦那就帮我找一家", ""), ("a qingwen zhe jia jiudian tigong", "啊请问这家酒店提供", ""),
           ("o zhexie jingdian dou bu tai xiang qu", "哦这些景点都不太想去", "九键 26键"), ("a ni keyi rang pengyou zhujin", "啊你可以让朋友住进", "")]
LONG = [("qing ban*g wo zhao yi jia pingfen bijiao gao de canguan", "请帮我找一家评分比较高的餐馆", "14键 26键"),
        ("zhe* jia jiudian de zhoubian you meiyou haowan de jingdian", "这家酒店的周边有没有好玩的景点", "14键 26键"),
        ("women* mingtian xiawu yiqi qu kan dianying ranhou qu chifan", "我们明天下午一起去看电影然后去吃饭", "14键 26键")]


def cases(layout: str, schema: str) -> list[list[str]]:
    if layout in ("26键", "双拼"):
        meta = json.loads((SIM / "plan/meta.json").read_text(encoding="utf-8"))
        centers = {k: tuple(v) for k, v in meta["centers"].items()}
        code = {c: c for c in centers}
        tap = lambda k: sim.touch_entry(*centers[k], k, centers, 0.26, 9.2, 4.6)
    else:
        boxes, code = gen_merged.layout("t9" if schema == "t9_pinyin" else "k14")
        near = gen_merged.neighbors(boxes)
        tap = lambda k: gen_merged.entry(*gen_merged.center(boxes[k]), k, boxes, near, 0.26, 9.2, 4.6)
    rows = []
    if layout == "双拼":
        sys.path.insert(0, str(ROOT / "tools/ime_lab/public_eval"))
        from keys import flypy
        for kind, at, spelt, text in DOUBLE:
            keys = "".join(flypy(x) for x in spelt.split())
            flip = lambda k, i: k[:i] + k[i + 1] + k[i] + k[i + 2:]
            typed = flip(flip(keys, at), at + 9) if kind == "反反" else keys[:at] + (keys[at + 1] + keys[at] + keys[at + 2:] if kind == "反" else keys[at] + keys[at:] if kind == "多" else keys[at + 1:])
            rows += [[f"双拼{kind}{len(rows)}", typed, text], [f"双拼打对{len(rows)}", keys, text]]
        for spelt, text in HALF:
            keys = "".join(flypy(x) for x in spelt.split())
            rows.append([f"双拼半个{len(rows)}", keys[:-1], text[:-1]])  # 最后一个字还没打完：前面的字不许变
        for spelt, text in (("wo men ming tian xia wu yi qi qu kan dian ying ran hou qu chi fan ni jue de zen me yang", "我们明天下午一起去看电影然后去吃饭你觉得怎么样"),
                            ("qing bang wo zhao yi jia ping fen bi jiao gao de can guan zai zhao yi jia jiu dian", "请帮我找一家评分比较高的餐馆再找一家酒店")):
            keys = "".join(flypy(x) for x in spelt.split())
            rows += [[f"双拼长句{len(rows)}", keys[:4] + keys[3:], text], [f"双拼打对{len(rows)}", keys, text]]
        return [[name, typed, text, ";".join(tap(k) for k in typed), "", ""] for name, typed, text in rows]
    for spelt, text, where in OPENERS:
        if where and layout not in where:
            continue
        typed = [code[c] for c in spelt.replace(" ", "")]
        rows.append([f"{layout}开头{len(rows)}", "".join(typed), text, ";".join(tap(k) for k in typed), "", ""])
    for spelt, text, where in SWAPPED + LONG:
        if where and layout not in where:
            continue
        letters = spelt.replace(" ", "")
        keys = [code[c] for c in letters if c.isalpha()]
        wrong, at, swaps, same = [], 0, [], 0
        for c in letters:
            if c == "|":
                swaps.append(len(wrong)); same += keys[at] == keys[at - 1]
            elif c == "*":
                wrong.append(wrong[-1])
            else:
                wrong.append(keys[at]); at += 1
        slips = len(swaps) + letters.count("*") - same
        if not slips:
            continue  # 这种布局上是同一个键，打反了也一样
        for i in swaps:
            wrong[i - 1], wrong[i] = wrong[i], wrong[i - 1]
        for kind, typed in (("打错两处" if slips > 1 else "打错一处", wrong), ("打对", keys)):
            rows.append([f"{layout}{kind}{len(rows)}", "".join(typed), text, ";".join(tap(k) for k in typed), "".join(keys), ""])
    return rows


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    if sys.argv[1] == "--cases":  # 只写用例，给 memory_check.sh 用
        for layout, schema in LAYOUTS.items():
            Path(sys.argv[2], f"swap-{schema}.tsv").write_text("".join("\t".join(r) + "\n" for r in cases(layout, schema)), encoding="utf-8")
        return 0
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    libraries = ":".join(json.loads((work / "paths.json").read_text(encoding="utf-8")).values())
    env = dict(os.environ, LC_ALL="C.UTF-8", LD_LIBRARY_PATH=libraries)
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run = Path(directory)
        (run / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run / "classes"), str(ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(ROOT / "tools/ime_lab/host_replay/MergedTouchProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for layout, schema in LAYOUTS.items():
            rows = cases(layout, schema)
            source, out, user = run / f"{schema}.tsv", run / f"{schema}.out", run / f"user-{schema}"
            source.write_text("".join("\t".join(r) + "\n" for r in rows), encoding="utf-8")
            shutil.copytree(work / "tpl", user, symlinks=True)
            if layout == "双拼":  # 备好的目录里没有，加进去部署一次
                shutil.rmtree(user / "build", ignore_errors=True)
                settings = user / "default.custom.yaml"
                settings.write_text(settings.read_text(encoding="utf-8").replace("    - schema: rime_ice\n", f"    - schema: rime_ice\n    - schema: {schema}\n"), encoding="utf-8")
                subprocess.run([sys.executable, "-I", str(ROOT / "tools/ime_lab/public_eval/layout_schema.py"), str(user)], check=True, stdout=subprocess.DEVNULL)
                subprocess.run(["java", "-Xmx2g", "-Dfile.encoding=UTF-8", "-cp", str(work / "classes"), "SeedReplay", libraries.split(":")[0], str(user), "deploy"],
                               env=env, check=True, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            near = subprocess.run([sys.executable, "-I", str(SIM / "gen_merged.py"), "neighbors", "k14"] if layout == "14键" else
                                  [sys.executable, "-I", str(SIM / "sim.py"), "neighbors", str(SIM / "geom.json")], check=True, capture_output=True, text=True).stdout.strip()
            if layout == "双拼":  # 「双拼邻键纠错」默认关着，键盘交的键位表就是这样标的；12-28 以前这里没带，默认设置下其实不过
                near = "~;" + near
            subprocess.run(["java", "-Xmx1g", "-Dfile.encoding=UTF-8", "-cp", str(run / "classes"), "MergedTouchProbe", libraries.split(":")[0], str(user),
                            str(source), str(out), schema, "-" if layout == "九键" else near, "touch"], check=True, env=env, stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
            got = {f[0]: f for f in (line.split("\t") for line in out.read_text(encoding="utf-8").split("\n")) if len(f) > 4}
            for row in rows:
                count += 1
                first = got[row[0]][4] if row[0] in got else "（没有结果）"
                if not first.startswith(row[2]) if "半个" in row[0] else first != row[2]:
                    bad += 1
                    print(f"{row[0]} {row[1]} 出「{first}」，应为「{row[2]}」")
                elif "-v" in sys.argv:
                    print(row[0], row[1], first, sep="\t")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
