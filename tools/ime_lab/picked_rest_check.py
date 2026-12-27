"""选了前半句（今天），停一下，剩下打对的词还是首选：小鹤双拼（「双拼邻键纠错」关着和开着）、26 键全拼，真引擎，约一分钟。

2026-12-28。引擎有一条规矩：照键读得成一整个词，它就排第一，按错键才读得出的词跟在后面；可那条规矩只认从头开始的词，选掉前半句
以后不起作用，停一下「朱红」让给「珠海」、「少尿」让给「少年」。开着「双拼邻键纠错」的双拼一直有这个毛病。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/picked_rest_check.py 工作目录 [-v]
退出码 0 = 全过。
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
sys.path.insert(0, str(ROOT / "tools/ime_lab/public_eval"))
from keys import flypy  # noqa: E402

WORDS = [("sang shen", "桑葚"), ("ma hang", "马航"), ("zhu hong", "朱红"), ("shao niao", "少尿"),
         ("yuan hao", "元昊"), ("gu dong fa gui", "古董法规"), ("zhong guo", "中国"), ("dian ying", "电影"), ("chi fan", "吃饭"),
         ("xia wu", "下午"), ("shang ban", "上班"), ("gong zuo", "工作"), ("qing jia", "请假"), ("kai hui", "开会")]


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    libraries = ":".join(json.loads((work / "paths.json").read_text(encoding="utf-8")).values())
    env = dict(os.environ, LC_ALL="C.UTF-8", LD_LIBRARY_PATH=libraries)
    quiet = dict(stdout=subprocess.DEVNULL, stderr=subprocess.DEVNULL)
    near = subprocess.run([sys.executable, "-I", str(SIM / "sim.py"), "neighbors", str(SIM / "geom.json")], check=True, capture_output=True,
                          text=True).stdout.strip()
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run = Path(directory)
        user = run / "user"
        shutil.copytree(work / "tpl", user, symlinks=True)
        settings = user / "default.custom.yaml"
        if "double_pinyin_flypy\n" not in settings.read_text(encoding="utf-8"):  # 备好的目录里没有双拼，加进去部署一次
            shutil.rmtree(user / "build", ignore_errors=True)
            settings.write_text(settings.read_text(encoding="utf-8").replace("    - schema: rime_ice\n",
                                "    - schema: rime_ice\n    - schema: double_pinyin_flypy\n"), encoding="utf-8")
            subprocess.run(["java", "-Xmx2g", "-Dfile.encoding=UTF-8", "-cp", str(work / "classes"), "SeedReplay", libraries.split(":")[0],
                            str(user), "deploy"], env=env, check=True, **quiet)
        (run / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run / "classes"), str(ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(ROOT / "tools/ime_lab/host_replay/PickedRestProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for name, schema, code, given in (("双拼，默认", "double_pinyin_flypy", flypy, "~;" + near), ("双拼，开着双拼邻键纠错", "double_pinyin_flypy", flypy, near),
                                          ("26 键全拼", "rime_ice", str, near)):
            keys = lambda spelt: "".join(code(x) for x in spelt.split())
            source, out = run / "cases.tsv", run / "out.tsv"
            source.write_text("".join(f"{keys('jin tian')}\t今天\t{keys(spelt)}\t{text}\n" for spelt, text in WORDS), encoding="utf-8")
            subprocess.run(["java", "-Xmx1g", "-Dfile.encoding=UTF-8", "-cp", str(run / "classes"), "PickedRestProbe", libraries.split(":")[0], str(user),
                            str(source), given, str(out), schema], check=True, env=env, **quiet)
            for line in out.read_text(encoding="utf-8").splitlines():
                _, _, typed, text, before, after = line.split("\t")
                count += 1
                # 全拼里停之前就不是首选的（音同的词更常用）不算停一下的错。
                if after != text and (before == text or schema != "rime_ice"):
                    bad += 1
                    print(f"{name} 今天 + {typed}：停之前「{before}」，停一下「{after}」，应为「{text}」")
                elif "-v" in sys.argv:
                    print(name, typed, before, after, sep="\t")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
