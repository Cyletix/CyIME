"""选过的词把别的句子带偏时，没学之前的首选还在不在、排第几：真引擎，量的工具，不是过不过的检查。

做法：先在新装的引擎上打一遍句子，留下首选就对的。从这些句子里挑两个字的词，连着它前面一两个词一起打，改选同一串键的
另一个词，像人改字那样（我们有权利 -> 我们有权力，列表里没有整句就一段一段选），各选几次（--picks）。单独选一个词在 14 键上几乎不动整句（300 个词各 5 次，589 句一句不变），
跟着前面的字选才动。再打一遍同样的句子（只打，不上屏），数：首选还对的、被带偏的；带偏的里头，原来那句排第二、前五、翻不到的各几句。

    python3 tools/ime_lab/taught_aside_check.py 工作目录 CASES.tsv[,CASES.tsv] [--layout 14键] [--words 60] [--picks 3] [--fresh 记下的新装结果]

工作目录：host_replay/cloud_setup.sh 备好的。CASES.tsv：public_eval 的 build_wechat_set.py、build_life_set.py 出的，只用 tune 半。
--whole：换个教法，整句打出来、把那个词改选错一次（这个链接打不开 -> 这个连接打不开），再打同一句，量原来那句还在不在。
--fresh 指的文件不在就量一遍记下来，在就直接用（只能给同一版引擎、同样的句子用）。要装 jieba。
"""
from __future__ import annotations

import argparse
import collections
import csv
from pathlib import Path
import random
import subprocess
import tempfile

from learning_effect import LAYOUTS as LETTERS
import mixed_word_check as probe
from public_eval.keys import flypy

# 键盘 -> （方案，音节 -> 键）。小鹤双拼的编码不能照字母拼，按音节换。
LAYOUTS = {name: (schema, lambda syllables, one=one: one("".join(syllables))) for name, (schema, one) in LETTERS.items()}
LAYOUTS["小鹤"] = (probe.FLYPY, lambda syllables: "".join(flypy(syllable) or "@" for syllable in syllables))

SEED = 20261230


def dictionary(work: Path) -> dict[str, tuple[list[str], int]]:
    """词库里两个字的词：字 -> （读音，词频），同一个词留最常用的读音。"""
    words: dict[str, tuple[list[str], int]] = {}
    for line in (work / "tpl/cn_dicts/base.dict.yaml").read_text(encoding="utf-8").splitlines():
        cells = line.split("\t")
        if len(cells) == 3 and len(cells[0]) == 2 and cells[2].isdigit():
            weight = int(cells[2])
            if weight > words.get(cells[0], ([], -1))[1]:
                words[cells[0]] = (cells[1].split(), weight)
    return words


