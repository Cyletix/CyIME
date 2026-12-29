// 还差两个人, 还差一百三: what is still missing.
//
// On nine keys 还差 is 哈哈哈 (424242), and both models learnt from chat, where a laugh goes before anything at all: 哈哈哈两个人, 哈哈哈
// 五十块钱 came first (2026-12-29). People who laugh go on with what they laugh about, hardly ever with an amount. So the sentence
// model's score of a sentence that begins with 还差 and then how much gets this on top; 哈哈哈一起去啊, 哈哈哈一言为定 stay by themselves.
// 还差你一个, 还差什么 are left out: 哈哈哈你…, 哈哈哈什么鬼 are said all the time. Only for ordering sentences made for the same keys.
// Desktop engine, nine keys, 20 sentences written after this was settled: 2 -> 10 right, 18 that do laugh: none changed.
//
// Header only, no Rime types: tested in test/still_short_test.cc.
#ifndef CYIME_STILL_SHORT_H_
#define CYIME_STILL_SHORT_H_

#include <cstdlib>
#include <string_view>

namespace cyime {

constexpr double kStillShortGain = 2.5;

inline double StillShortGain() {
#if defined(CYIME_T9_WORK_COUNTERS)
  // Host comparisons only: CYIME_STILL_SHORT=0 is the engine without this.
  static const double gain = [] {
    const char* v = std::getenv("CYIME_STILL_SHORT");
    return v && *v ? std::atof(v) : kStillShortGain;
  }();
  return gain;
#else
  return kStillShortGain;
#endif
}

// Whether `text` begins with 还差 and an amount.
inline bool SaysStillShort(std::string_view text) {
  constexpr std::string_view kShort = "还差";
  if (text.substr(0, kShort.size()) != kShort) return false;
  const std::string_view behind = text.substr(kShort.size());
  bool amount = false;
  for (const std::string_view word : {"一", "二", "两", "三", "四", "五", "六", "七", "八", "九", "十", "几", "半", "好多", "好几", "多少", "最后"})
    amount = amount || behind.substr(0, word.size()) == word;
  if (!amount) return false;
  // 哈哈哈两个人都睡着了, 哈哈哈一只狗在追他: what is missing is said in a few characters, a laugh goes on with a story. Longer ones say
  // what for: 还差十分钟就下班了, 还差几块钱凑满减, 还差一个快递没拿到.
  if (behind.find("都") != std::string_view::npos || behind.substr(0, 12) == "几个意思") return false;
  std::size_t digits = 0;
  for (bool more = true; more;) {
    more = false;
    for (const std::string_view digit : {"一", "二", "两", "三", "四", "五", "六", "七", "八", "九", "十", "百", "千", "万", "几", "半", "多", "好"})
      if (behind.substr(digits, digit.size()) == digit) digits += digit.size(), more = true;
  }
  if (behind.size() - digits <= 4 * 3) return true;
  for (const std::string_view goal : {"就", "才", "没", "凑", "够", "满", "可以"})
    if (behind.find(goal, digits) != std::string_view::npos) return true;
  return false;
}

}  // namespace cyime

#endif  // CYIME_STILL_SHORT_H_
