#!/usr/bin/env python3
"""学过的词攒到几万条的人，打字慢不慢、首选变没变（2026-12-27）。别的耗时都是「新装」量的，查学过的词那一步慢了看不出来。

  python3 heavy_user.py dict CASES OUT.userdb.txt N            造词典：CASES 的 tune 半按打乱的顺序上屏 N 小句，照引擎记法
                                                              （整句 c+1、里面每个词 d+0.1）。要装 jieba。3 万句约 4.6 万条
  python3 heavy_user.py run WORK SCHEMA CASES OUT.tsv [DICT] [-Dhash=true …]   WORK 是 host_replay/cloud_setup.sh 备好的目录
  python3 heavy_user.py show OUT.tsv [...]                     耗时（毫秒）、首选对几句
  python3 heavy_user.py compare 改前.tsv 改后.tsv               首选变了哪些、指纹差几处（两份都要带 -Dhash=true）

CASES 用 public_eval/build_spoken_set.py 造的 spoken-cases.tsv（公开影视对白，只用来量，不进词库、训练和安装包）；量的时候自己
截一段 final 半，和造词典的不重。机器上同时跑别的，耗时就不作数。量两版引擎：-e 引擎库目录。
"""
import json, logging, math, os, random, shutil, subprocess, sys, tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent


def rows(path):
    return [line.rstrip("\n").split("\t") for line in open(path, encoding="utf-8")]


def make_dict(cases, out, count):
    import jieba
    jieba.setLogLevel(logging.ERROR)
    said = [r for r in rows(cases) if r[1] == "tune"]
    random.Random(7).shuffle(said)
    again, words = random.Random(5), {}

    def use(code, text, commits, amount, tick):
        old = words.setdefault((" ".join(code), text), [0, 0.0, tick])
        words[(" ".join(code), text)] = [old[0] + commits, old[1] * math.exp((old[2] - tick) / 200) + amount, tick]

    for tick in range(1, count + 1):
        row = said[tick - 1] if tick <= len(said) else again.choice(said)
        text, code, at = row[3], row[4].split("'"), 0
        pieces = jieba.lcut(text)
        for piece in pieces if len(pieces) > 1 else []:
            use(code[at:at + len(piece)], piece, 0, 0.1, tick)
            at += len(piece)
        use(code, text, 1, 1.0, tick)
    with open(out, "w", encoding="utf-8", newline="\n") as f:
        f.write(f"# Rime user dictionary\n#@/db_name\trime_ice.userdb\n#@/db_type\tuserdb\n#@/tick\t{count}\n#@/user_id\theavy\n")
        for (code, text), v in sorted(words.items(), key=lambda x: x[0][0] + " \t" + x[0][1]):
            f.write(f"{code}\t{text}\tc={v[0]} d={v[1]:.6g} t={v[2]}\n")
    print(len(words), "条")


def run(argv):
    props = [a for a in argv if a.startswith("-D")]
    argv = [a for a in argv if not a.startswith("-D")]
    engine = None
    if "-e" in argv:
        at = argv.index("-e")
        engine = str(Path(argv[at + 1]).resolve())
        del argv[at:at + 2]
    work, schema, cases, out = Path(argv[0]).resolve(), *argv[1:4]
    paths = json.loads((work / "paths.json").read_text(encoding="utf-8"))
    engine = engine or paths["engine"]
    classes = work / "heavycls"
    classes.mkdir(exist_ok=True)
    subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(classes),
                    str(HERE.parent / "android_replay/RimeEngine.java"), str(HERE / "HeavyUserProbe.java")], check=True)
    env = {k: v for k, v in os.environ.items() if not k.startswith(("JAVA_TOOL", "_JAVA"))}
    env.update(LD_LIBRARY_PATH=f"{engine}:{paths['onnxruntime']}", LC_ALL="C.UTF-8")
    with tempfile.TemporaryDirectory(dir=work) as user:
        shutil.copytree(work / "tpl", user, dirs_exist_ok=True, symlinks=True)
        probe = ["java", *props, "-cp", str(classes), "HeavyUserProbe", engine, user]
        if len(argv) > 4:
            subprocess.run([*probe, "x", "x", "x", argv[4]], check=True, env=env)
        subprocess.run([*probe, schema, cases, out], check=True, env=env)
    show([out])


def show(files):
    def at(values, share):
        values = sorted(values)
        return values[min(len(values) - 1, int(share * len(values)))] / 1000 if values else 0

    for name in files:
        r = rows(name)
        keys = [int(x) for row in r for x in row[7].split()]
        pause = [int(row[5]) for row in r]
        print(f"{name}  {len(r)} 句，首选对 {sum(row[2] == '1' for row in r)}；每键 中位 {at(keys, .5):.1f} 95% {at(keys, .95):.1f} "
              f"99% {at(keys, .99):.1f} 最大 {at(keys, 1):.0f}；停一下 中位 {at(pause, .5):.0f} 95% {at(pause, .95):.0f}")


def compare(before, after):
    right = wrong = keys = other = 0
    for a, b in zip(rows(before), rows(after)):
        marks = list(zip(a[8].split(), b[8].split())) if len(a) > 8 and len(b) > 8 else []
        keys += len(marks)
        other += sum(x != y for x, y in marks)
        if a[3] != b[3]:
            right += b[2] == "1"
            wrong += a[2] == "1"
            print(a[1], "|", a[3], "→", b[3])
    print(f"首选变对 {right}、变错 {wrong}；候选指纹 {keys} 处不同 {other}")


if __name__ == "__main__":
    what, rest = (sys.argv[1], sys.argv[2:]) if len(sys.argv) > 2 else ("", [])
    if what == "dict": make_dict(rest[0], rest[1], int(rest[2]))
    elif what == "run": run(rest)
    elif what == "show": show(rest)
    elif what == "compare": compare(*rest)
    else: sys.exit(__doc__)
