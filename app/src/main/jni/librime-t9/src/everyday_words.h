// What people write to each other about every day, and the word model has too seldom (2026-12-29).
//
// Its corpus is the comments under public posts: strangers on films, stars and food. Nobody there writes 货到了吗, 发票开了没 or 妈在
// 楼下等你了, so 发货 lost to 法国, 收货 to 收获, 妈 to 那 and 呢 to 么 with the same keys, in all their sentences alike. Of 27 thousand
// spoken sentences on nine keys 104 lost a 妈 and 15 got one they should not have, and so 呢 67 and 2, 咱 58 and 2, 爸 34 and 5; of 795
// about shopping 发货 13 and 0, 收货 7 and 0, 下单 9 and 0. The words that stood in their place are those of comments.
//
// So these words count more, whatever stands before them: ln P(word | history) + Gain. Of the affairs of the day (the three lists) the
// lists say how common a word is among people who know each other, by hand, by comparison with what the model has right (老板 -9.0, 快递
// -9.8); the gain is what the model is short of that, kMostGain at most. Of the small words the gain itself is given: it was read off what
// 1, 1.7 and 2.7 righted and spoilt in sentences not used for the final numbers. Left out because one kind of talk wanted them and another
// did not: 再 and 在, 又 and 有, 哪 and 那, 坐 and 做, 她俩 (它家 of a restaurant), 啊, 的.
//
// Adding a word: it has to be a word of the model (T9NgramModel::Id), and what is on its keys has to be looked at (九键 发货, 法国, 大火).
// Header only, no Rime types: tested in test/everyday_words_test.cc.
#ifndef CYIME_EVERYDAY_WORDS_H_
#define CYIME_EVERYDAY_WORDS_H_

#include <algorithm>
#include <string>

