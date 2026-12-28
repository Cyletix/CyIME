"""Build the evaluation set of everyday things inside sentences: shops and brands, medicine, dishes, apps, household things, seeing a doctor, papers and exams.

The public dialogues book hotels, the subtitles name few things. The words and the frames were written down before anything was measured, every word goes
into three frames of its kind; words go to the two halves by a hash of the word, so a word looked at while tuning is not in the other half.

    python3 build_thing_set.py OUT_DIR

Writes OUT_DIR/thing-cases.tsv: id, half, group, text, pinyin, context. The group is kind/word. OUT_DIR/thing-word-cases.tsv has the
words alone, typed after what stands before them in the sentence.
"""
import hashlib
import random
import sys
from pathlib import Path

from pypinyin import Style, lazy_pinyin, load_phrases_dict

load_phrases_dict({"奥美拉唑": [["ào"], ["měi"], ["lā"], ["zuò"]], "蛤蜊汤": [["gé"], ["lí"], ["tāng"]], "行车记录仪": [["xíng"], ["chē"], ["jì"], ["lù"], ["yí"]],
                   "朴朴超市": [["pǔ"], ["pǔ"], ["chāo"], ["shì"]], "血常规": [["xuè"], ["cháng"], ["guī"]], "毛血旺": [["máo"], ["xuè"], ["wàng"]], "抽血": [["chōu"], ["xuè"]], "颈椎病": [["jǐng"], ["zhuī"], ["bìng"]]})

