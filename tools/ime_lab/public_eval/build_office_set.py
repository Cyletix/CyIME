"""整句评测用例：欠款借贷、单位办事、看病、家里用的东西这类词写在句子里（office_sentences.txt，每行：词|句子|句子）。

词是拿公开词频（wordfreq）和词组模型比出来的：平常不算少见、模型却觉得少见的。`tune` 半挑过 modern_words.h；`final` 半由没看过结果的人另写，
只记数。题里有的词就在表里，不是对别的词的泛化。只用来量，不进词库、不拿去训练。

    python3 build_office_set.py 输出目录        # 输出目录/office-cases.tsv
"""
import re
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin, load_phrases_dict

# pypinyin 读错的地方，照整句核对过。
READINGS = {"手套落": "shǒu tào là", "贷款还了": "dài kuǎn huán le", "下周还你": "xià zhōu huán nǐ", "装修前得": "zhuāng xiū qián děi", "到期得": "dào qī děi", "调高": "tiáo gāo", "还没": "hái méi", "还款": "huán kuǎn", "下月还": "xià yuè huán", "落我这": "là wǒ zhè", "抹布": "mā bù", "调成": "tiáo chéng"}


def main():
    load_phrases_dict({word: [[s] for s in reading.split()] for word, reading in READINGS.items()})
    rows, half = [], ""
    for line in (Path(__file__).parent / "office_sentences.txt").read_text(encoding="utf-8").splitlines():
        if line.startswith("## "):
            half = line[3:]
            continue
        word, *sentences = line.split("|")
        for text in sentences:
            assert word in text and re.fullmatch("[\u4e00-\u9fff]+", text), line
            if len(text) >= 4:
                rows.append((half, word, text, "'".join(lazy_pinyin(text, style=Style.NORMAL)).replace("ü", "v")))
    out_dir = Path(sys.argv[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "office-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, row in enumerate(rows):
            f.write("\t".join([f"of{n:04d}", *row, ""]) + "\n")
    print(len(rows), "cases,", sum(r[0] == "tune" for r in rows), "tune")


if __name__ == "__main__":
    main()
