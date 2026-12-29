#ifndef CYIME_LAST_KEY_H_
#define CYIME_LAST_KEY_H_

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <functional>
#include <limits>
#include <map>
#include <set>
#include <unordered_map>
#include <utility>

#include <rime/dict/dictionary.h>
#include <rime/dict/prism.h>
#include <rime/dict/table.h>
#include <rime/gear/translator_commons.h>

#include <t9_sentence_scorer.h>

namespace rime {

// A pause in the middle of a character (2026-12-27): of the last one only the first key is typed, 评分是 with the A of shi.
// The character shown there is one guess of many: 啊 for that A, where 是, 上, 少, 十 and all the others that begin so may be
// meant. The sentence model asked how likely that one guess is, against sentences that read the same keys to the end
// (平的吧), and those took the first place: characters typed right a moment ago changed. So where the last word of a
// sentence is one character on that key alone, what counts is how likely any of the characters is that begin so. Inside
// a word (评分 with the D of fen) the word says which one it is: left alone, that lost more than it won.
//
// Those characters: of the syllables that the keys begin or are, each with the ln of how much of its use that reading is.
// Empty where the keys are nothing but whole syllables, or where they are two that may be one (94 on nine keys: xi, or zh).

// Each syllable the keys spell, and whether in full; what they only begin is an abbreviation of it. 双拼 has no such spelling:
// one key is never a syllable there, and all that begin with it are meant. `take` returns whether to go on.
template <class Take>
void T9SyllablesOf(Prism* prism, const string& keys, Take take) {
  int spelling = -1;
  if (prism->GetValue(keys, &spelling)) {
    for (auto one = prism->QuerySpelling(spelling); !one.exhausted(); one.Next()) {
      const auto how = one.properties();
      if (how.is_correction || how.type > kAbbreviation) continue;
      if (!take(one.syllable_id(), how.type < kAbbreviation, how.type == kFuzzySpelling)) return;
    }
    return;
  }
  if (keys.size() != 1) return;
  vector<Prism::Match> longer;
  prism->ExpandSearch(keys, &longer, 200);
  for (const auto& match : longer)
    for (auto one = prism->QuerySpelling(match.value); !one.exhausted(); one.Next())
      if (!one.properties().is_correction && one.properties().type == kNormalSpelling && !take(one.syllable_id(), false, false)) return;
}

struct T9LastKey {
  string keys, table;
  vector<std::pair<string, float>> characters;
  vector<DictEntry> words;  // the same, as the dictionary has them in the reading most used of those
  // Per dictionary: how often a character is used in all its readings.
  string shares_of;
  std::unordered_map<string, double> used;

  static T9LastKey& Here() { static thread_local T9LastKey here; return here; }

