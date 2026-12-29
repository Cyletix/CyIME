"""整句里的同音错别字（得、地写成的，登录写成登陆，戴写成带，账写成帐，这事写成这是，问句的吗写成嘛）的固定检查：九键、14 键、26 键，真引擎，约两分钟（2026-12-27）。

规则在 app/src/main/jni/librime_jni/homophone_slips.h，吗 / 嘛 在 librime-t9/src/asks_with_ma.h。看三件事：
  改过来      写得太潦草了、不停地打电话 停一下以后不再是写错的那句
  不碍事      的、带、登陆 本来就对的句子（静静的顿河、打的电话、没带钥匙、台风登陆）不被改掉
  学过以后    「写的」照首选单独发过几次，长句里照样改成「写得」；亲手把整句选回「写的太潦草了」以后就不再改这一句

用法：先跑一次 host_replay/cloud_setup.sh 仓库 工作目录，然后
    python3 tools/ime_lab/homophone_check.py 工作目录
退出码 0 = 本来就对的一句没改掉，学过以后的一句没错，写错的改过来八成以上（17 MB 的重排少改几句，34 MB 的全改）。只读工作目录里的 tpl，用户目录每次新建。
只看是哪一种写法：别的字错了（九键常有）不算，会在最后写有几句没查到。
"""
from __future__ import annotations

from pathlib import Path
import shutil
import subprocess
import sys
import tempfile

from learning_effect import LAYOUTS
import mixed_word_check as probe

# 拼音、对的、不该排第一的。
RIGHTED = [("xiedetailiaocaole", "写得太潦草了", "写的太潦草了"), ("paodezhenkuai", "跑得真快", "跑的真快"), ("shuidehenxiang", "睡得很香", "睡的很香"),
           ("toutongdelihai", "头痛得厉害", "头痛的厉害"), ("butingdedadianhua", "不停地打电话", "不停的打电话"),
           ("chongxindengluyixia", "重新登录一下", "重新登陆一下"), ("zhanghaodenglushibai", "账号登录失败", "账号登陆失败"),
           ("tadaizheyanjing", "他戴着眼镜", "他带着眼镜"),
           ("lushangdudeyidongbudong", "路上堵得一动不动", "路上堵的一动不动"), ("paizhaobawopaidehaopang", "拍照把我拍得好胖", "拍照把我拍的好胖"),
           ("touyundelihaixiangtu", "头晕得厉害想吐", "头晕的厉害想吐"), ("nongdewohenfanzao", "弄得我很烦躁", "弄的我很烦躁"),
           ("tazhangdekepiaoliangle", "她长得可漂亮了", "她长的可漂亮了"), ("zhengdegenzhendeyiyang", "整得跟真的一样", "整的跟真的一样"),
           ("shuodegenzhendeyiyang", "说得跟真的一样", "说的跟真的一样"), ("erjiyidaishuiyebuli", "耳机一戴谁也不理", "耳机一带谁也不理"),
           ("womaduinibuhaoma", "我妈对你不好吗", "我吗对你不好吗"), ("nimashengrikuaidaole", "你妈生日快到了", "你吗生日快到了"), ("nimashentizenmeyang", "你妈身体怎么样", "你吗身体怎么样"),
           ("zuijindiaotoufadiaodelihai", "最近掉头发掉得厉害", "最近掉头发掉的厉害"),
           ("nashijiusuanleba", "那事就算了吧", "那是就算了吧"), ("zheshizenmegentashuo", "这事怎么跟他说", "这是怎么跟他说"), ("wozaozhidaozheshi", "我早知道这事", "我早知道这是"),
           ("doushiwodeshi", "都是我的事", "都是我的是"),
           ("zheshimeinamejiandan", "这事没那么简单", "这是没那么简单"), ("zheshishuishuolesuan", "这事谁说了算", "这是谁说了算"), ("zheshiwozhidao", "这事我知道", "这是我知道"),
           ("nashidouguoqule", "那事都过去了", "那是都过去了"), ("zheshitingwode", "这事听我的", "这是听我的"),
           ("zhiyaobagaoxingjiuhao", "只要爸高兴就好", "只要把高兴就好"), ("genmahuijia", "跟妈回家", "跟马回家"),
           # 问句的「吗」（librime-t9/src/asks_with_ma.h，2026-12-29）
           ("zhebushitingganjingdema", "这不是挺干净的吗", "这不是挺干净的嘛"), ("nibushiyingyuhaoma", "你不是英语好吗", "你不是英语好嘛"),
           ("nixianzaibushigaosanlema", "你现在不是高三了吗", "你现在不是高三了嘛"), ("jiubunengxiangwodianhaoma", "就不能想我点好吗", "就不能想我点好嘛"),
           ("zheshibushinishuolesuanma", "这事不是你说了算吗", "这事不是你说了算嘛")]
