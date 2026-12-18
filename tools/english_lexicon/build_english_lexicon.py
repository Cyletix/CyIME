"""构建英文纠错/补全词表 app/src/main/assets/english_lexicon.bin（由 EnglishLexicon.kt 读取）。

合并以下词源（按小写编码去重）：
- AOSP LatinIME en_US_wordlist.combined（Apache-2.0，提供词频、规范大小写与冒犯标记）：
  https://android.googlesource.com/platform/packages/inputmethods/LatinIME/+/master/dictionaries/en_US_wordlist.combined.gz
- AOSP LatinIME en_GB_wordlist.combined（同上，可选 --aosp-gb）：只补以上词源都没有的词（realising、cancelling 等英式拼写），
  按 en_US 的同一拟合换算词分；已有词一律不动（en_GB 对 ken、au 等的冒犯标记与大小写不可取）。
- app/src/main/assets/english.txt（补全主词表）
- app/src/main/assets/english_bigrams.txt 首段单词词分（-ln P * 10）
- rime_ice/cyime_english.dict.yaml 中权重 <= 1 的纯字母补充词

词分（-ln P，单位 0.1 nat，范围 0–254，越小越常用）优先级：
  unigrams > AOSP 线性拟合（两表交集最小二乘） > english.txt 排名估算 > EXTRA_RANK 估算。

专有名词标记（0x80）：仅在 AOSP 中以非全小写形式出现、且不在其余三源中的词，仅在首字母大写输入时建议。
冒犯标记（0x40）：AOSP 标记、SLURS、PROFANITY，或非 AOSP 词命中 PROFANE_STEMS；识别为已知词但不建议。

二进制格式（小端，ELX1）：
  Header (16B): "ELX1" | u32 word_count | u32 node_count | u32 root_offset
  Node (后序写入，子节点在父节点之前):
    u8 head       : [4:0] child_count, [5] WORD, [6] OFFENSIVE, [7] PLAIN_BELOW
    u8 best_prior : 子树内可建议词的最小词分（无则 255）
    if WORD:
      u8 prior
      u8 case_byte: [6:0] 0=lower, 1=Capitalized, 2=UPPER, 3=bitmask(后跟 u24 小端); [7] NAME
    children[child_count]: u8 letter('a'-'z', 升序) | u24 child_offset

用法: python -B tools/english_lexicon/build_english_lexicon.py --aosp <en_US_wordlist.combined[.gz]> [--aosp-gb <en_GB_wordlist.combined[.gz]>] [--rime <cyime_english.dict.yaml>]
（googlesource 下载时加 ?format=TEXT 得到 base64，解码后即 .gz。词按排序写入，同样输入得到逐字节相同的输出。）
"""

import argparse
import gzip
import math
import pathlib
import re
import struct

ROOT = pathlib.Path(__file__).resolve().parents[2]
ASSETS = ROOT / "app/src/main/assets"
OUT = ASSETS / "english_lexicon.bin"
DEFAULT_RIME = ROOT / "app/build/generated/chinese-assets/rime_ice/cyime_english.dict.yaml"

# 同滑行词表 BLOCKED 集合，补充 queer。
SLURS = set("""nigger niggers nigga niggas faggot faggots fag fags retard retards chink chinks spic spics kike kikes
wetback wetbacks tranny trannies gook gooks dyke dykes retarded homo homos queers wop wops dago dagos honky honkies
coon coons squaw squaws midget midgets queer""".split())
# 按整词匹配，避免误伤 cocktail、cockpit、Dickens。
PROFANITY = set("""asshole assholes bastard bastards bitch bitches boob boobs bullshit cock cocks cum cumming cumshot cumshots
cumfiesta cunt cunts dick dicks dildo dildos fuck fucked fucker fuckers fucking fuckity fucks goddamn goddamned hoe hoes
motherfucker motherfuckers motherfucking piss pissed pissing porn porno pornhub pornstar pornstars prick pricks pussies
pussy shit shithead shitty shits slut sluts tits twat wank wanker whore whores""".split())
# 仅用于非 AOSP 词源的子串过滤。
PROFANE_STEMS = ("fuck", "shit", "cunt", "bitch", "whore", "slut", "nigg", "fagg", "cocksuck", "dickhead", "asshole",
                 "pussy", "twat", "wank", "motherf", "bastard", "dildo", "jizz", "piss", "porn")

