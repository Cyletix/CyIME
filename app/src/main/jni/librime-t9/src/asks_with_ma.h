// 这不是挺干净的吗, 你不就是想要钱吗, 就不能想我点好吗: asked by saying no, and what people write at the end of that is 吗, not 嘛.
//
// 吗 and 嘛 sound the same and lie on the same keys everywhere. The sentence models learnt from replies and chat, where many write 嘛 for
// either, so after the pause one clause in sixteen that ended in 吗 came out with 嘛 (2026-12-29, subtitles, r7-pro), right while the typing
// went on and wrong once it stopped. Most of them ask by saying no. So where such a sentence ends in 嘛, the sentence model's score of it gives
// this much back.
//
// Only those. Plain questions (你到家了吗, 这件衣服好看吗) the models have right already, and a first version that asked about every 嘛 took
// 有点意思嘛, 我想你了嘛, 等等我嘛, 你很厉害嘛 along and won nothing among 40 such questions. 好不好嘛, 是不是嘛 ask too, but never with 吗.
// (As a pair of homophone_slips.h, for every 嘛, it was tried on 2026-12-28 and given up for the same reason.)
// Only for ordering sentences made for the same keys. Numbers in DEVELOPMENT.md, check: tools/ime_lab/homophone_check.py.
//
// Header only, no Rime types: tested in test/asks_with_ma_test.cc.
#ifndef CYIME_ASKS_WITH_MA_H_
#define CYIME_ASKS_WITH_MA_H_

#include <cstddef>
#include <cstdlib>
#include <string_view>

namespace cyime {

constexpr double kMaAskedLoss = 2.0;

inline double MaAskedLoss() {
#if defined(CYIME_T9_WORK_COUNTERS)
  // Host comparisons only: CYIME_MA_ASKED=0 is the engine without this.
  static const double loss = [] {
    const char* v = std::getenv("CYIME_MA_ASKED");
    return v && *v ? std::atof(v) : kMaAskedLoss;
  }();
  return loss;
#else
  return kMaAskedLoss;
#endif
}

// Whether `text` ends in a 嘛 but asks by saying no.
inline bool AsksWithTheOtherMa(std::string_view text) {
  constexpr std::string_view kMa = "嘛";
  constexpr std::size_t kHan = 3;  // bytes
  if (text.size() <= kMa.size() || text.substr(text.size() - kMa.size()) != kMa) return false;
  const std::string_view said = text.substr(0, text.size() - kMa.size());
  const auto ends = [](std::string_view in, std::string_view with) {
    return in.size() >= with.size() && in.substr(in.size() - with.size()) == with;
  };
  if (ends(said, "干") || ends(said, "喇")) return false;  // 你不是在干嘛, 他不是喇嘛
  // 是不是嘛, 好不好嘛, 有没有嘛.
  for (const std::string_view no : {"不", "没"})
    for (std::size_t at = said.find(no); at != std::string_view::npos; at = said.find(no, at + kHan))
      if (at >= kHan && at + 2 * kHan <= said.size() && said.substr(at - kHan, kHan) == said.substr(at + kHan, kHan)) return false;
  // 我又不是故意的嘛, 这不快过年了嘛, 这不是没办法嘛, 那不就得了嘛: said, not asked (2026-12-29: of 26 such 17 came out right on 26 keys,
  // 10 with the loss; of 12 like 你不是很忙吗 all were right without).
  for (const std::string_view told : {"又不是", "也不是不", "这不快", "这不刚", "没办法", "就得了"})
    if (said.find(told) != std::string_view::npos) return false;
  for (const std::string_view asked : {"不是", "不就", "不也", "不都", "不还", "不正", "不挺", "这不", "那不", "难道", "不觉得"})
    if (said.find(asked) != std::string_view::npos) return true;
  // 至于吗. Not 不至于嘛.
  for (std::size_t at = said.find("至于"); at != std::string_view::npos; at = said.find("至于", at + kHan))
    if (!ends(said.substr(0, at), "不")) return true;
  // 你就不能早点说吗, 你不会问他吗. Not 我不会嘛, 人家不能喝嘛: somebody says no.
  for (const std::string_view no : {"不能", "不会"})
    for (std::size_t at = said.find(no); at != std::string_view::npos; at = said.find(no, at + kHan)) {
      const std::string_view who = said.substr(0, at);
      bool refuses = who.empty();
      // 不会可以学嘛, 不会就问嘛, 不能吃就别吃嘛.
      for (const std::string_view then : {"可以", "就", "别"})
        refuses = refuses || said.substr(at + no.size()).find(then) != std::string_view::npos;
      for (const std::string_view one : {"我", "们", "家", "他", "她", "也", "又", "真", "都", "实在"}) refuses = refuses || ends(who, one);
      if (!refuses) return true;
    }
  return false;
}

}  // namespace cyime

#endif  // CYIME_ASKS_WITH_MA_H_
