"""按错一个键，停一下纠出来的整句两个模型都更看好、又不够压过照键读的那句时，要在第二个：14 键、26 键、小鹤双拼，真引擎，约半分钟。

2026-12-31 以前这种句子整个列表里都没有（「车子送入煲汤了」下面翻不到「车子送去保养了」），得删掉重打；九键早就放第二个。
fixtures/slip_second_20261231.tsv 每行一句：方案、按到的键、想打的话、落点、想按的键（touch_sim 模拟的手指，自编的话）。

用法：先跑一次 host_replay/cloud_setup.sh（小鹤要 public_eval/ci_prepare.sh 备的 tpl4，没有就跳过），然后
    python3 tools/ime_lab/slip_second_check.py 工作目录
fixtures/slip_next_20261231.tsv 同样的写法：纠出来的排第一、却差一个字，要的是第二好的那句（卖辣条 排在 买辣条 后面），以前也是整个列表都没有，现在要在前三个。
fixtures/slip_nine_20261231.tsv：九键（「九键打字时纠错」关着，默认就是）漏按一个键、多按一个、两个打反的，要在前三个；以前这些句子整个列表里都没有。

想要的在前两个（后两份前三个）就算过（换了模型排到第一更好）。例句照 67 MB v11b + r7-pro 挑的，换别的模型会有几句不在，看是不是一多半都没了。
"""
from pathlib import Path
import os
import subprocess
import sys
import tempfile

HERE = Path(__file__).resolve().parent


def main() -> int:
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    rows, places = [], []
    for name, place in (("slip_second_20261231.tsv", 2), ("slip_next_20261231.tsv", 3), ("slip_nine_20261231.tsv", 3)):
        added = [line.split("\t") for line in (HERE / "fixtures" / name).read_text(encoding="utf-8").splitlines()]
        rows += added
        places += [place] * len(added)
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run = Path(directory)
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run), str(HERE / "android_replay/RimeEngine.java"),
                        str(HERE / "host_replay/MergedTouchProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for schema in dict.fromkeys(r[0] for r in rows):
            tpl = work / ("tpl4" if schema.startswith("double") else "tpl")
            if not tpl.is_dir():
                print(f"跳过 {schema}：没有 {tpl.name}")
                continue
            cases, tag = run / f"{schema}.tsv", f"second-{os.getpid()}-{schema}"
            cases.write_text("".join("\t".join([str(i)] + r[1:]) + "\n" for i, r in enumerate(rows) if r[0] == schema), encoding="utf-8")
            subprocess.run(["bash", str(HERE / "touch_sim/run_merged.sh"), str(work), tag, str(cases), schema, "touch"], check=True,
                           env=dict(os.environ, PROBE_CLASSES=str(run), TPL=str(tpl), **({"NEAR": "-"} if schema == "t9_pinyin" else {})))
            out, log = work / f"touch/out-{tag}.tsv", work / f"touch/log-{tag}"
            if "FAILED" in log.read_text(encoding="utf-8", errors="replace"):
                raise SystemExit(log.read_text(encoding="utf-8", errors="replace")[-2000:])
            for line in out.read_text(encoding="utf-8").splitlines():
                f = line.split("\t")
                count += 1
                if not 0 <= int(f[3]) < places[int(f[0])]:
                    bad += 1
                    print(f"没过：{schema} {f[2]} 在第 {int(f[3]) + 1 or '（没有）'}，前三 {'、'.join(f[10].split('|')[:3])}")
            out.unlink(), log.unlink()
    print(f"{count - bad} / {count} 句对")
    return 1 if bad else 0


if __name__ == "__main__":
    raise SystemExit(main())
