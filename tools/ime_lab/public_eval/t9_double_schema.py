"""九键双拼的方案（App 里由 DoublePinyinScheme.t9Schema 生成），照 Kotlin 源码里的模板和键位表写进评测用的用户目录。

    python3 -I t9_double_schema.py REPO USER [--scheme FLYPY]

写出 <方案>_t9.schema.yaml 并加进 default.custom.yaml；之后部署一次（SentenceEvalProbe -Ddeploy.only=true）。
模板、键位表都从 DoublePinyinScheme.kt 里取，只有 algebra() 是照着写的（那边改了这里要跟着改）。
"""
import argparse
import json
import re
from pathlib import Path

SOURCE = "app/src/main/java/com/kingzcheung/xime/settings/DoublePinyinScheme.kt"
PLAIN = "bpmfdtnlgkhjqxrzcsyw"
DIGITS = [("abc", 2), ("def", 3), ("ghi", 4), ("jkl", 5), ("mno", 6), ("pqrs", 7), ("tuv", 8), ("wxyz", 9)]
LETTERS = "abcdefghijklmnopqrstuvwxyz"
CIRCLED = "".join(chr(0x24B6 + i) for i in range(26))


def circled(text):
    return "".join("\u24ea" if c == ";" else CIRCLED[ord(c) - 97] for c in text)


class Scheme:
    def __init__(self, source, name):
        text = re.search(r"val %s = DoublePinyinScheme\((.*?)\)\n\n" % name, source, re.S).group(1)
        ids = dict(re.findall(r'const val (\w+_ID) = "(\w+)"', source))
        first = text.split(",")[0].strip()
        self.id = first.strip('"') if first.startswith('"') else ids[first]
        self.name = re.search(r'"([^"]*[\u4e00-\u9fff]+[^"]*)"', text).group(1)
        maps = re.findall(r"mapOf\((.*?)\)", text, re.S)
        self.initials, self.finals = (dict(re.findall(r"\"(\w+)\" to '(.)'", m)) for m in maps[:2])
        self.zero = dict(re.findall(r'"(\w+)" to "(\w+)"', maps[2]))
        self.semicolon = ";" in self.finals.values()
        self.order = re.search(r'val FINALS = listOf\((.*?)\)\n', source, re.S).group(1)
        self.order = re.findall(r'"(\w+)"', self.order)
        self.zeros = re.findall(r'"(\w+)"', re.search(r"val ZERO_SYLLABLES = listOf\((.*?)\)", source).group(1))
        self.syllables = "".join(re.findall(r'"([a-z ]+)"', re.search(r"val SYLLABLES[^(]*\((.*?)\)\.split", source, re.S).group(1))).split()

    def code(self, syllable):
        if syllable in self.zero:
            return self.zero[syllable]
        initial = next((i for i in ("zh", "ch", "sh") if syllable.startswith(i)), syllable[0] if syllable[0] in PLAIN else None)
        key = self.finals.get(syllable[len(initial):]) if initial else None
        return key and (self.initials[initial] if len(initial) == 2 else initial) + key

    def algebra(self):
        rules = ["erase/^xx$/"]
        v = self.finals["v"]
        if v != self.finals["u"]:
            taken = {self.code(s) for s in self.syllables}
            free = "".join(c for c in "jqxy" if c + v not in taken)
            if free:
                rules.append("derive/^([%s])u$/$1v/" % free)
        rules += ["xform/^%s$/%s/" % (s, circled(self.zero[s])) for s in self.zeros]
        rules += ["xform/^(zh|ch|sh|[%s])%s$/$1%s/" % (PLAIN, f, circled(self.finals[f])) for f in self.order]
        rules += ["xform/^%s/%s/" % (i, circled(self.initials[i])) for i in ("zh", "ch", "sh")]
        rules.append("xlit/%s\u24ea/%s;/" % (CIRCLED, LETTERS) if self.semicolon else "xlit/%s/%s/" % (CIRCLED, LETTERS))
        return rules

    def digits(self):
        return [(k + ";" if self.semicolon and d == 5 else k, d) for k, d in DIGITS]


def schema(source, name="FLYPY"):
    s = Scheme(source, name)
    body = re.search(r"fun t9Schema\(\).*?return \"\"\"\n(.*?)\"\"\"\.trimMargin", source, re.S).group(1)
    text = "\n".join(re.sub(r"^\s*\|", "", line) for line in body.split("\n"))
    rules = s.algebra() + ["derive/^%s$/%s'/" % (s.zero[c], c) for c in "aoe"] + ["abbrev/^(.).+$/$1'/"]
    rules += ["derive/[%s]/%d/" % d for d in s.digits()]
    code = [s.code("lai"), s.code("le")]
    tapped = "".join(str(next(d for k, d in s.digits() if c in k)) for c in "".join(code)) if all(code) else ""
    blocks = {"particleChoice": 'cyime_particle_shortcuts:\n  exact: ["%s 来了"]' % tapped if tapped else ""}
    start = text.index("${algebra.joinToString"); end = text.index("\n", start)
    text = text[:start] + "".join('    - "%s"\n' % r.replace("\\", "\\\\").replace('"', '\\"') for r in rules) + text[end:]
    text = text.replace('${org.json.JSONObject.quote(name + "九键")}', json.dumps(s.name + "九键", ensure_ascii=False))
    text = text.replace('${if (usesSemicolon) ";" else ""}', ";" if s.semicolon else "")
    text = text.replace("${'$'}", "\0").replace("$GENERATED_MARK", "# ").replace("$particleChoice", blocks["particleChoice"])
    text = text.replace("$t9", s.id + "_t9")
    assert "${" not in text, re.search(r"\$\{.{0,60}", text).group(0)
    return s.id + "_t9", text.replace("\0", "$")


def write(source, user, scheme="FLYPY"):
    """写进用户目录并加进方案列表，返回方案名。"""
    name, text = schema(source, scheme)
    (user / f"{name}.schema.yaml").write_text(text, encoding="utf-8")
    custom = user / "default.custom.yaml"
    listed = custom.read_text(encoding="utf-8")
    if f"- schema: {name}\n" not in listed:
        custom.write_text(listed.replace("    - schema: rime_ice\n", f"    - schema: rime_ice\n    - schema: {name}\n", 1), encoding="utf-8")
    return name


def main():
    p = argparse.ArgumentParser()
    p.add_argument("repo"); p.add_argument("user")
    p.add_argument("--scheme", default="FLYPY")
    a = p.parse_args()
    print(write((Path(a.repo) / SOURCE).read_text(encoding="utf-8"), Path(a.user), a.scheme))


if __name__ == "__main__":
    main()
