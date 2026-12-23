"""被 70/30 聊天混合误压的常用词，成批找出来，生成 app/data/cyime_chat_floor.tsv（只往上提）。

起因：2026-12-23 用户实测九键 6342 打不出「没啊」。chat_base_weights.py 按聊天次数把雾凇词频混了 30%，聊天次数表里没有的词
按 1 次算，权重一下掉到原来的几十分之一。没有次数的有两种，都不是真的没人说：分词时总被切开的（来|了、点|赞、没|啊），
和做次数表时整类漏掉的（日本、操作、合同、混蛋）。结果九键打 riben 先出「私奔」，laile 先出「开了、开课、来客」。

这里改用词组模型（公开语料，安装包里那一份 .lm）估每个词在聊天里有多常说：模型里的整词概率，加上切成两三段时的概率
（只算语料里真的接在一起出现过的）。换到雾凇词频的总数上，记作 n。两条规则，只提不降：

  1. 两个字、单独说得出口的词（整条消息就是它的占三成以上，或 jieba 词典里有）：权重至少 n / 10。
  2. 雾凇原来 5000 以上、jieba 词典里有的词：本该混成 原权重^0.7 × n^0.3，现在不到它三分之一的，提到它的六成。
  3. 词典里根本没有的「单字 + 语气词」（赞啊、早呀、对哇、谁了、哎呦）：九键两个音节只出词典里的词，没有就整个打不出来，
     只能一个字一个字点。单字要是动词、形容词、代词、叹词（号、斤、岁 这类跟在数字后面的不算），单独说得出口。补进去，最多 3000，
     和 cyime_user_fixes.tsv 里「没啊、在呢」那批一样：打得出来，不抢更常说的词。

不越过更常说的：同一串九键数字、字数相同的词里，谁的 n 不比它小，就排在谁后面。三个字以上的词在 14 键、26 键上还常打首字母，
首字母在 14 键上按同样几个键的也这样比（不然 起来时 会被 浅蓝色、快去吧 被 狂犬病 顶掉）。
不提的（照旧打得出，只是不主动往前放）：骂人、粗俗和身体部位的、自杀自残的、的/了/吗 开头的碎片、「…得/地/着」（另有规则，见 particle_weights.py），还有雾凇里权重明显
不是词频的（1000 万以上）。

    pip install jieba==0.42.1            # MIT，只用词典判断是不是一个词
    python3 -I tools/ime_lab/chat_floor_table.py 整句模型.lm 雾凇压缩包.zip 生成好的rime_ice目录 app/data/cyime_chat_floor.tsv

雾凇压缩包是 tasks-chinese.gradle.kts 里固定的那一版；rime_ice 目录是没有这张表时 prepareChineseDictionaries 的产物。
"""
from __future__ import annotations

import collections
import io
import math
import re
import struct
import sys
import zipfile
from pathlib import Path

import jieba
import jieba.posseg

HERE = Path(__file__).resolve().parent
sys.path.insert(0, str(HERE))
sys.path.insert(0, str(HERE / "ngram"))
from ext_weights import FastModel  # noqa: E402

SHARE, MESSAGE, MIN_WORD, MIN_NEW = 0.1, 0.3, 2e-7, 1e-6
PARTICLES = {"啊": "a", "吗": "ma", "吧": "ba", "呢": "ne", "呀": "ya", "啦": "la", "嘛": "ma", "哦": "o", "哇": "wa", "呗": "bei",
             "咯": "lo", "诶": "ei", "哈": "ha", "噢": "o", "喔": "o", "哟": "yo", "耶": "ye", "了": "le", "么": "me", "呐": "na",
             "嘞": "lei", "哒": "da", "呦": "you"}
