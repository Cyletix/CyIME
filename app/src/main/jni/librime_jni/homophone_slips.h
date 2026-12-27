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

// The figures are from right sentences only, edited text (WMT news and translations, laws) and film subtitles, the tune half
// of the sets of tools/ime_lab/public_eval (homophones.py there). Fifty more pairs (在再, 做作, 那哪, 坐座, 吗嘛, 是事, 有又
// ...) were tried: the models are not off there, and asked about the first sentence once more they righted 1 and spoilt 8 of
// 2160. That is why they are not here.
inline const std::vector<Pair>& Pairs() {
  static const std::vector<Pair> pairs = {
      {"的", "得", "de", 0.75}, {"的", "地", "de", 1.5},     {"得", "地", "de", 0},      {"地", "得", "de", 0},
      {"得", "的", "de", 0},    {"登陆", "登录", "lu", 1.7}, {"带", "戴", "dai", 1.3}, {"帐", "账", "zhang", 1.0},
  };
  return pairs;
}

struct Slip {
  std::size_t at;  // byte
  const Pair* pair;
  double pull;
};

inline bool OneOf(const std::string& text, std::size_t at, std::initializer_list<const char*> words) {
  for (const std::string word : words)
    if (text.compare(at, word.size(), word) == 0) return true;
  return false;
}
inline bool EndsWithOneOf(const std::string& text, std::size_t end, std::initializer_list<const char*> words) {
  for (const std::string word : words)
    if (end >= word.size() && text.compare(end - word.size(), word.size(), word) == 0) return true;
  return false;
}

// The pull of `pair` for the particle at `at`; false: not to be asked about there.
inline bool ParticlePull(const std::string& text, std::size_t at, const Pair& pair, double* pull) {
  const std::string to = pair.to;
  const std::size_t next = at + 3;
  // 的 ends a sentence as it is, and what stands before the first character is not here to be seen.
  if (at == 0 || next >= text.size()) return false;
  // 写得太潦草, 过得怎么样, 累得走不动: a noun hardly ever begins so. (他说的很多话, 我说的真是这个: there it does.)
  const bool how = OneOf(text, next, {"很", "太", "真", "挺", "更", "怎么", "这么", "那么", "有点", "比较", "越", "非常", "特别", "像",
                                      "受不", "不得了", "不行", "要命", "要死", "走不动", "睡不着", "说不出", "停不下", "喘不过",
                                      "睁不开", "合不拢", "团团转"}) &&
                   !OneOf(text, next, {"很多", "很有", "真是", "真的"});
  // 你说的都对, 他讲的有道理: what is said is as good a subject as how. The models decide alone, and may take a 得 back, which
  // they hardly ever put for 的 elsewhere.
  const bool said = EndsWithOneOf(text, at, {"说", "讲"}) && !how;
  if (to == "的") return said;
  // Neither is followed by one of these: 得的是, 成心的吧, 喜欢的人.
  if (OneOf(text, next, {"是", "就是", "不是", "吧", "了", "呢", "吗", "啊", "呀", "嘛", "人", "时"})) return false;
  if (said) *pull = 0;
  if (std::string(pair.from) != "的") return true;
  if (to == "得") {
    // 好得很: a sentence does not end in 的很.
    if (text.compare(next, std::string::npos, "很") == 0) *pull = 4;
    // Else 0.75: with more, 打的电话 and 穿的衣服 are lost.
    else if (how) *pull = 2.5;
  } else if (EndsWithOneOf(text, at, {"不停", "悄悄", "偷偷", "默默", "渐渐", "慢慢", "轻轻", "静静", "狠狠", "牢牢", "紧紧", "匆匆",
                                      "拼命", "一个劲", "迫不及待", "不由自主", "情不自禁", "毫不犹豫", "小心翼翼"})) {
    *pull = 3.5;  // words that say how something is done and nothing else
  } else if (OneOf(text, next, {"生活", "工作", "说明", "变化", "影响", "安排", "选择", "要求", "活动", "服务", "建议", "学习", "发展", "努力"})) {
    *pull = 0;  // 快乐的生活, 简单的说明: a noun here more often than a verb
  }
  return true;
}

// Every place of `text` where the other one of a pair may be meant.
inline std::vector<Slip> Find(const std::string& text) {
  std::vector<Slip> found;
  for (const auto& pair : Pairs()) {
    const std::string from = pair.from;
    const bool particle = from == "的" || from == "得" || from == "地";
    for (std::size_t at = text.find(from); at != std::string::npos; at = text.find(from, at + from.size())) {
      double pull = pair.pull;
      if (!particle || ParticlePull(text, at, pair, &pull)) found.push_back({at, &pair, pull});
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

}  // namespace cyime::homophone
