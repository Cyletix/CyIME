#pragma once
// 句子里用拼音打的数字和单位（2026-12-28）：发烧三十八度无 → 发烧三十八度五，油价涨到就快死了 → 油价涨到九块四了，空调开始一度 → 空调开十一度。
// People who type a price or a temperature with its reading write it in Han characters, but in the text the models learnt from
// it is nearly always 38度5 and 9块4: they find 度无 as likely as 度五, and the word model does not even make 九块四. So after
// the pause the first sentence is looked through for places that read as a number with its unit, and where characters stand that
// hardly ever stand there it is read once more with the number (CandidatePolicy::NumeralToLead). `pull` is what the
// sentence model is off by. Only sentences whose reading stays the same; what is a number already is left alone.
// No librime types here (test/numeral_spans_test.cc).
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

inline const char* Digit(const std::string& reading) {
  static constexpr const char* kDigits[][2] = {{"yi", "一"}, {"er", "二"}, {"san", "三"}, {"si", "四"}, {"wu", "五"},
                                               {"liu", "六"}, {"qi", "七"}, {"ba", "八"}, {"jiu", "九"}};
  for (const auto& digit : kDigits)
    if (reading == digit[0]) return digit[1];
  return nullptr;
}

// The numbers up to 999 that begin at `at`.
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

inline bool AnyEnd(const std::string& text, std::initializer_list<const char*> ends) {
  for (const std::string word : ends)
    if (text.size() >= word.size() && text.compare(text.size() - word.size(), word.size(), word) == 0) return true;
  return false;
}

// What is counted by the ninety. `clear`: nothing else reads so, whatever follows.
struct Unit {
  const char* text;
  const char* readings[3];
  bool clear;
};
constexpr Unit kUnits[] = {
    {"平米", {"ping", "mi", ""}, true},   {"平方", {"ping", "fang", ""}, true}, {"厘米", {"li", "mi", ""}, true},
    {"毫升", {"hao", "sheng", ""}, true}, {"公里", {"gong", "li", ""}, true},   {"公斤", {"gong", "jin", ""}, true},
    {"分钟", {"fen", "zhong", ""}, true}, {"多斤", {"duo", "jin", ""}, true},   {"多块", {"duo", "kuai", ""}, true},
    {"多岁", {"duo", "sui", ""}, true},   {"多分", {"duo", "fen", ""}, false},  {"多天", {"duo", "tian", ""}, false},
    {"岁", {"sui", "", ""}, false},       {"斤", {"jin", "", ""}, false},       {"分", {"fen", "", ""}, false},
    {"块", {"kuai", "", ""}, false},      {"天", {"tian", "", ""}, false},      {"度", {"du", "", ""}, false},
    {"秒", {"miao", "", ""}, false}};
// What may come right after a unit: 九十分以上, 九十块钱的油. Not 就是天气, 就是分手了.
inline bool UnitEnds(const std::string& rest) {
  return rest.empty() || AnyOf(rest, {"了", "的", "吗", "吧", "左右", "以上", "以下", "以内", "钱", "放假", "没"});
}

