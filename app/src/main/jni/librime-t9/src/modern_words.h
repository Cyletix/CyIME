// Words people say now that the word model has never seen or hardly (2026-12-28). Its corpus is chat up to about 2020-2022: 点赞, 问界,
// 元宇宙 stand in it once or twice, 视频号, 科目二, 企微 not at all, and in a sentence they lost to anything with the same keys (企微 to 思维,
// 智驾 to 指甲). What is given here is how common such a word is, in the units of the word model (ln P whatever stands before it);
// a word it finds likelier where it stands is left as it is. Where the sentence model does not know the word either, unread_words.h
// helps it by the same number. The lists were written by hand by comparison with words the model does know: 淘宝 -11.2, 瑞幸 -12.4,
// 剧本杀 -13.1; no text was counted. A word here has to be in the dictionary (tools/dictionaries/new_words) to be made at all.
// Leave out a word that is also what two everyday words come to (上压力), or that sounds like a common one (小艺, 成毅).
#ifndef CYIME_MODERN_WORDS_H_
#define CYIME_MODERN_WORDS_H_

#include <limits>
#include <string>
#include <unordered_map>

namespace cyime {

// Everybody's, every week.
constexpr double kEverydayWord = -11.8;
constexpr char kEverydayWords[] =
    "拼多多 视频号 教资 科目二 科目三 科目一 王者荣耀 短视频 大模型 打工人 奶茶店 核酸 元宇宙 搭子 饭搭子 工作群 恋爱脑 "
    "高级感 高铁票 高铁站 盲盒 预制菜 剧本杀 情绪价值 小作文 带节奏 营销号 学生党 网红店 网约车 闪购 携程 支付宝 "
    "腾讯会议 外卖员 骑手 驿站 优惠券 新能源 智驾 充电桩 折叠屏 豆包 退烧药 公积金 社保 内推 试用期 "
    "年终奖 五险一金 房贷 二手房 停车位 冲锋衣 减脂餐 柠檬水 柠檬茶 煎饼果子 土豆粉 可颂 瑞幸 库迪 蜜雪冰城 盒马 胖东来 "
    "松弛感 顺风车 代驾 服务区 核磁共振 医保卡 小程序 转账 收款码 花呗 借呗 单身狗 备孕 考编 秋招 春招 前端 单休 裁员 "
    "灵活就业 稳定币 比特币 金价 点赞 评论区 表情包 ";
// Known to most, said now and then.
constexpr double kKnownWord = -13.0;
constexpr char kKnownWords[] =
    "古茗 茶百道 沪上阿姨 霸王茶姬 奈雪 塔斯汀 老乡鸡 零食很忙 山姆会员店 开市客 泡泡玛特 拉布布 谷子店 痛包 拼豆 匹克球 "
    "桨板 腰旗橄榄球 电竞酒店 潮玩 隐藏款 特种兵旅游 城市漫步 围炉煮茶 沃柑 阳光玫瑰 耙耙柑 麻薯 欧包 恰巴塔 盐面包 "
    "巴斯克 提拉米苏 生椰拿铁 燕麦奶 冷萃 去冰 少冰 三分糖 五分糖 七分糖 代糖 气泡水 电解质水 元气森林 东方树叶 洗地机 "
    "扫地机 筋膜枪 冲牙器 升降桌 人体工学椅 直屏 曲屏 卷轴屏 三折叠 小爱同学 小度 增程 纯电 零跑 腾势 极氪 领克 岚图 "
    "阿维塔 方程豹 飞度 辅助驾驶 车膜 蔚小理 宇树 人形机器人 具身智能 智谱 文心一言 通义千问 混元 即梦 剪映 飞书 得物 "
    "丰巢 菜鸟驿站 自提点 代取 仅退款 运费险 七天无理由 秒送 国补 大牌平替 避坑 磕糖 嗑糖 磕到了 嗑到了 追更 破圈 "
    "社牛症 边界感 班味 班搭子 职场牛马 打工牛马 鸡娃 普信女 凤凰男 妈宝男 工具人 小孩哥 小孩姐 牛头人 雄竞 薄肌 早八人 "
    "早八妆 伪素颜 隔离霜 唇釉 唇泥 双眼皮贴 美睫 刷酸 水光针 热玛吉 光子嫩肤 玻尿酸 肉毒素 穿戴甲 空气刘海 法式刘海 "
    "羊毛卷 高颅顶 锁骨发 小白鞋 德训鞋 勃肯鞋 老爹鞋 洞洞鞋 马丁靴 打底裤 鲨鱼裤 瑜伽裤 冲锋裤 马面裙 始祖鸟 露露乐蒙 "
    "迪卡侬 企业微信 综评 选调生 国奖 挑战杯 实验报告 文献综述 查重率 审稿 返修 顶会 谈薪 背调 工牌 颗粒度 周会 晨会 "
    "述职 涨薪 欠薪 劳动仲裁 失业金 社保断缴 提取公积金 公积金贷款 等额本金 等额本息 存量房贷 提前还款 "
    "大额存单 定存 余额宝 零钱通 货基 债基 定投 北交所 新股 涨停 跌停 解套 候补票 动卧 靠窗 地铁口 退烧贴 布洛芬 "
    "奥司他韦 连花清瘟 幽门螺旋杆菌 甲状腺结节 乳腺结节 根管治疗 种植牙 正畸 隐形牙套 近视手术 干眼症 腱鞘炎 腰肌劳损 "
    "筋膜炎 男宝 无痛分娩 纸尿裤 托班 托管班 课外班 志愿填报 张雪峰 董宇辉 李佳琦 余承东 董明珠 赵丽颖 杨紫 毛不易 "
    "虞书欣 周深 单依纯 潘展乐 全红婵 樊振东 孙颖莎 王楚钦 郑钦文 崩铁 绝区零 三角洲行动 蛋仔派对 元梦之星 黑神话 "
    "艾尔登法环 双人成行 星露谷 上分 小保底 站姐 代拍 地推 粉丝团 一键三连 仅三天可见 已读不回 语音条 赛博养生 电子木鱼 "
    "八段锦 养生壶 推拿 按摩椅 瓜田 带薪拉屎 带薪休假 加油鸭 情侣头像 思维链 提示词 知识库 智能体 训练集 散粉 综测 晚托 "
    "阳了 后端 降重 社招 普拉提 支原体 深度求索 课后服务 泼天的富贵 团购券 甲流 算法岗 普信男 大小周 备婚 早八 私教 "
    "企微 海投 问界 千问 裸辞 ";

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
    return all;
  }();
  if (word.size() < 6) return -std::numeric_limits<double>::infinity();
  const auto found = words.find(word);
  return found == words.end() ? -std::numeric_limits<double>::infinity() : found->second;
}

}  // namespace cyime

#endif  // CYIME_MODERN_WORDS_H_
