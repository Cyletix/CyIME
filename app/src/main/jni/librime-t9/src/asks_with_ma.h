// 这不是挺干净的吗, 那你现在不也挺好的吗: a question, and what people write at its end is 吗, not 嘛.
//
// 吗 and 嘛 sound the same and lie on the same keys everywhere. The sentence models learnt from replies and chat, where many write 嘛 for
// either, so after the pause one question in sixteen that ended in 吗 came out with 嘛 (2026-12-29, subtitles: 2153 clauses in 吗, 228 in
// 嘛, r7-pro; right while the typing went on, wrong once it stopped). So the sentence model's score of a sentence in 嘛 gives this much
// back, unless something in it says that nothing is asked: 你陪陪我嘛, 大家都是朋友嘛, 你干嘛, 他怎么这样嘛. Those are left to the models as
// they were, and 吗 never gets anything taken away. (Tried before as a pair of homophone_slips.h, for every 嘛: it righted 28, spoilt 9, and
// took 陪陪我嘛, 你就去嘛 along.) Only for ordering sentences made for the same keys.
//
// The cues are written by hand and looked at with the tune half only; numbers in DEVELOPMENT.md, check: tools/ime_lab/homophone_check.py.
// Header only, no Rime types: tested in test/asks_with_ma_test.cc.
#ifndef CYIME_ASKS_WITH_MA_H_
#define CYIME_ASKS_WITH_MA_H_

#include <cstddef>
#include <cstdlib>
#include <initializer_list>
#include <string_view>

namespace cyime {

constexpr double kMaAskedLoss = 1.5;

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

// Whether `text` ends in a 嘛 that may well be a 吗.
inline bool MaMayAsk(std::string_view text) {
  constexpr std::string_view kMa = "嘛";
  constexpr std::size_t kHan = 3;  // bytes
  if (text.size() <= 2 * kHan || text.substr(text.size() - kMa.size()) != kMa) return false;
  const std::string_view said = text.substr(0, text.size() - kMa.size());
  const auto ends = [](std::string_view in, std::string_view with) {
    return in.size() >= with.size() && in.substr(in.size() - with.size()) == with;
  };
  const auto has = [](std::string_view in, std::initializer_list<std::string_view> words) {
    for (const auto word : words)
      if (in.find(word) != std::string_view::npos) return true;
    return false;
  };
  if (ends(said, "干") || ends(said, "喇")) return false;  // 你干嘛, 小喇嘛
  // 这不是挺好的吗, 你不就想要钱吗, 就不能想我点好吗: asked, whatever else is in it.
  if (has(said, {"不是", "不就", "不也", "不都", "不还", "这不", "那不", "难道", "不能", "不会", "不觉得", "至于"})) return true;
  // 他怎么这样嘛, 这算什么嘛. But 你知道他在哪吗.
  if (has(said, {"怎么", "什么", "哪", "谁", "为啥", "多少"}) &&
      !has(said, {"知道", "记得", "听说", "明白", "懂", "告诉", "能", "可以", "会", "想过"})) return false;
  // 大家都是朋友嘛, 毕竟有过感情嘛: a reason.
  if (has(said, {"毕竟", "因为", "本来", "而已", "人家", "都是", "就是", "反正", "当然", "所以", "原来", "果然", "总是", "总要", "总得", "自己说",
                 "是为了", "说明", "肯定", "一定", "应该", "其实"})) return false;
  // 你陪陪我嘛, 让我试试嘛, 你就去嘛, 快点嘛, 别这样嘛: a plea.
  if (has(said, {"陪", "让我", "给我", "别", "快", "求", "帮帮", "就去", "就让", "就来", "就给", "就说"})) return false;
  for (const std::string_view asked : {"来", "去", "说", "一点", "一个", "一下", "两句"})
    if (ends(said, asked)) return false;
  // 再看看嘛. Not 他是你爸爸吗.
  const std::string_view last = said.substr(said.size() - kHan);
  if (said.size() >= 2 * kHan && said.substr(said.size() - 2 * kHan, kHan) == last &&
      !has(last, {"爸", "妈", "哥", "姐", "弟", "妹", "爷", "奶", "宝"})) return false;
  return true;
}

}  // namespace cyime

#endif  // CYIME_ASKS_WITH_MA_H_
