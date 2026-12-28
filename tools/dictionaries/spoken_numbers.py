"""拼音打的号码：房间号（四零二、一二零三）、公交（一零一路、坐三路）、楼栋（六栋一单元）、报警急救（打一二零），还有 五折起、涨了百分之，写成 cyime_domain_terms.tsv 的行。

    python3 tools/dictionaries/spoken_numbers.py        # 打印出来，贴在 app/data/cyime_domain_terms.tsv 最后一段

雾凇的腾讯词表收了 四〇二，没收大家写的 四零二，连着打就拼成「我住四灵儿」「等三菱二路车」（2026-12-29）。
五折起、六栋一单元、涨了百分之 词库里没有，成了 五折七、流动一单元、长了百分之。
权重是照三种键盘上同一串键的常用词定的：和它们撞的压低，单打那个词首选不变。
"""
DIGITS = dict(zip("一二三四五六七八九", "yi er san si wu liu qi ba jiu".split()))


def crowded(a: str, b: str) -> bool:
    """九键 一零四 和 已经是 同键；14 键 一零五 和 已领取、五零七 和 去领取、四零一 和 私领域 同键，九键 四零五 和 私领域 同键。"""
    return a == "一" or (a in "五七" and b in "五七") or a + b in ("四一", "四五")


def rows():
    pairs = [(a, b) for a in DIGITS for b in DIGITS]
    for a, b in pairs:
        yield f"{a}零{b}", f"{DIGITS[a]} ling {DIGITS[b]}", 60 if crowded(a, b) else 1000
    for a, b in pairs:  # 已经一路 走到这里
        yield f"{a}零{b}路", f"{DIGITS[a]} ling {DIGITS[b]} lu", 20 if a == "一" else 600
    for floor in "一二":
        for a, b in pairs:
            yield f"{floor}{a}零{b}", f"{DIGITS[floor]} {DIGITS[a]} ling {DIGITS[b]}", 30 if floor + a + b == "一三五" else 90  # 九键 自然景物
    for number, code in (("一一零", "yi yi ling"), ("一二零", "yi er ling"), ("一一九", "yi yi jiu")):
        yield number, code, 100
        yield "打" + number, "da " + code, 300
        yield "拨打" + number, "bo da " + code, 100
    ten = dict(DIGITS, 十="shi")
    for n, code in list(DIGITS.items())[2:]:
        yield n + "折起", code + " zhe qi", 1000
    for n, code in ten.items():
        yield f"坐{n}路", f"zuo {code} lu", 300
    for n, code in DIGITS.items():
        yield f"坐十{n}路", f"zuo shi {code} lu", 100
    for block, code in ten.items():
        for unit in "一二三四":
            yield f"{block}栋{unit}单元", f"{code} dong {DIGITS[unit]} dan yuan", 100
    for verb, code in (("涨了", "zhang le"), ("降了", "jiang le")):
        yield verb + "百分之", code + " bai fen zhi", 1000


if __name__ == "__main__":
    for row in rows():
        print(*row, sep="\t")
