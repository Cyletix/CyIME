"""Build the evaluation set of numbers typed by their reading: prices, temperatures, times, heights, rooms (发烧三十八度五, 油价涨到九块四了).

The public dialogues write 38度5 and 9块4 or have the number cut out, subtitles say little more than 两个 and 三天, so none of the
other sets shows what happens to these. 252 sentences from the frames below, always the same ones; nobody wrote any of them.

    python3 build_numeral_set.py OUT_DIR

Writes OUT_DIR/numeral-cases.tsv: id, half, group, text, pinyin, context. The group is the frame's kind.
"""
import random
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin

DIGITS = "一二三四五六七八九"
FRAMES = {
    "度尾": ["发烧{a}度{d}", "烧到三十{e}度{d}", "体温三十{e}度{d}", "今天三十{e}度", "空调开{b}度"],
    "价钱": ["一共{b}块{d}", "才{l}块{d}一斤", "便宜{l}块钱", "找你{l}块{d}", "抢了{l}毛钱", "红包抢了{l}毛", "油价涨到{l}块{d}了", "每斤{l}块{d}", "运费{l}块"],
    "时间": ["{h}点{q}见", "明天{h}点{q}开会", "{h}点{q}的飞机", "我{h}点{q}到", "下午{h}点{q}行吗", "{h}点以后都行", "大概{h}点{q}吧", "睡到{h}点"],
    "身高体重": ["我一米{s}{d}", "他一米{s}", "体重{b}公斤", "瘦了{l}斤", "鞋子{e2}码", "孩子{l}斤{d}两"],
    "日期": ["{m}月{b1}号出发", "{m}月{b1}号之前", "我生日{m}月{b1}", "初{l1}回老家", "周{w}见", "下周{w}考试", "定在{m}月{b1}"],
    "号数": ["我在{l1}楼", "住{b}栋{l1}单元", "{l1}号线到底", "第{l1}名", "坐{b}路公交", "{b}号桌", "{l1}班教室", "走{l1}号出口"],
    "人数": ["{l}个人一桌", "来了{b}个人", "订{l}张票", "买{l}瓶水", "还剩{l}个", "要{l}份", "两百{t}十个", "一共{l}位"],
}


def teens():
    ten = "十" if random.random() < .4 else random.choice("二三四五六七八九") + "十"
    return ten + random.choice(DIGITS)


def main():
    random.seed(7)
    pick, seen, rows = random.choice, set(), []
    for group, frames in FRAMES.items():
        kept = 0
        while kept < 36:
            text = pick(frames).format(
                a=pick(["三十七", "三十八", "三十九"]), d=pick(DIGITS), e=pick("五六七八九"), b=teens(), l=pick("一两三四五六七八九十"),
                l1=pick("一二三四五六七八九十"), h=pick(["一", "两", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二"]),
                q=pick(["", "半", "一刻", "十分", "二十", "四十五"]), s=pick("五六七八"), e2=pick(["三十六", "三十七", "三十八", "四十", "四十二"]),
                m=pick(["一", "二", "三", "四", "五", "六", "七", "八", "九", "十", "十一", "十二"]),
                b1=pick(["一", "三", "五", "八", "十", "十二", "十五", "十八", "二十", "二十三", "二十五", "二十八", "三十"]),
                w=pick("一二三四五六日"), t=pick("三四五六七八九"))
            if text in seen:
                continue
            seen.add(text)
            kept += 1
            rows.append((group, text, "'".join(s.replace("ü", "v") for s in lazy_pinyin(text, style=Style.NORMAL))))
    out_dir = Path(sys.argv[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "numeral-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, (group, text, pinyin) in enumerate(rows):
            f.write(f"nu{n:04d}\t{'final' if n % 2 else 'tune'}\t{group}\t{text}\t{pinyin}\t\n")
    print(len(rows), "numeral cases")


if __name__ == "__main__":
    main()
