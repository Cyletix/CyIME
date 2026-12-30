"""句子里用拼音打的数字和单位（发烧三十八度五、油价涨到九块四了）的固定检查：九键、14 键、26 键，真引擎，约一分钟（2026-12-28）。

规则在 app/src/main/jni/librime_jni/numeral_spans.h。看四件事：
  写成数字    停一下以后不再是 三十八度无、涨到就快死了
  不碍事      听着像数字、其实不是的句子不动（就快到了、八点起、打车就是快、开二十六度吧）
  年份        句子里写成 二零二六年，不写成 二〇二六年；年底、年初 的 年 不给年份吃掉（2026-12-29，restored_words、cyime_domain_terms）
  号码        房间号、公交照念的写：四零二、三零二路，不写成 四灵儿、三菱二路；同键的 已经是、把另一个、已领取 不动（2026-12-29）
  学得对      选过「九块四了」以后，单打 块四 不冒出半截词，「就快死了」照旧排第一

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/numeral_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

ALL, LETTERS = "26键 14键 九键", "26键 14键"
# 拼音、首选该是、看哪几种键盘（九键、14 键有的句子别的字先错了：六和九、四和七同键）。
NUMBERS = [("fashaosanshiqiduwu", "发烧三十七度五", "26键"), ("fashaosanshibaduwu", "发烧三十八度五", "26键 九键"), ("shaodaosanshijiuduwu", "烧到三十九度五", "26键"), ("shaodaosanshibaduba", "烧到三十八度八", ALL),
           ("kongtiaokaishiyidu", "空调开十一度", "26键"), ("doumaidaojiukuaisile", "都买到九块四了", ALL),
           ("haiziwujinwuliang", "孩子五斤五两", "26键"), ("maibapingshui", "买八瓶水", "26键"),
           ("hongbaoqianglebamao", "红包抢了八毛", "26键")]
KEPT = [("mingtianbadianqi", "明天八点起", "26键"), ("dachejiushikuai", "打车就是快", "26键"), ("waimianyousanshibaduba", "外面有三十八度吧", ALL),
        ("qishikuaihaole", "其实快好了", "26键"), ("yejiushisankuaiqiandeshi", "也就是三块钱的事", "26键"), ("ershiyiluxiangbei", "而是一路向北", "26键"),
        ("woderenjiukuaisile", "我的人就快死了", "26键"), ("jiukuaidaole", "就快到了", "26键"), ("jiukuaisile", "就快死了", ALL), ("kongtiaokaiershiliuduba", "空调开二十六度吧", ALL),
        ("geinisankuaiba", "给你三块吧", "26键 九键"), ("qiloulaojie", "骑楼老街", "26键"), ("shiyigerenlaide", "是一个人来的", ALL), ("qishiyidiandoubunan", "其实一点都不难", ALL),
        ("jiushiyikuaishitou", "就是一块石头", ALL), ("bamenguanshang", "把门关上", ALL), ("shisangerenhaishiwugeren", "是三个人还是五个人", "26键"),
        ("womenyikuaierqu", "我们一块儿去", "26键"), ("liangdiandaojia", "两点到家", "26键 14键"), ("jiudiandinghaolema", "酒店订好了吗", ALL)]

YEARS = [("jinnianshierlingerliunian", "今年是二零二六年", ALL), ("woerlingyijiunianbiyede", "我二零一九年毕业的", ALL), ("erlingersannianditiekaitong", "二零二三年地铁开通", ALL),
         ("erlingerwuniandi", "二零二五年底", ALL), ("erlingerliunianchu", "二零二六年初", ALL), ("erlinglingyinianchusheng", "二零零一年出生", ALL),
         ("erlingsanlingniandeshihou", "二零三零年的时候", ALL)]


# 一个字一个字念的号码（2026-12-29，cyime_domain_terms 最后一段）；后面几句和它们同键，不能给抢走。
ROOMS = [("wozhusilinger", "我住四零二", "26键 九键"), ("wozaisanlingyidengni", "我在三零一等你", ALL), ("laierlingbahuiyishi", "来二零八会议室", ALL),
         ("tazaibalingwukaihui", "他在八零五开会", ALL), ("sanlingsideyaoshigeiwo", "三零四的钥匙给我", ALL), ("bingfangshiqilinger", "病房是七零二", ALL),
         ("wojiashiyierlingsan", "我家是一二零三", "26键"), ("erlingwuyourenma", "二零五有人吗", ALL),
         ("dengsanlingerluche", "等三零二路车", ALL), ("jiulingyilumobanchejidian", "九零一路末班车几点", ALL), ("zuowulingerludaoyiyuan", "坐五零二路到医院", ALL),
         ("dayierlingjiaojiuhuche", "打一二零叫救护车", ALL), ("bodayiyijiu", "拨打一一九", ALL),
         ("balingyigegeiwo", "把另一个给我", ALL), ("yijingyidianle", "已经一点了", "26键 14键"), ("yijingyiluzoudaozheli", "已经一路走到这里", ALL),
         ("yijingshi", "已经是", ALL), ("yilingqu", "已领取", "26键 14键"), ("silingyu", "私领域", ALL), ("conglingyilushanglai", "从另一路上来", "26键"),
         ("jintianqizheqi", "今天七折起", ALL), ("sanzheqi", "三折起", ALL), ("liudongyidanyuan", "六栋一单元", ALL), ("zuoliuluche", "坐六路车", "26键 14键"),
         ("zhanglebaifenzhisan", "涨了百分之三", ALL), ("jianglebaifenzhiwu", "降了百分之五", "26键 九键"),
         # 九十 和 就是 同音（2026-12-29，numeral_spans.h）：后面是分数、斤、岁、厘米时写成 九十，别的照旧
         ("tizhongjiushijiujin", "体重九十九斤", "26键"), ("laolaojiushisansuile", "姥姥九十三岁了", ALL), ("yibeijiushihaosheng", "一杯九十毫升", LETTERS),
         ("gaodujiushilimi", "高度九十厘米", LETTERS), ("shuolejiushishuole", "说了就是说了", ALL), ("yuwenjiushibafenzhongdetingli", "语文就是八分钟的听力", "26键"),
         ("tajiushibafenzhongredu", "他就是八分钟热度", "26键"), ("nainaijiushizheyang", "奶奶就是这样", ALL),
         # 前面没有要量的东西时，就是八分钟 不再变 九十八分钟（2026-12-29）；整数后面的零头写成数字，八千起、一百吧 照旧
         ("zouguoqujiushiliufenzhong", "走过去就是六分钟", "26键"), ("wodengdejiushibafenzhong", "我等的就是八分钟", "26键"),
         ("yuexinbaqianjiu", "月薪八千九", "26键"), ("nianzhongjiangyousanwansile", "年终奖有三万四了", "26键"), ("gongzicaiwuqianer", "工资才五千二", "26键"),
         ("geiniyibaiba", "给你一百吧", "26键"), ("baqianqi", "八千起", "26键"), ("bupayiwanjiupawanyi", "不怕一万就怕万一", "26键"),
         # 一共、打折后 后面 就是 和 九十 都常说，不替他改成更大的数；还有就是… 是接着说别的事（2026-12-29）
         ("dazhehoujiushiwukuaiqian", "打折后就是五块钱", "26键"), ("haiyoujiushisankuaiqiandechajia", "还有就是三块钱的差价", LETTERS),
         ("haiyoujiushisantianmeilaile", "还有就是三天没来了", LETTERS), ("ligaokaohaiyoujiushisantian", "离高考还有九十三天", "26键")]

# 数是对的，旁边的词写成了同音的别的词（2026-12-31，numeral_spans.h）；后面几句是那个词本来的用法，不动。
WORDS = [("meijinsikuaiwu", "每斤四块五", LETTERS), ("pingguomeijinliukuaijiu", "苹果每斤六块九", "26键"), ("shoufuershiwaner", "首付二十万二", "26键"),
         ("dingliangzhangdianyingpiao", "订两张电影票", LETTERS), ("wodingleliangjianfang", "我订了两间房", LETTERS), ("zuojiushierlugongjiao", "坐九十二路公交", "26键"),
         ("shililingdianba", "视力零点八", "26键"), ("yigongsiwei", "一共四位", "26键"), ("shierdianyikejian", "十二点一刻见", LETTERS), ("laileshijiugeren", "来了十九个人", "26键"),
         ("yuexinbaqianyi", "月薪八千一", ALL), ("shaodaosanshibaduyi", "烧到三十八度一", LETTERS), ("shaodaosanshijiudujiu", "烧到三十九度九", "26键"), ("xiezisanshiqima", "鞋子三十七码", "26键"),
         ("yigongsiweidanwei", "以公司为单位", "26键"), ("dingsangemubiao", "定三个目标", "26键"), ("touziyibaiyi", "投资一百亿", ALL)]


def main() -> int:
    if len(sys.argv) < 2:
        raise SystemExit(__doc__)
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(probe.ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(probe.ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for name, (schema, keys) in LAYOUTS.items():
            rows = ["C\t "] + [f"M\t1\t{keys(code)}\t{text}" for code, text, where in NUMBERS + KEPT + YEARS + ROOMS + WORDS if name in where]
            if name == "26键":
                # A few days of ordinary words first: 开始 and 就 picked, and the numbers are still written.
                rows += [f"T\t{keys(code)}\t{text}" for code, text in (("kaishishangbanle", "开始上班了"), ("jiu", "就"), ("wu", "无"))]
                rows.append(f"M\t用过\t{keys('kongtiaokaishiyidu')}\t空调开十一度")
                sentence, tail, whole = keys("doumaidaojiukuaisile"), keys("kuaisi"), keys("jiukuaisile")
                rows += [f"R\t2\t{sentence}\t都买到九块四了", f"M\t学\t{sentence}\t都买到九块四了", f"M\t学\t{tail}\t快死", f"M\t学\t{whole}\t就快死了"]
            for row in probe.run(work, run_dir, schema, "\n".join(rows) + "\n"):
                if row[0] != "M":
                    continue
                count += 1
                if row[4] != "1":
                    bad += 1
                    print(f"{name} {row[1]} {row[2]} 的「{row[3]}」排第 {row[4]}：{row[5]}")
                elif "-v" in sys.argv:
                    print(name, *row[1:], sep="\t")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
