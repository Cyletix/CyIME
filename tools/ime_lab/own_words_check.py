"""自己的叫法（店名、小区、项目、宠物、群名）挑过一次，再写进句子：首选里还有没有它。真引擎，量的工具，不是过不过的检查。

词是照着常见起名法编的，多数有更常见的同音写法（拾光书店 / 时光书店），词库里有的自动去掉。和 taught_aside_check.py 一起看：那边量
「选错一次带偏别的句子」，这边量「真想要的叫法选过以后还让不让」。

    python3 tools/ime_lab/own_words_check.py 工作目录 [--layout 26键] [--picks 1] [--final]

工作目录：host_replay/cloud_setup.sh 备好的。要装 pypinyin。--out 写下每一句的结果，改前改后逐句比。
"""
from __future__ import annotations

import argparse
from pathlib import Path

from pypinyin import Style, lazy_pinyin

from taught_aside_check import LAYOUTS, measure

WORDS = """拾光书店 沐风民宿 青禾小区 云启科技 知行教育 禾木咖啡 锦绣苑 悦己美甲 初见花店 小满面馆 半亩花田 南栀美容 屿见咖啡 素食记 觅食堂 栖云山居
渔歌饭店 听雨茶社 言午烤肉 尚品家具 恒瑞药房 百味居 鑫源超市 佳禾幼儿园 启明项目 星河计划 天枢系统 蓝鲸小组 破晓行动 云梯项目 海棠湾 橙子班
御景园 翠屏苑 书香里 金桂园 锦园路 康宁里 学林雅居 滨江一号 向阳里 团团圆圆 米粒儿 可乐仔 布丁狗 糯米团 旺仔哥 小煤球
周末球局群 一家亲群 老友记群 搬砖小队 早起打卡群 吃货联盟 羽球小分队 追剧小组 老张家 三哥烧烤 大刘修车 阿珍发廊 胖子面馆 徐记海鲜 王婆大虾 老街口""".split()
# 另编的一套，核对用。
FINAL = """朴野民宿 晴川书院 鹿鸣茶馆 松间酒店 归朴堂 漫咖啡馆 杳杳甜品 泊心客栈 珂蓝珠宝 迦南超市 蕴秀小区 珑悦府 澜庭小区 曦和项目 祝融计划 玄武系统 灵犀助手 砺剑行动 青藤小组
宸宇物流 奕辰科技 沁园食府 盈丰超市 舒禾月子中心 童梦幼儿园 颐和药店 隆昌五金 福顺饭馆 吉祥馄饨 东篱茶室 芥末花园 荔湾公寓 芸窗书店 筑梦学院 煦阳公寓 鲸落酒吧 雁栖酒店
阿旺水果店 小鹿班 蜗牛小队 老地方烧烤 二舅麻辣烫 考研冲刺群 楼下拿铁 夜跑小分队 毛豆妹妹 奶盖猫 招财哥""".split()
FRAMES = ["我在{w}等你", "下午去{w}吧", "{w}今天休息", "把{w}的地址发我", "你知道{w}在哪吗", "昨天去了一趟{w}"]


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("work", type=Path)
    parser.add_argument("--layout", default="26键", choices=list(LAYOUTS))
    parser.add_argument("--picks", type=int, default=1)
    parser.add_argument("--final", action="store_true", help="另编的那一套")
    parser.add_argument("--out", type=Path)
    args = parser.parse_args()
    work = args.work.resolve()
    known: set[str] = set()
    for path in (work / "tpl").rglob("*.dict.yaml"):
        known.update(line.split("\t", 1)[0] for line in path.read_text(encoding="utf-8").splitlines() if "\t" in line)
    words = [word for word in (FINAL if args.final else WORDS) if word not in known]

    def keys(text):
        return LAYOUTS[args.layout][1](lazy_pinyin(text, style=Style.NORMAL))

    rows = [f"T\t{keys(word)}\t{word}" for word in words for _ in range(args.picks)]
    cases = {frame.format(w=word): word for word in words for frame in FRAMES}
    rows += [f"M\town\t{keys(text)}\t{text}" for text in cases]
    measured = measure(work, args.layout, rows)
    if args.out:
        args.out.write_text("".join("\t".join(row) + "\n" for row in measured), encoding="utf-8")
    print(f"{args.layout}：{len(words)} 个叫法各挑 {args.picks} 次，{len(measured)} 句：首选全对 {sum(row[4] == '1' for row in measured)}，"
          f"首选里有它 {sum(cases[row[3]] in row[5] for row in measured)}，整句在第二 {sum(row[4] == '2' for row in measured)}")


if __name__ == "__main__":
    main()
