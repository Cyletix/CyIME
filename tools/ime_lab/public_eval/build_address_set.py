"""Build address-cases.tsv: addresses as people type them in one go (苏州市虎丘区, 江苏省苏州市虎丘区, 苏州虎丘, 我家住在苏州虎丘区那边).

The other sets have next to none, and the sentence models are trained on chat: 「舟山市嵊泗县」 came out as 「周前是生死战」 on nine keys
(2026-12-28). Source: china-division 2.7.0 (npm, WTFPL). The shapes come from the table the dictionary's own address entries are made of,
so the set shows that they are reached, not that addresses outside it are; 街道 and the shapes with text before the cursor are not in it.

    python3 -I build_address_set.py china-division/dist DICT_DIR OUT_DIR [HOW_MANY]

address-cases.tsv: id, half, group, text, pinyin, context (what was committed before, for the groups 接…).
"""
import json
import random
import re
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parents[2] / "dictionaries"))
sys.path.insert(0, str(Path(__file__).resolve().parent))
from addresses import MUNICIPAL, SKIP, readings  # noqa: E402
from build_set import half  # noqa: E402

SHORT = {"内蒙古自治区": "内蒙古", "广西壮族自治区": "广西", "宁夏回族自治区": "宁夏", "新疆维吾尔自治区": "新疆", "西藏自治区": "西藏"}


def main():
    divisions, dict_dir, out_dir = map(Path, sys.argv[1:4])
    many = int(sys.argv[4]) if len(sys.argv) > 4 else 150
    reading, places = readings(dict_dir), []
    for province, cities in json.loads((divisions / "pcas.json").read_text(encoding="utf-8")).items():
        for city, areas in cities.items():
            if "直辖" in city:
                continue
            city = province if province in MUNICIPAL else city
            for area, streets in areas.items():
                if city.endswith("市") and len(area) in (3, 4) and not SKIP.search(area):
                    places.append((province, city, area, [s for s in streets if re.fullmatch(".{2,3}(街道|镇)", s)]))
    rng = random.Random(20261228)
    rng.shuffle(places)
    rows = []

    def add(group, parts, context=""):
        syllables = [s for part in parts for s in reading(part)]
        rows.append((half("".join(parts)), group, "".join(parts), "'".join(syllables), context))

    for province, city, area, streets in places[:many]:
        alone, town, near = province in MUNICIPAL, city[:-1], area[:-1]
        whole = SHORT.get(province, province)
        add("市区", [city, area])
        add("短市区", [town, area])
        if near != town:
            add("短市短区", [town, near])
        add("我在", ["我在", city, area])
        add("寄到", ["寄到"] + ([] if alone else [whole]) + [city, area])
        add("住在", ["我家住在", town, area, "那边"])
        add("接区", [area], ("" if alone else whole) + city)
        if not alone:
            add("省市区", [province, city, area])
            add("接市", [city], whole)
        if streets:
            street = rng.choice(streets)
            add("市区街道", [city, area, street])
            add("接街道", [street], city + area)
    with open(out_dir / "address-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for k, row in enumerate(rows, 1):
            f.write(f"ad{k:05}\t" + "\t".join(row) + "\n")
    print(len(rows))


if __name__ == "__main__":
    main()
