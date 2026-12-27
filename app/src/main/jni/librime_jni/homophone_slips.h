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
inline const std::vector<Pair>& Pairs() {
  static const std::vector<Pair> pairs = {
      {"的", "得", "de", 0.75},
      {"的", "地", "de", 1.25},
      {"登陆", "登录", "lu", 1.15},  // 台风今晚登陆 stays
      {"带", "戴", "dai", 0},        // 没带眼镜 is as good as 没戴眼镜: no help, only asked
      {"帐", "账", "zhang", 1.0},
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

// The pull of `pair` for the 的 at `at`; false: not to be asked about there.
inline bool ParticlePull(const std::string& text, std::size_t at, const Pair& pair, double* pull) {
  const std::size_t next = at + 3;
  // 的 ends a sentence as it is, and what stands before the first character is not here to be seen.
  if (at == 0 || next >= text.size()) return false;
  // 您选择的的酒店, 这家餐馆的的地址: one of the two is one too many, neither is a 得 or a 地.
  if (OneOf(text, next, {"的"}) || EndsWithOneOf(text, at, {"的"})) return false;
  // Neither 得 nor 地 is followed by one of these: 买的是, 成心的吧, 喜欢的人.
  if (OneOf(text, next, {"是", "就是", "不是", "吧", "了", "呢", "吗", "啊", "呀", "嘛", "人", "时"})) return false;
  if (std::string(pair.to) == "地") {
    // 快乐的生活, 简单的说明: a noun here more often than a verb.
    if (OneOf(text, next, {"生活", "工作", "说明", "变化", "影响", "安排", "选择", "要求", "活动", "服务", "建议", "学习", "发展", "努力"}))
      *pull = 0;
    return true;
  }
  // 好得很: a sentence does not end in 的很.
  if (text.compare(next, std::string::npos, "很") == 0) {
    *pull = 4;
    return true;
  }
  // 写得太潦草, 过得怎么样, 累得走不动: a noun hardly ever begins so. (他说的很多话, 我说的真是这个: there it does.) With more than
  // 1.5 我买的很便宜 and 他送的真贵 are lost, without it 0.75, or 打的电话 and 穿的衣服 are.
  const bool how = OneOf(text, next, {"很", "太", "真", "挺", "更", "怎么", "这么", "那么", "有点", "比较", "越", "非常", "特别", "像",
                                      "受不", "不得了", "不行", "要命", "要死", "走不动", "睡不着", "说不出", "停不下", "喘不过",
                                      "睁不开", "合不拢", "团团转"}) &&
                   !OneOf(text, next, {"很多", "很有", "真是", "真的"});
  // 有你说的那么严重吗, 没有想的那么难: as much as what is said or thought.
  const std::string before = text.substr(0, at);
  const bool compared = OneOf(text, next, {"这么", "那么"}) &&
                        (before.find("有") != std::string::npos || before.find("没") != std::string::npos);
  // 你说的都对, 他讲的有道理: what is said is as good a subject as how. 你选的挺好看, 他送的特别好, 我带的不够: with these it is the
  // thing itself that is good or too little, not how it was done.
  if (compared || (!how && EndsWithOneOf(text, at, {"说", "讲"})) ||
      EndsWithOneOf(text, at, {"选", "挑", "送", "带", "买", "发", "给", "订", "定", "点", "借", "拿", "寄", "租"})) *pull = 0;
  else if (how) *pull = 1.5;
  return true;
}

// Every place of `text` where the other one of a pair may be meant.
inline std::vector<Slip> Find(const std::string& text) {
  std::vector<Slip> found;
  for (const auto& pair : Pairs()) {
    const std::string from = pair.from;
    const bool particle = from == "的";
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
