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
    "收款码 单身狗 灵活就业 稳定币 比特币 点赞 评论区 表情包 ";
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
    "始祖鸟 露露乐蒙 迪卡侬 企业微信 挑战杯 实验报告 文献综述 查重率 谈薪 背调 颗粒度 周会 晨会 "
    "欠薪 劳动仲裁 失业金 社保断缴 提取公积金 公积金贷款 等额本金 等额本息 存量房贷 提前还款 大额存单 定存 余额宝 零钱通 "
    "货基 债基 定投 北交所 新股 涨停 跌停 解套 候补票 动卧 靠窗 地铁口 退烧贴 布洛芬 奥司他韦 连花清瘟 幽门螺旋杆菌 "
    "甲状腺结节 乳腺结节 根管治疗 种植牙 隐形牙套 近视手术 干眼症 腱鞘炎 腰肌劳损 筋膜炎 无痛分娩 纸尿裤 托班 "
    "托管班 课外班 张雪峰 董宇辉 李佳琦 余承东 董明珠 赵丽颖 杨紫 毛不易 虞书欣 单依纯 潘展乐 全红婵 孙颖莎 王楚钦 "
    "郑钦文 崩铁 三角洲行动 元梦之星 黑神话 艾尔登法环 双人成行 小保底 代拍 地推 一键三连 仅三天可见 已读不回 "
    "语音条 赛博养生 电子木鱼 八段锦 养生壶 推拿 按摩椅 带薪拉屎 加油鸭 情侣头像 思维链 提示词 知识库 智能体 训练集 "
    "散粉 综测 晚托 降重 普拉提 支原体 深度求索 课后服务 泼天的富贵 团购券 甲流 算法岗 普信男 大小周 备婚 "
    "早八 私教 企微 海投 盒马 问界 "
    "闪购 备孕 内推 代驾 元宇宙 医保卡 转账 花呗 借呗 秋招 春招 甲醛 ";

// At home, at work, at the counter: everybody types them to each other, and hardly anybody posts them, which is what the word model was
// counted on. Two that share their nine keys are both here, for the sentence to choose: 报销单, 保险单. Left out for what they hide: 血脂 (学制), 充电头
// (充电投币), 班味 (班委), 质检 (之间). (报销单 -15.0, 取件码 -15.0, 尿不湿 -14.0 in it, 洗衣液 -12.3).
constexpr double kErrandWord = -12.5;
constexpr char kErrandWords[] =
    "取件码 群公告 报销单 保险单 发货单 报价单 排班表 离职证明 收货地址 中介费 物业费 挂号费 停车费 高速费 社保卡 居住证 营业执照 "
    "体检报告 尿不湿 拉拉裤 抽纸 插线板 充电线 晾衣架 油烟机 净水器 黄焖鸡 精装修 毛坯房 血糖 抄送 尾款 "
    "创可贴 退烧 兴趣班 车险 登机牌 学区房 ";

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
    add(kErrandWords, kErrandWord);
    return all;
  }();
  if (word.size() < 6) return -std::numeric_limits<double>::infinity();
  const auto found = words.find(word);
  return found == words.end() ? -std::numeric_limits<double>::infinity() : found->second;
}

}  // namespace cyime

#endif  // CYIME_MODERN_WORDS_H_
