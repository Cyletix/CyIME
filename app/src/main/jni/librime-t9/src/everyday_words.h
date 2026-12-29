// What people write to each other about every day, and the word model has too seldom (2026-12-29).
//
// Its corpus is the comments under public posts: strangers on films, stars and food. Nobody there writes 货到了吗, 发票开了没 or 妈在
// 楼下等你了, so 发货 lost to 法国, 收货 to 收获, 妈 to 那 with the same keys, in all their sentences alike. Of 27 thousand
// spoken sentences on nine keys 104 lost a 妈 and 15 got one they should not have, and so 呢 67 and 2, 咱 58 and 2, 爸 34 and 5; of 795
// about shopping 发货 13 and 0, 收货 7 and 0, 下单 9 and 0. The words that stood in their place are those of comments.
//
// So these words count more, whatever stands before them: ln P(word | history) + Gain. Of the affairs of the day (the three lists) the
// lists say how common a word is among people who know each other, by hand, by comparison with what the model has right (老板 -9.0, 快递
// -9.8); the gain is what the model is short of that, kMostGain at most. Of the small words the gain itself is given: it was read off what
// 1, 1.7 and 2.7 righted and spoilt in sentences not used for the final numbers. Left out because one kind of talk wanted them and another
// did not: 再 and 在, 又 and 有, 哪 and 那, 坐 and 做, 嘛 and 吗 (大家都是朋友嘛), 她俩 (它家 of a restaurant), 啊, 的.
//
// Adding a word: it has to be a word of the model (T9NgramModel::Id), and what is on its keys has to be looked at. Taken out again
// because something as common is there: 晚饭 (吃完饭), 被子 (杯子), 白班 (白办), 登机 (登记), 人事 (人是), 补发 (不发), 稀饭 (一旦), 豆角 (都叫),
// 菜刀 (才到), 民宿 (您去), 份量 (分量). Then tools/ime_lab/everyday_check.py.
// Header only, no Rime types: tested in test/everyday_words_test.cc.
#ifndef CYIME_EVERYDAY_WORDS_H_
#define CYIME_EVERYDAY_WORDS_H_

#include <algorithm>
#include <cstddef>
#include <cstdlib>
#include <string>
#include <vector>