EXTRA_RANK = 15000
UNIGRAM_OFFSET = 2.72
LETTERS = re.compile(r"[A-Za-z]{1,40}")


def read_aosp(path):
    opener = gzip.open if path.suffix == ".gz" else open
    words = {}
    entry = re.compile(r"^ word=([^,]+),f=(\d+),flags=([^,]*)(.*)$")
    with opener(path, "rt", encoding="utf-8") as lines:
        for line in lines:
            m = entry.match(line.rstrip("\n"))
            if not m or not LETTERS.fullmatch(m.group(1)):
                continue
            word, f = m.group(1), int(m.group(2))
            offensive = "possibly_offensive=true" in m.group(4) or "offensive" in m.group(3).split(":")
            words.setdefault(word.lower(), []).append((word, f, offensive))
    # 同编码多写法时优先选有词频的小写形式，否则取词频最高者；冒犯标记随选中写法
    # （如 f=0 的冒犯小写 john 不影响人名 John，而 dick/Dick 选小写并屏蔽）。
    out = {}
    for code, variants in words.items():
        lower = [v for v in variants if v[0] == code and v[1] > 0]
        word, _, offensive = lower[0] if lower else max(variants, key=lambda v: v[1])
        out[code] = (max(v[1] for v in variants), word, offensive)
    return out


def read_unigrams(path):
    out = {}
    with open(path, encoding="utf-8") as lines:
        for line in lines:
            parts = line.split()
            if len(parts) != 2:
                break
            out[parts[0]] = int(parts[1])
    return out


def read_rime_extras(path):
    out = {}
    body = False
    with open(path, encoding="utf-8") as lines:
        for line in lines:
            if line.startswith("---"):
                body = False
            if line.strip() == "...":
                body = True
                continue
            if not body or line.startswith("#"):
                continue
            fields = line.rstrip("\n").split("\t")
            if len(fields) < 3 or not LETTERS.fullmatch(fields[0]) or fields[1] != fields[0].lower():
                continue
            if int(fields[2] or 0) <= 1:
                out.setdefault(fields[1], fields[0])
    return out


def fit(aosp, unigrams):
    pairs = [(aosp[c][0], unigrams[c] / 10) for c in aosp if c in unigrams]
    mx = sum(x for x, _ in pairs) / len(pairs)
    my = sum(y for _, y in pairs) / len(pairs)
    b = sum((x - mx) * (y - my) for x, y in pairs) / sum((x - mx) ** 2 for x, _ in pairs)
    return my - b * mx, b, len(pairs)


def case_of(code, spelling):
    if spelling == code:
        return b"\x00"
    if spelling == code[0].upper() + code[1:]:
        return b"\x01"
    if spelling == code.upper() and len(code) > 1:
        return b"\x02"
    if len(code) > 24:
        return b"\x00"
    mask = sum(1 << i for i, ch in enumerate(spelling) if ch.isupper())
    return b"\x03" + mask.to_bytes(3, "little")