BEFORE, ALSO = "varep", set("真约别不妈")  # jieba's tags of the characters a particle follows, and a few it tags otherwise
MIN_SPOKEN, SPOKEN_ALONE, SPOKEN_TOP = 1e-6, 0.25, 3000
FIRST_ALREADY = set("真哒 出吗 怕啊 转啊".split())  # nine keys already spell these first; as a word they fell behind 真大, 出马…
BLEND, GAP, MIN_FORMAL, FORMAL_BASE = 0.6, 3, 1e-7, 5000
SCALE = 1.08  # 聊天次数正常的 3 万个两字词，现在的权重和 原^0.7 × n^0.3 之比的中位数
VULGAR = re.compile("[屄肏屌艹婊]|[傻煞牛装苦撕逗懵二沙]逼|逼[逼叨]|[我日]操|操[你他她它蛋逼]|[卧握我]草|[卧握]槽|煞笔|傻比|沙比|尼玛|妈的|鸡巴|狗日|贱人|去死|撒币|[乳胸臀]|屁股|阴[茎道部唇]|处女|性[交爱欲奴]|做爱|裸体|强奸|卖淫|嫖|色情|淫"
                    "|[轮鸡通]奸|贱[货人种]|[下犯]贱|妓|智障|白痴|脑残|基佬|鬼子|裸[体照]|赤裸|全裸|毒龙|自杀|自残|跳楼|割腕|上吊")
FRAGMENT = re.compile("^[的了啊吗呢吧嘛啦呀着地得]")
OWN_RULE = re.compile("[得地着]$")
HAN = re.compile("[\u4e00-\u9fff]{2,4}")
KEYS = {c: str(d) for d, letters in enumerate(("abc", "def", "ghi", "jkl", "mno", "pqrs", "tuv", "wxyz"), 2) for c in letters}
KEYS14 = {c: group for group in ("qw", "er", "ty", "ui", "op", "as", "df", "gh", "jk", "l", "zx", "cv", "bn", "m") for c in group}
NOT_A_COUNT = 10_000_000
HEADER = """\
# 被 70/30 聊天混合误压的常用词（2026-12-23），tools/ime_lab/chat_floor_table.py 生成，不要手改。
# 和 cyime_user_fixes.tsv 一样只往上提：现在的权重不到这个数才提到。text<TAB>code<TAB>weight
"""


def rows(lines):
    body = False
    for line in lines:
        line = line.rstrip("\n")
        if line.strip() == "...":
            body = True
        elif body and not line.startswith("#"):
            fields = line.split("\t")
            if len(fields) >= 3 and fields[2].strip().isdigit():
                yield fields[0], fields[1], int(fields[2])


class Usage:
    """How often chat writes a text: as a word of the model, or as two or three words seen next to each other."""

    def __init__(self, path):
        self.m = FastModel(str(path))

    def seen(self, history, word):
        if history is None or word is None:
            return None
        begin, end = struct.unpack_from("<II", self.m.m, self.m.begin_offset + 4 * history)
        k = self.m._find(self.m.next_offset, begin, end, word)
        return None if k is None else self.m._value(self.m.logp_offset, k)

    def splits(self, text):
        m = self.m
        for k in range(1, len(text)):
            ids = m.id(text[:k]), m.id(text[k:])
            if self.seen(*ids) is not None:
                yield ids
        if len(text) == 3:
            ids = tuple(m.id(c) for c in text)
            if self.seen(*ids[:2]) is not None and self.seen(*ids[1:]) is not None:
                yield ids

    def of(self, text):
        m, total, whole = self.m, 0.0, self.m.id(text)
        if whole is not None:
            total += math.exp(m.ml(whole))
        for ids in self.splits(text):
            p = m.ml(ids[0]) + m.logp(ids[0], ids[1])
            total += math.exp(p + (m.logp3(*ids) if len(ids) == 3 else 0))
        return total

    def alone(self, text):
        """P that a whole message is this text."""
        m, total, whole = self.m, 0.0, self.m.id(text)
        ways = [(whole,)] if whole is not None else []
        for ids in ways + list(self.splits(text)):
            p, before = 0.0, (m.bos,)
            for word in ids + (m.eos,):
                p += m.logp(before[-1], word) if len(before) == 1 else m.logp3(before[-2], before[-1], word)
                before += (word,)
            total += math.exp(p)
        return total


def spoken(characters, texts, usage, tag):
    """{(text, code): P} of a character and a particle said on their own and in no dictionary.
    characters: {character: its most used reading}; texts: every word of every dictionary."""
    found = {}
    for character, reading in characters.items():
        if not (tag(character)[:1] in BEFORE or character in ALSO):
            continue
        for particle, code in PARTICLES.items():
            text = character + particle
            if character == particle or text in texts or text in FIRST_ALREADY or VULGAR.search(text) or FRAGMENT.search(text):
                continue
            used = usage.of(text)
            if used >= MIN_SPOKEN and usage.alone(text) >= SPOKEN_ALONE * used:
                found[text, reading + " " + code] = used
    return found


