#!/usr/bin/env python3
"""地址连着打的写法：苏州市虎丘区、江苏省苏州市虎丘区、苏州虎丘区、苏州虎丘。生成 app/data/cyime_addresses.tsv。

词库里单个的「苏州市」「虎丘区」都有，连着打却常常不对（九键「舟山市嵊泗县」出「周前是生死战」）：整句模型是聊天训的，少见的地名
它觉得哪都不像。把市和区县连着的写法当一个词收进来，就不用两个少见的词各输一次。

    npm pack china-division@2.7.0 && tar xzf china-division-2.7.0.tgz   # 行政区划（LICENSE 是 WTFPL，npm 上标 MIT）
    pip install pypinyin==0.56.0                                        # 词库里没有整名的读音（MIT）
    python3 tools/dictionaries/addresses.py package/dist <雾凇构建产物目录 rime_ice>

读音优先用词库里的整名、去掉「市、区、县」的名字、头两个字；都没有的按整名用 pypinyin 注，READINGS 里是两边都不对的。
权重在构建脚本里统一写 10：只打声母时（szhq）排在所有常说的词后面。
DROPPED：在 17 万句公开的对话、对白、新闻、评论里，和平常的话同一串键的（见见 → 吉安吉安、教练 → 吉安吉安、西安新城 → 县新城），不收。
没收：市名和区县名一样的简称（长沙长沙）、开发区这类不是行政区的、街道和乡镇（四万个）、港澳台。
"""
import json
import re
import sys
from pathlib import Path

from pypinyin import lazy_pinyin, load_phrases_dict

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "app/data/cyime_addresses.tsv"
MUNICIPAL = {"北京市", "天津市", "上海市", "重庆市"}
SKIP = re.compile("天衢|渤海|冀南|滨湖新|市辖|直辖|开发区|园区|管理区|示范|高新|产业|工业|集聚|度假|合作区|农场|林场|林区$|矿区$|"
                  "学院|生态园|新区$|新城$|物流|实验区|名胜|街道|风景")
# 去掉最后一个字不成话的（岫岩满族自治、六枝特、土默特左），不出简称。
WHOLE = re.compile("自治[县旗]$|[左右前后中]旗$|联合旗$|特区$|族区$|委员会$")
READINGS = {"长泰": "chang tai", "长垣": "chang yuan", "会理": "hui li", "会东": "hui dong", "会同": "hui tong", "会宁": "hui ning", "会昌": "hui chang",
            "会泽": "hui ze", "番禺": "pan yu", "单县": "shan xian", "莘县": "shen xian", "浚县": "xun xian", "蔚县": "yu xian", "尉犁": "yu li",
            "铅山": "yan shan", "东阿": "dong e", "大埔": "da bu", "中牟": "zhong mu", "繁峙": "fan shi", "泌阳": "bi yang", "行唐": "xing tang",
            "洞口县": "dong kou xian", "长子县": "zhang zi xian", "得荣": "de rong", "石柱": "shi zhu", "塘厦": "tang xia", "黔西南": "qian xi nan"}
# 两种都有人打的（词库收的是前一种，地名读后一种）。
TWO = {"大涌": ("da yong", "da chong"), "称多": ("cheng duo", "chen duo"), "丹棱": ("dan ling", "dan leng"), "绥棱": ("sui ling", "sui leng"), "穆棱": ("mu ling", "mu leng")}
DROPPED = set("吉安新干 吉安市吉安 吉安市永新 西安鄠邑 西安新城 六安裕安 辽源西安 益阳资阳 淄博淄川 鸡西滴道 遵义桐梓 西安高陵 白山临江 淄博高青 淄博沂源 "
              "淄博博山 林芝波密 吉安峡江 吉安吉水 吉安万安 十堰竹溪".split())


def readings(ice):
    """地名 → 拼音的函数；ice 是雾凇构建产物目录。"""
    listed = {}
    for table in ("base", "ext"):
        for line in open(ice / f"cn_dicts/{table}.dict.yaml", encoding="utf-8"):
            fields = line.rstrip("\n").split("\t")
            if len(fields) == 3 and len(fields[0]) > 1 and len(fields[1].split()) == len(fields[0]) and fields[2].isdigit():
                weight = int(fields[2])
                if weight > listed.get(fields[0], (-1,))[0]:
                    listed[fields[0]] = (weight, fields[1])
    load_phrases_dict({name: [[s] for s in reading.split()] for name, reading in READINGS.items()})

    def reading(name):
        for part in (name, name[:-1], name[:2]):
            if len(part) > 1 and (part in READINGS or part in listed):
                found = READINGS[part] if part in READINGS else listed[part][1]
                return found.split() + lazy_pinyin(name[len(part):])
        return lazy_pinyin(name)
    return reading


def main():
    divisions, reading = Path(sys.argv[1]), readings(Path(sys.argv[2]))
    rows = {}

    def add(name, syllables):
        if name in DROPPED or not re.fullmatch("[\u4e00-\u9fff]{4,}", name):
            return
        assert len(syllables) == len(name) and all(re.fullmatch("[a-z]+", s) for s in syllables), (name, syllables)
        spelled = [" ".join(syllables)]
        for place, both in TWO.items():
            if place in name:
                at = name.index(place)
                spelled = [" ".join(syllables[:at] + way.split() + syllables[at + 2:]) for way in both]
        for one in spelled:
            rows.setdefault((name, one))

    for province, cities in json.loads((divisions / "pca.json").read_text(encoding="utf-8")).items():
        for city, areas in cities.items():
            if "直辖" in city:
                continue
            city = province if province in MUNICIPAL else city
            short = re.sub("市$", "", city)
            for area in areas:
                if SKIP.search(area):
                    continue
                spelled, ending = reading(city), reading(area)
                add(city + area, spelled + ending)
                if city != province:
                    add(province + city + area, reading(province) + spelled + ending)
                add(short + area, spelled[:len(short)] + ending)
                if len(area) > 2 and area[:-1] != short and not WHOLE.search(area):
                    add(short + area[:-1], spelled[:len(short)] + ending[:-1])
    header = ("# 地址连着打的写法（苏州市虎丘区、江苏省苏州市虎丘区、苏州虎丘区、苏州虎丘），tools/dictionaries/addresses.py 生成，数据来自 china-division（WTFPL）。\n"
              "# 写法、拼音。权重都是 10，在 tasks-chinese.gradle.kts 里写，只打声母时排在常说的词后面。\n")
    OUT.write_text(header + "".join(f"{name}\t{spelled}\n" for name, spelled in rows), encoding="utf-8", newline="\n")
    print(len(rows), "条")


if __name__ == "__main__":
    main()