def build(aosp_path, rime_path, gb_path=None):
    aosp = read_aosp(aosp_path)
    unigrams = read_unigrams(ASSETS / "english_bigrams.txt")
    english = [w.strip().lower() for w in open(ASSETS / "english.txt", encoding="utf-8") if w.strip()]
    rank = {}
    for i, w in enumerate(english):
        if LETTERS.fullmatch(w):
            rank.setdefault(w, i)
    rime = read_rime_extras(rime_path) if rime_path and rime_path.is_file() else {}
    a, b, overlap = fit(aosp, unigrams)
    if gb_path:
        known = set(aosp) | set(rank) | set(unigrams) | set(rime)
        aosp.update((code, entry) for code, entry in read_aosp(gb_path).items() if code not in known)

    words = {}  # code -> (prior, spelling, offensive)
    for code in sorted(set(aosp) | set(rank) | {c for c in unigrams if LETTERS.fullmatch(c)} | set(rime)):
        if code in unigrams:
            prior = unigrams[code]
        elif code in aosp:
            prior = round((a + b * aosp[code][0]) * 10)
        elif code in rank:
            prior = round((math.log(rank[code] + 10) + UNIGRAM_OFFSET) * 10)
        else:
            prior = round((math.log(EXTRA_RANK + 10) + UNIGRAM_OFFSET) * 10)
        spelling = aosp[code][1] if code in aosp else rime.get(code, code)
        offensive = code in SLURS or code in PROFANITY or (aosp[code][2] if code in aosp else any(s in code for s in PROFANE_STEMS))
        name = spelling != code and code not in rank and code not in rime and code not in unigrams
        words[code] = (max(0, min(254, prior)), spelling, offensive, name)

    trie = {}
    for code in words:
        node = trie
        for ch in code:
            node = node.setdefault(ch, {})
        node[""] = code

    out = bytearray(16)
    nodes = 0

    def write(node):
        nonlocal nodes
        children = sorted((ch, write(child)) for ch, child in node.items() if ch)
        code = node.get("")
        best = min([m for _, (_, m, _) in children] + [255])
        head = len(children) | (0x80 if any(plain for _, (_, _, plain) in children) else 0)
        tail = b""
        plain = head & 0x80 != 0
        if code is not None:
            prior, spelling, offensive, name = words[code]
            head |= 0x20 | (0x40 if offensive else 0)
            if not offensive:
                best = min(best, prior)
            case = case_of(code, spelling)
            tail = bytes([prior, case[0] | (0x80 if name else 0)]) + case[1:]
            plain = plain or not name
        offset = len(out)
        out.extend(bytes([head, best]) + tail)
        for ch, (child, _, _) in children:
            out.extend(ch.encode() + child.to_bytes(3, "little"))
        nodes += 1
        assert len(out) < 1 << 24
        return offset, best, plain

    root, _, _ = write(trie)
    out[0:16] = b"ELX1" + struct.pack("<III", len(words), nodes, root)
    return bytes(out), words, (a, b, overlap)


def lookup(data, code):
    """自检回读（与 EnglishLexicon.kt 对齐）：返回 (prior, spelling, offensive, name) 或 None。"""
    offset = struct.unpack_from("<I", data, 12)[0]
    for ch in code:
        head = data[offset]
        p = offset + 2 + ((2 + (3 if data[offset + 3] & 0x7F == 3 else 0)) if head & 0x20 else 0)
        for i in range(head & 0x1F):
            if data[p + 4 * i] == ord(ch):
                offset = int.from_bytes(data[p + 4 * i + 1:p + 4 * i + 4], "little")
                break
        else:
            return None
    head = data[offset]
    if not head & 0x20:
        return None
    prior, case, name = data[offset + 2], data[offset + 3] & 0x7F, bool(data[offset + 3] & 0x80)
    if case == 0:
        spelling = code
    elif case == 1:
        spelling = code[0].upper() + code[1:]
    elif case == 2:
        spelling = code.upper()
    else:
        mask = int.from_bytes(data[offset + 4:offset + 7], "little")
        spelling = "".join(ch.upper() if mask >> i & 1 else ch for i, ch in enumerate(code))
    return prior, spelling, bool(head & 0x40), name


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--aosp", type=pathlib.Path, required=True)
    parser.add_argument("--aosp-gb", type=pathlib.Path)
    parser.add_argument("--rime", type=pathlib.Path, default=DEFAULT_RIME)
    args = parser.parse_args()
    data, words, (a, b, overlap) = build(args.aosp, args.rime, args.aosp_gb)
    for code, entry in words.items():
        assert lookup(data, code) == entry, code
    assert lookup(data, "ducking")[2] is False and lookup(data, "sucking")[2] is True
    assert lookup(data, "iphone") is None or lookup(data, "iphone")[1] == "iPhone"
    assert args.aosp_gb is None or lookup(data, "realising") is not None
    OUT.write_bytes(data)
    print(f"{len(words)} words, {OUT.stat().st_size} bytes; AOSP fit prior = {a:.2f} + {b:.4f} f over {overlap} words; "
          f"{sum(1 for w in words.values() if w[2])} offensive, {sum(1 for w in words.values() if w[3])} names")


if __name__ == "__main__":
    main()
