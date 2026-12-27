#pragma once
// 句子里用拼音打的数字和单位（2026-12-28）：发烧三十八度无 → 发烧三十八度五，油价涨到就快死了 → 油价涨到九块四了，空调开始一度 → 空调开十一度。
// People who type a price, a temperature or a room with its reading write it in Han characters, but in the text the models
// learnt from it is nearly always 38度5 and 9块4: they find 度无 as likely as 度五, and the word model does not even make
// 九块四. So after the pause the first sentence is looked through for syllables that read as a number with its unit, and
// where other characters stand there it is read once more with the number (CandidatePolicy::NumeralToLead). `pull` is what
// the sentence model is off by. Only sentences whose reading stays the same; what is a number already is left alone.
// No librime types here (test/numeral_spans_test.cc).
#include <algorithm>
#include <cstddef>
#include <cstring>
#include <initializer_list>
#include <string>
#include <vector>

namespace cyime::numeral {

struct Span {
  std::size_t at;    // characters from the beginning
  std::string text;  // what stands there as a number
  double pull;       // in units of the sentence model's ln P
};

struct Unit {
  const char* reading;
  const char* text;
  // How much a number of two characters or more in front of it is helped, and the digit behind it (三十八度五; -1: none goes there).
  double pull, tail;
};

// Chosen on 252 made-up sentences (prices, temperatures, times, heights, rooms) and all 189,822 clauses of the public sets of
// tools/ime_lab/public_eval, where it changes 27 on 26 keys, most of them names (拒马河十五渡, 刘鎏金). Counted things (个 人 天 年 次 月)
// the models know well with a number: held back a little. Not here: 折 (就这 = 九折) and 室 (就是 = 九室).
inline const std::vector<Unit>& Units() {
  static const std::vector<Unit> units = {
      {"du", "度", 3, 4},     {"kuai", "块", 3, 3},  {"mao", "毛", 3, 2},   {"mi", "米", 3, 3},    {"jin", "斤", 2, 2},   {"dian", "点", 2, 1.5},
      {"hao", "号", 2, -1},   {"lou", "楼", 2, -1},  {"zhang", "张", 2, -1}, {"ping", "瓶", 3, -1}, {"ban", "班", 2, -1},  {"lu", "路", 3, -1},
      {"dong", "栋", 3, -1},  {"ceng", "层", 2, -1}, {"wei", "位", 2, -1},  {"sui", "岁", 1, -1},  {"ma", "码", 1, -1},   {"ge", "个", -1, -1},
      {"ren", "人", -1, -1},  {"tian", "天", -1, -1}, {"nian", "年", -1, -1}, {"ci", "次", -1, -1}, {"yue", "月", -1, -1},
  };
  return units;
}

inline const char* Digit(const std::string& reading) {
  static constexpr const char* kDigits[][2] = {{"yi", "一"}, {"er", "二"}, {"san", "三"}, {"si", "四"}, {"wu", "五"},
                                               {"liu", "六"}, {"qi", "七"}, {"ba", "八"}, {"jiu", "九"}};
  for (const auto& digit : kDigits)
    if (reading == digit[0]) return digit[1];
  return nullptr;
}

inline bool IsNumeral(const std::string& character) {
  static const std::string all = "一二三四五六七八九十百两";
  const auto at = character.size() == 3 ? all.find(character) : std::string::npos;
  return at != std::string::npos && at % 3 == 0;
}

// The numbers up to 999 that begin at `at`: how many characters, and the text.
inline std::vector<std::string> Numbers(const std::vector<std::string>& readings, std::size_t at) {
  std::vector<std::string> out;
  const auto is = [&](std::size_t i, const char* reading) { return i < readings.size() && readings[i] == reading; };
  const auto digit = [&](std::size_t i) { return i < readings.size() ? Digit(readings[i]) : nullptr; };
  const std::string first = digit(at) ? digit(at) : "";
  if (!first.empty()) out.push_back(first);
  if (is(at, "liang")) out.push_back("两");
  // [二]十[八]
  const auto tens = [&](const std::string& before, std::size_t ten) {
    out.push_back(before + "十");
    if (const char* one = digit(ten + 1)) out.push_back(before + "十" + one);
  };
  if (is(at, "shi")) tens("", at);
  if (!first.empty() && first != "一" && is(at + 1, "shi")) tens(first, at + 1);
  if ((!first.empty() || is(at, "liang")) && is(at + 1, "bai")) {
    const std::string hundreds = (first.empty() ? std::string("两") : first) + "百";
    out.push_back(hundreds);
    if (const char* next = digit(at + 2)) {
      out.push_back(hundreds + next);
      if (is(at + 3, "shi")) tens(hundreds + next, at + 3);
    }
  }
  return out;
}

inline bool AnyOf(const std::string& text, std::initializer_list<const char*> beginnings) {
  for (const char* word : beginnings)
    if (text.compare(0, std::strlen(word), word) == 0) return true;
  return false;
}

// `characters` of a sentence and the reading of each, without tones.
inline std::vector<Span> Find(const std::vector<std::string>& characters, const std::vector<std::string>& readings) {
  std::vector<Span> found;
  const std::size_t count = characters.size();
  if (readings.size() != count) return found;
  const auto from = [&](std::size_t at) {
    std::string text;
    for (; at < count; ++at) text += characters[at];
    return text;
  };
  const auto add = [&](std::size_t at, const std::string& text, double pull) {
    bool other = false, is_to_ten = false;
    for (std::size_t i = 0; i * 3 < text.size(); ++i) {
      const std::string to = text.substr(i * 3, 3);
      const std::string& was = characters[at + i];
      if (was == to) continue;
      if (IsNumeral(was)) return;  // a number the sentence has already is not made another one
      is_to_ten = !other && was == "是" && to == "十";
      other = true;
    }
    // 是|一块六, 是|四个人: as good as 十一块六. The model alone.
    if (other) found.push_back({at, text, is_to_ten ? std::min(pull, 0.0) : pull});
  };
  for (std::size_t at = 0; at < count; ++at) {
    for (const auto& number : Numbers(readings, at)) {
      const std::size_t size = number.size() / 3, place = at + size;
      if (place >= count) continue;
      for (const auto& unit : Units()) {
        if (readings[place] != unit.reading) continue;
        const std::string measured = number + unit.text, rest = from(place + 1), what = unit.text;
        const bool ends = rest.empty() || AnyOf(rest, {"了", "的", "吗", "左右", "以上", "以下", "多", "一斤"});
        if (size > 1) add(at, measured, unit.pull);
        // One digit alone sounds like too much else (把瓶子, 骑楼, 无号码, 是一路): only where nothing else goes.
        else if ((what == "位" && ends) || (what == "毛" && (rest.empty() || AnyOf(rest, {"钱", "了", "吧"}))) ||
                 (what == "瓶" && AnyOf(rest, {"水", "酒", "啤", "白", "红", "奶", "牛", "可", "饮", "矿", "果", "油", "药"})))
          add(at, measured, what == "毛" ? 1 : 0);
        // The digit behind the unit: 三十八度五, 九块四了, 两斤六两.
        const char* tail = unit.tail >= 0 && place + 1 < count ? Digit(readings[place + 1]) : nullptr;
        if (!tail) {
          if (what == "点" && place + 1 < count && readings[place + 1] == "ban") add(at, measured + "半", 0);
          continue;
        }
        if (what == "斤" && place + 2 < count && readings[place + 2] == "liang") add(at, measured + tail + "两", 2);
        const std::string behind = from(place + 2);
        if (!behind.empty() && !AnyOf(behind, {"了", "的", "吗", "左右", "以上", "以下", "多", "一斤"})) continue;
        // 开二十六度吧, 给你三块吧; a fever is no proposal: 三十八度八.
        if (characters[place + 1] == "吧" &&
            !(what == "度" && (number == "三十五" || number == "三十六" || number == "三十七" || number == "三十八" || number == "三十九" ||
                              number == "四十" || number == "四十一" || number == "四十二"))) continue;
        // 一块儿, 切成两块儿
        if (what == "块" && (number == "一" || (characters[place + 1] == "儿" && size < 2))) continue;
        add(at, measured + tail, unit.tail);
      }
    }
  }
  return found;
}

}  // namespace cyime::numeral