KEPT = [("jingjingdedunhe", "静静的顿河", "静静地顿河"), ("congcongdejiaobu", "匆匆的脚步", "匆匆地脚步"), ("jingjingdeyewan", "静静的夜晚", "静静地夜晚"),
        ("nidadedianhua", "你打的电话", "你打得电话"), ("nichuandeyifu", "你穿的衣服", "你穿得衣服"), ("tasongdezhengui", "他送的真贵", "他送得真贵"),
        ("tashuodehenduohua", "他说的很多话", "他说得很多话"),
        ("meiyouxiangdenamenan", "没有想的那么难", "没有想得那么难"), ("kuailedeshenghuo", "快乐的生活", "快乐地生活"), ("ganjingdefangjian", "干净的房间", "干净地房间"),
        ("zhejiacanguandepingfen", "这家餐馆的评分", "这家餐馆得评分"), ("zhejiacanguandeyingyeshijian", "这家餐馆的营业时间", "这家餐馆得营业时间"),
        ("zhanneideduanxin", "站内的短信", "站内地短信"), ("youhenduodemingyanyuan", "有很多的名演员", "有很多地名演员"),
        ("womeidaiyaoshi", "我没带钥匙", "我没戴钥匙"), ("tadaizhehaizi", "他带着孩子", "他戴着孩子"), ("taifengmingtiandenglu", "台风明天登陆", "台风明天登录"),
        ("dazhangpeng", "搭帐篷", "搭账篷"),
        ("tabazidandaiguazaixiongqian", "他把子弹带挂在胸前", "他把子弹戴挂在胸前"), ("anquandaiyaojihao", "安全带要系好", "安全戴要系好"), ("daishangnidewaitaoyifangxiayu", "带上你的外套以防下雨", "戴上你的外套以防下雨"), ("gaishuodewodoushuole", "该说的我都说了", "该说得我都说了"), ("wodeyehenhao", "我的也很好", "我得也很好"),
        ("shuilemawoshuibuzhao", "睡了吗我睡不着", "睡了妈我睡不着"), ("haijidewomahaojiumeijianle", "还记得我吗好久没见了", "还记得我妈好久没见了"), ("baobaowomahaobuhao", "抱抱我嘛好不好", "抱抱我妈好不好"),
        ("xiangxinwobameiwentide", "相信我吧没问题的", "相信我爸没问题的"), ("rangnichangchangwodelihai", "让你尝尝我的厉害", "让你尝尝我得厉害"),
        ("zheshiwoyemeixiangdaode", "这是我也没想到的", "这事我也没想到的"), ("jiuyinweizheshizangwu", "就因为这是赃物", "就因为这事赃物"), ("danshizhongyaodeshi", "但是重要的是", "但是重要的事"),
        ("nijuedezheshihaoshima", "你觉得这是好事吗", "你觉得这事好事吗"), ("nizheshiyoudianshangtoule", "你这是有点上头了", "你这事有点上头了"),
        ("nizheshimeiwanmeiliaoa", "你这是没完没了啊", "你这事没完没了啊"), ("chaojialezheshi", "吵架了这是", "吵架了这事"), ("wojiushuozheshiba", "我就说这是吧", "我就说这事吧"),
        ("zheshiyoudianlipule", "这是有点离谱了", "这事有点离谱了"), ("nengbangwoma", "能帮我吗", "能帮我妈"),
        ("zheshiwozhidaode", "这是我知道的", "这事我知道的"), ("zheshishuifuzede", "这是谁负责的", "这事谁负责的"), ("zheshitingshuishuode", "这是听谁说的", "这事听谁说的"),
        ("nashiguoqudeshile", "那是过去的事了", "那事过去的事了"),
        ("mazaicaodishangchicao", "马在草地上吃草", "妈在草地上吃草"), ("nibahuashuoqingchu", "你把话说清楚", "你爸话说清楚"), ("geiwoyibasan", "给我一把伞", "给我一爸伞"),
        ("shuodeyoudaoli", "说得有道理", "说地有道理"),
        ("nijiupeipeiwoma", "你就陪陪我嘛", "你就陪陪我吗"), ("dajiadoushipengyouma", "大家都是朋友嘛", "大家都是朋友吗"), ("nidaodixiangganma", "你到底想干嘛", "你到底想干吗"),
        ("youhuahaohaoshuoma", "有话好好说嘛", "有话好好说吗")]