namespace cyime {

constexpr double kMostGain = 2.5;
constexpr double kLeastGain = 0.3;  // less is not worth a look-up

// Every few days.
constexpr double kOftenSaid = -9.3;
constexpr char kOftenSaidWords[] =
    "开会 上班 下班 加班 请假 客户 同事 老板 快递 外卖 做饭 吃饭 买菜 洗澡 孩子 作业 上课 老师 家长 医院 "
    "停车 开车 打车 地铁 微信 电话 地址 密码 红包 转账 付款 工资 房租 钥匙 资料 文件 合同 价格 多少钱 便宜 "
    "尺寸 颜色 超市 小区 门口 楼下 楼上 电梯 厨房 冰箱 空调 衣服 裤子 鞋子 牛奶 鸡蛋 水果 蔬菜 晚饭 午饭 "
    "早饭 早餐 午休 出差 高铁 酒店 机票 身份证 手机 电脑 充电 话费 流量 截图 照片 视频 链接 群里 朋友圈 ";
// Every few weeks.
constexpr double kNowAndThenSaid = -10.1;
constexpr char kNowAndThenSaidWords[] =
    "发货 到货 收货 送货 退货 换货 下单 客服 售后 订单 签收 退款 包邮 顺丰 发票 报销 签字 盖章 审批 汇报 "
    "方案 报价 表格 邮件 会议 培训 面试 入职 离职 辞职 招聘 绩效 工位 前台 财务 人事 甲方 对接 沟通 确认 "
    "核对 修改 初稿 定稿 打印 复印 扫描 附件 排班 调休 打卡 考勤 迟到 早退 值班 倒班 补卡 工地 施工 验收 "
    "进度 材料 样品 库存 仓库 清单 数量 单价 总价 定金 尾款 押金 房东 租房 看房 中介 物业 水电费 装修 搬家 "
    "家具 家电 洗衣机 热水器 路由器 网线 插座 灯泡 马桶 水龙头 维修 师傅 上门 安装 量尺寸 做作业 写作业 补课 "
    "家长会 放学 接送 幼儿园 班主任 成绩 考试 复习 报名 学费 培训班 请假条 宿舍 食堂 快餐 论文 答辩 导师 实习 "
    "看病 挂号 体检 医生 护士 吃药 打针 输液 住院 出院 手术 检查 化验 拍片 发烧 感冒 咳嗽 过敏 牙疼 肚子疼 "
    "头疼 胃疼 血压 血糖 疫苗 复查 药店 洗碗 拖地 扫地 打扫 洗衣服 晾衣服 倒垃圾 收拾 做菜 煮饭 炒菜 煲汤 炖 "
    "排骨 牛肉 猪肉 羊肉 鱼 虾 豆腐 青菜 土豆 西红柿 黄瓜 茄子 面条 饺子 馒头 包子 米饭 稀饭 粥 调料 酱油 "
    "高速 堵车 加油 加油站 停车场 停车位 保养 修车 车险 保险 驾照 年检 违章 公交 车票 高铁站 火车站 机场 航班 "
    "登机 检票 行李 出发 到站 接站 接机 送机 路口 红绿灯 拐弯 掉头 导航 定位 银行 银行卡 存钱 取钱 贷款 房贷 "
    "信用卡 还款 利息 余额 充值 缴费 社保 医保 公积金 户口本 户口 结婚证 证件 办理 窗口 排队 预约 取号 景点 "
    "门票 餐馆 饭店 饭馆 旅馆 ";
// A few times a year, by everybody.
constexpr double kSeldomSaid = -10.9;
constexpr char kSeldomSaidWords[] =
    "提货 验货 取货 补货 订货 拿货 进货 圆通 中通 申通 韵达 商家 店家 卖家 买家 携程 退换货 好评 差评 运费 "
    "自提 派送 代收 物流 尺码 现货 缺货 断货 预售 补发 错发 漏发 开票 对账 结账 结算 回款 付定金 签合同 中标 "
    "投标 标书 图纸 工期 工人 工头 监理 甲醛 瓷砖 地板 橱柜 衣柜 窗帘 床垫 沙发 茶几 餐桌 椅子 油烟机 燃气 "
    "煤气 暖气 水管 漏水 跳闸 停电 停水 断网 宽带 光猫 摄像头 门锁 门禁 保安 保洁 阿姨 月嫂 保姆 奶粉 尿布 "
    "奶瓶 辅食 满月 百天 周岁 产检 预产期 坐月子 拔牙 补牙 洗牙 牙医 眼镜 配镜 近视 开药 中药 针灸 按摩 理疗 "
    "康复 护工 陪床 病房 病历 医嘱 拆线 换药 忌口 请客 随礼 份子钱 喜酒 喜糖 彩礼 订婚 领证 婚礼 婚纱照 白事 "
    "上坟 扫墓 过年 年货 对联 走亲戚 拜年 压岁钱 老家 村里 镇上 县城 赶集 菜市场 批发市场 早市 理发 剪头发 "
    "染发 烫发 美甲 健身房 游泳馆 驾校 练车 路考 笔试 面签 签证 护照 改签 退票 候车 晚点 发车 顺风车 拼车 "
    "代驾 年终奖 奖金 提成 底薪 社保卡 工伤 劳动合同 试用期 转正 交接 领导 经理 主管 组长 总监 副总 助理 秘书 "
    "司机 住宿 入住 用餐 退房 票价 评分 营业 打包 外带 堂食 点菜 点餐 上菜 买单 包间 订位 拼桌 ";

struct SmallWord { const char* word; double gain; };
constexpr SmallWord kSmallWords[] = {
    {"妈", 2.0}, {"你妈", 2.0}, {"我妈", 1.0}, {"咱妈", 2.0}, {"后妈", 2.0}, {"爸", 2.0}, {"你爸", 1.0}, {"他爸", 1.0},
    {"老爸", 1.0}, {"咱", 1.5}, {"咱俩", 1.0}, {"你俩", 1.0}, {"娘俩", 2.0}, {"爷俩", 2.0}, {"呢", 1.7}, {"事", 1.7},
    {"这事", 1.7}, {"那事", 1.7}, {"有事", 1.0}, {"签", 1.5}, {"茶", 1.7}, {"酒", 1.0}, {"喝", 1.0}, {"似的", 1.7},
    {"您", 1.0}, {"聊", 1.0}, {"输", 1.0}, {"熬", 1.0}, {"懂", 1.0}, {"甭", 1.0}, {"嘛", -1.4}, {"么", -1.7},
    {"们", -1.5}, {"和", -1.0}, {"长", -1.5}, {"前", -1.0}, {"已", -1.5}, {"与", -1.0},
};

// What a word the model gives ln P = `has` lacks to be as common as `said`.
inline double EverydayGain(double said, double has) {
  const double gain = std::min(kMostGain, said - has);
  return gain >= kLeastGain ? gain : 0.0;
}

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

}  // namespace cyime

#endif  // CYIME_EVERYDAY_WORDS_H_
