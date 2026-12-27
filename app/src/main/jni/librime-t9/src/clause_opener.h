// A clause that opens with a call or an answer and goes on without the comma: 妈你吃了吗, 行了快睡, 喂你好, 行行行可以了.
//
// People leave the comma out when they chat. The sentence model learnt from text cut at the marks, so it has hardly seen
// 你 come right after 妈 and found 吗你吃了吗 likelier; read apart, 妈 and 你吃了吗 are both what people say. So a sentence at
// the beginning of a clause whose first word is one of these is also read as two:
//   P = P(read on) + e^OpenerGain * P(opener) * P(the rest at the beginning of a sentence).
// It only orders sentences the engine made for the same keys.
//
// Which words: written by hand, forms of address, answers and interjections that stand alone before a pause, and only
// those that do not sound (or, on nine and 14 keys, fall) like the beginning of an ordinary sentence. A first, longer list
// lost more than it won: 那个 (哪个更便宜), 得 切 成 (的附近, 且人均消费, 称), 谢谢 (这些), 没事 (美食), 不行 (步行), 好嘞 (好累),
// 宝宝 (抱抱), 好 哥 去 走 哎 唉, and 不是, which is on the keys of 你是 on 14 keys. Laughing and crying (哈哈哈, 嘿嘿, 嘻嘻, 呜呜, 哦哦)
// went out too: the model knows them well, of 43 sentences that open with one all but 哈哈哈五分钟就到 came out the same without,
// and with them 还差五分钟到站 was 哈哈哈五分钟到现 on nine keys, 无误的话就签字 was 呜呜的话就签字 on 26. A new one has to be measured the same way, on sentences that begin with its keys and are
// not it: DEVELOPMENT.md「一句话开头叫人、应一声」.
//
// Header only, no Rime types: tested in test/clause_opener_test.cc.
#ifndef CYIME_CLAUSE_OPENER_H_
#define CYIME_CLAUSE_OPENER_H_

#include <algorithm>
#include <cmath>
#include <cstddef>
#include <cstdlib>
#include <iterator>
#include <string>
#include <string_view>
#include <vector>

#include "sentence_context.h"

namespace cyime {

constexpr double kOpenerGain = 1.0;
// An answer said three times (行行行), or 嗯 twice, is hardly ever anything else, and the model has seen it
// less than other things on the same keys (嘤嘤嘤, 恩恩): this much on top. Not 姐姐 or 谢谢, which are words of their own.
constexpr double kRepeatedGain = 3.0;

inline double OpenerGain() {
#if defined(CYIME_T9_WORK_COUNTERS)
  // Host comparisons only: CYIME_OPENER=off is the engine without this, a number another gain.
  static const double gain = [] {
    const char* v = std::getenv("CYIME_OPENER");
    return !v ? kOpenerGain : std::string(v) == "off" ? -HUGE_VAL : std::atof(v);
  }();
  return gain;
#else
  return kOpenerGain;
#endif
}

inline double OpenerGain(std::string_view opener) {
  constexpr size_t kHan = 3;
  const std::string_view first = opener.substr(0, kHan);
  bool repeated = opener.size() > 2 * kHan || (opener.size() == 2 * kHan && first == "嗯");
  for (size_t at = kHan; repeated && at < opener.size(); at += kHan) repeated = opener.substr(at, kHan) == first;
  return OpenerGain() + (repeated ? kRepeatedGain : 0.0);
}

inline bool IsClauseOpener(std::string_view word) {
  static constexpr std::string_view kOpeners[] = {
      "妈", "爸", "喂", "哦", "噢", "嗯",
      "爸爸", "妈妈", "爷爷", "奶奶", "姐姐", "叔叔", "阿姨", "外婆", "外公", "大哥", "大姐", "老公", "老婆", "老师", "老板",
      "师傅", "宝贝", "亲爱的", "儿子", "闺女", "兄弟", "同学", "医生",
      "哎呀", "哎哟", "哇塞", "天哪", "天啊",
      "嗯嗯", "嗯嗯嗯", "哦哦哦",
      "好的", "好吧", "好啊", "好呀", "行了", "行吧", "对了", "对啊", "对呀", "是的", "是啊", "是呀", "是吗", "真的吗",
      "不用", "当然", "算了", "没错", "对不起", "抱歉", "你好", "你看", "等等", "等下", "知道了", "收到", "来吧",
      "好了", "完了", "不好意思", "没关系", "没问题", "辛苦了", "晚安", "早安", "拜拜", "那行", "早上好",
      "行行行", "好好好", "对对对", "来来来", "别别别", "不不不", "走走走", "是是是", "没没没", "去去去", "停停停", "哎哎哎", "喂喂喂",
      "可以可以",
  };
  return std::find(std::begin(kOpeners), std::end(kOpeners), word) != std::end(kOpeners);
}

// How many bytes of `text` its openers take, the shorter first (嗯, 嗯嗯); at least two Han characters follow each.
inline std::vector<size_t> ClauseOpeners(const std::string& text) {
  std::vector<size_t> out;
  constexpr size_t kLongest = 4, kRest = 2, kHan = 3;  // the openers are Han characters of three bytes, four at most
  for (size_t n = 1; n <= kLongest && (n + kRest) * kHan <= text.size(); ++n)
    if (IsClauseOpener(std::string_view(text).substr(0, n * kHan))) out.push_back(n * kHan);
  return out;
}

// Whether a clause begins right after `raw`: nothing there, or a mark, a space, a line break or an emoji. Not a letter or a digit
// (iPhone | 好用吗), nor bytes that are no character, nor text that is not known (no mark at its beginning).
inline bool ClauseBegins(const std::string& raw) {
  size_t at = raw.size();
  const size_t from = KnownMark(raw);
  if (!from) return false;
  if (at <= from) return true;
  uint32_t code = 0;
  if (!CharacterBefore(raw, from, &at, &code)) return false;
  const bool letter = (code >= '0' && code <= '9') || ((code | 0x20) >= 'a' && (code | 0x20) <= 'z') || code == 0x1c;
  return !IsHanCode(code) && !letter;
}

// ln of the two readings together.
inline double ReadBothWays(double on, double apart) {
  if (!std::isfinite(apart)) return on;
  if (!std::isfinite(on)) return on;
  const double more = std::max(on, apart), less = std::min(on, apart);
  return more + std::log1p(std::exp(less - more));
}

}  // namespace cyime

#endif  // CYIME_CLAUSE_OPENER_H_