def measure(work: Path, layout: str, rows: list[str], most_failed: float = 0.1) -> list[list[str]]:
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(probe.ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(probe.ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        schema = LAYOUTS[layout][0]
        measured = probe.run(work, run_dir, schema, "\n".join(rows) + "\n")
        # 教的那几行真的上屏了才算教过：2026-12-30 第一版写错了格式，一次都没教进去，量出来「一句没带偏」。
        done = [line.split("\t") for line in (run_dir / f"{schema}.out").read_text(encoding="utf-8").splitlines()
                if line.startswith("T\t")]
        failed = sum(row[3] not in ("whole", "pieces") for row in done)
        if done and failed > len(done) * most_failed:
            raise SystemExit(f"教了 {len(done)} 次，{failed} 次没上屏，量出来的数不能用")
        return measured


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("work", type=Path)
    parser.add_argument("cases")
    parser.add_argument("--layout", default="14键", choices=list(LAYOUTS))
    parser.add_argument("--words", type=int, default=60)
    parser.add_argument("--picks", type=int, default=3)
    parser.add_argument("--fresh", type=Path)
    parser.add_argument("--show", type=int, default=0)
    parser.add_argument("--whole", action="store_true")
    args = parser.parse_args()
    import jieba
    jieba.setLogLevel(60)
    work, keys = args.work.resolve(), LAYOUTS[args.layout][1]
    cases = []
    for path in args.cases.split(","):
        with open(path, encoding="utf-8") as f:
            cases += [(row["text"], keys(row["pinyin"].split("'"))) for row in csv.DictReader(f, delimiter="\t")
                      if row["half"] == "tune"]
    cases = [case for case in cases if "@" not in case[1]]  # 嗯、呒 没有双拼编码
    if args.fresh and args.fresh.exists():
        right = set(args.fresh.read_text(encoding="utf-8").split("\n"))
    else:
        right = {row[3] for row in measure(work, args.layout, [f"M\tfresh\t{code}\t{text}" for text, code in cases]) if row[4] == "1"}
        if args.fresh:
            args.fresh.write_text("\n".join(sorted(right)), encoding="utf-8")
    kept = [case for case in cases if case[0] in right]

    words, single = dictionary(work), {}
    readings = {word: reading for word, (reading, _) in words.items()}
    for path in ("8105", "base"):  # 前一个词也可以是一个字
        for line in (work / f"tpl/cn_dicts/{path}.dict.yaml").read_text(encoding="utf-8").splitlines():
            cells = line.split("\t")
            if len(cells) == 3 and len(cells[0]) == 1 and cells[2].isdigit() and int(cells[2]) > single.get(cells[0], -1):
                single[cells[0]], readings[cells[0]] = int(cells[2]), [cells[1]]
    same_keys = collections.defaultdict(list)
    for word, (reading, weight) in words.items():
        if weight >= 1000:
            same_keys[keys(reading)].append(word)
    rng = random.Random(SEED)
    taught: dict[tuple[str, str], tuple[str, str, str]] = {}  # （前一个词，词）-> 键、前一个词、改选的同键词
    order = kept[:]
    rng.shuffle(order)
    for text, _ in order:
        parts = jieba.lcut(text)
        spots = [i for i in range(1, len(parts)) if parts[i] in words and parts[i - 1] in readings]
        rng.shuffle(spots)
        for i in spots:
            before, word = "".join(parts[max(0, i - 2):i]), parts[i]
            if before + word == text:  # 整句一字不差地打过，那是他要的，不算带偏
                continue
            if any(part not in readings for part in parts[max(0, i - 2):i]):
                continue
            if args.whole and len(text) < 4:  # 三个字以下不问整句模型
                continue
            others = [other for other in same_keys[keys(words[word][0])] if other != word]
            if not others or (before, word) in taught:
                continue
            other = max(others, key=lambda w: words[w][1])
            taught[before, word] = (keys([one for part in parts[max(0, i - 2):i] for one in readings[part]] + words[word][0]), before, other)
            break
        if len(taught) >= args.words:
            break
    if args.whole:
        teach = {}
        for (before, word), (_, _, other) in taught.items():
            text, code = next(case for case in order if before + word in case[0])
            teach[text] = (code, text.replace(before + word, before + other, 1))
        hit = [(text, code) for text, (code, _) in teach.items()]
        rows = []
        # 教一句、量一句，别的句子不掺进来。
        for text, (code, wrong) in teach.items():
            rows += [f"T\t{code}\t{wrong}"] * args.picks + [f"M\ttaught\t{code}\t{text}"]
    else:  # 只量带着「前一个词 + 原来那个词」的句子：别的句子碰不到。
        hit = [(text, code) for text, code in kept if any(before + word in text for before, word in taught)]
        rows = [f"T\t{code}\t{before}{other}" for code, before, other in taught.values() for _ in range(args.picks)]
        rows += [f"M\ttaught\t{code}\t{text}" for text, code in hit]
    count, shown = collections.Counter(), 0
    for _, _, _, text, place, first in measure(work, args.layout, rows):
        place = int(place)
        count["对" if place == 1 else "第二" if place == 2 else "前五" if 3 <= place <= 5 else "五以后" if place else "翻不到"] += 1
        if place != 1 and shown < args.show:
            shown += 1
            print(f"  {text}  在第 {place}：{first}")
    lost = sum(count.values()) - count["对"]
    print(f"{args.layout}：教 {len(taught)} 处各 {args.picks} 次；碰得到的 {sum(count.values())} 句，首选还对 {count['对']}，带偏 {lost}："
          f"原来那句第二 {count['第二']}、第三到第五 {count['前五']}、更后 {count['五以后']}、翻不到 {count['翻不到']}")


if __name__ == "__main__":
    main()