# 先做的事（F 打完发首选，T 发这几个字），然后哪一句应排第一。2026-12-28 学习门禁查出：单独发过一次的词，带它的句子就永远不改了。
LEARNED = [([("F", "xiede")], "xiedetailiaocaole", "写得太潦草了"), ([("T", "xiede", "写的")] * 5, "xiedetailiaocaole", "写得太潦草了"),
           ([("T", "woxiede", "我写的")] * 3, "woxiedetailiaocaole", "我写得太潦草了"),
           ([("T", "anpaide", "安排的")] * 3, "anpaidetaiwanle", "安排得太晚了"),
           ([("T", "xiedetailiaocaole", "写的太潦草了")], "xiedetailiaocaole", "写的太潦草了"),
           ([("T", "anpaidetaiwanle", "安排的太晚了")], "anpaidetaiwanle", "安排的太晚了"),
           ([("T", "paodezhenkuai", "跑的真快")], "paodezhenkuai", "跑的真快"),
           ([("T", "zheshizenmejiejue", "这是怎么解决")], "zheshizenmejiejue", "这是怎么解决"),
           ([("F", "zheshi")] * 3, "nashijiusuanleba", "那事就算了吧"),
           ([("T", "chongxindengluyixia", "重新登陆一下")], "chongxindengluyixia", "重新登陆一下"),
           ([("T", "zhebushitinghaoma", "这不是挺好嘛")], "zhebushitinghaoma", "这不是挺好嘛")]


def main() -> int:
    if len(sys.argv) != 2:
        raise SystemExit(__doc__)
    work, bad, left, seen, unseen, forgot = Path(sys.argv[1]).resolve(), 0, 0, 0, 0, 0
    with tempfile.TemporaryDirectory(dir=work) as directory:
        run_dir = Path(directory)
        (run_dir / "classes").mkdir()
        subprocess.run([str(work / "hostcache/dependencies/javac"), "-d", str(run_dir / "classes"),
                        str(probe.ROOT / "tools/ime_lab/android_replay/RimeEngine.java"),
                        str(probe.ROOT / "tools/ime_lab/host_replay/LearnScriptProbe.java")], check=True, stderr=subprocess.DEVNULL)
        for name, (schema, keys) in LAYOUTS.items():
            wrong = {(keys(code), right): slip for code, right, slip in RIGHTED + KEPT}
            rows = ["C\t"] + [f"M\t1\t{keys(code)}\t{right}" for code, right, _ in RIGHTED + KEPT]
            for kind, _, code, right, _, first in (r for r in probe.run(work, run_dir, schema, "\n".join(rows) + "\n") if r[0] == "M"):
                shown = first.split(" | ")[0]
                if shown == right:
                    seen += 1
                elif shown == wrong[code, right]:
                    seen += 1
                    if (code, right) in {(keys(c), t) for c, t, _ in RIGHTED}: left += 1
                    else: bad += 1
                    print(f"{name} 应是「{right}」：{first}")
                else:
                    unseen += 1
            for number, (steps, code, right) in enumerate(LEARNED):  # 每条一个新的用户目录
                one = run_dir / f"learned-{schema}-{number}"
                one.mkdir()
                (one / "classes").symlink_to(run_dir / "classes")
                rows = ["C\t"] + ["\t".join([kind, keys(typed), *text]) for kind, typed, *text in steps] + [f"M\t1\t{keys(code)}\t{right}"]
                first = probe.run(work, one, schema, "\n".join(rows) + "\n")[-1][5]
                shutil.rmtree(one)
                if first.split(" | ")[0] != right:
                    forgot += 1
                    print(f"{name} {steps[0][-1]} 发过 {len(steps)} 次以后应是「{right}」：{first}")
    print(f"{seen - bad - left} / {seen} 对（没改过来 {left}，本来对的改错 {bad}），另有 {unseen} 句别的字先错了，没查到；学过以后 {3 * len(LEARNED) - forgot} / {3 * len(LEARNED)} 对")
    return int(bad > 0 or forgot > 0 or 5 * left > 3 * len(RIGHTED) or seen < 40)


if __name__ == "__main__":
    raise SystemExit(main())
