#!/usr/bin/env python3
"""认识的人写进句子（跟刘思琪说一声、邱禹珩到了没）的评测题，只用仓库里自己的姓、名单子拼，不用另外下载。

    python3 build_people.py OUT [人数，默认 480]          需要 pypinyin

名分三种：three 名在单子里（刘思琪）；rare 名不在单子里、用单子里的字现拼（邱禹媛），多半两边的模型都没见过；two 单字名（刘军）。
名字是随机拼的，不是照着任何人写的。写出 names.tsv、lines.tsv，格式和 build_names.py 一样，用 run_names.py 跑。
"""
import hashlib
import random
import sys
from pathlib import Path

HERE = Path(__file__).resolve().parent
sys.path[:0] = [str(HERE.parents[1] / "dictionaries"), str(HERE.parents[1] / "dictionaries/given_names")]
import build  # noqa: E402
from pypinyin import Style, lazy_pinyin  # noqa: E402

FRAMES = ["{n}在吗", "{n}到了没", "跟{n}说一声", "文件发给{n}了", "昨天碰到{n}了", "{n}今天没来", "你问问{n}", "我跟{n}一起去", "这个是{n}的", "刚才{n}找你", "让{n}来接你", "听{n}说的",
          "{n}什么时候有空", "把{n}拉进群里", "我和{n}是同学", "{n}的电话多少", "加一下{n}的微信", "{n}他们已经到了", "你认识{n}吗", "晚上叫上{n}吃饭", "{n}结婚你去不去", "是{n}告诉我的",
          "麻烦转给{n}看看", "{n}说明天开会"]


def main():
    out, count = Path(sys.argv[1]), int(sys.argv[2]) if len(sys.argv) > 2 else 480
    rng = random.Random(20261228)
    surnames = [line.split("\t") for line in (HERE.parents[1] / "dictionaries/given_names/surnames.tsv").read_text(encoding="utf-8").splitlines() if line[0] != "#"]
    given = {name: tier for name, tier in build.read_given().items() if len(name) == 2}
    single = build.read_called()[2]
    letters = sorted({c for name in given for c in name})
    spelt = lambda text: [s.replace("ü", "v") for s in lazy_pinyin(text, style=Style.NORMAL, v_to_u=True)] if text else []
    names, lines, seen = [], [], set()
    while len(names) < count:
        surname = rng.choices([s for s, _ in surnames], [float(w) ** 0.8 for _, w in surnames])[0]
        kind = ("three", "three", "rare", "two")[len(names) % 4]
        if kind == "three":
            name = rng.choices(list(given), [{1: 6, 2: 3, 3: 1}[t] for t in given.values()])[0]
        elif kind == "rare":
            name = "".join(rng.sample(letters, 2))
            if name in given:
                continue
        else:
            name = rng.choices(list(single), [{1: 6, 2: 3, 3: 1}[t] for t in single.values()])[0]
        if surname + name in seen:
            continue
        seen.add(surname + name)
        code = [build.SURNAME_SAID.get(surname) or spelt(surname)[0]] if len(surname) == 1 else spelt(surname)
        code += build.given_code(name).split(" ") if len(name) == 2 else spelt(name)
        number, half = f"p{len(names):03}", "final" if hashlib.sha256((surname + name).encode()).digest()[0] & 1 else "tune"
        names.append((number, half, kind, surname + name, "'".join(code), name if len(name) == 2 else ""))
        for k, frame in enumerate(rng.sample(FRAMES, 3)):
            left, right = frame.split("{n}")
            lines.append((f"{number}-{k}", number, left + surname + name + right, "'".join(spelt(left) + code + spelt(right))))
    out.mkdir(parents=True, exist_ok=True)
    for file, rows in (("names.tsv", names), ("lines.tsv", lines)):
        (out / file).write_text("".join("\t".join(r) + "\n" for r in rows), encoding="utf-8")
    print(len(names), "个名字", len(lines), "句")


if __name__ == "__main__":
    main()
