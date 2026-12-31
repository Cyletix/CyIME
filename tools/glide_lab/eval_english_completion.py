"""英文补全的离线评测：每个词要打几个字母，才在补全的前三个里看见它。

和应用一样排（AssociationService.getEnglishAssociations，不算学过的词、改正词）：前面有词按双词表，句首按句首表，逗号、数字后面按双词表里的单词概率。
只算 3 个字母以上、词表里有的词；一直没看见就算打完整个词。--before 照 2027-01-01 以前的排法（句首照网页词频、前面有词时只排词频前 30 个）。

用法：python -B tools/glide_lab/eval_english_completion.py [--before] <文本，一行一条消息> ...
测试文本不进仓库。2027-01-01 用的：NLTK 的 nps_chat（聊天室）、webtext 的 overheard（路边听来的对话），Taskmaster-2 用户句（和句首表的来源同一类对话，偏好看）。
"""
import argparse
import collections
import pathlib
import sys

sys.path.insert(0, str(pathlib.Path(__file__).resolve().parent))
import build_english_starts as starts  # noqa: E402
import eval_english_next_words as pairs  # noqa: E402


def main() -> None:
    parser = argparse.ArgumentParser()
    parser.add_argument("--before", action="store_true")
    parser.add_argument("texts", nargs="+", type=pathlib.Path)
    args = parser.parse_args()
    ids, unigram, table, _, _ = pairs.load(starts.ASSETS)
    first = dict(line.split() for line in (starts.ASSETS / "english_starts.txt").read_text(encoding="utf-8").splitlines() if line[0] != "#")
    rank = {}
    for number, line in enumerate((starts.ASSETS / "english.txt").read_text(encoding="utf-8").splitlines()):
        rank.setdefault(line.strip().lower(), number + 1)
    for line in (starts.ASSETS / "english_completion_words.txt").read_text(encoding="utf-8").splitlines():
        if line.strip() and line[0] != "#":
            word, place = line.split()[:2]
            rank.setdefault(word, int(place))
    rank.pop("", None)
    words = collections.defaultdict(list)
    for word in sorted(rank, key=rank.get):
        for end in range(1, len(word)):
            words[word[:end]].append(word)

    def cost(previous, start, word):
        alone = unigram[ids[word]] if word in ids else pairs.UNKNOWN
        if start:
            return int(first[word]) / 10 if word in first else alone + 0.6931
        if previous not in ids or word not in ids:
            return alone
        return table.get((ids[previous], ids[word]), alone + pairs.UNSEEN)

    def shown(previous, start, typed):
        pool = words[typed]
        if args.before:
            return pool[:3] if previous is None else sorted(pool[:30], key=lambda word: cost(previous, False, word))[:3]
        return sorted(pool, key=lambda word: cost(previous, start, word))[:3]

    for path in args.texts:
        found = collections.defaultdict(lambda: [0, 0, 0, 0])
        for line in path.read_text(encoding="utf-8", errors="ignore").splitlines():
            for previous, word, start in starts.units(line):
                if len(word) < 3 or word not in rank:
                    continue
                need = next((end for end in range(1, len(word)) if word in shown(previous, start, word[:end])), len(word))
                row = found["句首" if start else "前面有词" if previous else "逗号、数字后面"]
                row[0] += 1
                row[1] += len(word)
                row[2] += need
                row[3] += need <= 2
        for place, (count, letters, typed, soon) in sorted(found.items()):
            print(f"{path.name} {place}：{count} 个词，要打 {typed / letters:.1%} 的字母，两个字母以内看见 {soon / count:.1%}")


if __name__ == "__main__":
    main()
