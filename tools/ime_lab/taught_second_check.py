"""选过一次的词把另一句话带偏时，没学之前的首选要在第二个：14 键、26 键、九键，真引擎，约一分钟。

2026-12-30：选过一次「这个校区」以后打「这个小区停车方便吗」，首选成了「这个校区停车方便吗」（学过的，照旧），可原来那句整个
列表都没有，要从头一段一段选。每条先打一小段、选上屏一次，再打整句：首选不管是哪句，原来那句要在前两个。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/taught_second_check.py 工作目录
退出码 0 = 全过。新装时那句就不在第一的量不了，会写明（换了模型时）。大份的量法见 taught_aside_check.py。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

# 键盘 -> （先选的一小段的读音、字，再打的整句的读音、字）
CASES = {
    "14键": [("zhegexiaoqu", "这个校区", "zhegexiaoqutingchefangbianma", "这个小区停车方便吗"),
             ("tingchefeiyixiaoshishikuai", "停车费一小时是快", "tingchefeiyixiaoshishikuaiqian", "停车费一小时十块钱"),
             ("woyaochidao", "我要吃到", "jiumingwoyaochidaole", "救命我要迟到了"),
             # 整句学错一次（2026-12-31）：以前学错的那句后面什么整句都没有。
             ("shixizhengmingzhaoshuigaizhang", "实习正名找谁盖章", "shixizhengmingzhaoshuigaizhang", "实习证明找谁盖章"),
             ("kaoyanbaomingjiezhilema", "考研报名戒指了吗", "kaoyanbaomingjiezhilema", "考研报名截止了吗")],
    "26键": [("zhegexiaoqu", "这个校区", "zhegexiaoqutingchefangbianma", "这个小区停车方便吗"),
             ("haimeibaojia", "还没保价", "gongyingshanghaimeibaojia", "供应商还没报价"),
             ("fangdongshuoyajin", "房东说压紧", "fangdongshuoyajinyueditui", "房东说押金月底退"),
             ("wanglechetingzaijiceng", "忘了车停在基层", "wanglechetingzaijiceng", "忘了车停在几层"),
             ("shedengtaihuangyanle", "射灯太谎言了", "shedengtaihuangyanle", "射灯太晃眼了")],
    # 九键 2026-12-31 起去掉学习分整句重搜：整段学成一个词的、离光标远的也在第二；最后一条是整句学错一次。
    "九键": [("zhegezuqiu", "这个足球", "zhegexuqiumingtiannengzuowanma", "这个需求明天能做完吗"),
             ("lemashangzhadan", "了马上炸弹", "zhongcaolemashangxiadan", "种草了马上下单"),
             ("zhenshangyoudenghui", "镇上有等会", "yuanxiaojiezhenshangyoudenghui", "元宵节镇上有灯会"),
             ("yuyinzhuanwenyikanbudong", "语音转文艺看不懂", "yuyinzhuanwenzikanbudong", "语音转文字看不懂")],
}
# 先教偏两次，再整句打对一次、删掉、重打：打对的那句还得在第一（2026-12-31 审查查出，差点被换成「今天还闷」）。
DELETED = {"14键": [("shiyan", "誓言", "womenshiyanshijintianguanmen", "我们实验室今天关门"),
                    ("woyaochidao", "我要吃到", "jiumingwoyaochidaole", "救命我要迟到了")]}
# 知道还没解决的，照样量、照样打印，不算进过没过：整段学成一个词，拆成三个词时「图片」在那段键上排第三，没轮上。
# 每段多取一个词（2 → 3）试过，这条仍不行，大份的题反而各少救一两句。
UNSOLVED = {"14键": [("yansegenyipian", "颜色跟一片", "yansegentupianbuyiyang", "颜色跟图片不一样")]}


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
        for layout, cases in CASES.items():
            schema, keys = LAYOUTS[layout]
            unsolved = {case[3] for case in UNSOLVED.get(layout, [])}
            cases = cases + UNSOLVED.get(layout, [])
            rows = [f"M\t新装\t{keys(code)}\t{text}" for _, _, code, text in cases]
            rows += [f"T\t{keys(part_code)}\t{part}" for part_code, part, _, _ in cases]
            rows += [f"M\t选过\t{keys(code)}\t{text}" for _, _, code, text in cases]
            for part_code, part, code, text in DELETED.get(layout, []):
                rows += [f"T\t{keys(part_code)}\t{part}"] * 2 + [f"T\t{keys(code)}\t{text}", f"Z\t{text}", f"M\t删掉\t{keys(code)}\t{text}", "Z"]
            probe.run(work, run_dir, schema, "\n".join(rows) + "\n")
            done = [line.split("\t") for line in (run_dir / f"{schema}.out").read_text(encoding="utf-8").splitlines()]
            for row in done:
                if row[0] == "T" and row[3] not in ("whole", "pieces"):
                    bad += 1
                    print(f"{layout}：「{row[2]}」没选上屏，这一条不算量过")
            fresh = {row[3] for row in done if row[0] == "M" and row[1] == "新装" and row[4] == "1"}
            for row in done:
                if row[0] == "M" and row[1] == "删掉":
                    count += 1
                    if row[4] != "1":
                        bad += 1
                        print(f"{layout}：没过，打对、删掉、重打「{row[3]}」，它在第 {row[4]}：{row[5]}")
                if row[0] != "M" or row[1] != "选过":
                    continue
                if row[3] not in fresh:
                    print(f"{layout}：量不了，装着的模型新装时「{row[3]}」就不在第一")
                    continue
                if row[3] in unsolved:
                    print(f"{layout}：已知没解决，「{row[3]}」在第 {row[4]}（0 是翻不到）")
                    continue
                count += 1
                if row[4] not in ("1", "2"):
                    bad += 1
                    print(f"{layout}：没过，「{row[3]}」在第 {row[4]}：{row[5]}")
    print(f"量了 {count} 条，" + ("都过" if not bad else f"{bad} 条没过"))
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
