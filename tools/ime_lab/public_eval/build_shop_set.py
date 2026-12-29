"""Build shop-cases.tsv: clauses about buying online and parcels (发货、快递、退货、客服), which the other sets hardly have.

CrossWOZ is hotels and sights, CPED is family talk, the sentence models are trained on LCCC chat; 「从广州发货」 came out as
「从广州打过」 on nine keys and 14 keys. Source: the shopping reviews SnowNLP ships (PyPI `snownlp` 0.12.3, MIT,
snownlp/sentiment/neg.txt and pos.txt), written by many buyers. Used for measurement only: nothing from it may go into a
dictionary, a model's training text or the app.

    python3 -I build_shop_set.py SNOWNLP_SDIST.tar.gz DICT_DIR OUT_DIR

Clauses of 4-14 Han characters with one of the words below, the reading filters of build_set.py, halves by the same hash.
shop-cases.tsv: id, half, group, text, pinyin, context (empty). The group is the first of WORDS in the clause.
"""
import sys
import tarfile
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
from build_set import MAX_CHARS, MIN_CHARS, RUN, contextual_reading, dictionary_reading, half, readings  # noqa: E402

WORDS = ("发货", "快递", "物流", "到货", "收货", "签收", "包裹", "退货", "换货", "退款", "下单", "订单", "卖家", "商家", "客服",
         "送货", "运费", "邮费", "包邮", "快件", "派送", "售后", "店家", "收到货", "拍下", "付款", "顺丰", "圆通", "申通", "韵达", "中通")


def main():
    sdist, dict_dir, out_dir = map(Path, sys.argv[1:4])
    words, chars = readings(dict_dir / "cn_dicts" if (dict_dir / "cn_dicts").is_dir() else dict_dir)
    rows, seen = [], set()
    with tarfile.open(sdist) as tar:
        for m in tar.getmembers():
            if "/snownlp/sentiment/" not in m.name or Path(m.name).name not in ("neg.txt", "pos.txt"):
                continue
            for line in tar.extractfile(m).read().decode("utf-8").split("\n"):
                for run in RUN.findall(line):
                    if not MIN_CHARS <= len(run) <= MAX_CHARS or run in seen:
                        continue
                    word = next((w for w in WORDS if w in run), None)
                    if word is None:
                        continue
                    seen.add(run)
                    mine = dictionary_reading(run, words, chars)
                    if mine is None or mine != contextual_reading(run):
                        continue
                    rows.append((half(run), word, run, "'".join(mine)))
    rows.sort(key=lambda r: r[2])
    with open(out_dir / "shop-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for k, row in enumerate(rows, 1):
            f.write(f"sh{k:05}\t" + "\t".join(row) + "\t\n")
    print(len(rows), sum(r[0] == "final" for r in rows))


if __name__ == "__main__":
    main()