def floors(original, current, usage, is_word, added=()):
    """{(text, code): weight} to raise to. original: rime-ice's base weights; current: the built ones."""
    total = sum(original.values())
    readings = collections.defaultdict(list)
    for (text, code), weight in original.items():
        if HAN.fullmatch(text) and (text, code) in current:
            readings[text].append((code, max(weight, 1)))
    chat, result = {}, {}
    for text, codes in readings.items():
        used = usage.of(text)
        if used < 3e-8:
            continue
        whole = sum(weight for _, weight in codes)
        for code, weight in codes:
            n = used * total * weight / whole
            chat[text, code] = n
            if VULGAR.search(text) or weight >= NOT_A_COUNT:
                continue
            now, goal, known = current[text, code], 0, is_word(text)
            fragment = FRAGMENT.search(text) and len(set(text)) > 1 or OWN_RULE.search(text) or code.endswith(" yo")
            if len(text) == 2 and used >= (MIN_WORD if known else MIN_NEW) and not fragment:
                alone = known and text[-1] != "的" or usage.alone(text) >= MESSAGE * used
                if alone and SHARE * n > max(1.5 * now, 100):
                    goal = int(SHARE * n)
            blended = SCALE * weight ** 0.7 * n ** 0.3
            if known and weight >= FORMAL_BASE and used >= MIN_FORMAL and blended > GAP * now:
                goal = max(goal, int(BLEND * blended))
            if goal:
                result[text, code] = goal
    for key, used in dict(added).items():
        chat[key] = used * total
        result[key] = min(int(SHARE * chat[key]), SPOKEN_TOP)

    def groups(key):
        text, code = key
        yield len(text), "".join(KEYS.get(c, "") for c in code)
        if len(text) > 2:
            yield len(text), "initials", " ".join(KEYS14.get(syllable[0], "") for syllable in code.split())

    # Most used first, so that a rival's own new weight is settled before it limits others. Only words now ahead limit:
    # one that is behind already (a fragment nobody raises) stays behind.
    ahead = collections.defaultdict(list)
    for key in sorted(chat, key=lambda k: (-chat[k], k)):
        now = weight = current.get(key, 0)
        if key in result:
            limits = [new - 1 for group in groups(key) for old, new, text in ahead[group] if old > now and text != key[0]]
            weight = min([result[key]] + limits)
            # Too small a raise is none, and must not limit others as if it had been made.
            if weight > max(1.3 * now, 50):
                result[key] = weight
            else:
                del result[key]
                weight = now
        for group in groups(key):
            ahead[group].append((now, weight, key[0]))
    return result


def main():
    model, archive, built, output = map(Path, sys.argv[1:5])
    with zipfile.ZipFile(archive) as z:
        name = next(n for n in z.namelist() if n.endswith("cn_dicts/base.dict.yaml"))
        original = {(t, c): w for t, c, w in rows(io.TextIOWrapper(z.open(name), "utf-8"))}
    with open(built / "cn_dicts/base.dict.yaml", encoding="utf-8") as f:
        current = {(t, c): w for t, c, w in rows(f)}
    characters, texts = {}, {text for text, _ in current}
    for name in ("8105", "ext", "tencent"):
        with open(built / f"cn_dicts/{name}.dict.yaml", encoding="utf-8") as f:
            if name == "8105":
                for text, code, weight in sorted(rows(f), key=lambda row: row[2]):
                    characters[text] = code
            else:
                texts |= {line.split("\t")[0] for line in f}
    with open(built / "cyime_terms.dict.yaml", encoding="utf-8") as f:
        texts |= {line.split("\t")[0] for line in f}
    jieba.posseg.initialize()
    usage = Usage(model)
    added = spoken(characters, texts, usage, lambda c: jieba.posseg.dt.word_tag_tab.get(c, "-"))
    result = floors(original, current, usage, lambda text: jieba.dt.FREQ.get(text, 0) > 0, added)
    with open(output, "w", encoding="utf-8", newline="\n") as f:
        f.write(HEADER)
        for (text, code), weight in sorted(result.items(), key=lambda item: (-item[1], item[0])):
            f.write(f"{text}\t{code}\t{weight}\n")
    print(len(result), "of them new", sum(key in result for key in added), "->", output)


if __name__ == "__main__":
    main()
