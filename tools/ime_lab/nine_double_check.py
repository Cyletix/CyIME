"""九键双拼（小鹤、微软）打整句、拂字母、分词键、左栏点读音：真引擎，约一分钟（2026-12-27）。

九键双拼的方案由 App 生成（DoublePinyinScheme.t9Schema），以前没有哪样检查会碰到它，整句一直没接上模型也没人知道。看五件事：
  整句        点数字打的、每个字母拂出来的，停一下首选就是那句
  简拼        一个键加分词键的（9'6'5' 在哪里）照旧先出常用词，不拼成「哇哦来」
  英文        拂出来的英文词在现拼的句子前面，在打全的中文词后面
  左栏        点过读音以后照样整理；微软双拼的 ing 是分号，也算
  学得会      选过两次的排到第一
九键全拼一起看分词键：声母后面按分词的先出常用词，一个字母就是一个字的（饿了 e'le）仍排第一。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/nine_double_check.py 工作目录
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

sys.path.insert(0, str(Path(__file__).resolve().parent / "public_eval"))
import t9_double_schema  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
SENTENCES = ["qing gao su wo zhe ge jing dian de ping fen shi duo shao", "wo zui jin xiang he jia ren chu qu wan",
             "wo xiang dai nv peng you qu yi ge men piao jia ge", "zhou mo wo men yi jia ren xiang chu qu zou zou",
             "you he shi de tui jian ma", "jin tian wan shang yi qi chi fan"]
TEXTS = ["请告诉我这个景点的评分是多少", "我最近想和家人出去玩", "我想带女朋友去一个门票价格", "周末我们一家人想出去走走",
         "有合适的推荐吗", "今天晚上一起吃饭"]
# 一个键 + 分词键一个字（小鹤的键）。
INITIALS = [("w j d", "我觉得"), ("b v d", "不知道"), ("z n l", "在哪里"), ("w u m", "为什么"), ("u b u", "是不是")]
ENGLISH = [("time", "time"), ("this", "this"), ("home", "home"), ("hello", "hello"), ("dd", "带")]
# 左栏点第一个字的读音，后面照数字（微软双拼）。
RAIL = [("qing", "qing gao su wo zhe ge jing dian de ping fen shi duo shao", "请告诉我这个景点的评分是多少"),
        ("qing", "qing wen fu jin you shen me can guan", "请问附近有什么餐馆")]
# 九键全拼的键。
PINYIN = [("9'5'3'", "我觉得"), ("2'8'3'", "不同的"), ("9'6'5'", "在哪里"), ("7'2'7'", "是不是"), ("7'36", "什么"),
          ("3'53", "饿了"), ("2'43", "阿哥"), ("6'6'", "哦哦"), ("96'3'53", "我饿了"), ("94'26", "西安")]
LEARN = [("ban jia", "搬家"), ("shou shu", "手术"), ("fan jie", "樊姐")]


def tapped(scheme, letters):
    return "".join(str(next(d for k, d in scheme.digits() if c in k)) for c in letters)


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    source = (ROOT / t9_double_schema.SOURCE).read_text(encoding="utf-8")
    flypy, microsoft = (t9_double_schema.Scheme(source, name) for name in ("FLYPY", "MICROSOFT"))
    code = lambda scheme, pinyin: "".join(scheme.code(s) for s in pinyin.split())
    rows = {flypy.id: [], microsoft.id: [], "t9_pinyin": [f"M\t分词\t{keys}\t{text}" for keys, text in PINYIN]}
    for pinyin, text in zip(SENTENCES, TEXTS):
        rows[flypy.id] += [f"M\t点数字\t{tapped(flypy, code(flypy, pinyin))}\t{text}", f"M\t拂字母\t{code(flypy, pinyin)}\t{text}"]
    rows[flypy.id] += [f"M\t简拼\t{''.join(tapped(flypy, c) + chr(39) for c in keys.split())}\t{text}" for keys, text in INITIALS]
    rows[flypy.id] += [f"M\t拂字母\t{keys}\t{text}" for keys, text in ENGLISH]
    for pinyin, text in LEARN:
        keys = tapped(flypy, code(flypy, pinyin))
        rows[flypy.id] += [f"R\t2\t{keys}\t{text}", f"M\t选过两次\t{keys}\t{text}"]
    for first, pinyin, text in RAIL:
        rows[microsoft.id].append(f"M\t点过读音\t{tapped(microsoft, code(microsoft, pinyin))}@{microsoft.code(first)}\t{text}")
    libraries = ":".join(json.loads((work / "paths.json").read_text(encoding="utf-8")).values())
    env = dict(os.environ, LC_ALL="C.UTF-8", LD_LIBRARY_PATH=libraries)
    engine = libraries.split(":")[0]
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        *(str(ROOT / "tools/ime_lab" / name) for name in ("android_replay/RimeEngine.java", "host_replay/LearnScriptProbe.java",
                                                                          "host_replay/SeedReplay.java"))], check=True, stderr=subprocess.DEVNULL)
        java = ["java", "-Dfile.encoding=UTF-8", "-cp", str(run_dir / "classes")]
        user = run_dir / "user"
        shutil.copytree(work / "tpl", user, symlinks=True)
        for name in ("FLYPY", "MICROSOFT"):
            t9_double_schema.write(source, user, name)
        subprocess.run([*java, "SeedReplay", engine, str(user), "deploy"], env=env, check=True, capture_output=True)
        for scheme, lines in rows.items():
            copy, script, out = run_dir / f"user-{scheme}", run_dir / f"{scheme}.txt", run_dir / f"{scheme}.tsv"
            shutil.copytree(user, copy, symlinks=True)
            script.write_text("\n".join(lines) + "\n", encoding="utf-8")
            subprocess.run([*java, "LearnScriptProbe", engine, str(copy), scheme if scheme == "t9_pinyin" else scheme + "_t9", str(script), str(out)], env=env, check=True, capture_output=True)
            for line in out.read_text(encoding="utf-8").split("\n"):
                row = line.split("\t")
                if row[0] != "M":
                    continue
                count += 1
                bad += row[4] != "1"
                if row[4] != "1" or "-v" in sys.argv:
                    print(f"{scheme} {row[1]}【{row[3]}】打 {row[2]}：排第 {row[4]}，前几个 {row[5]}")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
