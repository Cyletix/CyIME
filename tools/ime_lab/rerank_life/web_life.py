"""FineWeb-2 中文部分（HuggingFaceFW/fineweb-2 的 cmn_Hani，ODC-By 1.0，Common Crawl 2013–2024，去过重）里像平时说话的网页
→ 训练用的 JSON 行（一行一页，{"dialog": [一句, 一句, …]}，和 lccc.py 写的一样，train.py 把一页当一段对话读）。

    python3 web_life.py 第几份 一共几份 秒数 最多几页 OUT_ALL.jsonl.gz OUT_LIFE.jsonl.gz [每百字口语字] [过日子的词]

- 只收像平时说话的（论坛、评论、个人网页、问答）：一百个字里至少两个（第 7 个参数）你我您咱吗呢吧啊呀啦嘛哦了。web_pairs/read_web.py 用的是一个，
  那样收进来的还多是说明文，这里要的是口语。
- 色情、博彩这类垃圾网页不要；一个网站最多 40 页。一页最多取前 40 句。
- OUT_LIFE 只收提到过日子的事的页：下面 LIFE 里的词在页里出现 4 个以上（不同的词）。词是照「学校、带娃、装修、搬家、健身、
  身体、做饭、宠物、出游、游戏追剧、老家、开车」这些话题想的常用词，没看过评测句子，评测句子 train.py 照旧排除。
OUT_ALL 收全部口语页（含 OUT_LIFE 的）。
"""
import collections
import gzip
import json
import re
import sys
import time
import urllib.parse

PER_SITE = 40
PER_PAGE = 40
SPOKEN = re.compile("[你我您咱吗呢吧啊呀啦嘛哦了]")
JUNK = re.compile("成人|色情|无码|淫|口交|做爱|骚|鸡巴|肉棒|小穴|约炮|博彩|投注|赌场|百家乐|彩票|时时彩|老虎机|娱乐城|棋牌|代孕|办证|私服|壮阳|早泄"
                  "|发票|贷款|网赚|兼职|刷单|中特|快3|快三|赛车|pk10|PK10|开奖|特码|六合|一肖|二肖|平码|下注|返水|彩金|充值|代理")
SENT = re.compile(r"[^。！？!?；;…\n]+[。！？!?；;…]*")
LIFE = set("""
老师 作业 家长 班主任 考试 上课 放学 同学 学校 幼儿园 年级 补习 成绩 开学
孩子 宝宝 儿子 女儿 奶粉 尿不湿 哄睡 辅食 带娃 喂奶 洗澡 哭闹 发烧 打针
装修 瓷砖 墙面 刷漆 吊顶 地板 衣柜 橱柜 水电 师傅 甲醛 窗帘 卫生间 阳台
搬家 房东 租房 沙发 床垫 收纳 打扫 拖地 洗衣机 冰箱 晾 衣服 被子 垃圾
健身 跑步 减肥 体重 拉伸 肌肉 瑜伽 跳绳 出汗 饮食 热量 锻炼
身体 睡觉 失眠 感冒 咳嗽 嗓子 肚子 医院 中药 腰疼 头疼 喝水 上火 体检
做饭 炒 煮 炖 蒸 锅 盐 酱油 葱 姜 蒜 下锅 腌 切 洗菜 米饭 面条 饺子 鸡蛋 排骨
猫 狗 喂 猫粮 狗粮 铲屎 遛狗 打疫苗 宠物 掉毛 猫砂 绝育
旅游 门票 酒店 景区 排队 拍照 自驾 攻略 行李 高铁 机票 爬山 海边
游戏 追剧 剧情 主角 打游戏 上分 队友 更新 番剧 综艺
老家 村里 地里 庄稼 种地 爷爷 奶奶 外婆 姥姥 赶集 过年 亲戚 喂鸡 院子
开车 停车 堵车 加油 驾照 倒车 刹车 红绿灯 电动车 骑车 车位 洗车 违章
""".split())


def life_hits(text):
    return sum(1 for w in LIFE if w in text)


def sentences(text):
    out = []
    for m in SENT.finditer(text):
        s = re.sub(r"\s+", "", m.group())
        if 2 <= len(s) <= 80:
            out.append(s)
        if len(out) >= PER_PAGE:
            break
    return out


def main():
    share, shares, deadline, most = int(sys.argv[1]), int(sys.argv[2]), time.time() + int(sys.argv[3]), int(sys.argv[4])
    out_all, out_life = gzip.open(sys.argv[5], "wt", encoding="utf-8"), gzip.open(sys.argv[6], "wt", encoding="utf-8")
    spoken = float(sys.argv[7]) if len(sys.argv) > 7 else 2
    life_min = int(sys.argv[8]) if len(sys.argv) > 8 else 4
    import pyarrow.parquet
    from huggingface_hub import HfFileSystem
    fs = HfFileSystem()
    files = sorted(fs.glob("datasets/HuggingFaceFW/fineweb-2/data/cmn_Hani/train/*.parquet"))
    sites = collections.Counter()
    n = collections.Counter()
    mine = files[share::shares]
    try:
        for index, name in enumerate(mine):
            with fs.open(name, "rb", block_size=16 << 20) as stream:
                parquet = pyarrow.parquet.ParquetFile(stream)
                for group in range(index % 5, parquet.num_row_groups, max(1, parquet.num_row_groups // 40)):
                    if time.time() > deadline or n["all"] >= most:
                        return
                    rows = parquet.read_row_group(group, columns=["text", "url"]).to_pydict()
                    for text, url in zip(rows["text"], rows["url"]):
                        n["read"] += 1
                        head = text[:8000]
                        if len(SPOKEN.findall(head)) * 100 < len(head) * spoken:
                            n["stiff"] += 1
                            continue
                        if len(JUNK.findall(head)) > (0 if spoken > 2 else 1):
                            n["junk"] += 1
                            continue
                        host = urllib.parse.urlsplit(url).netloc.split(":")[0].split(".")
                        site = ".".join(host[-3:] if len(host) > 2 and host[-2] in ("com", "net", "org", "gov", "edu") else host[-2:])
                        sites[site] += 1
                        if sites[site] > PER_SITE:
                            n["site"] += 1
                            continue
                        page = sentences(head)
                        if len(page) < 3:
                            continue
                        line = json.dumps({"dialog": page}, ensure_ascii=False) + "\n"
                        out_all.write(line)
                        n["all"] += 1
                        if life_hits(head) >= life_min:
                            out_life.write(line)
                            n["life"] += 1
    finally:
        out_all.close()
        out_life.close()
        print(f"share {share}: {dict(n)}", file=sys.stderr, flush=True)


if __name__ == "__main__":
    main()
