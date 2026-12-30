"""模型不认识的词写在句子里的固定检查：26 键、14 键、九键，真引擎，约一分钟（2026-12-28）。

  写得出      蒙脱石散、板蓝根、碘伏这些词，词组模型认得、按字读的重排模型不认得，写在句子里停一下首选就是它
  不碍事      常说的话照旧
  两种切法    非常感谢 是一个词，后面的「你所做的一切」却只接得上 感谢：两种切法都要留着（2026-12-29，t9_joint_decoder.cc 的 KeepOtherCut）

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/unread_word_check.py 工作目录
退出码 0 = 全过。只读工作目录里的 tpl，用户目录每次新建。
"""
from __future__ import annotations

from pathlib import Path
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

LETTERS, NINE = ("26键", "14键"), ("九键",)
ALL = LETTERS + NINE
# 前文（None：什么都没有）、打的拼音、第一个该是、看哪几种键盘。
CASES = [
    (None, "feichangganxienisuozuodeyiqie", "非常感谢你所做的一切", ALL), (None, "tajintianwanshangqingwochisifangcai", "他今天晚上请我吃私房菜", ALL),
    (None, "tiyukeyaopaobabaimi", "体育课要跑八百米", ALL), (None, "wozaigeinikanyiyangdongxi", "我再给你看一样东西", ALL),
    (None, "wozairuixingmenkoudengni", "我在瑞幸门口等你", NINE), (None, "quruixingmaidiandongxi", "去瑞幸买点东西", LETTERS),
    (None, "banlangenyitianchijici", "板蓝根一天吃几次", ALL), (None, "banlangenkuaiyongwanle", "板蓝根快用完了", ALL),
    (None, "lvleitadingkuaiyongwanle", "氯雷他定快用完了", ALL), (None, "erjiashuangguakuaiyongwanle", "二甲双胍快用完了", ALL),
    (None, "mengtuoshisanyitianchijici", "蒙脱石散一天吃几次", ALL), (None, "yunnanbaiyaoyitianchijici", "云南白药一天吃几次", ALL),
    (None, "shaoxiancaoduoshaoqianyifen", "烧仙草多少钱一份", ALL), (None, "wohuizuoshaoxiancao", "我会做烧仙草", ALL),
    (None, "tayouzhiqiguanyan", "他有支气管炎", ALL),
    (None, "mingtianquzuoweijing", "明天去做胃镜", ALL), (None, "shangzhougangzuowanzhenjiu", "上周刚做完针灸", ("14键", "九键")),
    ("我会做", "shaoxiancao", "烧仙草", ALL), ("上周刚做完", "zhenjiu", "针灸", NINE),
    # 词组模型的语料里没有、现在天天说的（modern_words.h）。
    (None, "wokemuergualeliangci", "我科目二挂了两次", ALL), (None, "nijiawoqiweiba", "你加我企微吧", ALL),
    (None, "wozaipinduoduoshangmaide", "我在拼多多上买的", ALL), (None, "wogangfaleshipinhao", "我刚发了视频号", ALL),
    (None, "gongsilouxiayoujiakudi", "公司楼下有家库迪", ("26键", "九键")), (None, "wowenleyixiadamoxing", "我问了一下大模型", ALL),
    (None, "kaiwanhuizuodongwoguoqu", "开完会坐动卧过去", LETTERS), (None, "tashigelianainao", "他是个恋爱脑", ALL),
    (None, "wozaihemamailezhipangxie", "我在盒马买了只螃蟹", ("14键", "九键")),
    (None, "pinglunqudouzaichaojia", "评论区都在吵架", ALL), (None, "wotoulejifenjianlidouyaobeidiao", "我投了几份简历都要背调", LETTERS),
    # 模型不认识的字不占平常字的位置（2026-12-29）；自己成词的还打得出。
    (None, "songquxile", "送去洗了", ALL), (None, "pifujunlie", "皮肤皲裂", ALL),
    (None, "guihuadouyourenxin", "鬼话都有人信", ALL), (None, "huluntunzao", "囫囵吞枣", ALL), (None, "niunizuotai", "忸怩作态", ALL),
    (None, "qishouhaimeilai", "骑手还没来", ALL),
    # 照旧的：同音、同键的常用说法不让给它们。
    (None, "womenmingtianqukanfangzi", "我们明天去看房子", ALL), (None, "zhejianshiwozhendebuzhidao", "这件事我真的不知道", ALL),
    (None, "wodezhijiataichangle", "我的指甲太长了", ALL), (None, "zhongwuchijiaozihaishimiantiao", "中午吃饺子还是面条", ALL),
    (None, "tasiweihenkuai", "他思维很快", ALL), (None, "womenzuoxialaitantanxin", "我们坐下来谈谈心", LETTERS), (None, "tajingranmeilai", "他竟然没来", ALL),
    (None, "zhelihesuanma", "这里合算吗", ("26键",)), (None, "yidianyebuhesuan", "一点也不合算", ALL),
    (None, "nitingwoshuodezhunbuzhun", "你听我说的准不准", ALL), (None, "yaoshifangzaichoutili", "钥匙放在抽屉里", ALL),
    # 看病、租房、上班时说的词（modern_words.h 的 kErrandWords，2026-12-29），后一半是同键的常用词，照旧。
    (None, "tangshihaishiwaidai", "堂食还是外带", ALL), (None, "diaodingzuobuzuo", "吊顶做不做", LETTERS), (None, "zhangyaliukoushui", "长牙流口水", ALL),
    (None, "guacengleyixia", "剐蹭了一下", ALL), (None, "geimaoquchong", "给猫驱虫", ("26键",)), (None, "niaobushimaidayihao", "尿不湿买大一号", LETTERS),
    (None, "gongzitiaofale", "工资条发了", ALL), (None, "qishoudaolouxiale", "骑手到楼下了", ALL), (None, "baogaodangeiyishengkan", "报告单给医生看", ALL),
    (None, "binglibenwangdaile", "病历本忘带了", ALL), (None, "jinwanchaqin", "今晚查寝", ALL), (None, "chongdianzhanzaina", "充电站在哪", ALL),
    (None, "ketingdiaodingduoshaoqian", "客厅吊顶多少钱", ALL), (None, "denghuierququcan", "等会儿去取餐", ALL),
    (None, "beitangshisanbaishou", "背唐诗三百首", ALL), (None, "jiagekuohaojiuxing", "加个括号就行", ALL), (None, "dianfuwoderenzhi", "颠覆我的认知", LETTERS),
    (None, "weijingyunxubunengjin", "未经允许不能进", ALL), (None, "weijingshaofangdian", "味精少放点", ALL), (None, "chiwanwucanzaishuo", "吃完午餐再说", ALL),
    (None, "zaolianbeifaxianle", "早恋被发现了", ALL), (None, "chileyipanchaofan", "吃了一盘炒饭", ALL), (None, "diandinglejichu", "奠定了基础", ALL),
    (None, "zhuwoshengrikuaile", "祝我生日快乐", ALL),
    # 东西后面的「发我」（thing_sent.h，2026-12-29）：九键、14 键不写成 打我，26 键不写成 罚我；真是 打、罚 的照旧。
    (None, "huiyijiyaofawo", "会议纪要发我", ALL), (None, "shoukuanmafawo", "收款码发我", ALL), (None, "kuaididanhaofawo", "快递单号发我", ALL),
    (None, "lianjiefanile", "链接发你了", LETTERS), (None, "tadongshoudawo", "他动手打我", ALL), (None, "youshidawodianhua", "有事打我电话", LETTERS), (None, "womadawo", "我妈打我", LETTERS),
    # 看到消息是叫他打电话，手里拿着的东西是拿来打人的（2026-12-29）
    (None, "kandaoxinxidawoshouji", "看到信息打我手机", ALL), (None, "shoudaoxiaoxidawoshouji", "收到消息打我手机", ALL), (None, "yanzhengmafawoshouji", "验证码发我手机", ALL),
    (None, "chongdianxianjiewoyongyong", "充电线借我用用", ALL),
    # 发你、发我、转你（modern_words.h，2026-12-30）：九键不写成 放、当，14 键不写成 打你；说的是打人、打电话的照旧，放、当 也照旧。
    (None, "womashangfani", "我马上发你", ALL), (None, "wodaihuifani", "我待会发你", ALL), (None, "baojiadanfanile", "报价单发你了", ALL),
    (None, "zuotianjiufanile", "昨天就发你了", LETTERS), (None, "yunfeiwozhuanniba", "运费我转你吧", ALL), (None, "nibaqianzhuanwo", "你把钱转我", ALL),
    (None, "taguyidawo", "他故意打我", ALL), (None, "zuowandanizenmemeijiea", "昨晚打你怎么没接啊", ("26键",)),
    (None, "fanixiwan", "罚你洗碗", LETTERS), (None, "laoshifawochaokewen", "老师罚我抄课文", ALL), (None, "jiuxiangzhuannideqian", "就想赚你的钱", ALL),
    (None, "shuilaidangbanzhang", "谁来当班长", ALL), (None, "mingtianjiufangjiale", "明天就放假了", ALL),
    # 熟人之间「动词 + 你、我、他」（modern_words.h 的 kToPerson，2026-12-30），后一半是同键、同音的平常话，照旧。
    (None, "womashangqujieni", "我马上去接你", ALL), (None, "tashuozhoumojiuhuanwomen", "他说周末就还我们", ALL), (None, "jiaotashuxuewoxueyadougaole", "教他数学我血压都高了", ALL),
    (None, "xianmantajitianzaishuo", "先瞒他几天再说", ALL), (None, "zhijindiwoyixia", "纸巾递我一下", ALL), (None, "shuinengzaiwoyiduan", "谁能载我一段", LETTERS),
    (None, "zhepiaotuibuliao", "这票退不了", LETTERS), (None, "huibuqule", "回不去了", ALL), (None, "wobaxueyayoudiangao", "我爸血压有点高", ALL),
    (None, "yingwoshuidewoyaoteng", "硬卧睡得我腰疼", ALL), (None, "beiniqisile", "被你气死了", ALL)]


def main() -> int:
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    work, bad, count = Path(sys.argv[1]).resolve(), 0, 0
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(probe.ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(probe.ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for name, (schema, keys) in LAYOUTS.items():
            rows = []
            for before, code, word, where in CASES:
                if name in where:
                    rows += [f"C\t{before or ''}", f"M\t1\t{keys(code)}\t{word}"]
            for _, _, code, word, place, first in probe.run(work, run_dir, schema, "\n".join(rows) + "\n"):
                count += 1
                if place != "1":
                    bad += 1
                    print(f"{name} {code} 的「{word}」排第 {place}：{first}")
    print(f"{count - bad} / {count} 条对")
    return 1 if bad or not count else 0


if __name__ == "__main__":
    raise SystemExit(main())
