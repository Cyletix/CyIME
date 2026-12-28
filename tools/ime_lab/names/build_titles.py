"""姓 + 称呼写在句子里（张姐在吗、跟李哥说一声、陈工的电话多少）的评测题。人名那套题（build_names.py）只单打称呼，没有放进句子。

句子由下面的姓、称呼、句式拼出来，姓按大致的人数多少抽，不是抄来的；同样的参数每次出同一批。按文字的哈希分成 tune、final 两半。

    python3 build_titles.py OUT.tsv [句数，默认 2400]

写出 id、half、group（称呼）、text、pinyin，接 public_eval/keys.py。
"""
import hashlib
import random
import sys

from pypinyin import Style, lazy_pinyin

SURNAMES = ("王李张刘陈杨黄赵吴周徐孙马朱胡郭何高林罗郑梁谢宋唐许韩冯邓曹彭曾肖田董潘袁蔡蒋余于杜叶程魏苏吕丁任卢姚沈钟姜崔谭陆范汪廖石金韦贾夏付方邹熊白孟秦邱侯江尹薛闫段雷龙黎史陶贺毛郝顾龚邵万覃武钱戴严莫孔向常")
READING = {"曾": "zeng", "任": "ren", "石": "shi", "覃": "qin", "贾": "jia", "尹": "yin", "沈": "shen", "薛": "xue"}
# 称呼和它的份量：聊天里 哥 姐 总 老师 最多。
TITLES = {"哥": 6, "姐": 6, "总": 4, "老师": 4, "工": 2, "叔": 2, "姨": 2, "医生": 1, "师傅": 2, "主任": 1, "经理": 2, "老板": 1, "教练": 1, "阿姨": 1, "老X": 3, "小X": 4}
FRAMES = ["{n}在吗", "{n}你好", "{n}早上好", "{n}到了没", "问一下{n}", "跟{n}说一声", "{n}帮个忙", "谢谢{n}", "{n}的电话多少", "等{n}回来", "文件发给{n}了", "{n}让我来的", "昨天碰到{n}了", "{n}新年快乐",
          "找{n}签个字", "{n}今天没来", "{n}请客", "{n}说可以", "你问问{n}", "{n}辛苦了", "我跟{n}一起去", "{n}麻烦您了", "这个是{n}的", "{n}什么时候有空", "刚才{n}找你", "{n}我到楼下了", "让{n}来接你", "听{n}说的"]


def main():
    random.seed(1228)
    count = int(sys.argv[2]) if len(sys.argv) > 2 else 2400
    weights = [1 / (i + 6) for i in range(len(SURNAMES))]
    seen, rows = set(), []
    while len(rows) < count:
        surname = random.choices(SURNAMES, weights)[0]
        title = random.choices(list(TITLES), list(TITLES.values()))[0]
        name = title.replace("X", surname) if "X" in title else surname + title
        frame = random.choice(FRAMES)
        text = frame.format(n=name)
        if text in seen:
            continue
        seen.add(text)
        reading = {surname: READING.get(surname) or lazy_pinyin(surname, style=Style.NORMAL)[0]}
        spelt = lambda part: [s.replace("ü", "v") for s in lazy_pinyin(part, style=Style.NORMAL)] if part else []
        before, after = frame.split("{n}")
        called = [reading.get(c) or spelt(c)[0] for c in name]
        half = "final" if hashlib.sha256(text.encode()).digest()[0] & 1 else "tune"
        rows.append((half, title, text, "'".join(spelt(before) + called + spelt(after))))
    with open(sys.argv[1], "w", encoding="utf-8", newline="\n") as out:
        out.write("id\thalf\tgroup\ttext\tpinyin\n")
        for number, row in enumerate(rows):
            out.write(f"ti{number:04d}\t" + "\t".join(row) + "\n")
    print(len(rows), "cases,", sum(row[0] == "final" for row in rows), "final")


if __name__ == "__main__":
    main()
