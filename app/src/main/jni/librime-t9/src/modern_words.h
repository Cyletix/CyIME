// Words people say now that the word model has never seen or hardly (2026-12-28). Its corpus is chat up to about 2020-2022: 点赞, 问界,
// 元宇宙 stand in it once or twice, 视频号, 科目二, 企微 not at all, and in a sentence they lost to anything with the same keys (企微 to 思维,
// 智驾 to 指甲). What is given here is how common such a word is, in the units of the word model (ln P whatever stands before it);
// a word it finds likelier where it stands is left as it is. Where the sentence model does not know the word either, unread_words.h
// helps it by the same number. The lists were written by hand by comparison with words the model does know: 淘宝 -11.2, 瑞幸 -12.4,
// 剧本杀 -13.1; no text was counted. A word here has to be in the dictionary (tools/dictionaries/new_words) to be made at all.
// Leave out a word that is also what two everyday words come to (上压力), or that sounds like a common one (小艺, 成毅; on fewer keys 岚图 and 蓝图, 直屏 and 只凭,
// 综评 and 总评, 核酸 and 合算, 零跑 and 领跑, 社招 and 射线).
#ifndef CYIME_MODERN_WORDS_H_
#define CYIME_MODERN_WORDS_H_

#include <cstdlib>
#include <limits>
#include <string>
#include <unordered_map>

