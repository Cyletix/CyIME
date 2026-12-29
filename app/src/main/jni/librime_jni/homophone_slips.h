#pragma once
// 整句里的同音错别字（2026-12-27）：写的太潦草了 → 写得太潦草了，不停的打电话 → 不停地打电话，重新登陆一下 → 重新登录一下。
// The sentence models learnt from what people post, where 的 stands for 得 and 地 as often as not, and so do 登陆 for 登录,
// 带 for 戴 and 帐 for 账. Of two sentences that differ in such a character only, the one written wrongly therefore often
// comes first, and on letter keyboards the right one is not even made. So after the pause the first sentence is read once
// more with the other character (CandidatePolicy::HomophoneToLead). How far apart the two are says clearly which is meant;
// `pull` is what the models are off by. No librime types here (test/homophone_slips_test.cc).
#include <cstddef>
#include <initializer_list>
#include <string>
#include <vector>

namespace cyime::homophone {

struct Pair {
  const char* from;  // both of the same length in bytes, and the same keys
  const char* to;
  const char* reading;  // of the last character: 的 is di in 目的
  double pull;          // in units of the sentence model's ln P
};

// What the word model says of the two counts for this much of what the sentence model says. The sentences are chosen at
// about 0.5 (t9/sentence_weight 2.05), but it is the word model that knows 的 best and 得, 地 least.
constexpr double kWords = 0.15;

// Chosen on right sentences only: edited text and film subtitles, the tune half of the sets of tools/ime_lab/public_eval
// (build_particle_set.py there), and phrases in which the 的 is right though the other reads as well (静静的顿河, 打的电话, 他送的
// 真贵). Fifty more pairs (在再, 做作, 那哪, 坐座, 吗嘛, 是事, 有又 ...) were tried: the models are not off there, and asked about
// the first sentence once more they righted 1 and spoilt 8 of 2160. Nor is 得 or 地 taken back for 的: 时不时地, 说得有道理.
// 2026-12-29, r7-pro, 26 keys, clauses nothing was tuned on: of 149 written with 的 for 得 or 地 62 were put right, now 89; of 249 with 的 as it
// should be 4 were spoilt, now 6.
inline const std::vector<Pair>& Pairs() {
  static const std::vector<Pair> pairs = {
      {"的", "得", "de", 1.5},
      {"的", "地", "de", 2.0},
      {"登陆", "登录", "lu", 1.15},  // 台风今晚登陆 stays
      {"带", "戴", "dai", 0},        // 没带眼镜 is as good as 没戴眼镜: no help, only asked
      {"帐", "账", "zhang", 1.0},
      // 你吗身体怎么样: 你妈, if it is one sentence (Slip::one). 我吧, 他吧 are how people begin (我吧反正没事), so not 爸.
      {"吗", "妈", "ma", 1.0},
      // 给把养老, 跟马回家: 爸, 妈, see Family. 妈 as a word by itself; more for it and 马在草地上吃草 becomes 妈.
      {"把", "爸", "ba", 2.5},
      {"马", "妈", "ma", 0.6},
      {"是", "事", "shi", 0},  // 那是就算了吧, 你为什么不跟我说这是: where and how much, see MatterPull
  };
  return pairs;
}

struct Slip {
  std::size_t at;  // byte
  const Pair* pair;
  double pull;
  bool after_long = false;  // only where the word in front has four characters or more (名正言顺, 鞍前马后)
  bool one = false;         // only where it reads better as one sentence than as two (IsOne)
  bool alone = false;       // only where it is a word by itself or stands behind 你, 我 (not 罗马, 老马)
};

inline bool OneOf(const std::string& text, std::size_t at, std::initializer_list<const char*> words) {
  if (at > text.size()) return false;  // compare() throws
  for (const std::string word : words)
    if (text.compare(at, word.size(), word) == 0) return true;
  return false;
}
inline bool EndsWithOneOf(const std::string& text, std::size_t end, std::initializer_list<const char*> words) {
  for (const std::string word : words)
    if (end >= word.size() && text.compare(end - word.size(), word.size(), word) == 0) return true;
  return false;
}

// What 地 stands behind. Not left to the models: 餐馆的评分, 站内的短信, 很多的名演员 and 找个地方的吃饭 became 地 and 得 as well
// (2026-12-28: 14 of the 57 changed in 2057 spoken sentences with such a 的 were made wrong so).
inline bool Adverbial(const std::string& text, std::size_t at) {
  if (at < 6) return false;
  const std::string last = text.substr(at - 3, 3);
  if (last == text.substr(at - 6, 3)) return !OneOf(last, 0, {"妈", "爸", "哥", "姐", "弟", "妹", "爷", "奶", "叔", "宝", "星", "人"});  // 悄悄, 笑嘻嘻, 安安心心
  if (at >= 12 && text.substr(at - 12, 3) == text.substr(at - 9, 3) && text.substr(at - 6, 3) == last) return true;
  // 一个个, 一遍一遍
  if (at >= 12 && text.compare(at - 12, 6, text, at - 6, 6) == 0) return true;
  return EndsWithOneOf(text, at, {
      "认真", "仔细", "努力", "拼命", "开心", "高兴", "快乐", "愉快", "幸福", "主动", "积极", "诚实", "如实", "老实", "耐心", "细心", "用心",
      "专心", "小心", "安心", "放心", "安静", "平静", "冷静", "沉默", "不停", "不断", "不住", "大声", "小声", "大力", "大胆", "用力", "使劲", "尽情",
      "尽力", "尽量", "一味", "迅速", "快速", "飞快", "缓慢", "匆忙", "着急", "焦急", "紧张", "激动", "兴奋", "生气", "愤怒", "伤心", "难过", "痛苦", "悲伤", "痛快",
      "爽快", "轻松", "轻易", "简单", "直接", "间接", "正式", "公开", "秘密", "彻底", "完全", "完整", "充分", "深入", "深刻", "深情", "温柔", "热情",
      "热烈", "友好", "礼貌", "客气", "亲切", "真诚", "真心", "诚恳", "严肃", "严格", "严厉", "坚定", "坚决", "勇敢", "大方", "自然", "自由", "自觉",
      "自动", "随意", "随便", "疯狂", "猛烈", "强烈", "明显", "明确", "清楚", "清晰", "准确", "正确", "详细", "具体", "全面", "系统", "合理", "公平",
      "客观", "理性", "有效", "顺利", "成功", "及时", "准时", "持续", "反复", "频繁", "无情", "无奈", "无助", "无聊", "无意", "有意", "故意", "刻意",
      "意外", "惊讶", "惊喜", "惊恐", "好奇", "骄傲", "自豪", "得意", "谦虚", "害羞", "委屈", "孤独", "灵活", "巧妙", "精心", "精确", "完美", "优雅",
      "潇洒", "从容", "果断", "谨慎", "更好", "更快", "很好", "很快", "长久", "健康", "由衷", "衷心", "郑重", "隆重", "庄严", "公正", "默契", "体面",
      "突然", "忽然", "茫然", "忐忑", "绝望", "满意", "满足", "疲惫", "懒洋洋", "一下子"});
}

// Nothing more behind `end` than a word that closes a sentence.
inline bool Closes(const std::string& text, std::size_t end) {
  return end == text.size() || OneOf(text, end, {"了", "吗", "吧", "啊", "呢", "呀", "哦", "嘛", "哈"}) ||
         (end + 3 == text.size() && OneOf(text, end, {"的"}));  // 戴的一模一样的手链 does not end there
}

// What says how, behind 得, up to the end of the text or a word that may follow it: 快, 漂亮, 对了, 清楚吗. Not 快车, 漂亮衣服.
inline bool SaysHow(const std::string& text, std::size_t next) {
  // 又着急又紧张
  if (OneOf(text, next, {"又"})) return text.find("又", next + 3) != std::string::npos;
  if (OneOf(text, next, {"不好", "不错", "不够", "不太", "不怎么", "不多", "不少", "不对", "不清", "不像", "不一样", "不亦乐乎", "不轻", "不高", "不低",
                         "不快", "不慢", "不满", "不舒服", "不开心", "不成", "没谱", "没边", "没劲", "没意思", "一塌糊涂", "一清二楚", "一干二净",
                         "一样", "跟真的", "就像", "好像", "仿佛", "让人", "令人", "死去活来", "淋漓尽致", "头头是道", "津津有味", "乱七八糟", "差不多"})) return true;
  if (OneOf(text, next, {"好胖", "好瘦", "好脆", "好软", "好响", "好亮", "好香", "好甜", "好多", "好大", "好早", "好晚", "好远", "好久", "好惨", "好丑", "好美", "好帅"}) &&
      Closes(text, next + 6)) return true;
  for (const std::string word :
       {"好轻松", "好开心", "好好", "好快", "好慢", "好累", "好吃", "好看", "好听", "好玩", "好笑", "好",
        "对", "错", "早", "晚", "快", "慢", "多", "少", "高", "低", "大", "小", "重", "轻", "深", "浅", "远", "近", "香", "甜", "饱", "准", "稳", "紧",
        "松", "满", "帅", "美", "丑", "酷", "棒", "牛", "差", "糟糕", "糟", "惨", "疯", "哭", "累", "困", "热", "冷", "烫", "疼", "痛", "红", "黑", "白",
        "脏", "乱", "干净", "漂亮", "清楚", "明白", "开心", "高兴", "舒服", "舒心", "愉快", "顺利", "及时", "仔细", "认真", "详细", "严实", "严重", "厉害",
        "精彩", "到位", "周到", "完美", "完整", "整齐", "彻底", "透彻", "自然", "随意", "轻松", "辛苦", "痛苦", "难受", "难过", "难看", "可爱", "可怜",
        "飞快", "飞起", "起劲", "过火", "过分", "离谱", "热闹", "暖和", "凉快", "结实", "牢", "幸福", "快乐", "潇洒", "优雅", "可笑", "合适", "合理",
        "胖", "瘦", "软", "烂", "软烂", "硬", "脆", "透", "嫩", "浓", "淡", "生动", "踏实", "体面", "恶心",
        "专业", "地道", "正宗", "稀烂", "粉碎", "通红", "死死", "狠", "凶", "久", "长", "短", "厚", "薄", "细", "粗", "满意", "尽兴", "习惯"}) {
    if (text.compare(next, word.size(), word) != 0) continue;
    const std::size_t end = next + word.size();
    // 好不好, 快不快
    if (text.compare(end, 3, "不") == 0 && text.compare(end + 3, word.size(), word) == 0) return true;
    if (end == text.size() || OneOf(text, end, {"了", "吗", "吧", "啊", "呢", "呀", "哦", "嘛", "的", "点", "一点", "些", "极了", "多了", "很", "不得了"}))
      return true;
  }
  return false;
}

// 收拾得干干净净, 写得歪歪扭扭, 堵得一动不动, 下得没完没了, 打得你死我活: four characters of these shapes that end the sentence say how.
inline bool FourSayHow(const std::string& text, std::size_t next) {
  if (next + 12 > text.size() || !Closes(text, next + 12)) return false;
  const std::string a = text.substr(next, 3), b = text.substr(next + 3, 3), c = text.substr(next + 6, 3), d = text.substr(next + 9, 3);
  if (a == b && c == d)
    return !OneOf(a, 0, {"爸", "妈", "爷", "奶", "哥", "姐", "弟", "妹", "宝"}) &&
           // 路边长的花花草草, 收拾的瓶瓶罐罐: things.
           !OneOf(text, next, {"花花草草", "瓶瓶罐罐", "坛坛罐罐", "盆盆罐罐", "锅锅碗碗", "猫猫狗狗", "山山水水", "条条框框", "汤汤水水", "方方面面", "是是非非",
                               "点点滴滴", "沟沟坎坎", "枝枝叶叶", "家家户户", "风风雨雨", "恩恩怨怨", "日日夜夜"});
  if (a == c && b != d) return OneOf(a, 0, {"没", "不", "又", "一", "半", "有", "大", "七", "无"});  // 没完没了, 不三不四, 一模一样, 有模有样
  return OneOf(text, next, {"一动不动", "一干二净", "一言难尽", "一身是汗", "满头大汗", "满身是汗", "前仰后合", "稀里哗啦", "鼻青脸肿", "不可开交", "井井有条",
                            "滚瓜烂熟", "面红耳赤", "一塌糊涂", "目瞪口呆", "眼花缭乱", "精疲力尽", "筋疲力尽", "手忙脚乱", "心惊肉跳", "屁滚尿流", "语无伦次",
                            "四分五裂", "天翻地覆", "五体投地", "晕头转向", "热泪盈眶", "措手不及", "妥妥当当", "干脆利落", "东倒西歪", "歪七扭八", "乌烟瘴气",
                            "满城风雨", "遮遮掩掩", "狗血淋头", "落花流水", "体无完肤", "水泄不通", "密密麻麻", "皮包骨头", "神魂颠倒", "心服口服"});
}

// 忍得住, 做得出来, 扛得起, 装得下: whether it can be done, at the end.
inline bool CanBeDone(const std::string& text, std::size_t next) {
  for (const std::string word : {"出来", "过来", "下来", "起来", "进去", "回来", "起", "住", "下", "通", "动", "见", "到", "懂", "清", "完", "惯", "定", "成", "着"})
    if (text.compare(next, word.size(), word) == 0 && !OneOf(text, next + word.size(), {"了"}) && Closes(text, next + word.size())) return true;
  return false;  // 买的到了
}

// The pull of `pair` for the 的 at `at`; false: not to be asked about there.
inline bool ParticlePull(const std::string& text, std::size_t at, const Pair& pair, double* pull, bool* after_long) {
  const std::size_t next = at + 3;
  // 的 ends a sentence as it is, and what stands before the first character is not here to be seen.
  if (at == 0 || next >= text.size()) return false;
  // 您选择的的酒店, 这家餐馆的的地址: one of the two is one too many, neither is a 得 or a 地.
  if (OneOf(text, next, {"的"}) || EndsWithOneOf(text, at, {"的"})) return false;
  // Neither 得 nor 地 is followed by one of these: 买的是, 成心的吧, 喜欢的人.
  // 搞得人家措手不及.
  if (OneOf(text, next, {"是", "就是", "不是", "吧", "了", "呢", "吗", "啊", "呀", "嘛", "人", "时"}) &&
      !(OneOf(text, next, {"人家"}) && EndsWithOneOf(text, at, {"弄", "搞", "闹", "害", "惹", "吵"}))) return false;
  if (std::string(pair.to) == "地") {
    // 快乐的生活, 简单的说明: a noun here more often than a verb.
    if (OneOf(text, next, {"生活", "工作", "说明", "变化", "影响", "安排", "选择", "要求", "活动", "服务", "建议", "学习", "发展", "努力"}))
      *pull = 0;
    // 感谢你们一如既往的支持, 设计更改的批准: a noun, whatever stands in front.
    if (OneOf(text, next, {"支持", "批准", "帮助", "关心", "照顾", "信任", "陪伴", "鼓励", "理解", "回答", "表现", "表演", "感觉", "态度", "关系",
                           "历史", "事实", "现实", "原因", "结果", "条件", "环境", "问题"})) return false;  // 客观的历史存在吗
    // 找个地方的吃饭, 什么时候的火车.
    if (EndsWithOneOf(text, at, {"地方", "时候", "东西", "事情", "问题", "朋友", "公司", "部门", "学校", "人民", "中心", "国家", "城市",
                                  "有头有脸", "有血有肉", "有钱有势", "有权有势", "有情有义", "有名有姓"})) return false;
    // 成功的合作, 正式的邀请, 自然的呼唤 and nothing else: a phrase, and with what is rather a quality than a manner 的 is as good. With the pull
    // 7 of 30 such became 地 (2026-12-29). Not for the others: 拼命的赚钱, 认真的听讲, 大声的朗读 want it.
    if (at == 6 && next + 6 == text.size() &&
        OneOf(text, 0, {"成功", "正式", "温柔", "真诚", "自然", "全面", "完美", "幸福", "健康", "深刻", "明显", "自由", "友好", "热情", "简单", "合理",
                        "公平", "系统", "完整", "优雅", "深情", "亲切", "秘密", "公开", "意外", "惊喜", "痛苦", "愉快", "快乐", "紧张", "严格", "强烈",
                        "清晰", "明确", "详细", "具体", "有效", "无聊", "长久", "持续", "频繁", "默契", "郑重", "隆重", "突然"})) *pull = 0;
    *after_long = !Adverbial(text, at);
    return true;
  }
  // 孩子们笑的声音, 他哭的样子.
  if (OneOf(text, next, {"声音", "样子", "时候", "表情", "原因", "地方", "次数", "日子", "程度", "感觉", "理由", "方式", "速度"})) return false;
  // 好得很, 闷得慌: a sentence does not end in 的很, nor in 的慌.
  if (OneOf(text, next, {"慌了", "慌啊", "慌吗", "慌呢"}) || (next + 3 == text.size() && OneOf(text, next, {"很", "慌"}))) {
    *pull = 4;
    return true;
  }
  // 整得跟真的一样, 说得跟真的似的 (2026-12-29: r7-pro writes 的).
  if (OneOf(text, next, {"跟真的一样", "跟真的似的"}) && EndsWithOneOf(text, at, {"整", "弄", "搞", "说", "讲", "演", "装", "编", "吹", "写", "画", "做"})) {
    *pull = 3;
    return true;
  }
  // 我的, 这的: nothing was done there.
  const bool whose = EndsWithOneOf(text, at, {"我", "你", "您", "他", "她", "它", "们", "谁", "这", "那", "里", "上", "下", "天", "人", "家", "真", "多", "男", "女", "别", "目"}) &&
                     !EndsWithOneOf(text, at, {"雨下", "雪下"});
  // 头晕得厉害想吐, 疼得厉害, 头发掉得厉害, 网卡得厉害. (真正的厉害, 台风的厉害, 他说的厉害: none of these.)
  if (OneOf(text, next, {"厉害"}) && EndsWithOneOf(text, at, {"疼", "痛", "晕", "烧", "咳", "抖", "吵", "肿", "痒", "病", "跳", "闹", "累", "困", "渴", "饿", "堵",
                                                                       "掉", "涨", "跌", "卡", "漏", "胖", "瘦", "酸", "裂", "冷",
                                                                       "亏", "输", "褪", "颠", "喘", "晃"})) {
    *pull = 2.25;
    return true;
  }
  // 写得太潦草, 过得怎么样, 累得走不动: a noun hardly ever begins so. (他说的很多话, 我说的真是这个: there it does.) 我买的很便宜 and
  // 他送的真贵 are seen to below. The pulls of 得 and 地 were set again on 2026-12-29 for t9_rerank-r7-pro, which 1.16.14 comes with: it is
  // further off than the models before it. See Pairs().
  const bool how = OneOf(text, next, {"很", "太", "真", "挺", "更", "怎么", "这么", "那么", "有点", "比较", "越", "非常", "特别", "像",
                                      "受不", "不得了", "不行", "要命", "要死", "走不动", "睡不着", "说不出", "停不下", "喘不过",
                                      "睁不开", "合不拢", "团团转", "直发", "直冒", "直跳", "直哆嗦",
                                      "发抖", "发慌", "发麻", "发烫"}) &&
                   !OneOf(text, next, {"很多", "很有", "真是", "真的"});
  // 便宜的太差了, 热的真舒服, 贵的更好看: the one that is so. (热得受不了, 冷得要命 do not go on like this.)
  if (OneOf(text, next, {"很", "太", "真", "挺", "更", "比较", "非常", "特别", "有点"}) &&
      EndsWithOneOf(text, at, {"便宜", "凉快", "热", "冷", "贵", "大", "小", "新", "旧", "坏", "辣", "甜", "咸", "酸", "苦", "冰", "短", "厚", "薄"})) return false;
  // 气得我睡不着, 吓得他一动不动.
  const bool struck = EndsWithOneOf(text, at, {"气", "吓", "急", "累", "疼", "冻", "饿", "笑", "乐", "激动", "感动", "高兴", "忙", "困", "闹"});
  // 长得还挺漂亮, 管得也太严了; 大的也挺好 is as good. Not 磕磕绊绊的也很正常.
  const bool so = OneOf(text, next, {"可"}) && text.find("了", next + 6) != std::string::npos && !OneOf(text, next, {"可以", "可能", "可是", "可爱"});
  const bool too = !whose && (so || OneOf(text, next, {"还挺", "也挺", "也很", "也太", "可真", "还算", "还行", "还可以", "还不错", "还顺利", "还好",
                                                       "头疼", "头晕", "肚子疼", "差点", "实在是", "稍微", "无比", "不能再"})) &&
                   !(at >= 6 && text.compare(at - 6, 3, text, at - 3, 3) == 0);
  // 弄得我很烦躁, 搞得人家措手不及, 整得跟真的一样, 吵得我睡不着.
  const bool made = EndsWithOneOf(text, at, {"弄", "搞", "整", "闹", "害", "惹", "逗", "吵", "堵", "挤", "晒", "晕", "闷", "哭", "摔", "淋", "吃", "喝", "说"}) &&
                    OneOf(text, next, {"我", "你", "他", "她", "大家", "人家", "自己", "跟", "像", "满", "浑身", "头"}) &&
                    // 都是你害的你逼的, 是我说的我不想说; 那你说的跟财政大权有什么关系.
                    !(at >= 6 && text.compare(at - 6, 3, text, next, 3) == 0) &&
                    !(OneOf(text, next, {"跟"}) && EndsWithOneOf(text, at, {"说", "吃", "喝"}));
  const bool like = OneOf(text, next, {"跟", "像"}) && !whose &&
                    (text.find("一样", next) != std::string::npos || text.find("似的", next) != std::string::npos);
  if (!how && !struck && !too && !made && !like && !SaysHow(text, next) && (whose || !FourSayHow(text, next))) {
    if (whose || EndsWithOneOf(text, at, {"打", "完", "过"}) || !CanBeDone(text, next)) return false;  // 我打的回来的: a taxi; 没写完的起来
    if (!OneOf(text, 0, {"我", "你", "您", "他", "她", "咱", "谁"})) *pull = 0.75;  // 排队的进去吧, 迟到的出来 are as good as 扛得起
  }
  if (whose && !how && !struck && !made) *pull = 0.75;  // 你们的高多了
  if (like && !made && OneOf(text, next, {"跟我", "跟你", "跟他", "跟她"})) *pull = 0.75;  // 我用的跟你一样
  // 有你说的那么严重吗, 没有想的那么难: as much as what is said or thought.
  const std::string before = text.substr(0, at);
  const bool compared = OneOf(text, next, {"这么", "那么"}) &&
                        (before.find("有") != std::string::npos || before.find("没") != std::string::npos);
  // 你说的都对, 他讲的有道理: what is said is as good a subject as how. 你选的挺好看, 他送的特别好, 我带的不够: with these it is the
  // thing itself that is good or too little, not how it was done.
  // 该说的我都说了, 干什么吃的你.
  if (compared || (!how && EndsWithOneOf(text, at, {"说", "讲", "吃", "喝"})) ||
      EndsWithOneOf(text, at, {"选", "挑", "送", "带", "买", "发", "给", "订", "定", "点", "借", "拿", "寄", "租", "摘", "种", "要"})) *pull = 0;
  else if (how) *pull = 2.25;
  return true;
}

// 子弹带, 安全带, 热带: 带 is the end of a word there (2026-12-28: 他把子弹带挂在胸前 became 子弹戴).
// Asked about all the same before what is put on: 注意安全戴好头盔, 默默地戴上, and 耳机一戴.
inline bool EndsInBelt(const std::string& text, std::size_t at) {
  if (OneOf(text, at + 3, {"上", "着", "好", "口罩", "头盔", "帽", "安全帽", "手套", "眼镜", "耳机"})) return false;
  return EndsWithOneOf(text, at, {"弹", "皮", "领", "磁", "胶", "鞋", "腰", "绷", "吊", "丝", "肩", "裤", "背", "彩", "飘", "绑", "纽", "脐", "声", "海",
                                  "宽", "窄", "热", "寒", "温", "地", "这一", "那一", "附", "携", "连", "夹", "顺", "捎", "录像", "录音", "安全", "传送",
                                  "松紧", "绿化", "隔离"});
}

// What follows 这事, 那事 and hardly ever 这是, 那是 (2026-12-29): 这事没那么简单, 这事听我的, 那事都过去了. The models had them as 是.
// Most only up to the end: 这是我知道的, 这是谁负责的, 那是过去很久的事了, 那是都过去了的事 go on.
inline bool NoIsBefore(const std::string& rest, bool here) {
  if (OneOf(rest, 0, {"没那么简单", "没那么容易", "没那么严重", "没那么复杂", "没那么好办", "别告诉", "急不急", "要不要紧",
                      "先别说", "先别提", "先别管", "先别急", "先别告诉", "改天再", "改天说", "改天聊", "改天谈"})) return true;
  // 那事你别放心上; 那是你别有用心.
  if (OneOf(rest, 0, {"你别放", "你别往", "你别管", "你别急", "你别担", "你别瞎", "你别操", "你别说", "你别提", "你别问", "你别告诉", "你别跟", "你别再", "你别掺", "你别插"})) return true;
  // 那事你跟他说了没; 那是你跟他的事, 这是你跟他说的.
  if (OneOf(rest, 0, {"你跟"}) && (rest.find("说了没") != std::string::npos || rest.find("说了吗") != std::string::npos)) return true;
  for (const std::string whole : {"听我的", "听你的", "谁说了算", "谁负责", "谁来负责", "要紧", "不要紧", "不急", "挺急", "很急", "比较急", "解决了", "黄了", "搞定了",
                                  "我听说了", "我早听说了", "过去很久了", "过去这么久了", "过去好久了", "都过去了", "早过去了", "早就过去了", "我知道", "我不知道"}) {
    if (rest.compare(0, whole.size(), whole) != 0) continue;
    // 那是我不知道啊: because.
    if (!here && OneOf(whole, 0, {"我知道", "我不知道"})) continue;
    const std::string after = rest.substr(whole.size());
    if (after.empty() || after == "吗" || after == "啊" || after == "了" || after == "呢" || after == "吧" ||
        (after == "的" && OneOf(whole, whole.size() - 6, {"挺急", "很急", "较急"})))
      return true;
  }
  return false;
}

// 这事, 那事, 我的事 written 这是, 那是, 我的是: the sentence models have read far more 这是 and rather leave a sentence that does not
// go together. Asked about everywhere, 是 and 事 were as often spoilt as righted; behind 这 and 那 the two lie well apart. The
// pulls were chosen on 370 sentences people said and 900 made up, half of them to break it: 你这是没完没了啊, 吵架了这是, 我就说这是吧
// stay. (妈 for 嘛: 都怪你嘛讨厌 became 都怪你妈讨厌. Not to be asked; for 吗 only by IsOne.)
inline bool MatterPull(const std::string& text, std::size_t at, double* pull) {
  const std::size_t next = at + 3;
  if (next == text.size() && EndsWithOneOf(text, at, {"的"})) {
    // 都是我的事, 还有一件很重要的事. Not 更重要的是, 没想到的是, 但是重要的是, which go on.
    const std::string before = text.substr(0, at - 3);
    *pull = 0.5;
    if (before.find("一件") != std::string::npos) return true;
    // Not 价格是很亲民的是: the matter is somebody's.
    if (!EndsWithOneOf(before, before.size(), {"我", "你", "您", "他", "她", "们", "自己", "家", "谁", "之间"})) return false;
    for (std::size_t is = before.find("是"); is != std::string::npos; is = before.find("是", is + 3))
      if (!EndsWithOneOf(before, is, {"但", "可", "还", "而", "只", "于", "要", "若", "倒", "总", "老", "更"})) return true;
    return false;
  }
  if (!EndsWithOneOf(text, at, {"这", "那"})) return false;
  if (next == text.size()) {
    // 你为什么不跟我说这事. The models alone: 我还不知道这是 may go on. 这是 by itself does, and 吵架了这是 is the wrong way round.
    if (at < 9 || EndsWithOneOf(text, at - 3, {"了", "呢", "啊"})) return false;
    *pull = EndsWithOneOf(text, at - 3, {"都怪", "早知道", "别提"}) ? 1.5 : 0;
    return true;
  }
  // 你问他这事了吗, 有这事吗. Not 我就说这是吧.
  const std::string rest = text.substr(next);
  if (rest == "吗" || rest == "了吗") {
    *pull = 1;
    return at >= 6;
  }
  if (OneOf(rest, 0, {"吧", "了", "啊", "呢", "呀", "嘛"}) && rest.size() <= 6) return false;
  if (OneOf(rest, 0, {"说给"})) return false;  // 这是说给谁听呢
  // 你这是没完没了啊, 他这是早就知道了: what somebody is doing.
  if (EndsWithOneOf(text, at - 3, {"我", "你", "您", "他", "她", "们"})) {
    *pull = -1.25;
    return true;
  }
  if (NoIsBefore(rest, EndsWithOneOf(text, at, {"这"}))) {
    *pull = 5;  // 3 left 这是谁说了算, 那是过去很久了, 那是先别提
    return true;
  }
  *pull = 0.75;
  // Nobody says 是 before these.
  if (OneOf(rest, 0, {"定下来", "怎么跟", "过去就过去", "让我来", "你自己决定"})) *pull = 3;
  if (OneOf(rest, 0, {"后来怎么样", "先这样吧"})) *pull = 5;
  // 这是都怎么了, 这是没那么难, 这是有点离谱了, 这是交给老师看, 这是让人骗了吧: as good.
  if (OneOf(rest, 0, {"都怎么", "都来", "没那么", "没完没了", "有点", "早就", "交给", "怎么处理", "让人", "让他", "让你"})) *pull = -1;
  return true;
}

// 带上你的外套, 多带件毛衣 (2026-12-29): clothes are worn with 穿, so what is said of them here is 带.
inline bool TakesClothes(const std::string& text, std::size_t at) {
  constexpr std::size_t kNear = 15;  // bytes behind it: 上你的, 着一件厚
  for (const std::string word : {"外套", "大衣", "衣服", "雨衣", "毛衣", "羽绒服", "裤子", "袜子", "鞋子", "被子"}) {
    const std::size_t found = text.find(word, at + 3);
    if (found == std::string::npos || found - at - 3 > kNear) continue;
    // 带上帽子换衣服: something that is put on comes first.
    const std::string between = text.substr(at + 3, found - at - 3);
    bool worn = false;
    for (const char* thing : {"帽", "镜", "罩", "手套", "耳机", "链", "盔", "表", "围巾"}) worn = worn || between.find(thing) != std::string::npos;
    if (!worn) return true;
  }
  return false;
}

// 你吗, 我吗 with more of the sentence behind them. Not 他吗, 她吗: 他妈 is a curse wherever it is wrong (不要他吗孩子怎么办). Nor before who
// begins the next clause: 忘了我吗我们一起吃过饭.
inline bool WhoseMother(const std::string& text, std::size_t at) {
  return at + 6 < text.size() && EndsWithOneOf(text, at, {"我", "你", "您", "咱"}) && !OneOf(text, at + 3, {"我", "你", "您", "咱"});
}

// 爸 and 妈 as people say them at home: 怎么给爸养老, 然后爸也没说什么, 跟妈回家. The models learnt from posts, where 把 and 马 stand there.
// 把 only where it cannot be one, something has to be done behind it. (2026-12-29: asked about everywhere with 1.75, t9_rerank-r6-pt1
// righted 7 sentences of 636 and spoilt none, r7-pro of 1.16.14 righted 13 and spoilt 4: 把结婚告诉他, 你把这路线你跟我说一遍.)
// Not at the end, 是他把 goes on (杯子打碎的). Not 吧: 我去送你吧, 你没见过我吧 are as good as 爸.
inline bool Family(const std::string& text, std::size_t at, const Pair& pair, double* pull) {
  const std::size_t next = at + 3;
  if (std::string(pair.from) == "马") {
    // Not 跟马一样, 跟马老师说一声.
    if ((EndsWithOneOf(text, at, {"跟", "陪"}) && OneOf(text, next, {"回家", "说", "去", "一起", "讲", "打电话", "商量", "出去", "逛"})) ||
        (EndsWithOneOf(text, at, {"听"}) && OneOf(text, next, {"的话"})))
      *pull = 1.5;
    return true;
  }
  // One of something: 玩一把高兴就好, 拖把的.
  if (next >= text.size() || EndsWithOneOf(text, at, {"一", "两", "几", "每", "这", "那", "论", "拖", "火", "车", "大"})) return false;
  if (OneOf(text, next, {"高兴"}) && (next + 6 == text.size() || OneOf(text, next + 6, {"就", "了"}))) {
    *pull = 5;  // 只要爸高兴就好; 把高兴的事说出来
    return true;
  }
  // Not 给把椅子, 给把勺子, 给把把关, 给把门关上.
  if (EndsWithOneOf(text, at, {"给"}))
    return OneOf(text, next, {"养老", "买", "提前", "打电话", "打个电话", "做饭", "做个", "倒点", "倒杯", "过生日", "发个", "寄", "捎", "带点", "带回", "报个"});
  return OneOf(text, next, {"的事", "的话", "的钱", "的手机", "的病", "的身体", "也没", "也不", "也来", "也在", "也说", "没去成", "没有了", "没说什么", "贵姓"});
}

// 你马, 他马 are words of the dictionary as well. (So is 只要把: 把 is asked about at the end of any word.)
inline bool WhoseWord(const std::string& word) { return word.size() == 6 && OneOf(word, 0, {"我", "你", "您", "他", "她", "咱"}); }

// Every place of `text` where the other one of a pair may be meant.
inline std::vector<Slip> Find(const std::string& text) {
  std::vector<Slip> found;
  for (const auto& pair : Pairs()) {
    const std::string from = pair.from;
    const bool particle = from == "的";
    for (std::size_t at = text.find(from); at != std::string::npos; at = text.find(from, at + from.size())) {
      double pull = pair.pull;
      bool after_long = false;
      if (from == "带" && (EndsInBelt(text, at) || TakesClothes(text, at))) continue;
      if (from == "吗") {
        if (WhoseMother(text, at)) found.push_back({at, &pair, pull, false, true});
        continue;
      }
      if (from == "把" || from == "马") {
        if (Family(text, at, pair, &pull)) found.push_back({at, &pair, pull, false, false, from == "马"});
        continue;
      }
      if (from == "是" && !MatterPull(text, at, &pull)) continue;
      if (!particle || ParticlePull(text, at, pair, &pull, &after_long)) found.push_back({at, &pair, pull, after_long});
    }
  }
  return found;
}

inline std::string Written(std::string text, const Slip& slip) {
  return text.replace(slip.at, std::string(slip.pair->to).size(), slip.pair->to);
}

// How far the other one is ahead: `words`, `characters`: what the word model and the sentence model make of it, less what they
// make of the sentence as it stands (ln P).
inline double Ahead(const Slip& slip, double words, double characters) { return characters + kWords * words + slip.pull; }

// 是你吗亲生的 is one sentence, 是你妈亲生的; 找我吗什么事, 谢谢你吗真的 are two without the comma between them, and 妈 there is an insult. How well the
// one reads (`whole`, ln P of the sentence model) against 找我吗 and 什么事 each by itself tells them apart where 找我吗什么事 as a whole does not. The
// three are read alone, with nothing before or behind the cursor: what stands behind it would count once for the one and twice for the two.
// `begins`: with 你吗, 我吗 the sentence starts, and few people say just that and go on (你吗生日快到了).
inline bool IsOne(double whole, double head, double tail, bool begins) { return whole - head - tail > (begins ? 1.25 : 2.0); }

}  // namespace cyime::homophone
