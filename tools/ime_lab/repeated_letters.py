"""Which character one letter pressed over and over stands for (hhhhh 哈哈哈哈哈, #1246).

For each letter, the characters people write three and four times in a row in the public chat corpus (LCCC, MIT), most
used first, with their usual reading: the table under translator/cyime_repeated_letters of the 26-key schema
(app/build-logic/tasks-chinese.gradle.kts). A letter that is a syllable itself (a, e, o) stands for the characters read
exactly so before the others. Fewer than --least uses are left out.

Usage: python repeated_letters.py COUNTS.tsv[.gz] 8105.dict.yaml [--characters 4] [--least 10]
COUNTS: word<TAB>count from chat_word_counts.py.
"""
import argparse
import gzip
from collections import Counter, defaultdict


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("counts")
    parser.add_argument("characters_dict")
    parser.add_argument("--characters", type=int, default=4)
    parser.add_argument("--least", type=int, default=10)
    args = parser.parse_args()

    readings = {}  # character -> (weight, its most common reading)
    for line in open(args.characters_dict, encoding="utf-8"):
        fields = line.rstrip("\n").split("\t")
        if len(fields) >= 3 and len(fields[0]) == 1 and fields[2].isdigit():
            readings[fields[0]] = max(readings.get(fields[0], (0, "")), (int(fields[2]), fields[1]))
    used = Counter()
    with (gzip.open if args.counts.endswith(".gz") else open)(args.counts, "rt", encoding="utf-8") as lines:
        for line in lines:
            word, count = line.rstrip("\n").split("\t")
            if len(word) in (3, 4) and len(set(word)) == 1 and word[0] in readings:
                used[word[0]] += int(count)
    letters = defaultdict(list)
    for character, count in used.items():
        reading = readings[character][1]
        if count >= args.least:
            letters[reading[0]].append((reading != reading[0], -count, character, reading))
    for letter in sorted(letters):
        best = sorted(letters[letter])[:args.characters]
        print(f"{letter}: {' '.join(f'{character} {reading}' for _, _, character, reading in best)}")


if __name__ == "__main__":
    main()