namespace cyime {

// Everybody's, every week.
constexpr double kEverydayWord = -11.8;
constexpr char kEverydayWords[] =
    "拼多多 视频号 教资 科目二 科目三 科目一 王者荣耀 短视频 大模型 打工人 奶茶店 搭子 饭搭子 工作群 恋爱脑 "
    "高级感 高铁票 高铁站 预制菜 剧本杀 情绪价值 小作文 带节奏 营销号 学生党 网红店 网约车 腾讯会议 智驾 "
    "充电桩 退烧药 年终奖 减脂餐 柠檬水 煎饼果子 土豆粉 可颂 库迪 胖东来 松弛感 核磁共振 "
    "收款码 单身狗 灵活就业 稳定币 比特币 骑手 点赞 评论区 表情包 ";
// Known to most, said now and then.
constexpr double kKnownWord = -13.0;
constexpr char kKnownWords[] =
    "古茗 茶百道 沪上阿姨 霸王茶姬 塔斯汀 老乡鸡 零食很忙 山姆会员店 开市客 泡泡玛特 拉布布 谷子店 拼豆 匹克球 "
    "腰旗橄榄球 电竞酒店 隐藏款 特种兵旅游 城市漫步 围炉煮茶 沃柑 阳光玫瑰 耙耙柑 麻薯 恰巴塔 盐面包 巴斯克 "
    "生椰拿铁 燕麦奶 去冰 少冰 三分糖 五分糖 七分糖 代糖 气泡水 电解质水 洗地机 扫地机 筋膜枪 冲牙器 升降桌 人体工学椅 "
    "卷轴屏 三折叠 增程 纯电 腾势 极氪 领克 阿维塔 方程豹 飞度 辅助驾驶 蔚小理 宇树 人形机器人 "
    "具身智能 文心一言 通义千问 混元 即梦 飞书 得物 代取 仅退款 运费险 七天无理由 秒送 "
    "大牌平替 磕糖 嗑糖 磕到了 嗑到了 追更 破圈 社牛症 班搭子 职场牛马 打工牛马 鸡娃 普信女 妈宝男 工具人 小孩哥 "
    "小孩姐 牛头人 雄竞 早八人 早八妆 伪素颜 隔离霜 唇釉 双眼皮贴 刷酸 水光针 热玛吉 光子嫩肤 玻尿酸 "
    "肉毒素 穿戴甲 空气刘海 法式刘海 羊毛卷 高颅顶 锁骨发 小白鞋 德训鞋 勃肯鞋 老爹鞋 马丁靴 打底裤 鲨鱼裤 瑜伽裤 冲锋裤 "
    "始祖鸟 露露乐蒙 迪卡侬 企业微信 挑战杯 实验报告 文献综述 查重率 谈薪 颗粒度 周会 晨会 "
    "欠薪 劳动仲裁 失业金 社保断缴 提取公积金 公积金贷款 等额本金 等额本息 存量房贷 提前还款 大额存单 定存 余额宝 零钱通 "
    "货基 债基 北交所 新股 涨停 跌停 解套 候补票 动卧 靠窗 地铁口 退烧贴 布洛芬 奥司他韦 连花清瘟 幽门螺旋杆菌 "
    "甲状腺结节 乳腺结节 根管治疗 种植牙 隐形牙套 近视手术 干眼症 腱鞘炎 腰肌劳损 筋膜炎 无痛分娩 纸尿裤 托班 "
    "托管班 课外班 张雪峰 董宇辉 李佳琦 余承东 董明珠 赵丽颖 杨紫 毛不易 虞书欣 单依纯 潘展乐 全红婵 孙颖莎 王楚钦 "
    "郑钦文 崩铁 三角洲行动 元梦之星 黑神话 艾尔登法环 双人成行 小保底 代拍 地推 一键三连 仅三天可见 已读不回 "
    "语音条 赛博养生 电子木鱼 八段锦 养生壶 推拿 按摩椅 带薪拉屎 加油鸭 情侣头像 思维链 提示词 知识库 智能体 训练集 "
    "散粉 综测 晚托 降重 普拉提 支原体 深度求索 课后服务 泼天的富贵 团购券 甲流 算法岗 普信男 大小周 备婚 "
    "早八 私教 企微 海投 盒马 问界 "
    "闪购 备孕 内推 代驾 元宇宙 医保卡 转账 花呗 借呗 秋招 春招 ";

// Not new, but said to a landlord, a doctor or a colleague and hardly in the public replies the word model learnt from: 抄送 stands at
// -14.8 there, 取餐 at -15.3, 还款日 at -18.4, and in a sentence they lost to 便送, 午餐 and 还乱七 (2026-12-29). How common they are is
// a guess, as above. Those that share their keys with a common word are left out (税号 and 睡好, 理财 and 几百), but for a few that
// the rest of the sentence tells apart (堂食 and 唐诗, 挂号 and 括号). Taken out again after 4574 public sentences with the same keys:
// 充电站 (充电线), 外勤 (外聘), 胃镜 (味精), 投屏 (有平时), 垫付 (点滴, 垫底), 违停 (喂鹦鹉), 隔断间 (和锻炼), 踢脚线 (提交小论文).
constexpr char kErrandWords[] =
    "黄焖鸡 中杯 中辣 代金券 拼桌 中介费 朝北 水电费 物业费 取暖费 拎包入住 租房合同 二房东 学区房 燃气费 专家号 抽血 "
    "化验单 报告单 心电图 消炎药 止痛药 抗生素 皮疹 颈椎 陪护 陪诊 病历本 血常规 查寝 错题本 助学金 家委会 作业本 周报 "
    "会议纪要 抄送 报销单 病假 走流程 交接班 会议号 引体向上 平板支撑 椭圆机 瑜伽垫 蛋白粉 体脂率 私教课 团课 开合跳 剐蹭 "
    "贴条 保险杠 倒车入库 侧方停车 高速口 停车费 乳胶漆 花洒 除甲醛 纱窗 射灯 收纳箱 净水器 燃气灶 暖气片 除霜 "
    "尿不湿 打疫苗 兴趣班 婴儿车 安抚奶嘴 吸奶器 育儿嫂 待产包 猫抓板 牵引绳 还款日 账单日 退税 工资条 工资卡 手续费 借条 "
    "登机口 登机牌 退房 房卡 送站 检票口 快递单号 取件码 快递柜 晒单 吊牌 报价单 压缩包 收件人 收货地址 付款码 群公告 "
    "小程序 堂食 取餐 挂号 主卧 驱虫 吊顶 转租 朝南 早教 绘本 彩超 变道 长牙 ";

// What people say of leave and timesheets, loans and funds, tickets home and forms to fill in (2027-01-02): 记得去申报个税 came out …个水
// with every letter typed, 身份证丢了去补办 …去不办, 倒班太伤身体了 盗版…. The word model has most of them, about as rare as in the replies it
// learnt from (月供 -13.6, 台账 -14.6, 补办 -14.1), and the sentence model reads them as worse than that. Found by typing 353 such words in two
// sentences each; here are those it helped, each at the lower of the two levels that was enough. Left out, because a common word has
// the same keys or nothing here was enough: 出线 (出现), 灯会 (等会), 乙方 (一方), 安检 (案件), 打款 (大款), 随礼 (随机), 罚单 (打饭), 报备 (宝贝),
// 打卡机 (法拉利), 考公 (老公), 车险 (车站), 撤回 (别回), 定损, 赎回, 止盈, 散台.
constexpr double kDeskWord = -12.0;
constexpr char kDeskWords[] =
    "候补 福字 无座 倒班 开票 台账 返工 排期 复盘 短会 猎头 背调 个税 定投 月供 续保 补办 挂失 公证 销户 年检 代办 越位 半马 "
    "解绑 注销 寒潮 接亲 补卡 证件照 转院 摇号 验房 空腹 候车室 报税 住院部 ";
constexpr char kDeskWordsSeldom[] =  // kKnownWord
    "事假 补仓 加仓 满仓 套牢 提成 续签 征信 理赔 角球 闪退 全马 固态 盖帽 置顶 止损 包间 群面 专票 首付 年审 保单 过户 寄件 "
    "值机 加油卡 宽带 毛坯 述职 生鲜 工牌 ";

// What one owes, signs and takes to an office, illnesses, and things about the house (2027-01-02): 年底有分红吗 came out 粉红 with every
// letter typed, 实在不行就去仲裁 …种菜, 拿个衣架来 哪个一家来. Found by comparing how common words are in public text with how rare the word model
// has them, and typing 129 of them in two sentences each; here are those it helped, each at the lowest of three levels that was
// enough, and lower where it took a common word's place in 16554 public sentences with the same keys (分红 and 分工, 仲裁 and 种菜, 报关 and
// 参观, 衣架 and 宜家). Left out: nothing here was enough, or a common word has the same keys: 进价 (金价), 现货 (找过), 防治 (防止), 查处 (查出), 核算 (核酸), 惯例 (管理), 钟表 (中标),
// 乡亲 (相亲), 探亲 (弹琴), 余额 (月), 雨衣 (五一 on nine keys), 受理 (手机), 调研 (点赞), 眼科, 癫痫, 募集, 票据.
constexpr double kHouseWord = -11.2;
constexpr char kHouseWords[] = "继母 逾期 ";
constexpr char kHouseWordsLess[] =  // kDeskWord
    "分红 仲裁 衣架 期货 融资 摘要 抹布 肝炎 报表 保费 水灾 妇科 图表 胶水 ";
constexpr char kHouseWordsSeldom[] =  // kKnownWord
    "担保 违约 竞标 出具 入账 台灯 急诊 订书机 炎症 胃癌 疗程 病变 佣金 闲置 解禁 款项 枕套 缴纳 油价 报关 流产 被套 ";

// Neither new nor rare: what people who know each other do to each other (2026-12-30). In the public replies nobody sends anybody anything: 发你
// stands at -11.5 there, 转你 at -15.7, 发我 and 转我 are no words at all, and split they are dearer still. On nine keys 发你 lost to 放 and 当,
// one character on the same keys (我马上放, 资料都放了), on 14 to 打你; 转你 to 赚. Of 270 such messages, written by one who had seen none of this,
// 87 were right on nine keys and 137 on 14.
// Those that sound like them or share their keys are raised with them, or they lose what 发 and 转 win: without, 罚你洗碗 came out 发你洗碗 on 26 keys
// too, 他们赚你差价 转你差价, and of 250 sentences with 打你, 打我 33 fewer were right on 14 keys, with -10 for them 19 (with -9.6 7, but 7 fewer of 270 with 发,
// and people send each other things far more often than they hit or call). So a new word here wants a look at its neighbours. An exception to the rule above in that they are on the keys of common words.
constexpr double kSentWord = -9.0, kHitWord = -10.0, kFinedWord = -10.0, kPaidWord = -11.0, kEarnedWord = -12.5;
struct ToSomebody { const char* words; double value; const char* name; };
constexpr ToSomebody kToSomebody[] = {
    {"发你 发我 ", kSentWord, "CYIME_SENT_WORD"}, {"打你 打我 ", kHitWord, "CYIME_HIT_WORD"}, {"罚你 罚我 ", kFinedWord, "CYIME_FINED_WORD"},
    {"转你 转我 ", kPaidWord, "CYIME_PAID_WORD"}, {"赚你 赚我 ", kEarnedWord, "CYIME_EARNED_WORD"},
};
// The rest of what they do to each other (2026-12-30): 我去接你, 钱还我, 快递寄你了, 加我一下, 晚点回你. The model has 陪你, 等你, 帮你, 找你 right, for
// songs and stars wait and stay, and next to nothing of fetching, paying back, posting and adding: 接你 -11.6, 催你 -12.3, 还你 -13.8, 赔你 -13.2, and
// 寄你, 回你, 退你, 载我 are no words. How common each is among people who know each other is a guess by comparison with those it has right
// (陪你 -9.9, 问你 -10.1, 教你 -10.5). Two verbs that sound the same or stand on the same keys are both here (接 and 借, 还 and 换, 退 and 推, 教 and
// 叫), or one takes what is the other's; so are 退步, 回避, 解压, 固化 and 夸你, on the keys of 退你, 回你, 接他, 回他 and 加你 on nine or 14.
// Left out because a common word stands there and the pair is seldom said: 赢我 (硬卧), 托你 (托尼), 盯你 (地名), 寄他 (吉他), 谢他 (血压), 牵你 (全部),
// 赖你 (来你家), 赔他 (陪他), 惯他 (管他), 盯他 (订他家的), 扶我 (付我一半).
// The dictionary lacked half of them (tools/dictionaries/new_words/2026-12-30.txt).
struct ToPerson { double value; const char* words; };
constexpr ToPerson kToPerson[] = {
    {-10.3, "接你 接我 借你 借我 回你 回我 "},
    {-10.6, "还你 还我 加你 加我 教你 教我 "},
    {-11.0, "寄你 寄我 拉你 拉我 退你 退我 催你 催我 接他 接她 借他 借她 回他 回她 夸你 夸我 "},
    {-11.6, "换你 换我 载你 载我 背你 背我 抱你 抱我 加他 加她 教他 教她 还他 还她 叫你们 叫我们 退步 解压 "},
    {-12.0, "赔你 赔我 推你 抱他 抱她 催他 催她 拉他 拉她 抓我 拍我 拍你 管我 管你 盯我 "
            "咬我 咬你 吓我 吓你 害我 害你 接你们 接我们 借你们 借我们 还我们 叫他们 付我 回避 固化 "},
    {-12.6, "推我 踢我 怼你 怼我 怼他 怼她 付他 付她 考你 考我 赶我 挤你 挤我 捎我 挡我 递我 拦我 拦你 撞我 撞你 踩我 踩你 夹我 "
            "烫我 烫你 扎我 扎你 砸我 绊我 传我 传你 录我 躲我 躲你 耍我 耍你 瞒你 瞒我 瞒他 瞒她 删我 "
            "接他们 借他们 寄我们 寄你们 退我们 退你们 还你们 还他们 教我们 教你们 教他们 催我们 催你们 催他们 加我们 回我们 拉我们 拉你们 放我们 "},
    {-13.0, "换他 换她 挠我 挠你 "},
};
#if defined(CYIME_T9_WORK_COUNTERS)
// Host comparisons only: CYIME_SENT_WORD=-40 and so on are the engine without them, CYIME_TO_PERSON=-40 the one without kToPerson,
// CYIME_HOUSE_WORD=-40 the one without kHouseWords.
inline double ModernLevel(const char* name, double usual) {
  const char* v = std::getenv(name);
  return v && *v ? std::atof(v) : usual;
}
#else
inline double ModernLevel(const char*, double usual) { return usual; }
#endif

// ln P of `word` when it is one of these; -infinity for any other.
inline double ModernWord(const std::string& word) {
  static const std::unordered_map<std::string, double> words = [] {
    std::unordered_map<std::string, double> all;
    const auto add = [&](const char* list, double value) {
      std::string one;
      for (; *list; ++list) {
        if (*list != ' ') { one += *list; continue; }
        all.emplace(one, value);
        one.clear();
      }
    };
    add(kEverydayWords, kEverydayWord);
    add(kKnownWords, kKnownWord);
    add(kErrandWords, kKnownWord);
    add(kDeskWords, kDeskWord);
    add(kDeskWordsSeldom, kKnownWord);
    const double house = ModernLevel("CYIME_HOUSE_WORD", 0);
    add(kHouseWords, kHouseWord + house);
    add(kHouseWordsLess, kDeskWord + house);
    add(kHouseWordsSeldom, kKnownWord + house);
    for (const auto& one : kToSomebody) add(one.words, ModernLevel(one.name, one.value));
    const double more = ModernLevel("CYIME_TO_PERSON", 0);
    for (const auto& one : kToPerson) add(one.words, one.value + more);
    return all;
  }();
  if (word.size() < 6) return -std::numeric_limits<double>::infinity();
  const auto found = words.find(word);
  return found == words.end() ? -std::numeric_limits<double>::infinity() : found->second;
}

}  // namespace cyime

#endif  // CYIME_MODERN_WORDS_H_
