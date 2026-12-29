"""中文 26 键、小鹤双拼里带大写字母打的东西出不出得来（pH、mL、PayPal、怕T），真引擎，约半分钟。

2026-12-26 #1298：邻键纠错开着（默认），打 p、Shift+H，候选里有「噢H」（p 当成按偏的 o），pT、pHs 的首选就是它；
关着中英混输（默认）时，不常见的英文按大小写打全了也不出（PayPal 首选是「P呀P阿里」）；单位只有 GHz、pH。
规则在 librime_jni/candidate_policy.cc 的 TypedWithCapitals、InitialReadAsVowel，单位表 app/data/cyime_units.txt。
小写打的不许变：冷门英文照旧不出，ml、kw 照旧是中文。

2026-12-27：一句拼音里按 Shift 打的英文词（关着中英混输，默认）：制作人是LI你打 → 制作人是Linda，词表里没有的名字原样留着。
小写打的常用英文（okmeiwenti：以前「欧卡没问题」）也认。
一个大写字母后面接拼音的（U盘、K歌、A型、D美术馆）照旧是字母。规则在 librime_jni/mixed_input.cc 的 shifted_only_。pHs 以前首选「怕H是」，现在照样子打的 pH 就是 pH，「怕H是」第二。

2026-12-29 #1340（AFTER）：1.16.14 起没在打拼音时按一下 Shift 打的大写字母直接上屏，Apple 接着打的只剩 pple，首选是「破了」。
现在光标前刚好是单独一个大写字母时，候选里给出这个词剩下的部分（pple、isa，K 后面的「歌」）。规则在 librime_jni/after_capital.h。
前面不是单独一个大写字母的（PPT、小写、汉字）一处不变；常用的中文词读得通时，英文只排第二（S 后面的「他们」）。

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/capital_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from mixed_word_check import FLYPY, ROOT, run

# 编码、词、最多排第几（0 = 前五个里不许有）。
FULL = [("pH", "pH", 1), ("pH", "噢H", 0), ("pT", "怕T", 1), ("pHs", "pH是", 1), ("pHs", "怕H是", 2), ("pHhao", "怕H好", 2), ("pHzhi", "pH值", 1),
        ("sT", "是T", 1), ("sT", "啊", 0), ("nihaoH", "你好H", 1), ("woyaopT", "我要跑T", 3),
        ("mL", "mL", 1), ("kW", "kW", 1), ("kWh", "kWh", 1), ("dB", "dB", 1), ("mAh", "mAh", 1), ("MB", "MB", 1),
        ("GB", "GB", 1), ("KB", "KB", 1), ("TB", "TB", 1), ("Hz", "Hz", 1), ("mmHg", "mmHg", 1), ("GHz", "GHz", 1), ("mL", "没L", 2),
        ("Nintendo", "Nintendo", 1), ("PayPal", "PayPal", 1), ("LaTeX", "LaTeX", 1), ("mRNA", "mRNA", 1),
        ("HTTPS", "HTTPS", 1), ("MV", "MV", 1), ("OK", "OK", 1), ("iPhone", "iPhone", 1),
        ("ml", "买了", 1), ("ml", "mL", 0), ("kw", "kW", 0), ("db", "dB", 0), ("mb", "明白", 1), ("gb", "GB", 0), ("mb", "MB", 0), ("ph", "配合", 1), ("ph", "pH", 0),
        ("whose", "whose", 0), ("nintendo", "Nintendo", 0), ("ok", "ok", 1), ("google", "Google", 1)]
SENTENCES = [("gaosuLisa", "告诉Lisa", 1), ("zhizuorenshiLinda", "制作人是Linda", 1), ("gaosuTomwozaijia", "告诉Tom我在家", 1),
             ("zaiWindowsshang", "在Windows上", 1), ("zaiYoutubeshangkan", "在YouTube上看", 1), ("womenyongWifiba", "我们用WiFi吧", 1),
             ("woyongiPhonepaizhao", "我用iPhone拍照", 1), ("zaieBayshangmai", "在eBay上买", 1), ("wodeiPad", "我的iPad", 1),
             ("woyaomaiMacBookPro", "我要买MacBookPro", 1), ("yongChatGPTxiedaima", "用ChatGPT写代码", 1), ("Mikeshuotabuqu", "Mike说他不去", 1),
             ("womenxihuanEmma", "我们喜欢Emma", 1), ("woxihuanRihanna", "我喜欢Rihanna", 1), ("woxihuanRihannahenhaoting", "我喜欢Rihanna很好听", 1),
             ("womenqukanMV", "我们去看MV", 1), ("kanNBAzongjuesai", "看NBA总决赛", 1), ("womendePPTzuohaole", "我们的PPT做好了", 1),
             ("wodeUpan", "我的U盘", 1), ("quKge", "去K歌", 1), ("woshiAxing", "我是A型", 1), ("jiaoshizaiAdong", "教室在A栋", 1),
             ("Bzhanshangkan", "B站上看", 1), ("Dmeishuguanhaowanma", "D美术馆好玩吗", 2), ("woyaomaiTxu", "我要买T恤", 1), ("womenqu", "我们去", 1),
             ("wodeBook", "我的Book", 1), ("woaiMac", "我爱Mac", 1), ("woyaomaiPC", "我要买PC", 1), ("taitaiTai", "太太Tai", 1),
             ("gaosu'Lisa'lai", "Lisalaid", 0),
             # 小写打的，中文里常用的（关着混输时说明里说留着的那些）；不常用的照旧不出，读得成拼音的照旧是中文。
             ("okmeiwenti", "ok没问题", 1), ("womendepptzuohaole", "我们的PPT做好了", 1), ("womenyongwifiba", "我们用WiFi吧", 1),
             ("kannbazongjuesai", "看NBA总决赛", 1), ("zhegelogobuhaokan", "这个logo不好看", 1), ("woyaomaiiphone", "我要买iPhone", 1),
             ("woshivip", "我是VIP", 1), ("woxihuannintendo", "我喜欢Nintendo", 0), ("danshiwomen", "但是我们", 1),
             ("womenmendou", "我们men都", 0),
             # 简拼、打错一个键的词不变英文，也不把对的词挤到后面。
             ("psde", "朴素的", 1), ("psde", "PS的", 0), ("pche", "跑车", 1), ("flyde", "弗洛伊德", 1), ("shicdc", "市场调查", 1),
             ("goz", "工资", 3), ("goz", "go在", 0), ("wohenhaoma", "我很好吗", 1)]
FULL += SENTENCES
DOUBLE = [("mL", "mL", 1), ("kWh", "kWh", 1), ("PayPal", "PayPal", 1), ("Nintendo", "Nintendo", 1), ("paypal", "PayPal", 0)]


# 光标前的字、编码、词、最多排第几。
AFTER = [("A", "pple", "pple", 1), ("我用A", "pple", "pple", 1), ("L", "isa", "isa", 1), ("告诉T", "om", "om", 1), ("P", "ayPal", "ayPal", 1),
         ("P", "aypal", "ayPal", 1), ("N", "intendo", "intendo", 1), ("W", "indows", "indows", 1), ("H", "ello", "ello", 1), ("M", "ike", "ike", 1),
         ("G", "ame", "ame", 1), ("N", "ew", "ew", 1), ("S", "hanghai", "hanghai", 1), ("C", "han", "han", 2), ("C", "han", "喊", 1), ("O", "k", "看", 1),
         ("S", "tamen", "他们", 1), ("S", "tamen", "tamen", 2), ("B", "remen", "热门", 1), ("K", "ge", "歌", 1), ("T", "xu", "恤", 1),
         ("U", "pan", "盘", 1), ("B", "zhan", "站", 1), ("A", "zuo", "座", 2), ("选C", "wei", "为", 1), ("选C", "wei", "位", 2),
         ("PPT", "pple", "pple", 0), ("a", "pple", "pple", 0), ("A ", "pple", "pple", 0), ("我用", "pple", "pple", 0), ("5G", "pple", "pple", 0),
         ("PK", "ge", "个", 1), ("A", "women", "我们", 1), ("A", "ppl", "ppl", 0)]
AFTER_DOUBLE = [("A", "pple", "pple", 2), ("N", "intendo", "intendo", 1), ("K", "ge", "歌", 1), ("U", "pj", "盘", 1), ("我用", "pple", "pple", 0)]

# 选过几次的名字，跟在英文词后面照样认得（2026-12-27：Lisagaosuzhangshan 出「张山」）。
LEARNED = ["R\t3\tzhangshan\t张珊", "M\t1\tLisagaosuzhangshan\tLisa告诉张珊", "M\t1\tgaosuzhangshanTomlaile\t告诉张珊Tom来了"]


def main() -> int:
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for name, schema, cases, after in (("26键", "rime_ice", FULL, AFTER), ("小鹤双拼", FLYPY, DOUBLE, AFTER_DOUBLE)):
            text = "".join(f"M\t{most}\t{keys}\t{word}\n" for keys, word, most in cases)
            text += "".join(f"C\t{before}\nM\t{most}\t{keys}\t{word}\n" for before, keys, word, most in after) + "C\n"
            if name == "26键":
                text += "\n".join(LEARNED) + "\n"
            for _, most, keys, word, place, first in run(work, run_dir, schema, text):
                count += 1
                good = not 1 <= int(place) <= 5 if most == "0" else 1 <= int(place) <= int(most)
                if not good:
                    bad += 1
                    print(f"{name} {keys} 的「{word}」排第 {place}，应{'不在前五' if most == '0' else '在前 ' + most}：{first}")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or count != len(FULL) + len(DOUBLE) + len(AFTER) + len(AFTER_DOUBLE) + 2 else 0


if __name__ == "__main__":
    raise SystemExit(main())
