// A clause that opens with a call or an answer and goes on without the comma: 妈你吃了吗, 行了快睡, 喂你好, 行行行可以了.
//
// People leave the comma out when they chat. The sentence model learnt from text cut at the marks, so it has hardly seen
// 你 come right after 妈 and finds 吗你吃了吗 or 那你吃了吗 likelier; read apart, 妈 and 你吃了吗 are both what people say. So
// a sentence at the beginning of a clause whose first word is one of these is also read as two: P = P(read on) +
// e^kOpenerGain * P(opener) * P(the rest at the beginning of a sentence). The score only rises where the rest starts anew
// (对方不肯 and 对上次的事 hardly move), and it only orders sentences the engine made for the same keys.
//
// Which words: the ones that stand alone before a pause, family and forms of address, answers, interjections, and the
// ones said two or three times. Written by hand. Left out, since they cost more than they brought (12 thousand television
// dialogues, `tune` half, sentences with the first pause taken out): 不, 没, 那, 来, 对, 早, 啊啊, 哟, 爷. See DEVELOPMENT.md.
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

constexpr double kOpenerGain = 1.5;
// An answer said three times or more (行行行), or a sound twice (嗯嗯), is hardly ever anything else, and the model has seen it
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
  static constexpr std::string_view kSounds = "嗯哦哈嘿呵嘻呜";
  const std::string_view first = opener.substr(0, kHan);
  const size_t sound = kSounds.find(first);
  bool repeated = opener.size() > 2 * kHan ||
                  (opener.size() == 2 * kHan && sound != std::string_view::npos && sound % kHan == 0);
  for (size_t at = kHan; repeated && at < opener.size(); at += kHan) repeated = opener.substr(at, kHan) == first;
  return OpenerGain() + (repeated ? kRepeatedGain : 0.0);
}

inline bool IsClauseOpener(std::string_view word) {
  static constexpr std::string_view kOpeners[] = {
      "妈", "爸", "哥", "姐", "弟", "妹", "叔", "姨", "婶", "舅", "姑", "嫂", "娘", "爹",
      "爸爸", "妈妈", "爷爷", "奶奶", "哥哥", "姐姐", "弟弟", "妹妹", "叔叔", "阿姨", "姑姑", "舅舅", "舅妈", "姑妈", "伯伯", "外婆", "外公", "姥姥",
      "姥爷", "大哥", "大姐", "老公", "老婆", "老师", "老板", "师傅", "宝贝", "宝宝", "亲爱的", "儿子", "闺女", "兄弟", "姐妹", "同学", "医生", "亲",
      "嗯", "哦", "噢", "啊", "哎", "唉", "诶", "喂", "哇", "呀", "咦", "呃", "额", "嗨", "嘿", "哼", "哈", "切", "靠", "嘘", "哎呀", "哎哟",
      "哇塞", "天哪", "天啊", "我去", "哈喽",
      "嗯嗯", "哦哦", "哈哈", "哈哈哈", "哈哈哈哈", "嘿嘿", "呵呵", "嘻嘻", "呜呜", "嗯嗯嗯", "哦哦哦",
      "好", "行", "是", "走", "别", "去", "成", "得",
      "好的", "好吧", "好啊", "好呀", "好嘞", "行了", "行吧", "行啊", "对了", "对啊", "对呀", "是的", "是啊", "是呀", "是吗", "真的", "真的吗", "没事",
      "没有", "不是", "不用", "不行", "不对", "可以", "当然", "算了", "没错", "谢谢", "对不起", "抱歉", "你好", "等等", "等下", "知道了", "收到", "在吗",
      "在的", "那个", "你看", "你说", "得了", "走吧", "来吧", "好了", "完了", "不好意思", "没关系", "没问题", "辛苦了", "晚安", "早安", "拜拜", "那行", "那好",
      "早上好",
      "行行行", "好好好", "对对对", "来来来", "别别别", "不不不", "走走走", "是是是", "没没没", "等等等", "去去去", "停停停", "哎哎哎", "喂喂喂", "可以可以",
  };
  return std::find(std::begin(kOpeners), std::end(kOpeners), word) != std::end(kOpeners);
}

// How many bytes of `text` its openers take, the shorter first (行, 行了); at least two Han characters follow each. 是 before
// a numeral is none: 十二月二十八号 came out 是二月二十八号.
inline std::vector<size_t> ClauseOpeners(const std::string& text) {
  std::vector<size_t> out;
  constexpr size_t kLongest = 4, kRest = 2, kHan = 3;  // the openers are Han characters of three bytes, four at most
  static constexpr std::string_view kNumerals = "一二两三四五六七八九十百千万零半";
  for (size_t n = 1; n <= kLongest && (n + kRest) * kHan <= text.size(); ++n) {
    const std::string_view word = std::string_view(text).substr(0, n * kHan);
    if (!IsClauseOpener(word)) continue;
    if (word == "是") {
      const size_t at = kNumerals.find(std::string_view(text).substr(kHan, kHan));
      if (at != std::string_view::npos && at % kHan == 0) continue;
    }
    out.push_back(n * kHan);
  }
  return out;
}

// Whether a clause begins right after `raw`: nothing there, or a mark, a space, a line break or an emoji. Not a letter or a digit
// (iPhone | 好用吗), nor bytes that are no character.
inline bool ClauseBegins(const std::string& raw) {
  size_t at = raw.size();
  const size_t from = KnownMark(raw);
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