// `characters` of a sentence and the reading of each, without tones. Each kind says which characters it may take the place of:
// a first version that left it to the sentence model (2026-12-28, not released) was right on the made-up numbers and made
// 八点起 八点七, 打车就是快 打车九十块 and 有三十八度吧 有三十八度八.
inline std::vector<Span> Find(const std::vector<std::string>& characters, const std::vector<std::string>& readings) {
  std::vector<Span> found;
  const std::size_t count = characters.size();
  if (readings.size() != count) return found;
  const auto between = [&](std::size_t at, std::size_t end) {
    std::string text;
    for (; at < end && at < count; ++at) text += characters[at];
    return text;
  };
  const auto reads = [&](std::size_t at, const char* reading) { return at < count && readings[at] == reading; };
  const auto ends = [&](std::size_t at) { return at >= count || AnyOf(between(at, count), {"了", "的", "吗", "左右", "以上", "以下"}); };
  const auto add = [&](std::size_t at, const std::string& text, double pull) {
    const std::string was = between(at, at + text.size() / 3);
    if (was != text) found.push_back({at, text, pull});
  };
  for (std::size_t at = 0; at < count; ++at) {
    const std::string before = between(0, at);
    // 考了就是八分, 体重就是斤, 高度就是厘米: 九十八分, 九十斤, 九十厘米 (2026-12-29). With a digit behind it 就是 may well be
    // meant (那就是五分): the model has to like the number better by itself. Without one hardly anything else can stand there.
    if (reads(at, "jiu") && reads(at + 1, "shi") && (between(at, at + 2) == "就是" || characters[at] == "酒")) {
      const bool points = AnyEnd(before, {"那", "这", "也", "不", "还", "都", "只", "可", "要", "说的", "要的", "答案", "其实", "原来"});
      // 数学就是三分, 体重就是八斤, 爷爷就是一岁了: somebody who says so means the larger number.
      const bool measured = AnyEnd(before, {"考了", "得了", "打了", "语文", "数学", "英语", "物理", "化学", "平均", "平均分", "总分", "最高", "最低", "体重",
                                            "一共", "总共", "打折后", "这件", "时速", "爷爷", "奶奶", "外公", "外婆", "姥姥", "姥爷", "老人", "老太太"});
      for (const std::size_t digits : {1, 0}) {
        const char* digit = digits && at + 2 < count ? Digit(readings[at + 2]) : nullptr;
        if (digits && !digit) continue;
        const std::string number = std::string("九十") + (digit ? digit : "");
        const bool meant = digits && characters[at + 2] == digit;  // 就是八, not 就是吧
        if (points || (at == 0 && meant)) continue;
        for (const auto& unit : kUnits) {
          std::size_t end = at + 2 + digits;
          bool same = true;
          for (const char* reading : unit.readings)
            if (*reading) same = same && reads(end, reading), ++end;
          if (!same || end > count || (!unit.clear && !UnitEnds(between(end, count)))) continue;
          // 打车就是快, 西瓜就是甜 are what people say of things; 杯子就是碎了 the model tells from 奶奶九十岁了.
          if (!digits && !unit.clear && AnyOf(between(at + 2, count), {"快", "甜", "紧", "近", "进", "妙", "分了"})) continue;
          add(at, number + unit.text, meant ? (measured && std::strcmp(unit.text, "分钟") ? 3 : 0) : AnyOf(between(at + 2, count), {"碎"}) ? 1 : 3);
        }
      }
    }
    for (const auto& number : Numbers(readings, at)) {
      const std::size_t size = number.size() / 3, place = at + size;
      const std::string was = between(at, place), unit = place < count ? characters[place] : std::string();
      // The digit behind a number and a unit that are there already: 三十八度无, 十九块死了.
      if (was == number && place + 1 < count && ends(place + 2)) {
        const std::string& last = characters[place + 1];
        const char* digit = Digit(readings[place + 1]);
        const bool fever = AnyEnd(before, {"发烧", "烧到", "高烧", "低烧", "体温", "体温是", "烧到了"});
        if (digit && unit == "度" && (AnyOf(last, {"无", "物", "务", "而", "死", "似"}) || (fever && AnyOf(last, {"吧", "起", "气", "就", "久", "酒", "儿"}))))
          add(at, number + unit + digit, 4);
        // 要死一块死, 咱俩一块儿: together.
        if (digit && (unit == "块" || unit == "米") && number != "一" && AnyOf(last, {"无", "物", "务", "而", "死", "似"}))
          add(at, number + unit + digit, 3);
      }
      // 无尽无量: 五斤五两.
      if (size == 1 && reads(place, "jin") && place + 1 < count && Digit(readings[place + 1]) && reads(place + 2, "liang"))
        add(at, number + "斤" + Digit(readings[place + 1]) + "两", 2);
      // 空调开始一度: 开十一度.
      if (size == 2 && AnyEnd(before, {"开"}) && unit == "度" && characters[at] == "始" && characters[at + 1] == number.substr(3))
        add(at, number + unit, 3);
      // 涨到就快死了: 九块四. Behind a price only, 我就快死了 is one.
      if (size == 1 && reads(place, "kuai") && was != number && AnyEnd(before, {"涨到", "降到", "跌到", "卖到", "买到", "涨到了", "降到了", "跌到了"})) {
        add(at, number + "块", 1);
        if (place + 1 < count && Digit(readings[place + 1]) && ends(place + 2)) add(at, number + "块" + Digit(readings[place + 1]), 3);
      }
      // 买吧瓶水, 抢了吧毛: no 吧 stands there.
      if (size == 1 && was == "吧" && !before.empty() &&
          ((unit == "瓶" && AnyOf(between(place + 1, count), {"水", "酒", "啤", "白", "红", "奶", "牛", "可", "饮", "矿", "果", "油", "药"})) ||
           (unit == "毛" && (place + 1 == count || AnyOf(characters[place + 1], {"钱", "了"})))))
        add(at, number + unit, 1);
    }
  }
  return found;
}

}  // namespace cyime::numeral
