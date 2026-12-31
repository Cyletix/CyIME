"""生成英文句首表 app/src/main/assets/english_starts.txt：一句话的第一个词常是什么（补全、拼错改正用，见 EnglishBigrams.SENTENCE_START）。

双词表只管「前一个词 + 这个词」，句首没有前一个词，以前照网页词频排：h 先出 have、home，可一句话多半是 how、hi、hey 开头。

来源：Taskmaster-1 对话 self-dialogs.json 里用户说的话（Google，CC BY 4.0，https://github.com/google-research-datasets/Taskmaster），
只存统计，不存句子。输入框开头、句号、问号、感叹号后面的第一个词算句首。
每行「词 分数」，分数是 -ln P × 10，P = 句首词频占 0.5 + 双词表里的单词概率占 0.5（订餐、订票的对话里 ok、yes 偏多，一半单词概率拉回来）；
至少见过 MIN_COUNT 次的才存，没存的词由应用按 0.5 × 单词概率算。

用法：python -B tools/glide_lab/build_english_starts.py <self-dialogs.json>
双词表重新生成以后要跟着重跑一次。评测 eval_english_completion.py。
"""
import collections
import json
import math
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets"
START_WEIGHT = 0.5
MIN_COUNT = 5
# 订餐、订票、修车的对话才常用来开头的词，不收（照样能补全，只是不提前）。
TOPIC = set("""venti grande tall almond soy skim iced decaf latte mocha caramel espresso pizza pepperoni bacon ham sausage onion onions
garlic tomato olives mushrooms pineapple stuffed thin crust ranch buffalo vanilla cinnamon chocolate chicken patio booth indoor
toyota honda chevy ford bmw nissan orlando captain sally jenny papa intelligent assistant tickets seats xl medium regular""".split())
UNIT = re.compile(r"[A-Za-z]+(?:['’][A-Za-z]+)*|[.!?\n]+|[^\sA-Za-z]+")


def units(text: str):
    """一段话 → (前一个词, 词, 是不是句首)。词都小写、去撇号；隔着逗号、数字的没有前一个词，也不算句首（同 EnglishPreviousWord.context）。"""
    previous, start = None, True
    for match in UNIT.finditer(text):
        token = match.group()
        if token[0].isalpha():
            word = token.lower().replace("'", "").replace("’", "")
            yield previous, word, start
            previous, start = word, False
        else:
            previous, start = None, token[0] in ".!?\n"


def main() -> None:
    unigram = {}
    for line in (ASSETS / "english_bigrams.txt").open(encoding="utf-8"):
        parts = line.split()
        if len(parts) == 2:
            unigram[parts[0]] = math.exp(-int(parts[1]) / 10)
    counts: collections.Counter[str] = collections.Counter()
    for dialog in json.loads(pathlib.Path(sys.argv[1]).read_text(encoding="utf-8")):
        for utterance in dialog["utterances"]:
            if utterance["speaker"] == "USER":
                counts.update(word for _, word, start in units(utterance["text"]) if start and word in unigram and word not in TOPIC)
    total = sum(counts.values())
    rows = {word: round(-math.log(START_WEIGHT * count / total + (1 - START_WEIGHT) * unigram[word]) * 10)
            for word, count in counts.items() if count >= MIN_COUNT}
    (ASSETS / "english_starts.txt").write_text(
        "# 英文句首表，由 tools/glide_lab/build_english_starts.py 从 Taskmaster-1 对话统计生成，不要手改。词 分数（-ln P × 10）\n"
        + "".join(f"{word} {score}\n" for word, score in sorted(rows.items(), key=lambda item: (item[1], item[0]))),
        encoding="utf-8", newline="\n")
    print(f"{total} sentence starts, {len(rows)} words")


if __name__ == "__main__":
    main()