  const vector<std::pair<string, float>>& Beginning(Dictionary* dict, const string& typed) {
    static const vector<std::pair<string, float>> none;
    if (!dict || !dict->loaded() || !dict->prism() || dict->tables().empty() || typed.empty() || typed.size() > 2) return none;
    const auto& lexicon = dict->primary_table();
    const string name = dict->name() + ' ' + std::to_string(lexicon->dict_file_checksum()) + ' ' +
                        std::to_string(dict->prism()->schema_file_checksum());
    if (name == table && typed == keys) return characters;
    characters.clear();
    this->words.clear();
    keys = typed;
    table = name;
    const auto each = [&](int syllable, const std::function<void(const string&, double)>& take) {
      auto entries = lexicon->QueryWords(syllable);
      while (!entries.exhausted()) {
        const auto* entry = entries.entry();
        if (entry) take(lexicon->GetEntryText(*entry), std::exp(static_cast<double>(entry->weight)));
        if (!entries.Next()) break;
      }
    };
    std::set<int> begun;
    bool whole = false, only_begun = false;
    T9SyllablesOf(dict->prism().get(), typed, [&](int syllable, bool full, bool fuzzy) {
      (full ? whole : only_begun) = true;
      if (!fuzzy) begun.insert(syllable);
      return true;
    });
    if (!only_begun || (whole && typed.size() > 1)) return characters;
    const string whole_table = dict->name() + ' ' + std::to_string(lexicon->dict_file_checksum());
    if (shares_of != whole_table) {
      used.clear();
      Syllabary all;
      lexicon->GetSyllabary(&all);
      for (int i = 0; i < static_cast<int>(all.size()); ++i)
        each(i, [&](const string& text, double weight) { used[text] += weight; });
      shares_of = whole_table;
    }
    std::unordered_map<string, double> found;
    std::unordered_map<string, std::pair<double, int>> most;
    for (const int syllable : begun)
      each(syllable, [&](const string& text, double weight) {
        found[text] += weight;
        auto& best = most[text];
        if (weight > best.first) best = {weight, syllable};
      });
    // The common ones are enough, and every one of them takes time: those that make up all but half a hundredth of the use.
    vector<std::pair<double, string>> common;
    double all_use = 0;
    for (const auto& one : found) {
      const double share = one.second / std::max(one.second, used[one.first]);
      if (share < 0.02 || !(one.second > 0)) continue;
      common.emplace_back(one.second, one.first);
      all_use += one.second;
    }
    std::sort(common.begin(), common.end(), std::greater<>());
    double sum = 0;
    for (const auto& one : common) {
      if (sum > 0.995 * all_use) break;
      sum += one.first;
      characters.emplace_back(one.second, static_cast<float>(std::log(one.first / std::max(one.first, used[one.second]))));
      DictEntry entry;
      entry.text = one.second;
      entry.code.push_back(most[one.second].second);
      entry.weight = std::log(most[one.second].first) - 18.420680743952367;  // as DictEntryIterator has it, ln 1e8
      this->words.push_back(std::move(entry));
    }
    return characters;
  }
};

// How `keys` spell the syllable: 1 in full, 2 they only begin it, 0 not at all (nor by a correction).
inline int T9KeysSpell(Prism* prism, const string& keys, SyllableId syllable) {
  int how = 0;
  if (!prism || keys.empty()) return 0;
  T9SyllablesOf(prism, keys, [&](SyllableId one, bool full, bool) {
    if (one == syllable) how = full ? 1 : 2;
    return how != 1;
  });
  return how;
}

// How a sentence that reads all of `input` ends. `keys`: those of its last character, where they are its first key or one
// that is a whole syllable too (empty: anything else). `begun`: only its first; `alone`: that character is a word.
struct T9Ending {
  string keys;
  bool begun = false, alone = false;
};
inline T9Ending T9EndingOf(const Sentence& sentence, const string& input, size_t start, Prism* prism) {
  T9Ending ending;
  const auto& words = sentence.components();
  const auto& lengths = sentence.word_lengths();
  if (words.empty() || (words.size() == 1 && words.back().code.size() < 2) || lengths.size() != words.size() || sentence.end() != start + input.size() ||
      lengths.back() > input.size() || lengths.back() == 0) return ending;
  const Code& code = words.back().code;
  if (code.empty() || code.size() > lengths.back()) return ending;
  size_t from = input.size() - lengths.back();
  if (code.size() > 1) {
    const auto stops = const_cast<Sentence&>(sentence).spans();
    const size_t last = stops.PreviousStop(sentence.end());
    if (last >= sentence.end() || last <= start + from) return ending;
    // A word typed by its initials all through is no character half typed.
    const size_t before = stops.PreviousStop(last);
    if (before < start || before >= last || T9KeysSpell(prism, input.substr(before - start, last - before), code[code.size() - 2]) != 1) return ending;
    from = last - start;
  }
  const string keys = input.substr(from);
  if (keys.size() > 2) return ending;
  const int how = T9KeysSpell(prism, keys, code.back());
  if (!how || (how == 1 && (keys.size() > 1 || code.size() > 1))) return ending;
  ending.keys = keys;
  ending.begun = how == 2;
  ending.alone = code.size() == 1;
  return ending;
}

// `text` without its last `count` characters.
inline string T9WithoutLast(const string& text, int count) {
  size_t at = text.size();
  for (; count > 0 && at > 0; --count)
    while (at > 0 && (static_cast<unsigned char>(text[--at]) & 0xC0) == 0x80) {}
  return text.substr(0, at);
}

// Adds it to the sentence model's `scores` of `texts`, which stand after `left_context`. `sentence(i)`: how texts[i] is read.
// `begun` (t9/last_key_begun, in the scores' ln units): what a sentence gets besides whose last character is only begun, which
// says that people pause in the middle of one; below 0: nothing is done. One that ends in a key that is a whole syllable (啊) may be finished as it
// stands: half of the difference for it, none on nine keys.
// Returns what of it speaks of the characters, for the second model's scores of the same texts (T9ChooseWithSecond).
template <class Read>
vector<double> T9WeighLastKey(const string& model, const string& left_context, const string& input, size_t start, Dictionary* dict,
                              const vector<string>& texts, Read sentence, double begun, vector<double>* scores) {
  // Nine keys: none for 啊, 哦 and 额, which took the place of words typed so on purpose (就不错 with the c of cuo: 就不啊),
  // 2026-12-27.
  double whole_share = !input.empty() && input.back() >= '2' && input.back() <= '9' ? 0.0 : 0.5, begun_share = 0.75;
#if defined(CYIME_T9_WORK_COUNTERS)
  // Host comparisons: CYIME_LAST_KEY=0 is as before.
  const auto setting = [](const char* name, double usual) { const char* v = std::getenv(name); return v && *v ? std::atof(v) : usual; };
  static const double on = setting("CYIME_LAST_KEY", 1), whole_set = setting("CYIME_LAST_KEY_WHOLE", -1),
                      begun_set = setting("CYIME_LAST_KEY_SHARE", 0.75), more = setting("CYIME_LAST_KEY_BEGUN", -99),
                      rival = setting("CYIME_LAST_KEY_RIVAL", 1);
  if (!(on > 0)) return {};
  if (whole_set >= 0) whole_share = whole_set;
  begun_share = begun_set;
  if (more > -99) begun = more;
#endif
  // Text right after the cursor: what is typed there ends in it.
  if (begun < 0 || scores->size() != texts.size() || !dict || !dict->loaded() || !T9TextAfter().empty()) return {};
  Prism* prism = dict->prism().get();
  vector<double> added(texts.size(), 0.0);
  std::map<string, vector<size_t>> by_keys;
  vector<T9Ending> endings(texts.size());
  for (size_t i = 0; i < texts.size(); ++i) {
    if (!std::isfinite((*scores)[i])) continue;
    endings[i] = T9EndingOf(sentence(i), input, start, prism);
  }
  // 很适合您, all of nin typed, is no pause in the middle of 很适合你呢 (2026-12-28): where a sentence ends in 您, nothing speaks
  // for the same one with 你 and a character that n only begins. All of those together (呢, 能, 那, on 14 keys 吧 as well) had
  // outweighed it, and 您 closes a sentence three times as often as somebody stops there. No other character needs it, and
  // done for all it takes back most of what this is for: 有什么藏 for 有什么餐 and the g of 馆.
  // Not on nine keys, where 你们 begins with the same three (646) and is said far more often; and only against 你: 对比 with one
  // more b on 14 keys (没法对比吧) is not 对您.
  std::set<string> polite;
  const auto EndsIn = [](const string& text, const string& last) {
    return text.size() >= last.size() && text.compare(text.size() - last.size(), last.size(), last) == 0;
  };
  bool asked = !input.empty() && !(input.back() >= '2' && input.back() <= '9');
#if defined(CYIME_T9_WORK_COUNTERS)
  asked = asked && rival > 0;
#endif
  if (asked)
  for (size_t i = 0; i < texts.size(); ++i) {
    if (endings[i].begun || !std::isfinite((*scores)[i]) || !EndsIn(texts[i], "您")) continue;
    // Typed so, not read for nim, which 你吗 begins with.
    const auto& words = sentence(i).components();
    if (words.empty() || words.back().code.empty()) continue;
    bool typed = false;
    for (size_t keys = 2; keys <= 3 && !typed; ++keys)
      typed = input.size() >= keys && T9KeysSpell(prism, input.substr(input.size() - keys), words.back().code.back()) == 1;
    if (typed) polite.insert(T9WithoutLast(texts[i], 1));
  }
  // 推荐一家吧 with all of ba typed reads the same 14 keys as 推荐一款啊, whose 啊 was heard as any character that begins with
  // that key (是, 上, 所) and went before it (2026-12-29). A sentence that closes with 吧, 吗, 呢 typed in full is over: where
  // the sentence model likes it at least as well as the one in 啊, that 啊 stands for itself alone.
  bool particles = asked;
#if defined(CYIME_T9_WORK_COUNTERS)
  static const double particle = setting("CYIME_LAST_KEY_PARTICLE", 1);
  particles = particles && particle > 0;
#endif
  double closed = -std::numeric_limits<double>::infinity();
  if (particles)
  for (size_t i = 0; i < texts.size(); ++i) {
    if (!endings[i].keys.empty() || !std::isfinite((*scores)[i])) continue;
    static const std::set<string> kClosing = {"吧", "吗", "嘛", "啦", "呀", "呢", "哈"};
    const auto& words = sentence(i).components();
    const auto& lengths = sentence(i).word_lengths();
    if (words.empty() || lengths.size() != words.size() || !kClosing.count(words.back().text) || words.back().code.size() != 1 ||
        lengths.back() < 2 || lengths.back() > input.size() || sentence(i).end() != start + input.size()) continue;
    if (T9KeysSpell(prism, input.substr(input.size() - lengths.back()), words.back().code.back()) == 1)
      closed = std::max(closed, (*scores)[i]);
  }
  for (size_t i = 0; i < texts.size(); ++i)
    if (!endings[i].keys.empty() && !endings[i].begun && endings[i].alone && closed >= (*scores)[i]) endings[i] = T9Ending();
  for (size_t i = 0; i < texts.size(); ++i) {
    if (endings[i].begun && !polite.empty() && EndsIn(T9WithoutLast(texts[i], 1), "你") && polite.count(T9WithoutLast(texts[i], 2)))
      endings[i] = T9Ending();
    if (!endings[i].keys.empty() && (endings[i].begun || whole_share > 0)) by_keys[endings[i].keys].push_back(i);
  }
  for (const auto& group : by_keys) {
    const auto& characters = T9LastKey::Here().Beginning(dict, group.first);
    if (characters.empty()) continue;
    vector<string> ending;
    for (const size_t i : group.second) ending.push_back(texts[i]);
    vector<double> gains;
    if (!T9LastCharacterGains(model, left_context, ending, characters, &gains)) return {};
    // Alike for all that differ in that character only: which of them is shown is for the models to say, as before (好吗, not
    // 好美; 特别多, one word, not 特别 and 的), so each gets what the likeliest of them gets. Nothing where all of them end
    // inside a word.
    struct Same { double least = std::numeric_limits<double>::infinity(); bool alone = false; };
    std::map<std::pair<string, bool>, Same> same;
    const auto like = [&](size_t k) {
      return std::make_pair(T9WithoutLast(ending[k], 1), endings[group.second[k]].begun);
    };
    for (size_t k = 0; k < ending.size(); ++k) {
      if (!std::isfinite(gains[k])) continue;
      auto& one = same[like(k)];
      one.least = std::min(one.least, gains[k]);
      one.alone = one.alone || endings[group.second[k]].alone;
      // 不错 with the c of cuo speaks for 不, 啊 after it does not have to.
      if (!endings[group.second[k]].alone) {
        auto& whole = same[{like(k).first, false}];
        whole.least = std::min(whole.least, gains[k]);
      }
    }
    for (size_t k = 0; k < ending.size(); ++k) {
      const auto found = same.find(like(k));
      if (found != same.end() && found->second.alone)
        added[group.second[k]] = (found->first.second ? begun_share : whole_share) * std::max(0.0, found->second.least);
    }
  }
  for (size_t i = 0; i < texts.size(); ++i) (*scores)[i] += added[i] + (endings[i].begun ? begun : 0.0);
  return added;
}

}  // namespace rime

#endif  // CYIME_LAST_KEY_H_