KINDS = {
    "店": ("瑞幸 星巴克 海底捞 麦当劳 肯德基 必胜客 蜜雪冰城 优衣库 名创优品 屈臣氏 沃尔玛 山姆 盒马 永辉 宜家 奈雪 喜茶 古茗 霸王茶姬 老乡鸡 西贝 汉堡王 华莱士 塔斯汀 绝味鸭脖 "
           "周黑鸭 正新鸡排 全家 罗森 美宜佳 迪卡侬 无印良品 苏宁 国美 大润发 万达 太二酸菜鱼 沪上阿姨 茶百道 库迪",
           ["楼下新开了一家{}", "我在{}门口等你", "去{}买点东西", "晚上吃{}怎么样", "附近有没有{}", "{}今天有活动", "你到{}了吗", "我刚从{}出来"]),
    "药": ("布洛芬 阿莫西林 头孢 连花清瘟 蒙脱石散 维生素 褪黑素 感冒灵 板蓝根 创可贴 碘伏 云南白药 藿香正气水 氯雷他定 奥美拉唑 二甲双胍 胰岛素 益生菌 红霉素 开塞露 "
           "止咳糖浆 退烧贴 眼药水 退烧药 消炎药 止痛药 葡萄糖 叶酸 钙片 鱼油 阿司匹林 降压药 速效救心丸 风油精 花露水 炉甘石 健胃消食片 对乙酰氨基酚 枇杷膏 口服液",
           ["家里还有{}吗", "帮我带盒{}", "医生给开了{}", "吃了{}好多了", "{}一天吃几次", "孩子能用{}吗", "药店有{}卖", "{}快用完了"]),
    "菜": ("螺蛳粉 酸菜鱼 麻辣烫 黄焖鸡 小龙虾 烤冷面 煎饼果子 肉夹馍 兰州拉面 宫保鸡丁 鱼香肉丝 番茄炒蛋 水煮肉片 毛血旺 辣子鸡 红烧肉 糖醋排骨 酸辣粉 胡辣汤 热干面 "
           "过桥米线 锅包肉 寿喜锅 杨枝甘露 珍珠奶茶 烧仙草 回锅肉 麻婆豆腐 手抓饼 羊肉泡馍 臭豆腐 炸酱面 烤鱼 白切鸡 肠粉 卤肉饭 双皮奶 生煎包 小笼包 冰淇淋",
           ["今晚想吃{}", "给我来一份{}", "这家{}特别好吃", "点了个{}", "我会做{}", "{}要不要加辣", "好久没吃{}了", "{}多少钱一份"]),
    "软件": ("微信 支付宝 拼多多 小红书 抖音 快手 美团 饿了么 滴滴 高德 网易云 爱奇艺 哔哩哔哩 知乎 微博 闲鱼 京东 淘宝 唯品会 钉钉 飞书 腾讯会议 百度网盘 王者荣耀 和平精英 "
             "原神 蛋仔派对 剪映 美图秀秀 携程 铁路12306 芒果台 腾讯视频 企业微信 豆瓣 得物 番茄小说 喜马拉雅 学习通 酷狗",
             ["你下载个{}", "我在{}上看到的", "{}又更新了", "发我{}上", "{}打不开了", "用{}付的钱", "把{}卸载了", "{}的会员到期了"]),
    "用的": ("充电宝 数据线 加湿器 空气炸锅 扫地机器人 洗碗机 电饭煲 吹风机 电动牙刷 蓝牙耳机 机械键盘 鼠标垫 手机壳 钢化膜 投影仪 打印机 路由器 插线板 保温杯 垃圾袋 "
             "洗衣液 卫生纸 湿纸巾 保鲜膜 晾衣架 床单 枕头 四件套 沙发垫 防晒霜 粉底液 卸妆油 面膜 口红 身体乳 洗面奶 羽绒服 冲锋衣 猫砂 行车记录仪",
             ["我的{}坏了", "帮我买个{}", "{}放哪儿了", "家里缺个{}", "这个{}挺好用", "{}到货了", "网上{}更便宜", "你那有多余的{}吗"]),
    "检查": ("核磁共振 彩超 胃镜 抽血 血常规 心电图 产检 唐筛 体检 针灸 理疗 输液 近视手术 肠镜 拔牙 洗牙 种植牙 骨密度 尿检 雾化",
             ["明天去做{}", "上周刚做完{}", "医生让我做{}", "做个{}多少钱", "{}要提前预约吗", "{}结果出来了"]),
    "病": ("幽门螺杆菌 甲状腺结节 颈椎病 鼻窦炎 荨麻疹 带状疱疹 腰间盘突出 高血压 糖尿病 脂肪肝 胆结石 肺炎 支气管炎 过敏性鼻炎 牙周炎 静脉曲张 痔疮 湿疹 痛风 贫血 "
           "肾结石 偏头痛 阑尾炎 急性肠胃炎 干眼症",
           ["我妈查出来{}", "他有{}", "{}要挂什么科", "{}严重吗", "医生说是{}", "我爸{}又犯了"]),
    "证件": ("公积金 离职证明 营业执照 身份证 居住证 驾驶证 户口本 结婚证 社保卡 医保卡 工资条 租房合同 实习证明 学生证 准考证 取件码 快递单号 报销单 发票 简历",
             ["{}怎么弄", "你的{}带了吗", "把{}发给我", "{}还没弄好", "要用到{}", "我找不到{}了"]),
    "考试": ("四级 六级 考研 国考 教资 普通话考试 毕业论文 答辩 开题报告 高数 线代 期末考试 补考 英语六级 科目二 科目三 面试 笔试 事业编 雅思",
             ["{}准备得怎么样", "下个月就{}了", "{}过了没", "我还在忙{}", "{}好难啊", "{}什么时候出成绩"]),
}


def main():
    random.seed(1228)
    rows = []
    for kind, (words, frames) in KINDS.items():
        for word in words.split():
            if any(c.isascii() for c in word):
                continue
            half = "tune" if hashlib.md5(word.encode()).digest()[0] % 2 else "final"
            for frame in random.sample(frames, 3):
                text = frame.format(word)
                rows.append((half, kind + "/" + word, text, "'".join(s.replace("ü", "v") for s in lazy_pinyin(text, style=Style.NORMAL))))
    out_dir = Path(sys.argv[1])
    out_dir.mkdir(parents=True, exist_ok=True)
    with open(out_dir / "thing-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, (half, group, text, pinyin) in enumerate(rows):
            f.write(f"th{n:04d}\t{half}\t{group}\t{text}\t{pinyin}\t\n")
    with open(out_dir / "thing-word-cases.tsv", "w", encoding="utf-8", newline="\n") as f:
        f.write("id\thalf\tgroup\ttext\tpinyin\tcontext\n")
        for n, (half, group, text, pinyin) in enumerate(rows):
            word = group.split("/")[1]
            at = text.index(word)
            if at:
                f.write(f"tw{n:04d}\t{half}\t{group}\t{word}\t{chr(39).join(pinyin.split(chr(39))[at:at + len(word)])}\t{text[:at]}\n")
    print(len(rows), "cases,", sum(r[0] == "tune" for r in rows), "tune")


if __name__ == "__main__":
    main()