namespace cyime {

constexpr double kMostGain = 3.0;
constexpr double kLeastGain = 0.3;  // less is not worth a look-up

// Every few days.
constexpr double kOftenSaid = -9.0;
constexpr char kOftenSaidWords[] =
    "开会 上班 下班 加班 请假 客户 同事 老板 快递 外卖 做饭 吃饭 买菜 洗澡 孩子 作业 上课 老师 家长 "
    "医院 停车 开车 地铁 微信 电话 地址 红包 转账 付款 工资 房租 资料 文件 合同 价格 多少钱 便宜 尺寸 "
    "颜色 超市 小区 门口 楼下 楼上 电梯 厨房 冰箱 空调 衣服 裤子 鞋子 牛奶 鸡蛋 水果 午休 出差 高铁 "
    "酒店 机票 身份证 手机 电脑 充电 流量 截图 照片 视频 群里 朋友圈 ";
// Every few weeks.
constexpr double kNowAndThenSaid = -9.7;
constexpr char kNowAndThenSaidWords[] =
    "发货 到货 收货 送货 退货 换货 下单 客服 售后 订单 签收 退款 顺丰 发票 报销 签字 盖章 汇报 方案 "
    "报价 表格 邮件 会议 培训 面试 离职 辞职 招聘 绩效 工位 前台 财务 甲方 沟通 确认 核对 修改 打印 "
    "复印 扫描 调休 打卡 考勤 迟到 值班 工地 施工 进度 材料 样品 库存 仓库 清单 数量 总价 定金 尾款 "
    "押金 房东 租房 中介 物业 水电费 装修 家具 洗衣机 热水器 路由器 插座 灯泡 马桶 水龙头 维修 师傅 "
    "上门 安装 量尺寸 做作业 写作业 家长会 放学 接送 幼儿园 班主任 成绩 考试 复习 报名 学费 培训班 "
    "请假条 宿舍 食堂 快餐 论文 答辩 导师 实习 看病 挂号 医生 护士 吃药 打针 住院 出院 手术 检查 化验 "
    "拍片 发烧 感冒 咳嗽 过敏 牙疼 肚子疼 头疼 胃疼 血压 血糖 复查 扫地 洗衣服 晾衣服 倒垃圾 收拾 做菜 "
    "煲汤 炖 排骨 牛肉 猪肉 羊肉 鱼 虾 豆腐 青菜 土豆 西红柿 黄瓜 茄子 面条 饺子 馒头 包子 米饭 粥 "
    "酱油 高速 堵车 加油 加油站 停车场 停车位 保养 修车 保险 驾照 年检 违章 公交 车票 火车站 机场 航班 "
    "行李 出发 到站 接站 路口 红绿灯 拐弯 掉头 导航 定位 银行 银行卡 存钱 取钱 贷款 房贷 信用卡 还款 "
    "余额 充值 缴费 社保 公积金 户口本 户口 结婚证 证件 办理 窗口 排队 预约 景点 门票 饭店 饭馆 旅馆 "
    "回复 转发 语音 打电话 回电话 群聊 备注 开机 关机 聚餐 带饭 麻将 爬山 散步 跑步 健身 游泳 签到 "
    "年会 会议室 流程 预算 成本 利润 业绩 采购 供应商 代理 设备 机器 车间 夜班 卷子 试卷 课本 书包 "
    "校服 考研 准考证 录取 充电器 充电宝 数据线 耳机 纸巾 卫生纸 洗发水 沐浴露 牙膏 牙刷 毛巾 拖鞋 雨伞 "
    "袜子 床单 枕头 洗洁精 洗衣液 锅 碗 筷子 微波炉 电饭锅 豆浆 油条 鸡腿 鸡翅 螃蟹 海鲜 香菇 萝卜 "
    "辣椒 大蒜 生姜 葱 胡萝卜 玉米 苹果 香蕉 橙子 葡萄 西瓜 草莓 抽血 验血 伤口 消炎 感冒药 退烧 "
    "拉肚子 头晕 失眠 腰疼 腿疼 到账 打款 汇款 借钱 还钱 订票 抢票 菜单 口味 话费 链接 密码 午饭 钥匙 ";
// A few times a year, by everybody.
constexpr double kSeldomSaid = -10.5;
constexpr char kSeldomSaidWords[] =
    "提货 取货 补货 订货 拿货 进货 圆通 中通 申通 韵达 商家 店家 携程 退换货 好评 差评 运费 自提 派送 "
    "物流 尺码 现货 缺货 断货 预售 错发 开票 结账 结算 付定金 签合同 中标 投标 标书 图纸 工期 工人 "
    "工头 甲醛 瓷砖 地板 衣柜 窗帘 床垫 沙发 茶几 餐桌 椅子 油烟机 燃气 煤气 暖气 水管 漏水 跳闸 停电 "
    "停水 断网 宽带 光猫 摄像头 门锁 门禁 保安 保洁 阿姨 月嫂 保姆 奶粉 尿布 奶瓶 辅食 满月 周岁 产检 "
    "预产期 坐月子 拔牙 补牙 洗牙 眼镜 配镜 近视 中药 针灸 按摩 康复 护工 病房 医嘱 拆线 忌口 请客 "
    "随礼 份子钱 彩礼 订婚 领证 婚礼 婚纱照 上坟 扫墓 过年 年货 对联 走亲戚 拜年 压岁钱 老家 村里 镇上 "
    "县城 菜市场 批发市场 早市 剪头发 染发 烫发 美甲 健身房 游泳馆 驾校 练车 路考 笔试 签证 护照 改签 "
    "退票 晚点 发车 顺风车 拼车 代驾 年终奖 奖金 提成 底薪 社保卡 工伤 劳动合同 试用期 转正 交接 领导 "
    "经理 主管 组长 总监 副总 助理 秘书 司机 住宿 入住 用餐 退房 票价 评分 营业 打包 外带 堂食 点菜 "
    "点餐 上菜 买单 包间 拼桌 静音 拼单 订餐 包厢 打牌 钓鱼 瑜伽 加急 抄送 公章 周报 团建 打印机 "
    "投影仪 主持 备案 归档 销售额 指标 渠道 经销商 入库 出库 装车 卸货 物料 配件 零件 班长 厂长 默写 "
    "背诵 背书 错题 练习册 铅笔 橡皮 家访 重修 四六级 考公 国考 省考 报考 分数线 插线板 内衣 被套 蚊香 "
    "保鲜膜 高压锅 烤箱 洗碗机 扫地机 吸尘器 鸭子 芹菜 韭菜 南瓜 山药 冬瓜 苦瓜 菠菜 生菜 花菜 木耳 "
    "香菜 樱桃 桃子 芒果 火龙果 榴莲 验尿 化疗 止疼药 流鼻涕 呕吐 便秘 肠镜 颈椎 骨折 扭伤 欠条 车次 "
    "航站楼 值机 托运 登机牌 开门 关门 锁门 带孩子 带娃 哄睡 喂奶 疫苗 验收 医保 洗碗 补课 炒菜 利息 "
    "网线 检票 车险 单价 煮饭 打扫 输液 包邮 审批 附件 餐馆 对接 搬家 排班 ";

struct SmallWord { const char* word; double gain; };
constexpr SmallWord kSmallWords[] = {
    {"妈", 0.9}, {"你妈", 0.7}, {"我妈", 0.7}, {"咱妈", 1.5}, {"后妈", 1.5}, {"爸", 1.5}, {"你爸", 0.7}, {"他爸", 0.7},
    {"老爸", 0.7}, {"咱", 0.7}, {"咱俩", 0.7}, {"你俩", 0.7}, {"娘俩", 1.5}, {"爷俩", 1.5}, {"呢", 0.3}, {"茶", 1.0},
    {"酒", 0.7}, {"喝", 0.7}, {"似的", 0.5}, {"么", -0.3}, {"们", -1.0}, {"和", -0.7}, {"长", -1.0},
};

// What a word the model gives ln P = `has` lacks to be as common as `said`.
inline double EverydayGain(double said, double has) {
  const double gain = std::min(kMostGain, said - has);
  return gain >= kLeastGain ? gain : 0.0;
}

// The sentence model learnt from the same comments and lacks these words too: so much of the gain it gets as well, in its own ln P
// (T9HelpEverydayWords in unread_words.h), for the words of the lists and for the small ones of one character. With 0, 0.3, 0.6, 1: 423
// clauses about shopping right on nine keys 290, 297, 307, 314 (265 without the words), 14 keys 287, 299, 310, 318 (261), 26 keys 356,
// 362, 360, 367 (354); of 3235 of film dialogue 1 righted 8 and spoilt 8 on nine keys.
constexpr double kEverydayToModel = 0.7, kSmallToModel = 0.3;
#if defined(CYIME_T9_WORK_COUNTERS)
// Host comparisons only.
inline double EverydayToModel() {
  static const double share = [] { const char* v = std::getenv("CYIME_EVERYDAY_TO_MODEL"); return v && *v ? std::atof(v) : kEverydayToModel; }();
  return share;
}
inline double SmallToModel() {
  static const double share = [] { const char* v = std::getenv("CYIME_SMALL_TO_MODEL"); return v && *v ? std::atof(v) : kSmallToModel; }();
  return share;
}
#else
inline double EverydayToModel() { return kEverydayToModel; }
inline double SmallToModel() { return kSmallToModel; }
#endif

// listed(word, how common it is) for the words of the lists, small(word, gain) for the others.
template <class Listed, class Small>
void ForEverydayWords(Listed listed, Small small) {
  const auto each = [&](const char* list, double said) {
    std::string one;
    for (; *list; ++list) {
      if (*list != ' ') { one += *list; continue; }
      if (!one.empty()) listed(one, said);
      one.clear();
    }
  };
  each(kOftenSaidWords, kOftenSaid);
  each(kNowAndThenSaidWords, kNowAndThenSaid);
  each(kSeldomSaidWords, kSeldomSaid);
  for (const auto& word : kSmallWords) small(std::string(word.word), word.gain);
}

// What the sentence model lacks of `text`, made of `words` from left to right; gain(bytes, size) as T9NgramModel::Gain. A listed word counts
// wherever the sentence is cut, 挂号 in 去医院挂号 too, but not across a cut inside it: 家长 is not in 大家 长大 了. The longest one first, and a
// character once. Words that do not spell the text: nothing.
template <class GainOf>
double EverydayInSentence(const std::string& text, const std::vector<std::string>& words, GainOf gain) {
  std::vector<std::size_t> cuts{0}, letters;  // where the words begin, where the characters begin, and the end
  for (const auto& word : words) {
    if (word.empty() || text.compare(cuts.back(), word.size(), word) != 0) return 0;
    cuts.push_back(cuts.back() + word.size());
  }
  if (cuts.back() != text.size()) return 0;
  for (std::size_t at = 0; at < text.size(); ++at)
    if ((static_cast<unsigned char>(text[at]) & 0xC0) != 0x80) letters.push_back(at);
  letters.push_back(text.size());
  constexpr std::size_t kLongest = 4;
  double sum = 0;
  for (std::size_t i = 0; i + 1 < letters.size();) {
    std::size_t next = i + 1;
    for (std::size_t n = std::min(kLongest, letters.size() - 1 - i); n > 0; --n) {
      const std::size_t from = letters[i], to = letters[i + n];
      const auto end = std::upper_bound(cuts.begin(), cuts.end(), from);  // of the word `from` stands in
      const bool whole = std::binary_search(cuts.begin(), cuts.end(), from) && std::binary_search(cuts.begin(), cuts.end(), to);
      if (!whole && (n == 1 || end == cuts.end() || to > *end)) continue;
      const double more = gain(text.data() + from, to - from);
      if (more == 0) continue;
      sum += (n > 1 ? EverydayToModel() : SmallToModel()) * more;
      next = i + n;
      break;
    }
    i = next;
  }
  return sum;
}

}  // namespace cyime

#endif  // CYIME_EVERYDAY_WORDS_H_
