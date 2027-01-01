#include "rest_of_keys.h"
#include "t9_sentence_rescore.h"

#include "t9_crossed_swap.h"
#include "t9_joint_decoder.h"
#include "fuzzy_rank.h"
#include "last_key.h"
#include "number_before.h"

#include <algorithm>
#include <cmath>
#include <cstdlib>
#include <cstring>
#include <functional>
#include <limits>
#include <map>
#include <numeric>
#include <set>
#include <unordered_map>
#include <vector>

#include <learned_evidence.h>
#include <learned_context.h>
#include <rime/dict/user_dictionary.h>
#include <rime/gear/poet.h>
#include <utf8.h>
#include <utf8_safe.h>
#include <rime/gear/script_translator.h>
#include <rime/gear/translator_commons.h>
#include <sentence_dump.h>
#include <modern_words.h>
#include <t9_ngram_model.h>
#include <called_names.h>
#include <t9_sentence_scorer.h>

namespace rime {

namespace {
// Whether the typed letters read in full syllables without any correction, the last syllable included
// (aniu reads a'niu, so the corrected 按钮 never leads 阿牛). Abbreviated or unreadable letters do not count,
// except a mixed word's syllable typed whole (bzhan for B站), which is spelled as an abbreviation.
bool TypedReadsInFull(const SyllableGraph& graph, size_t left_over = 0) {
  if (graph.interpreted_length <= left_over) return false;
  const size_t end = graph.interpreted_length - left_over;
  std::set<size_t> reached{0};
  for (const auto& from : graph.edges) {
    if (!reached.count(from.first)) continue;
    for (const auto& to : from.second)
      for (const auto& spelling : to.second)
        if (!spelling.second.is_correction &&
            (spelling.second.type <= kFuzzySpelling ||
             spelling.second.cyime_whole_mixed)) {
          reached.insert(to.first);
          break;
        }
  }
  return reached.count(end) > 0;
}

// The slip rule counts a corrected syllable as one slip. With the touch points of a keyboard (cyime_touch, 2026-12-21)
// a corrected syllable whose correction was a key the finger may have meant counts for what that cost, in units of the
// fixed edit cost (ln 100): a tap on the border of the next key counts for little, one in the middle of the typed key
// for more than one. This is what such syllables of code[depth..] change in the count, found on the syllable graph
// (EdgeProperties::cyime_touch_cost), the reading that costs least; 0 without touch points. *lined_up: whether the
// code reads over the graph at all. Each place is worked out once: a letter held down (yyyyyy) reads in very many ways.
double TouchSlipAdjustment(const SyllableGraph& graph, const Code& code, size_t start, size_t target, bool* lined_up) {
  constexpr double kEditCost = 4.605170185988091;  // ln 100, the corrector's fixed cost
  std::map<size_t, double> reached{{start, 0.0}};
  for (const auto syllable : code) {
    std::map<size_t, double> next;
    for (const auto& at : reached) {
      const auto from = graph.edges.find(at.first);
      if (from == graph.edges.end()) continue;
      for (const auto& to : from->second) {
        if (to.first > target) continue;
        const auto spelling = to.second.find(syllable);
        if (spelling == to.second.end()) continue;
        const auto& edge = spelling->second;
        const double total =
            at.second + (edge.is_correction && edge.cyime_touch_cost >= 0 ? edge.cyime_touch_cost / kEditCost - 1.0 : 0.0);
        const auto known = next.emplace(to.first, total);
        if (!known.second && total < known.first->second) known.first->second = total;
      }
    }
    reached.swap(next);
  }
  const auto end = reached.find(target);
  *lined_up = end != reached.end();
  return *lined_up ? end->second : 0.0;
}

// What the touch points say against the code's cheapest reading from start to target: the cost of every corrected
// syllable (EdgeProperties::cyime_touch_cost; ln 100, the edit's own charge, for one the points say nothing about,
// a key left out or two swapped) and how many there are. Infinite where the code does not read that far.
struct SlipReading {
  double cost = std::numeric_limits<double>::infinity();
  int slips = 0;
  int edits = 0;  // of those, a key left out, one too many or two in the wrong order
};

SlipReading ReadSlips(const SyllableGraph& graph, const Code& code, size_t start, size_t target) {
  std::map<size_t, SlipReading> reached{{start, {0.0, 0}}};
  for (const auto syllable : code) {
    std::map<size_t, SlipReading> next;
    for (const auto& at : reached) {
      const auto from = graph.edges.find(at.first);
      if (from == graph.edges.end()) continue;
      for (const auto& to : from->second) {
        if (to.first > target) continue;
        const auto spelling = to.second.find(syllable);
        if (spelling == to.second.end()) continue;
        const auto& edge = spelling->second;
        SlipReading value = at.second;
        if (edge.is_correction) {
          value.cost += edge.cyime_touch_cost >= 0 ? edge.cyime_touch_cost : 4.605170185988091;
          // Two keys swapped across two syllables are one slip, in the first of the two (t9_crossed_swap.h).
          if (T9HalfOf(edge) != Half::kBegins) {
            ++value.slips;
            if (edge.cyime_edit) ++value.edits;
          }
        }
        auto& known = next[to.first];
        if (value.cost < known.cost || (value.cost == known.cost && value.slips < known.slips)) known = value;
      }
    }
    reached.swap(next);
  }
  const auto end = reached.find(target);
  return end == reached.end() ? SlipReading() : end->second;
}

// Whether the code reads over the graph from start to target with every correction a key the finger came down near the
// border of (EdgeProperties::cyime_touch_cost at most 3; near ln 100, where the keyboard caps it, the point no longer
// tells a slip from a key aimed at wrongly: 那还是推荐您去 gave way to 推荐进去 for a key hit in its middle).
// Each place is looked at once, as in TouchSlipAdjustment.
bool ReadsThroughBorderTaps(const SyllableGraph& graph, const Code& code, size_t start, size_t target) {
  std::set<size_t> reached{start};
  for (const auto syllable : code) {
    std::set<size_t> next;
    for (const size_t at : reached) {
      const auto from = graph.edges.find(at);
      if (from == graph.edges.end()) continue;
      for (const auto& to : from->second) {
        if (to.first > target) continue;
        const auto spelling = to.second.find(syllable);
        if (spelling == to.second.end()) continue;
        const auto& edge = spelling->second;
        if (!edge.is_correction || (edge.cyime_touch_cost >= 0 && edge.cyime_touch_cost <= 3.0)) next.insert(to.first);
      }
    }
    reached.swap(next);
  }
  return reached.count(target) > 0;
}

// Whether code[depth..] reads over the graph from pos to target without a fuzzy spelling (模糊音), corrections
// allowed (2026-11-29). A corrected sentence that also needs a fuzzy syllable (aoxianle: 我想了, a for w and xian
// for xiang) deviates from the letters twice, and the rules below charge it for both.
// Each place is looked at once for every syllable, as in ReadsAsTyped: following every way there on its own took twice as
// long with every few letters (app typed over and over: 0.8 s a key at 72 letters, 2026-12-26).
bool ReadsWithoutFuzzy(const SyllableGraph& graph, const Code& code, size_t start, size_t target) {
  std::set<size_t> reached{start};
  for (const auto syllable : code) {
    std::set<size_t> next;
    for (const size_t at : reached) {
      const auto from = graph.edges.find(at);
      if (from == graph.edges.end()) continue;
      for (const auto& to : from->second) {
        if (to.first > target) continue;
        const auto spelling = to.second.find(syllable);
        if (spelling != to.second.end() && spelling->second.type != kFuzzySpelling) next.insert(to.first);
      }
    }
    if (next.empty()) return false;
    reached.swap(next);
  }
  return reached.count(target) > 0;
}

// What reading the code over the graph from start to target costs when every fuzzy spelling (模糊音) of a syllable costs
// cost[its place], the cheapest way; no correction. Infinite: it does not read. Each place is looked at once, as in ReadSlips.
double FuzzyCost(const SyllableGraph& graph, const Code& code, const vector<double>& cost, size_t start, size_t target) {
  std::map<size_t, double> reached{{start, 0.0}};
  for (size_t i = 0; i < code.size() && !reached.empty(); ++i) {
    std::map<size_t, double> next;
    for (const auto& at : reached) {
      const auto from = graph.edges.find(at.first);
      if (from == graph.edges.end()) continue;
      for (const auto& to : from->second) {
        if (to.first > target) continue;
        const auto spelling = to.second.find(code[i]);
        if (spelling == to.second.end() || spelling->second.is_correction || spelling->second.type > kFuzzySpelling) continue;
        const double paid = at.second + (spelling->second.type == kFuzzySpelling ? cost[i] : 0.0);
        const auto known = next.emplace(to.first, paid).first;
        known->second = std::min(known->second, paid);
      }
    }
    reached.swap(next);
  }
  const auto end = reached.find(target);
  return end == reached.end() ? std::numeric_limits<double>::infinity() : end->second;
}

// A word that is there only because it was picked (洗完还没敢, picked as one piece): the dictionary does not list it.
bool OnlyLearned(const DictEntry& word) {
  return word.commit_count > 0 && !cyime::DictionaryKnows(word.evidence, word.sentence_weight, word.evidence_bonus);
}

// The sentences that differ from `led` in one word learning put there (`word`, by its place in `led`): the letters of
// that word, alone or with the word before or after it, read as up to five other dictionary words. What was learned
// weighs in the sentence graph too, so the sentence a new install puts first is often not among those the choice is
// made from (2026-12-30: 40 of 56 that were gone from the menu): it is made here again. The likeliest first, by the
// dictionary's own weights (what was picked left out).
vector<an<Sentence>> UntaughtCounterparts(const T9ScriptQuery& q, const Sentence& led, const WordGraph* graph, size_t word) {
  vector<an<Sentence>> result;
  if (!graph || !q.translator || led.start() != q.start) return result;
  const auto& words = led.components();
  const auto& lengths = led.word_lengths();
  if (word >= words.size() || lengths.size() != words.size()) return result;
  vector<size_t> at{0};
  for (size_t length : lengths) at.push_back(at.back() + length);
  constexpr double kWordCost = -13.815510557964274;  // as TypedCounterparts
  const auto own_weight = [](const DictEntry& entry) { return entry.weight - std::max(0.0, entry.evidence_bonus); };
  // Kept by stretch: the walks come back to the same ones, and asking whether a word is a correction walks the syllable
  // graph (as TypedCounterparts, `looked`).
  constexpr size_t kMost = 6;
  std::map<std::pair<size_t, size_t>, vector<const DictEntry*>> looked;
  const auto over = [&](size_t from, size_t to) -> const vector<const DictEntry*>& {
    const auto known = looked.find({from, to});
    if (known != looked.end()) return known->second;
    auto& found = looked[{from, to}];
    const auto a = graph->find(static_cast<int>(from));
    if (a == graph->end()) return found;
    const auto b = a->second.find(static_cast<int>(to));
    if (b == a->second.end()) return found;
    for (const auto& entry : b->second) {
      if (OnlyLearned(*entry) || q.IsCorrection(entry->code, to, from)) continue;
      found.push_back(entry.get());
      if (found.size() >= kMost) break;
    }
    return found;
  };
  using Words = vector<std::pair<const DictEntry*, size_t>>;
  // `weight`: by the dictionary alone, to order them; `whole`: what the change does to the sentence's weight, picks included
  // (the caller takes those out of every sentence alike).
  struct Option { double weight, whole; size_t first, last; Words words; };
  vector<Option> options;
  const auto stretch = [&](size_t first, size_t last) {
    const size_t from = at[first], to = at[last];
    double old = 0, old_whole = 0;
    for (size_t k = first; k < last; ++k) {
      old += own_weight(words[k]) + kWordCost;
      old_whole += words[k].weight + kWordCost;
    }
    // The fewest words from each place to `to`: a walk that cannot arrive in the words it has left is not begun.
    std::map<size_t, size_t> needed{{to, 0}};
    for (auto a = graph->lower_bound(static_cast<int>(to)); a != graph->begin();) {
      --a;
      const size_t begin = static_cast<size_t>(a->first);
      if (begin < from) break;
      size_t fewest = std::numeric_limits<size_t>::max();
      for (const auto& next : a->second) {
        const auto rest = needed.find(static_cast<size_t>(next.first));
        if (rest != needed.end() && rest->second + 1 < fewest && !over(begin, rest->first).empty()) fewest = rest->second + 1;
      }
      if (fewest != std::numeric_limits<size_t>::max()) needed[begin] = fewest;
    }
    size_t tried = 0;
    Words path;
    std::function<void(size_t, double)> walk = [&](size_t pos, double weight) {
      if (pos == to) {
        double whole = -old_whole;
        for (const auto& item : path) whole += item.first->weight + kWordCost;
        options.push_back({weight - old, whole, first, last, path});
        return;
      }
      const auto a = graph->find(static_cast<int>(pos));
      if (a == graph->end()) return;
      // The longest words first: the walk stops after so many steps, and what a stretch reads as in few words is likelier.
      for (auto next = a->second.rbegin(); next != a->second.rend(); ++next) {
        const size_t end = static_cast<size_t>(next->first);
        if (end > to) continue;
        const auto rest = needed.find(end);
        if (rest == needed.end() || path.size() + 1 + rest->second > 5) continue;
        const auto& words_here = over(pos, end);
        const size_t most = std::min(words_here.size(), path.empty() && end == to ? kMost : size_t{2});
        for (size_t i = 0; i < most; ++i) {
          const DictEntry* entry = words_here[i];
          if (++tried > 400) return;
          path.emplace_back(entry, end);
          walk(end, weight + own_weight(*entry) + kWordCost);
          path.pop_back();
        }
      }
    };
    walk(from, 0);
  };
  stretch(word, word + 1);
  if (word > 0) stretch(word - 1, word + 1);
  if (word + 1 < words.size()) stretch(word, word + 2);
  std::stable_sort(options.begin(), options.end(), [](const Option& x, const Option& y) { return x.weight > y.weight; });
  std::set<string> seen{led.text()};
  for (const auto& option : options) {
    auto sentence = New<Sentence>(q.translator->language());
    const double weight = led.weight() + option.whole;
    for (size_t i = 0; i < words.size();) {
      if (i == option.first) {
        for (const auto& item : option.words) sentence->Extend(*item.first, item.second, weight);
        i = option.last;
        continue;
      }
      sentence->Extend(words[i], at[i + 1], weight);
      ++i;
    }
    if (!seen.insert(sentence->text()).second) continue;
    sentence->Offset(q.start);
    sentence->set_syllabifier(q.syllabifier);
    sentence->set_quality(led.quality());
    result.push_back(sentence);
    if (result.size() >= 24) break;
  }
  return result;
}

// The typed sentences nearest to a corrected one (2026-11-29): each run of corrected words is replaced by words the
// letters spell as typed over the same span (up to three words, the dictionary's first few over each part). One
// sentence takes the replacement of highest dictionary weight in every run; the others change one run to another
// of its replacements. The caller lets the word model choose among them. Empty when a run has no typed reading.
vector<an<Sentence>> TypedCounterparts(const T9ScriptQuery& q, const Sentence& fixed, const WordGraph* graph) {
  vector<an<Sentence>> result;
  if (!graph || !q.translator || fixed.start() != q.start) return result;
  const auto& words = fixed.components();
  const auto& lengths = fixed.word_lengths();
  if (words.empty() || lengths.size() != words.size()) return result;
  vector<size_t> at{0};
  for (size_t length : lengths) at.push_back(at.back() + length);
  // What was looked at for a span is kept: the walks below come back to the same ones hundreds of times, and asking
  // whether a word is a correction walks the syllable graph (14 keys, a long sentence after a slip: 40% of the time of a
  // key, 2026-12-25).
  struct Looked { vector<const DictEntry*> typed; size_t entries = 0; };
  map<std::pair<size_t, size_t>, Looked> looked;
  auto typed_words = [&](size_t from, size_t to, size_t most) -> vector<const DictEntry*> {
    const auto a = graph->find(static_cast<int>(from));
    if (a == graph->end()) return {};
    const auto b = a->second.find(static_cast<int>(to));
    if (b == a->second.end()) return {};
    auto& found = looked[{from, to}];
    for (; found.typed.size() < most && found.entries < b->second.size(); ++found.entries) {
      const auto& entry = b->second[found.entries];
      if (!q.IsCorrection(entry->code, to, from)) found.typed.push_back(entry.get());
    }
    return {found.typed.begin(), found.typed.begin() + static_cast<std::ptrdiff_t>(std::min(most, found.typed.size()))};
  };
  // The fewest typed words from each place to `to`. A walk that cannot arrive in the words it has left is not begun: nearly
  // all of them, on keys that read as typed only here and there.
  auto words_needed = [&](size_t from, size_t to) {
    map<size_t, size_t> needed{{to, 0}};
    for (auto a = graph->lower_bound(static_cast<int>(to)); a != graph->begin();) {
      --a;
      if (static_cast<size_t>(a->first) < from) break;
      size_t fewest = std::numeric_limits<size_t>::max();
      for (const auto& next : a->second) {
        const auto rest = needed.find(static_cast<size_t>(next.first));
        if (rest != needed.end() && rest->second + 1 < fewest &&
            !typed_words(static_cast<size_t>(a->first), static_cast<size_t>(next.first), 1).empty())
          fewest = rest->second + 1;
      }
      if (fewest != std::numeric_limits<size_t>::max()) needed[static_cast<size_t>(a->first)] = fewest;
    }
    return needed;
  };
  // Grammar::Evaluate without a grammar: every word of a line costs this beside its own weight.
  constexpr double kWordCost = -13.815510557964274;
  using Words = vector<std::pair<const DictEntry*, size_t>>;
  struct Option { Words words; double weight; };
  struct Run { size_t first, last; double weight; vector<Option> options; };
  // Runs of corrected words, each with the word before and after it: a typed word may cross the corrected word's
  // edge (woxiawumaibei: 去买杯 for wumaibei corrects wu to qu, and 下午 spans the word before it, 我下).
  vector<std::pair<size_t, size_t>> spans;
  for (size_t i = 0; i < words.size(); ++i) {
    if (!q.IsCorrection(words[i].code, at[i + 1], at[i])) continue;
    const size_t first = i > 0 ? i - 1 : i, last = std::min(words.size(), i + 2);
    if (!spans.empty() && first <= spans.back().second) spans.back().second = std::max(spans.back().second, last);
    else spans.emplace_back(first, last);
  }
  vector<Run> runs;
  for (const auto& span : spans) {
    Run run{span.first, span.second, 0, {}};
    for (size_t k = run.first; k < run.last; ++k) run.weight += words[k].weight + kWordCost;
    const size_t from = at[run.first], to = at[run.last];
    const auto needed = words_needed(from, to);
    // Paths of up to five typed words from `from` to `to`.
    std::function<void(size_t, Words&, double)> walk = [&](size_t pos, Words& path, double weight) {
      if (pos == to) { run.options.push_back({path, weight}); return; }
      if (path.size() == 5 || run.options.size() >= 64) return;
      const auto a = graph->find(static_cast<int>(pos));
      if (a == graph->end()) return;
      for (const auto& next : a->second) {
        if (static_cast<size_t>(next.first) > to) break;
        const auto rest = needed.find(static_cast<size_t>(next.first));
        if (rest == needed.end() || path.size() + 1 + rest->second > 5) continue;
        for (const DictEntry* entry : typed_words(pos, next.first, path.empty() && next.first == static_cast<int>(to) ? 4 : 2)) {
          path.emplace_back(entry, next.first);
          walk(next.first, path, weight + entry->weight + kWordCost);
          path.pop_back();
        }
      }
    };
    Words path;
    walk(from, path, 0);
    if (run.options.empty()) continue;
    std::stable_sort(run.options.begin(), run.options.end(),
                     [](const Option& x, const Option& y) { return x.weight > y.weight; });
    if (run.options.size() > 8) run.options.resize(8);
    runs.push_back(std::move(run));
  }
  auto make = [&](size_t changed_run, size_t option) {
    auto sentence = New<Sentence>(q.translator->language());
    double weight = fixed.weight();
    for (size_t r = 0; r < runs.size(); ++r)
      weight += runs[r].options[r == changed_run ? option : 0].weight - runs[r].weight;
    size_t r = 0;
    for (size_t i = 0; i < words.size();) {
      if (r < runs.size() && i == runs[r].first) {
        for (const auto& word : runs[r].options[r == changed_run ? option : 0].words)
          sentence->Extend(*word.first, word.second, weight);
        i = runs[r].last;
        ++r;
        continue;
      }
      sentence->Extend(words[i], at[i + 1], weight);
      ++i;
    }
    sentence->Offset(q.start);
    sentence->set_syllabifier(q.syllabifier);
    sentence->set_quality(fixed.quality());
    return sentence;
  };
  if (!runs.empty()) result.push_back(make(runs.size(), 0));
  for (size_t r = 0; r < runs.size(); ++r)
    for (size_t o = 1; o < runs[r].options.size(); ++o) result.push_back(make(r, o));
  // Closest of all: only the characters of the corrected syllables change, every other character stays
  // (woxiawumaibei: 我下去买杯凉茶给你 -> 我下午买杯凉茶给你; 杯 is no word of its own in the sentence graph).
  // The syllables are found on the syllable graph as Rime marks a correction (ScriptSyllabifier::CorrectionMarks).
  struct Step { size_t from, to; bool corrected; };
  vector<Step> steps;
  const Code& code = fixed.code();
  const auto chars = [&] {
    vector<string> out;
    const string& text = fixed.text();
    for (size_t i = 0; i < text.size();) {
      const unsigned char c = static_cast<unsigned char>(text[i]);
      const size_t n = c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
      out.push_back(text.substr(i, n));
      i += n;
    }
    return out;
  }();
  const size_t whole = fixed.end() - q.start;
  std::function<bool(size_t, size_t)> align = [&](size_t depth, size_t pos) -> bool {
    if (depth == code.size()) return pos == whole;
    const auto from = q.syllables.edges.find(pos);
    if (from == q.syllables.edges.end()) return false;
    for (const auto& to : from->second) {
      if (to.first > whole) continue;
      const auto spelling = to.second.find(code[depth]);
      if (spelling == to.second.end()) continue;
      steps.push_back({pos, to.first, spelling->second.is_correction});
      if (align(depth + 1, to.first)) return true;
      steps.pop_back();
    }
    return false;
  };
  if (chars.size() != code.size() || !align(0, 0)) return result;
  // Which word each syllable belongs to.
  vector<size_t> word_of;
  for (size_t w = 0; w < words.size(); ++w) word_of.insert(word_of.end(), words[w].code.size(), w);
  if (word_of.size() != steps.size()) return result;
  // Each run of corrected syllables, alone and with the syllable before and/or after it re-read as typed (下午 spans
  // the kept 下 of 我下去: 去 alone only finds 无 五 物 屋 for wu).
  struct Edit { size_t first, last; vector<Option> options; };
  vector<Edit> edits;
  auto options_over = [&](size_t from, size_t to) {
    vector<Option> options;
    const auto needed = words_needed(from, to);
    std::function<void(size_t, Words&, double)> walk = [&](size_t pos, Words& path, double weight) {
      if (pos == to) { options.push_back({path, weight}); return; }
      if (path.size() == 3 || options.size() >= 24) return;
      const auto a = graph->find(static_cast<int>(pos));
      if (a == graph->end()) return;
      for (const auto& next : a->second) {
        if (static_cast<size_t>(next.first) > to) break;
        const auto rest = needed.find(static_cast<size_t>(next.first));
        if (rest == needed.end() || path.size() + 1 + rest->second > 3) continue;
        for (const DictEntry* entry : typed_words(pos, next.first, 4)) {
          path.emplace_back(entry, next.first);
          walk(next.first, path, weight + entry->weight + kWordCost);
          path.pop_back();
        }
      }
    };
    Words path;
    walk(from, path, 0);
    std::stable_sort(options.begin(), options.end(), [](const Option& x, const Option& y) { return x.weight > y.weight; });
    if (options.size() > 4) options.resize(4);
    return options;
  };
  vector<std::pair<size_t, size_t>> bare;
  for (size_t i = 0; i < steps.size();) {
    if (!steps[i].corrected) { ++i; continue; }
    size_t j = i;
    while (j < steps.size() && steps[j].corrected) ++j;
    bare.emplace_back(i, j);
    i = j;
  }
  for (size_t b = 0; b < bare.size(); ++b) {
    const size_t lo = b > 0 ? bare[b - 1].second : 0, hi = b + 1 < bare.size() ? bare[b + 1].first : steps.size();
    for (int grow = 0; grow < 4; ++grow) {
      const size_t first = bare[b].first - ((grow & 1) && bare[b].first > lo ? 1 : 0);
      const size_t last = bare[b].second + ((grow & 2) && bare[b].second < hi ? 1 : 0);
      if (grow && first == bare[b].first && last == bare[b].second) continue;
      Edit edit{first, last, options_over(steps[first].from, steps[last - 1].to)};
      if (!edit.options.empty()) edits.push_back(std::move(edit));
    }
  }
  if (edits.empty()) return result;
  // The kept characters of a word go in as they were: the whole word with its own entry, a part of it with the
  // typed entry of those characters over the same letters when the graph has one, else the word's weight.
  auto kept_piece = [&](size_t first, size_t last) {
    auto entry = New<DictEntry>();
    const size_t w = word_of[first];
    for (size_t k = first; k < last; ++k) { entry->text += chars[k]; entry->code.push_back(code[k]); }
    entry->weight = words[w].weight;
    for (const DictEntry* typed : typed_words(steps[first].from, steps[last - 1].to, 16))
      if (typed->text == entry->text) { entry->weight = typed->weight; break; }
    return entry;
  };
  vector<an<DictEntry>> owned;
  // One sentence for each option of each edit; the other runs take their own first edit's first option.
  vector<size_t> base_of(bare.size(), edits.size());
  for (size_t e = 0; e < edits.size(); ++e)
    for (size_t b = 0; b < bare.size(); ++b)
      if (base_of[b] == edits.size() && edits[e].first == bare[b].first && edits[e].last == bare[b].second) base_of[b] = e;
  auto make_edit = [&](size_t changed, size_t option) -> an<Sentence> {
    vector<std::pair<size_t, size_t>> chosen;  // (edit, option), ordered by position
    for (size_t b = 0; b < bare.size(); ++b) {
      if (edits[changed].first <= bare[b].first && bare[b].second <= edits[changed].last) {
        if (chosen.empty() || chosen.back().first != changed) chosen.emplace_back(changed, option);
        continue;
      }
      if (base_of[b] == edits.size()) return nullptr;
      chosen.emplace_back(base_of[b], 0);
    }
    for (size_t k = 1; k < chosen.size(); ++k)
      if (edits[chosen[k].first].first < edits[chosen[k - 1].first].last) return nullptr;
    auto sentence = New<Sentence>(q.translator->language());
    vector<std::pair<const DictEntry*, size_t>> pieces;
    size_t c = 0;
    for (size_t i = 0; i < steps.size();) {
      if (c < chosen.size() && i == edits[chosen[c].first].first) {
        for (const auto& word : edits[chosen[c].first].options[chosen[c].second].words) pieces.push_back(word);
        i = edits[chosen[c].first].last;
        ++c;
        continue;
      }
      // A run of kept syllables within one word, up to the next edit.
      const size_t stop = c < chosen.size() ? edits[chosen[c].first].first : steps.size();
      size_t j = i;
      while (j < stop && word_of[j] == word_of[i]) ++j;
      const size_t w = word_of[i];
      const bool whole_word = (i == 0 || word_of[i - 1] != w) && (j == steps.size() || word_of[j] != w);
      if (whole_word) {
        pieces.emplace_back(&words[w], steps[j - 1].to);
      } else {
        owned.push_back(kept_piece(i, j));
        pieces.emplace_back(owned.back().get(), steps[j - 1].to);
      }
      i = j;
    }
    double weight = 0;
    for (const auto& piece : pieces) weight += piece.first->weight + kWordCost;
    for (const auto& piece : pieces) sentence->Extend(*piece.first, piece.second, weight);
    sentence->Offset(q.start);
    sentence->set_syllabifier(q.syllabifier);
    sentence->set_quality(fixed.quality());
    return sentence;
  };
  for (size_t e = 0; e < edits.size(); ++e)
    for (size_t o = 0; o < edits[e].options.size(); ++o)
      if (auto sentence = make_edit(e, o)) result.push_back(sentence);
  return result;
}

// Whether the sentence's only corrections lie in its last word and that word spans at least three letters
// (nihso: 你好 through hso -> hao; jintisn: 今天; xiexir: 谢谢). A one- or two-letter tail is still being typed
// and a correction there only makes particles (henhaok -> 很好哦), so it never counts.
bool CorrectedOnlyAtTail(const T9ScriptQuery& q, const Sentence& sentence) {
  const auto& words = sentence.components();
  const auto& lengths = sentence.word_lengths();
  if (words.empty() || lengths.size() != words.size()) return false;
  const size_t end = sentence.end() - q.start;
  const size_t last_length = lengths.back();
  if (last_length < 3 || last_length > end) return false;
  const size_t last_start = end - last_length;
  if (!q.IsCorrection(words.back().code, end, last_start)) return false;
  if (last_start == 0) return true;
  const Code& code = sentence.code();
  const size_t last_syllables = words.back().code.size();
  if (last_syllables > code.size()) return false;
  Code prefix;
  prefix.assign(code.begin(), code.end() - static_cast<std::ptrdiff_t>(last_syllables));
  return !q.IsCorrection(prefix, last_start);
}
}  // namespace

// What a sentence with a misread word pays beside those read right throughout.
static double T9MisreadMargin() {
#if defined(CYIME_T9_WORK_COUNTERS)
  // Host comparisons only: CYIME_MISREAD_MARGIN=0 is the engine before 2026-12-27.
  static const double margin = [] { const char* v = std::getenv("CYIME_MISREAD_MARGIN"); return v ? std::atof(v) : kT9MisreadMargin; }();
  return margin;
#else
  return kT9MisreadMargin;
#endif
}

bool T9InitialsOnly(const string& input) {
  if (input.size() < 2) return false;
  for (char ch : input)
    if (ch < 'a' || ch > 'z' || std::strchr("aeiouv", ch)) return false;
  return true;
}

// Host comparisons only: CYIME_LISTED_NAMES=0 is the engine before 2026-12-28.
static bool ListedNames() {
#if defined(CYIME_T9_WORK_COUNTERS)
  static const bool on = [] { const char* v = std::getenv("CYIME_LISTED_NAMES"); return !v || *v != '0'; }();
  return on;
#else
  return true;
#endif
}

// Word i of `sentence`: five characters or more that the dictionary lists at kT9ListedCount or less, an address or a name
// (苏州虎丘区, app/data/cyime_addresses.tsv), with two keys or more to a character on the whole, which an abbreviation has not.
// Not 二〇二六年: the dictionary lists fourteen hundred years so, and what people write is 二零二六年 (2026-12-29).
static bool ListedName(const Sentence& sentence, size_t i) {
  const auto& word = sentence.components()[i];
  const auto& lengths = sentence.word_lengths();
  return word.code.size() >= 5 && word.text.find("〇") == string::npos && word.commit_count <= 0 && word.evidence <= 0 &&
         word.weight <= std::log(kT9ListedCount) - 18.420680743952367 + 1e-6 &&  // as DictEntryIterator has it, ln 1e8
         lengths.size() == sentence.components().size() && lengths[i] >= 2 * word.code.size() && ListedNames();
}

double T9MeantGain(const cyime::LearnedContext* learned, const T9ScriptQuery& q, size_t from, size_t to, const string& word) {
#if defined(CYIME_T9_WORK_COUNTERS)
  // Host comparisons: CYIME_MEANT=0 is as before 2027-01-01.
  static const double most = [] { const char* v = std::getenv("CYIME_MEANT"); return v && *v ? std::atof(v) : 8.0; }();
#else
  constexpr double most = 8.0;
#endif
  constexpr double kMostInFull = 3.5;
  if (!learned || to > q.input.size()) return 0;
  while (to > from && q.input[to - 1] == '\'') --to;  // 分词键 after it
  if (to < from + 2) return 0;
  const double gain = most * learned->TypedShare(q.input.substr(from, to - from), word);
  if (!(gain > kMostInFull)) return gain;
  const auto row = q.syllables.edges.find(from);
  if (row == q.syllables.edges.end()) return gain;
  const auto syllable = row->second.find(to);
  const bool in_full = syllable != row->second.end() &&
      std::any_of(syllable->second.begin(), syllable->second.end(), [](const auto& spelling) {
        return spelling.second.type == kNormalSpelling && !spelling.second.is_correction; });
  return in_full ? kMostInFull : gain;
}

bool T9KeepsLearnedNames(const Sentence& led, const Sentence& other, const T9NgramModel* ngram, bool as_typed) {
  if (!ngram) return true;
  for (size_t i = 0; i < led.components().size(); ++i) {
    const auto& word = led.components()[i];
    if (other.text().find(word.text) != string::npos) continue;
    if (ngram->LearnedName(word.text, word.commit_count,
                           cyime::DictionaryKnows(word.evidence, word.sentence_weight, word.evidence_bonus)) ||
        (as_typed && ListedName(led, i) && ngram->Id(word.text) == T9NgramModel::kUnseen)) return false;
  }
  return true;
}

namespace {
// What T9PutSlipSecond puts in the menu once it is whole, and the sentences that led while typing.
struct SlipSecond {
  an<Sentence> sentence;
  std::set<string> led;
};
SlipSecond& SlipSecondHere() {
  thread_local SlipSecond second;
  return second;
}
}  // namespace

void T9RescoreSentences(const T9ScriptQuery& q, const T9NgramModel* ngram, bool ngram_sentence_start,
                        size_t keys_per_syllable, double rime_weight, double tail_correction_margin,
                        double slip_margin, int initials_choices, double initials_margin,
                        const string& initials_first, double near_penalty, Poet* poet,
                        const WordGraph* sentence_graph, int max_sentences, double cutoff,
                        const an<Sentence>& exact_sentence, const an<Sentence>& rime_best,
                        deque<an<Sentence>>* sentences, bool slip_only,
                        vector<std::pair<double, an<Sentence>>>* runners_up,
                        const deque<an<Sentence>>* built, double built_rime_weight, bool* stray_decided,
                        const vector<int>* built_fuzzy, double fuzzy_penalty,
                        const string& left_context, double context_weight,
                        const T9KvRescoreOptions* kv_opts, double eos_weight, const deque<an<Sentence>>* fixes,
                        const vector<double>* built_cost, const std::function<bool(const DictEntry&)>* misread) {
  // For the order of the words that read part of the letters (candidate_policy.cc, OrderPieces).
  if (sentence_graph && cyime::RestOfKeysNotes::Shared().wanted()) {
    cyime::WordSpans spans;
    cyime::AddWordSpans(*sentence_graph, &spans);
    cyime::RestOfKeysNotes::Shared().Put(q.input, cyime::RestOfKeys(spans, q.input.size()));
  }
  SlipSecondHere() = {};
  // translator/max_sentences gave the n-best to choose from; the menu keeps one sentence, as with
  // max_sentences: 1 (followed by Rime's best when that one is a correction).
  auto corrected = [&](const an<Sentence>& sentence) {
    return q.enable_correction && q.IsCorrection(sentence->code(), sentence->end() - q.start);
  };
  // What the user typed before may put another sentence first than a new install does (数字 picked three times, then
  // 顺着 read as 数字). The one that would lead without it stays second, whichever rule below ends the menu: one tap,
  // not a sentence to put together again. Only while the sentence learning put first still leads.
  struct KeepUntaught {
    deque<an<Sentence>>* list;
    an<Sentence> taught, untaught;
    an<Sentence> read;  // what the models put first; where the user's choices at a place passed it, it is the untaught one
    ~KeepUntaught() {
      string& text = T9UntaughtText();
      text.clear();
      if (!untaught || list->empty() || list->front()->text() != taught->text()) {
        if (read && !list->empty() && list->front()->text() != read->text()) text = read->text();
        return;
      }
      list->erase(std::remove_if(list->begin() + 1, list->end(),
                                 [&](const an<Sentence>& s) { return s->text() == untaught->text(); }), list->end());
      list->insert(list->begin() + 1, untaught);
      text = untaught->text();
    }
  } keep_untaught{sentences, nullptr, nullptr, nullptr};
  // The reading through several slips (`fixes`, below) goes before what the other rules put first, however they end:
  // what led while typing, itself perhaps a correction, follows it and does not vanish from the menu at the pause.
  struct PutFirst {
    deque<an<Sentence>>* list;
    an<Sentence> winner;
    std::set<string> behind;  // corrected sentences better than `winner`: where a rule puts one of them first, it stays there
    ~PutFirst() {
      if (!winner) return;
      if (!list->empty() && behind.count(list->front()->text())) {
        if (std::none_of(list->begin(), list->end(), [&](const an<Sentence>& s) { return s->text() == winner->text(); }))
          list->insert(list->begin() + 1, winner);
        return;
      }
      list->erase(std::remove_if(list->begin(), list->end(), [&](const an<Sentence>& s) { return s->text() == winner->text(); }),
                  list->end());
      list->push_front(winner);
    }
  } joint{sentences, nullptr, {}};
  an<Sentence> chosen = sentences->front();
  auto needs_fuzzy = [&](const an<Sentence>& sentence) {
    return !ReadsWithoutFuzzy(q.syllables, sentence->code(), sentence->start() - q.start, sentence->end() - q.start);
  };
  // The best sentence read through a fuzzy spelling when a typed one was chosen instead (see below).
  an<Sentence> fuzzy_choice;
  double fuzzy_score = -std::numeric_limits<double>::infinity();
  // The best corrected sentence when none leads (see the slip rule below); it follows the typed choice.
  an<Sentence> kept_fix;
  // The menu's sentences where no near choice leads.
  const auto end_of_menu = [&] {
    sentences->clear();
    sentences->push_back(chosen);
    if (fuzzy_choice && fuzzy_choice->text() != chosen->text())
      sentences->push_back(fuzzy_choice);
    if (rime_best && rime_best != chosen && corrected(rime_best)) sentences->push_back(rime_best);
    if (kept_fix && kept_fix != rime_best && kept_fix->text() != chosen->text()) sentences->push_back(kept_fix);
  };
  if (runners_up) {
    runners_up->clear();
    for (const auto& sentence : *sentences)
      if (!corrected(sentence)) runners_up->emplace_back(sentences->front()->weight() - sentence->weight(), sentence);
  }
  const string& in = q.input;
  size_t groups = 0;
  bool vowel = false, consonants_only = !in.empty();
  for (char ch : in) {
    // 14-key merged keys are capitals; E/U/O/A carry the vowels (er, ui, op, as).
    const bool v = ch && std::strchr("aeiouvEUOA", ch);
    if (v && !vowel) ++groups;
    vowel = v;
    if (ch < 'a' || ch > 'z' || v) consonants_only = false;
  }
  if (keys_per_syllable) {
    // Double pinyin: every key pair is a whole syllable (tkgjxp is ting gan xie), and the vowels sit on
    // any key, so 挺感谢 never reached the word model. Syllables are counted by keys instead.
    const size_t keys = static_cast<size_t>(std::count_if(in.begin(), in.end(), [](char ch) { return ch != '\''; }));
    groups = keys / keys_per_syllable;
    consonants_only = false;
  }
  // Initials and short abbreviations (zjqa, zdky) keep Rime's dictionary order, unless t9/initials_choices asks for
  // the computed score there too.
  const bool initials = consonants_only && !keys_per_syllable && initials_choices > 0 && T9InitialsOnly(in);
  if (ngram && (initials || (!consonants_only && groups >= 2))) {
    // Substring -> model word id, kept across keys (consecutive n-bests share most substrings).
    struct Read { int32_t id; double modern; };  // modern_words.h
    thread_local std::unordered_map<string, Read> ids;
    thread_local const T9NgramModel* ids_model = nullptr;
    if (ids_model != ngram || ids.size() > 65536) { ids.clear(); ids_model = ngram; }
    auto word_read = [&](const string& word) {
      auto found = ids.find(word);
      if (found != ids.end()) return found->second;
      const Read read{ngram->Id(word), cyime::ModernWord(word)};
      ids.emplace(word, read);
      return read;
    };
    auto word_id = [&](const string& word) { return word_read(word).id; };
    // ln P(text): summed over its splits into model words (words up to 8 characters) under the
    // bigram/trigram chain, so 被嫌弃了 and 被掀起了 compare as text whatever words Rime used; plus the
    // sentence-position rules Rime applied while making it (吧 not first, 被 not last). A small beam of
    // last-word states per position carries the chain. A single unigram-chosen split read 他也会来的 as
    // 他也|会|来|的 (-26.4) against 他也|回来|的 (-25.4); its best split 他|也会|来|的 (-20.75) still trails
    // 他也|回来的 (-20.69), but the text's other readings add up (-20.56 against -20.67).
    // Committed text before the composition ("\x1e" + text from the app, as for nine keys; absent = unknown): its last
    // two model words are the history of the first word, as in the joint decoder (T9DecodeJoint). Nothing or a non-Han
    // character right before the composition is a sentence start. Used only with t9/context_weight > 0: the score is
    // then the score without context moved that share of the way towards the score with it, so the context only
    // decides between sentences the model already finds about as likely.
    // A number there is read both ways (number_before.h).
    bool context_known = false;
    const bool after_number = cyime::EndsInNumber(left_context);
    int32_t context_prev2 = ::T9NgramModel::kUnseen, context_prev1 = ::T9NgramModel::kUnseen;
    if (context_weight > 0 && !left_context.empty() && left_context[0] == '\x1e') {
      const string history = left_context.substr(1, left_context.size() - 1 - (after_number ? 1 : 0));
      auto run = history.end();
      size_t chars = 0;
      bool bounded = false;
      while (chars < 16 && run != history.begin()) {
        auto at = run;
        const uint32_t c = cyime::SafePrior(at, history.begin());
        if (!((c >= 0x3400 && c <= 0x4DBF) || (c >= 0x4E00 && c <= 0x9FFF) || c == 0x3007)) { bounded = true; break; }
        run = at;
        ++chars;
      }
      if (!chars) {
        context_prev1 = ngram->Bos();
      } else {
        vector<int32_t> parts;
        ngram->Decompose(string(run, history.end()), &parts);
        context_prev1 = parts.back();
        context_prev2 = parts.size() >= 2 ? parts[parts.size() - 2] : bounded ? ngram->Bos() : ::T9NgramModel::kUnseen;
        if (context_prev1 == ::T9NgramModel::kUnseen) context_prev2 = ::T9NgramModel::kUnseen;
      }
      context_known = true;
    }
    // Words scored once whole in score_text (a mixed word; two characters or more the word model lacks), from every
    // sentence this choice is among, by text: the most any of them weighs.
    std::map<string, double> shared_wholes;
    {
      auto gather = [&](const deque<an<Sentence>>* list) {
        if (!list) return;
        for (const auto& sentence : *list) {
          if (!sentence) continue;
          for (const auto& word : sentence->components()) {
            const int32_t id = word_id(word.text);
            if (word.commit_count > 0)  // 许老师, 刘磊: somebody he knows (called_names.h)
              cyime::KnownCalled::Note(word.text, ngram->KnownPerson(word.text, id) != ::T9NgramModel::kUnseen);
            // Only what the user typed: a dictionary word the model lacks is weighed by a rough rule
            // (kDictionaryToModel), and shared it put rare words over sentences a new install has right
            // (我要和我姐去住宿 lost to 截污治污).
            // Two to eight characters: one character has its own path in the text's splits, and score_text reads
            // no word longer than eight, so a longer whole would only cost the sentence its kept prefix states.
            if (!(word.commit_count > 0 || word.evidence > 0)) continue;
            if (word.commit_count <= 0 && word.weight < -13.5) continue;
            // Not utf8::distance: runs on every key; that one throws on a malformed learned word, and nothing above
            // catches it, so the keyboard would go down (independent review 12-24). utf8_safe.h.
            const auto chars = cyime::SafeDistance(word.text.begin(), word.text.end());
            if (chars < 2 || chars > 8) continue;
            const bool has_latin = std::any_of(word.text.begin(), word.text.end(),
                                               [](char ch) { return (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z'); });
            if (!has_latin && id != ::T9NgramModel::kUnseen) continue;
            auto at = shared_wholes.emplace(word.text, word.weight).first;
            at->second = std::max(at->second, word.weight);
          }
        }
      };
      gather(sentences);
      gather(built);
      gather(fixes);
    }
    auto score_text = [&](const Sentence& sentence, bool with_context) {
      const string& text = sentence.text();
      vector<size_t> at{0};
      for (size_t i = 0; i < text.size();) {
        const unsigned char c = static_cast<unsigned char>(text[i]);
        i += c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
        at.push_back(std::min(i, text.size()));
      }
      const size_t n = at.size() - 1;
      // The word model has no Latin letters, so a mixed word (B站, C盘, AI) would be scored as an unseen
      // letter and the sentence lose to any Han reading (不站上面的视频). Such a word is scored once whole, by
      // its dictionary weight (ln of its frequency, as Rime weighs it) brought to the model's scale, besides the
      // splits of its text. The two scales differ by about this much: over the 305,851 base.dict words (weight
      // ≥ 20) the model has, ln P(word) − Rime's ln(weight / 1e8) has median −3.75 (p25 −4.67, p75 −2.41).
      // That is a word's frequency alone; the Han words around it are scored after the words before them, which
      // in chat raises a word by about kInContext over its frequency (ln P(word | the two words before) − ln P(word)
      // over the fixture chat texts and sentences, 393 words: median 2.10, mean 2.25). Without it a mixed word lost
      // to readings the model knows only as pieces (我上班站看了 over 我上B站看了, 帮我拍一下这张图 over 帮我P一下这张图).
      constexpr double kInContext = 2.1;
      constexpr double kDictionaryToModel = -3.75 + kInContext;
      // known_by: the surname of a name the user has picked before (person_names.h), kUnseen for any other word.
      // reach: read although longer than the eight characters below: an address of three levels (江苏省镇江市丹阳市).
      struct Whole { size_t start, end; double weight; int32_t known_by = ::T9NgramModel::kUnseen; bool reach = false; };
      vector<Whole> wholes;
      const cyime::PersonNames* const names = ngram->Names();
      {
        size_t byte = 0;
        for (size_t index = 0; index < sentence.components().size(); ++index) {
          const auto& word = sentence.components()[index];
          const size_t from = byte;
          byte += word.text.size();
          const bool has_latin = std::any_of(word.text.begin(), word.text.end(),
                                             [](char ch) { return (ch >= 'A' && ch <= 'Z') || (ch >= 'a' && ch <= 'z'); });
          const auto first = std::lower_bound(at.begin(), at.end(), from);
          const auto last = std::lower_bound(at.begin(), at.end(), byte);
          if (first == at.end() || last == at.end() || *first != from || *last != byte) continue;
          const size_t char_start = static_cast<size_t>(first - at.begin());
          const size_t char_end = static_cast<size_t>(last - at.begin());
          if (!has_latin) {
            if (char_end - char_start < 2 || word_id(word.text) != ::T9NgramModel::kUnseen) continue;
            // A rare one only when it is an address: its parts are a guess (九江市濂溪区, -35 where the entry says -18).
            if (word.commit_count <= 0 && word.weight < -13.5 && !ListedName(sentence, index)) continue;
          }
          wholes.push_back({char_start, char_end, word.weight + kDictionaryToModel, ::T9NgramModel::kUnseen,
                            !has_latin && ListedName(sentence, index)});
        }
      }
      // The same whole wherever its text stands in this sentence, though it was made through other words there
      // (2026-12-23): the score is of the text, and a whole only one sentence of the choice was made through gave that
      // sentence alone what all of them spell. A phrase picked from a sentence (能帮我找一个评分, learned whole) then
      // carried any character after it: 14 keys, after a run of chat typed in order and corrected by hand, 评分是 came
      // out 评分书 (the sentence made through the phrase, -15.2, against the same words split, -24.4).
      for (const auto& shared : shared_wholes) {
        for (size_t from = text.find(shared.first); from != string::npos; from = text.find(shared.first, from + 1)) {
          const auto first = std::lower_bound(at.begin(), at.end(), from);
          const auto last = std::lower_bound(at.begin(), at.end(), from + shared.first.size());
          if (first == at.end() || last == at.end() || *first != from || *last != from + shared.first.size()) continue;
          const size_t char_start = static_cast<size_t>(first - at.begin());
          const size_t char_end = static_cast<size_t>(last - at.begin());
          const double weight = shared.second + kDictionaryToModel;
          auto same = std::find_if(wholes.begin(), wholes.end(),
                                   [&](const Whole& w) { return w.start == char_start && w.end == char_end; });
          const int32_t known_by = ngram->KnownPerson(shared.first, ::T9NgramModel::kUnseen);
          if (same == wholes.end()) wholes.push_back({char_start, char_end, weight, known_by});
          else { same->weight = std::max(same->weight, weight); same->known_by = known_by; }
        }
      }
      struct State { double value; int32_t prev2, prev1; bool started; };
      constexpr size_t kStates = 4;
      auto log_add = [](double a, double b) {
        if (!std::isfinite(a)) return b;
        if (!std::isfinite(b)) return a;
        return std::max(a, b) + std::log1p(std::exp(-std::fabs(a - b)));
      };
      const int32_t root = ngram_sentence_start ? ngram->Bos() : ::T9NgramModel::kUnseen;
      // The states after a character depend only on the text up to it (and on the model and the start rule),
      // and the sentences of one n-best, and of the next key's, mostly begin alike. They are kept by prefix and
      // a sentence starts from its longest prefix kept: the same states and the same sum, without working them
      // out again for every sentence. A sentence with a mixed word scored whole is worked out on its own.
      thread_local std::unordered_map<string, vector<State>> kept;
      thread_local const T9NgramModel* kept_model = nullptr;
      thread_local const cyime::PersonNames* kept_names = nullptr;  // read by the first schema that names a table
      thread_local bool kept_start = false;
      if (kept_model != ngram || kept_names != names || kept_start != ngram_sentence_start || kept.size() > 2048) {
        kept.clear();
        kept_model = ngram;
        kept_names = names;
        kept_start = ngram_sentence_start;
      }
      // Scores after a context are not kept by prefix (the kept states assume no history).
      const bool keep = wholes.empty() && !with_context;
      vector<vector<State>> states(n + 1);
      if (with_context && after_number) {
        states[0].push_back({-std::log(2.0), context_prev2, context_prev1, true});
        states[0].push_back({-std::log(2.0), ::T9NgramModel::kUnseen, ngram->Bos(), true});
      } else if (with_context) states[0].push_back({0, context_prev2, context_prev1, true});
      else states[0].push_back({0, root, root, false});
      size_t first = 1;
      string prefix;
      for (; keep && first <= n; ++first) {
        prefix.assign(text, 0, at[first]);
        const auto known = kept.find(prefix);
        if (known == kept.end()) break;
        states[first] = known->second;
      }
      for (size_t end = first; end <= n; ++end) {
        auto& here = states[end];
        const size_t closest = end > 8 ? end - 8 : 0;
        size_t lowest = closest;
        for (const Whole& w : wholes) if (w.reach && w.end == end) lowest = std::min(lowest, w.start);
        for (size_t start = lowest; start < end; ++start) {
          if (states[start].empty()) continue;
          if (start < closest && std::none_of(wholes.begin(), wholes.end(), [&](const Whole& w) {
                return w.reach && w.start == start && w.end == end; })) continue;
          const Read read = word_read(text.substr(at[start], at[end] - at[start]));
          const int32_t id = read.id;
          const double modern = read.modern;
          const auto whole = id == ::T9NgramModel::kUnseen
              ? std::find_if(wholes.begin(), wholes.end(), [&](const Whole& w) { return w.start == start && w.end == end; })
              : wholes.end();
          const bool unread = id == ::T9NgramModel::kUnseen && end - start > 1 && whole == wholes.end();
          // A given name or a form of address after a surname, a surname after 小 (person_names.h), whether or not the model
          // has it as a word.
          const auto said = names && end - start <= 2 && names->FollowsAny(states[start])
              ? names->Of(text.substr(at[start], at[end] - at[start])) : cyime::PersonNames::Said{};
          if (unread && !said.Any() && !std::isfinite(modern)) continue;
          for (const State& from : states[start]) {
            const auto next_word = [&](int32_t word) {
              return from.started ? ngram->LogProb3(from.prev2, from.prev1, word) : ngram->Start(word, ngram_sentence_start);
            };
            double as_name = said.Any() && from.started ? names->Next(from.prev1, said) : cyime::PersonNames::Never();
            if (whole != wholes.end() && whole->known_by != ::T9NgramModel::kUnseen)
              as_name = next_word(whole->known_by) + names->After(whole->known_by) + std::log(cyime::PersonNames::kKnown);
            if (unread && !std::isfinite(as_name) && !std::isfinite(modern)) continue;
            const double as_word = cyime::PersonNames::Either(
                unread ? cyime::PersonNames::Never() : whole != wholes.end() ? whole->weight : next_word(id), modern);
            const double value = from.value + cyime::PersonNames::Either(as_word, as_name);
            const State next{value, from.started ? from.prev1 : root, id, true};
            // One state per last word (it decides the next transition), the best kStates kept.
            auto same = std::find_if(here.begin(), here.end(), [&](const State& s) { return s.prev1 == id; });
            if (same != here.end()) {
              const double sum = log_add(same->value, value);
              if (value > same->value) *same = next;
              same->value = sum;
              continue;
            }
            if (here.size() < kStates) { here.push_back(next); continue; }
            auto worst = std::min_element(here.begin(), here.end(),
                                          [](const State& a, const State& b) { return a.value < b.value; });
            if (value > worst->value) *worst = next;
          }
        }
        if (keep) {
          prefix.assign(text, 0, at[end]);
          kept.emplace(prefix, here);
        }
      }
      double total = -std::numeric_limits<double>::infinity();
      for (const State& s : states[n])
        total = log_add(total, s.value + (eos_weight > 0 && s.started
                                              ? eos_weight * ngram->LogProb3(s.prev2, s.prev1, ngram->Eos()) : 0.0));
      const auto& words = sentence.components();
      if (!words.empty() && poet) {
        total += poet->PositionAdjust(words.front().text, true, words.size() == 1);
        if (words.size() > 1) total += poet->PositionAdjust(words.back().text, false, true);
      }
      return total;
    };
    auto score = [&](const Sentence& sentence) {
      const double plain = score_text(sentence, false);
      // Initials only (yggd 有关规定) keep their own order: after a sentence start the context put 一个个都 first.
      if (!context_known || initials) return plain;
      return plain + context_weight * (score_text(sentence, true) - plain);
    };
    if (initials) {
      // Initials only (2026-11-13): whole dictionary words and sentences made of words are ordered by the same
      // computed score as full input, so a common combination (wmjs 我们就是, xydj 需要多久) leads a rarer dictionary
      // word (文明建设, 需要大家) by its frequency and nothing else. The translator added the leading whole words as
      // one-word sentences. Corrected readings stay out, as for full input.
      deque<an<Sentence>> pool;
      std::set<string> seen;
      for (const auto& sentence : *sentences)
        if (!corrected(sentence) && seen.insert(sentence->text()).second) pool.push_back(sentence);
      vector<std::pair<double, an<Sentence>>> ranked;
      for (const auto& sentence : pool)
        ranked.emplace_back(score(*sentence) + rime_weight * sentence->weight(), sentence);
      if (ranked.empty()) { sentences->clear(); sentences->push_back(chosen); return; }
      // The first choice of the old order (the dictionary's first word, or Rime's first sentence when no word has
      // these initials) keeps its place unless another candidate's score is higher by the margin: near a tie the
      // dictionary count and the word model disagree both ways (jyb 进一步 / 加油吧), and a word that was right
      // must not move for that.
      const string kept = initials_first.empty() ? ranked.front().second->text() : initials_first;
      std::stable_sort(ranked.begin(), ranked.end(), [](const auto& a, const auto& b) { return a.first > b.first; });
      if (initials_margin > 0 && ranked.front().second->text() != kept) {
        const auto first = std::find_if(ranked.begin(), ranked.end(),
                                        [&](const auto& item) { return item.second->text() == kept; });
        if (first != ranked.end() && ranked.front().first - first->first < initials_margin)
          std::rotate(ranked.begin(), first, first + 1);
      }
      sentences->clear();
      for (const auto& item : ranked) {
        if (sentences->size() >= static_cast<size_t>(initials_choices)) break;
        sentences->push_back(item.second);
      }
      return;
    }
    // A typo correction never wins on the word model alone. Corrected sentences would also take
    // n-best places from typed readings (qunawanle lost 你去哪玩了 to 你去哪完了 once swapped letters
    // were corrections), so the choice is among sentences made from the same graph without
    // corrected words: the typed n-best, made again when corrections left two typed sentences or
    // fewer (rebuilding whenever one place was taken cost a per-key p95 of +3.5%, this +1.6%).
    // A sentence pays `near_penalty` for each word that is only the second dictionary word of its letters
    // (translator/sentence_near_homophone_margin lets those into the sentence graph: 充了 beside 冲了, 我妈 beside
    // 我吗). The dictionary's first word keeps its place unless the word model prefers the other by more than that.
    auto near_words = [](const Sentence& sentence) {
      const auto& words = sentence.components();
      return std::count_if(words.begin(), words.end(), [](const DictEntry& word) { return word.near_homophone; });
    };
    // CyIME (learned_evidence.h): a learned word's picks raised its dictionary weight by evidence_bonus. The word
    // model scores the text by its own estimate and knows nothing of the picks, so a share of the bonus is added for
    // every learned word the model has (t9/learned_evidence_share; a word the model lacks is scored by its dictionary
    // weight above, picks included). That is all a learned word gets in the choice of the sentence. The model scores
    // the text whatever its reading, so the bonus is measured from the likelier of the dictionary's weight for this
    // reading and the model's own ln P of the text (LearnedTextBonus).
    const double learned_share = q.translator ? q.translator->learned_evidence_share() : 0.0;
    const double learned_prior = q.translator && q.translator->user_dict()
        ? q.translator->user_dict()->evidence_prior() : 0.0;
    auto learned_bonus = [&](const Sentence& sentence) {
      double bonus = 0;
      if (learned_share > 0 && learned_prior > 0)
        for (const auto& word : sentence.components()) {
          if (!(word.evidence_bonus > 0)) continue;
          const Read read = word_read(word.text);
          const int32_t id = read.id;
          if (id == ::T9NgramModel::kUnseen) continue;
          bonus += cyime::LearnedTextBonus(word.evidence_bonus, word.evidence / learned_prior,
                                           std::max(read.modern, ngram->LogProb(::T9NgramModel::kUnseen, id)));
        }
      return bonus;
    };
    // What the user typed after the same characters (learned_context.h): the user's own share of each word there
    // against the model's estimate of it after the word before, the same rule as where the sentences were made
    // (Poet), which measures it against the dictionary's weight of the word.
    const cyime::LearnedContext* learned_context = q.translator ? q.translator->learned_context() : nullptr;
    if (learned_context && learned_context->empty()) learned_context = nullptr;
    const string learned_before = learned_context ? q.translator->LearnedBefore(q.start) : string();
    auto context_bonus = [&](const Sentence& sentence) {
      double bonus = 0;
      if (!learned_context) return bonus;
      string before = learned_before;
      int32_t prev = ::T9NgramModel::kUnseen;
      for (const auto& word : sentence.components()) {
        const int32_t id = word_id(word.text);
        if (const auto where = learned_context->At(before))
          bonus += cyime::LearnedContext::Bonus(
              where, word.text,
              std::exp(std::max(cyime::ModernWord(word.text), id == ::T9NgramModel::kUnseen ? word.weight : ngram->LogProb(prev, id))));
        before += word.text;
        prev = id;
      }
      return bonus;
    };
    // The word was typed by its initials, and the user means it by them (typed_initials.h).
    auto meant_bonus = [&](const Sentence& sentence) {
      vector<double> parts(sentence.components().size(), 0.0);
      const auto& lengths = sentence.word_lengths();
      if (!learned_context || lengths.size() != parts.size() || sentence.start() < q.start) return parts;
      size_t at = sentence.start() - q.start;
      for (size_t i = 0; i < parts.size(); at += lengths[i++])
        if (sentence.components()[i].code.size() > 1)
          parts[i] = T9MeantGain(learned_context, q, at, at + lengths[i], sentence.components()[i].text);
      return parts;
    };
    auto total = [&](const Sentence& sentence) {
      const auto meant = meant_bonus(sentence);
      return std::accumulate(meant.begin(), meant.end(), 0.0) +
             score(sentence) + rime_weight * sentence.weight() - near_penalty * near_words(sentence) +
             learned_share * learned_bonus(sentence) + context_bonus(sentence);
    };
    // A word learning speaks for by less than this is not given back (KeepUntaught): it would have stood there anyway.
    // A word only learning made is always given back: without it there is no such word to compare.
    constexpr double kTaughtEnough = 0.3, kTaughtWhole = 5.0;
    // What learning puts into `total` word by word, and into the comparison with the built sentences when `is_built`
    // (KeepUntaught).
    auto taught_words = [&](const Sentence& sentence, bool is_built) {
      vector<double> parts;
      const auto meant = meant_bonus(sentence);
      string before = learned_before;
      int32_t prev = ::T9NgramModel::kUnseen;
      for (const auto& word : sentence.components()) {
        const Read read = word_read(word.text);
        double part = meant[parts.size()] + (rime_weight + (is_built ? built_rime_weight : 0.0)) * std::max(0.0, word.evidence_bonus);
        if (learned_share > 0 && learned_prior > 0 && word.evidence_bonus > 0 && read.id != ::T9NgramModel::kUnseen)
          part += learned_share * cyime::LearnedTextBonus(word.evidence_bonus, word.evidence / learned_prior,
                                                          std::max(read.modern, ngram->LogProb(::T9NgramModel::kUnseen, read.id)));
        if (learned_context) {
          if (const auto where = learned_context->At(before))
            part += cyime::LearnedContext::Bonus(
                where, word.text,
                std::exp(std::max(read.modern, read.id == ::T9NgramModel::kUnseen ? word.weight : ngram->LogProb(prev, read.id))));
          before += word.text;
        }
        prev = read.id;
        // One the word model lacks is weighed whole by the dictionary's weight, picks included (score_text, `wholes`).
        if (read.id == ::T9NgramModel::kUnseen) part += std::max(0.0, word.evidence_bonus);
        if (OnlyLearned(word)) part = std::max(part, kTaughtWhole);
        parts.push_back(part);
      }
      return parts;
    };
    deque<an<Sentence>> pool;
    for (const auto& sentence : *sentences)
      if (!corrected(sentence)) pool.push_back(sentence);
    // Sentences through a second dictionary word come on top of the n-best, so they do not count here.
    const auto typed = std::count_if(pool.begin(), pool.end(), [&](const auto& s) { return !near_words(*s); });
    if (typed <= 2 && pool.size() < sentences->size() && sentence_graph && poet) {
      // Spans holding no corrected syllable keep all their words without looking at each one.
      vector<std::pair<size_t, size_t>> corrected_edges;
      for (const auto& from : q.syllables.edges)
        for (const auto& to : from.second)
          for (const auto& spelling : to.second)
            if (spelling.second.is_correction) { corrected_edges.emplace_back(from.first, to.first); break; }
      WordGraph typed;
      for (const auto& from : *sentence_graph)
        for (const auto& to : from.second) {
          const bool clean = std::none_of(corrected_edges.begin(), corrected_edges.end(), [&](const auto& edge) {
            return edge.first >= from.first && edge.second <= to.first;
          });
          auto& bucket = typed[from.first][to.first];
          if (clean) { bucket = to.second; continue; }
          for (const auto& entry : to.second)
            if (!q.IsCorrection(entry->code, to.first, from.first)) bucket.push_back(entry);
        }
      auto remade = poet->MakeSentences(typed, q.syllables.interpreted_length,
                                        q.translator->GetPrecedingText(q.start), max_sentences, cutoff);
      for (auto& sentence : remade) {
        sentence->Offset(q.start);
        sentence->set_syllabifier(q.syllabifier);
      }
      if (exact_sentence && !corrected(exact_sentence)) remade.push_front(exact_sentence);
      if (!remade.empty()) pool = std::move(remade);
    }
    double chosen_score = -std::numeric_limits<double>::infinity();
    // The typed choice is made without the sentences through a second dictionary word, and the corrections below
    // are judged against it as before; the best of those sentences takes the first place only at the end, when
    // no correction did and its score, penalty paid, is still the higher one.
    an<Sentence> near_choice;
    double near_score = -std::numeric_limits<double>::infinity();
    vector<std::pair<double, an<Sentence>>> ranked;
    // Every sentence that reads the letters as typed, with what the engine gave it (for the place rule below).
    vector<std::pair<double, an<Sentence>>> typed_all;
    // 2026-11-29: a sentence read through a fuzzy spelling (模糊音) is chosen only when no sentence reads the letters as
    // typed; otherwise the typed choice leads and the best fuzzy one follows it when it scored higher
    // (xianglingyun: 向凌云, then 像林允). A person who typed the letters right gets what they typed first.
    const bool plain = std::any_of(pool.begin(), pool.end(), [](const auto& s) { return !s->fuzzy_spelling(); });
    for (const auto& sentence : pool) {
      const double value = total(*sentence);
      if (runners_up) ranked.emplace_back(value, sentence);
      if (!sentence->fuzzy_spelling()) typed_all.emplace_back(value, sentence);
      if (plain && sentence->fuzzy_spelling()) {
        if (value > fuzzy_score) { fuzzy_score = value; fuzzy_choice = sentence; }
        continue;
      }
      if (near_words(*sentence)) {
        if (value > near_score) { near_score = value; near_choice = sentence; }
        continue;
      }
      if (value > chosen_score) { chosen_score = value; chosen = sentence; }
    }
    // `built` (t9/model_sentences): whole sentences the caller built with the word model. They are not made from
    // this graph, so they stand beside the pool as the sentences through a second dictionary word do: each word the
    // caller marked pays `near_penalty`, and the best one leads only at the end, the typed choice after it.
    // `built_rime_weight` weighs Rime's own sentence weights into this comparison alone (the typed choice above is
    // made without it).
    // A sentence through a second dictionary word that led while keys arrived (it beats the typed choice) and loses
    // the first place to a built one follows it, before the typed choice: what was first before the pause stays in
    // the menu, second. Not when the built one (or the typed choice) is the same text in other words.
    an<Sentence> near_led;
    // `built_fuzzy` (beside `built`, t9/model_sentences_fuzzy_penalty): how many syllables of each built sentence are
    // read only through a fuzzy spelling (模糊音); each costs `fuzzy_penalty`. Such a sentence guesses that the letters
    // were spelt with an accent: when one leads, the sentence that leads without them (what the comparison chose before
    // they joined) follows it, so a sentence typed right stays in the menu.
    an<Sentence> typed_led;
    if (built) {
      if (near_choice && near_score > chosen_score) near_led = near_choice;
      an<Sentence> typed_choice = near_choice;
      double typed_score = near_score;
      for (size_t i = 0; i < built->size(); ++i) {
        const auto& sentence = (*built)[i];
        const int fuzzy = built_fuzzy && i < built_fuzzy->size() ? (*built_fuzzy)[i] : 0;
        const double cost = built_cost && i < built_cost->size() ? (*built_cost)[i] : 0.0;
        const double value = total(*sentence) + built_rime_weight * (sentence->weight() - chosen->weight()) -
                             fuzzy * fuzzy_penalty - cost;
        if (runners_up) ranked.emplace_back(value, sentence);
        if (!fuzzy) typed_all.emplace_back(value, sentence);
        // 2026-11-29: a built sentence read through a fuzzy spelling does not lead either when a sentence reads the
        // letters as typed; it may follow the typed choice, as the fuzzy ones of the pool do (biedianwoha: 别点我发
        // through h/f led).
        if (fuzzy && plain) {
          if (value > fuzzy_score) { fuzzy_score = value; fuzzy_choice = sentence; }
          continue;
        }
        if (value > near_score) { near_score = value; near_choice = sentence; }
        if (!fuzzy && !(cost > 0) && value > typed_score) { typed_score = value; typed_choice = sentence; }
      }
      if (typed_choice && typed_choice != near_choice && typed_score > chosen_score &&
          typed_choice->text() != near_choice->text() && typed_choice->text() != chosen->text())
        typed_led = typed_choice;
      if (near_led && (near_led == near_choice || near_led->text() == near_choice->text() ||
                       near_led->text() == chosen->text() || (typed_led && near_led->text() == typed_led->text())))
        near_led.reset();
    }
    // What the engine gives the sentence that leads before the corrections are weighed, the neural part left out.
    double lead_engine = near_choice && near_score > chosen_score ? near_score : chosen_score;
    // The sentences the sentence model read besides the one that leads, by both models together, best first: what each is
    // worth over the one that led before it was asked (`read_lead`, worth 0 here).
    // `read_lead`, `read_winner`, `read_chosen`: what led before, what the model put first (perhaps the same one) and the
    // typed choice then; the menu below takes `read_next` only while these still hold (a rule after it
    // may put another sentence first or make another typed choice). The typed choice need not have been read: too unlikely
    // to be, or passed over for what the two models found together, it is not the one they would put next.
    vector<std::pair<double, an<Sentence>>> read_next;
    an<Sentence> read_lead, read_winner, read_chosen;
    // For the menu's second sentence: the same with what holds a misread one back taken off, and the winner's own.
    vector<std::pair<double, an<Sentence>>> read_weighed;
    double read_worth = 0.0;
    // Once the menu's sentences stand, where there are two at most: the best of those read that is not among them goes in
    // when both models together put it within T9ReadNextReach of the first (2027-01-02, tried, not merged: how many
    // sentences the bar lists is the author's to choose). Before, the next best was listed only where the sentence model had
    // changed the first (below); elsewhere the menu went from the first sentence to words.
    const auto list_read_next = [&] {
      if (!read_winner || joint.winner || sentences->empty() || sentences->front()->text() != read_winner->text()) return;
      const auto listed = [&](const string& text) {
        return std::any_of(sentences->begin(), sentences->end(), [&](const an<Sentence>& s) { return s->text() == text; });
      };
      const bool one_more = keep_untaught.untaught && !listed(keep_untaught.untaught->text());  // KeepUntaught puts it in yet
      if (sentences->size() + (one_more ? 1 : 0) > 2) return;
      const auto worth = [&](const string& text) {
        for (const auto& item : read_weighed) if (item.second->text() == text) return item.first;
        return -std::numeric_limits<double>::infinity();
      };
      // 他, 她 and 它 apart is one sentence: which of them stands second has a rule of its own (candidate_policy.cc).
      const auto plain = [](string text) {
        for (const char* other : {"她", "它"})
          for (size_t at = 0; (at = text.find(other, at)) != string::npos; at += 3) text.replace(at, 3, "他");
        return text;
      };
      const string first = plain(sentences->front()->text());
      const string removed = T9TextRemovedAt(kv_opts->use_context ? left_context : string());  // just deleted: not offered again
      for (const auto& item : read_weighed) {
        if (read_worth - item.first > T9ReadNextReach(kv_opts->weight)) return;
        const string& text = item.second->text();
        if (listed(text) || T9BeginsWith(text, removed) || plain(text) == first) continue;
        size_t at = 1;
        while (at < sentences->size() && worth((*sentences)[at]->text()) >= item.first) ++at;
        sentences->insert(sentences->begin() + at, item.second);
        return;
      }
    };
    auto kv_reads = [&](const an<Sentence>& s, bool one_word) {
      if (!s) return false;
      const auto nchars = cyime::SafeDistance(s->text().begin(), s->text().end());
      const int min_c = std::max(4, kv_opts->min_syllables);
      if (nchars < min_c || static_cast<size_t>(nchars) > T9MostCharacters()) return false;
      if (nchars == 4 && !one_word && s->components().size() < 2) return false;
      // A sentence with a learned word was kept from the sentence model ("preserves user-learned entries"): with
      // his dictionary that was 106 of 545 sentences the model could have corrected, and most of the 37 first
      // choices lost. With t9/learned_evidence_prior the picks are in the score the model's gain is added to.
      const bool learned_out = !(q.translator && q.translator->learned_evidence());
      return std::none_of(s->components().begin(), s->components().end(), [&](const DictEntry& w) {
        return (learned_out && w.commit_count > 0) || w.IsPredictiveMatch();
      });
    };
    auto kv_ok = [&](const an<Sentence>& s) { return s && !s->fuzzy_spelling() && kv_reads(s, false); };
    // Which sentence would lead had nothing been learned: the same sums without what learning put in them, of the
    // sentences weighed (`weighed`; `neural`: the sentence model's own score, when it `has_read` them) and of `led` with one
    // of the words learning speaks for most given back. Only where learning speaks for `led`, which stays first.
    struct Untaught { an<Sentence> sentence; double engine, neural; };
    constexpr double kUntaughtReach = 3.0;  // ln units of the sentence model
    const auto keep_second = [&](const an<Sentence>& led, const vector<Untaught>& weighed, bool has_read) {
      if (!learned_context && !(q.translator && q.translator->user_dict())) return;
      // In the second step of a pause in two (T9LeaveRest), so that the first candidate shows no later. Not while a commit
      // waits (it takes the first), nor late in the pause; and the time it takes is not taken from the
      // rules after it, which may still change the first.
      if (T9RestLeft() || T9RefinementAwaited() || T9KeyCame() || !T9SearchHasTime()) return;
      const T9TimeAside aside;
      const auto is_built = [&](const an<Sentence>& s) {
        return built && std::find(built->begin(), built->end(), s) != built->end();
      };
      const auto sum = [](const vector<double>& parts) { return std::accumulate(parts.begin(), parts.end(), 0.0); };
      const auto misread_cost = [&](const Sentence& s) {
        return misread && std::any_of(s.components().begin(), s.components().end(), *misread) ? T9MisreadMargin() : 0.0;
      };
      // How much learning speaks for each word: by its weight, and by what the user's characters add to the sentence
      // model (learned_characters.h).
      const bool led_built = is_built(led);
      vector<double> speaks = taught_words(*led, led_built);
      if (learned_context) {
        string text;
        double before = 0;
        for (size_t i = 0; i < speaks.size(); ++i) {
          text += led->components()[i].text;
          const double here = learned_context->CharacterGain(learned_before, text);
          speaks[i] += kv_opts->weight * T9LearnedCharactersShare() * std::max(0.0, here - before);
          before = here;
        }
      }
      vector<size_t> places;
      for (size_t i = 0; i < speaks.size(); ++i) if (speaks[i] > kTaughtEnough) places.push_back(i);
      if (places.empty()) return;
      std::stable_sort(places.begin(), places.end(), [&](size_t x, size_t y) { return speaks[x] > speaks[y]; });
      if (places.size() > 2) places.resize(2);
      const string removed = T9TextRemovedAt(kv_opts->use_context ? left_context : string());  // just deleted: not offered again
      vector<Untaught> all;
      double led_neural = 0;
      for (const auto& one : weighed) {
        if (one.sentence == led) led_neural = one.neural;
        // A piece only learning made is read whole, at its own weight: a new install has no such piece to compare.
        const auto& pieces = one.sentence->components();
        if (T9BeginsWith(one.sentence->text(), removed) || corrected(one.sentence) || std::any_of(pieces.begin(), pieces.end(), OnlyLearned)) continue;
        all.push_back({one.sentence, one.engine - sum(taught_words(*one.sentence, is_built(one.sentence))) -
                                         misread_cost(*one.sentence), one.neural});
      }
      vector<Untaught> made;
      for (const size_t place : places) {
        if (T9KeyCame()) return;
        for (const auto& other : UntaughtCounterparts(q, *led, sentence_graph, place)) {
          if (T9KeyCame()) return;
          const auto same = [&](const Untaught& u) { return u.sentence->text() == other->text(); };
          if (T9BeginsWith(other->text(), removed) || corrected(other) || (plain && needs_fuzzy(other)) || !kv_ok(other) || misread_cost(*other) > 0 ||
              std::any_of(weighed.begin(), weighed.end(), same) || std::any_of(made.begin(), made.end(), same))
            continue;
          made.push_back({other, total(*other) + (led_built ? built_rime_weight * (other->weight() - chosen->weight()) : 0.0) -
                                     sum(taught_words(*other, led_built)), 0.0});
        }
      }
      std::stable_sort(made.begin(), made.end(), [](const Untaught& x, const Untaught& y) { return x.engine > y.engine; });
      if (made.size() > 3) made.resize(3);
      // The ones not read yet, with the one that leads, so that what the last key adds is measured alike.
      vector<an<Sentence>> ask{led};
      if (!has_read) for (const auto& one : all) if (one.sentence != led) ask.push_back(one.sentence);
      for (const auto& one : made) ask.push_back(one.sentence);
      if (ask.size() > 1) {
        vector<string> texts;
        for (const auto& one : ask) texts.push_back(one->text());
        const string context = kv_opts->use_context ? left_context : string();
        vector<double> read;
        if (!T9ScoreSentencesSync(kv_opts->model, context, texts, &read) || read.size() != ask.size() || !std::isfinite(read[0]))
          return;
        const auto sentence_at = [&](size_t j) -> const Sentence& { return *ask[j]; };
        T9HelpUnreadSentences(kv_opts->model, context, ngram, texts, sentence_at, &read);
        T9WeighLastKey(kv_opts->model, context, q.input, q.start, q.translator ? q.translator->dict() : nullptr, texts,
                       sentence_at, kv_opts->last_key_begun, &read);
        if (!has_read) led_neural = read[0];
        const double same = led_neural - read[0];
        const auto put = [&](Untaught& one) {
          for (size_t j = 0; j < ask.size(); ++j) if (ask[j] == one.sentence) one.neural = read[j] + same;
        };
        if (!has_read) for (auto& one : all) put(one);
        for (auto& one : made) put(one);
      } else if (!has_read) {
        return;
      }
      all.insert(all.end(), made.begin(), made.end());
      an<Sentence> best;
      double best_value = -std::numeric_limits<double>::infinity();
      for (const auto& one : all) {
        const double value = one.engine + kv_opts->weight * one.neural;
        // What reads as nothing beside the one that leads (下一站换成儿高先) is no sentence anybody wants second.
        if (one.neural < led_neural - kUntaughtReach) continue;
        if (std::isfinite(value) && value > best_value) { best_value = value; best = one.sentence; }
      }
      if (!best || best->text() == led->text()) return;
      keep_untaught.taught = led;
      keep_untaught.untaught = best;
    };
    // All-layout post-pause Neural KV Reranking over clean, exact-typed whole sentences (pool + built).
    // Preserves user-learned entries (commit_count > 0) and never lets fuzzy or typo-corrected readings jump exact ones.
    if (T9RefiningSentences() && kv_opts && !kv_opts->model.empty() && T9UsesKvScorer(kv_opts->model)) {
      const an<Sentence> incumbent = (near_choice && near_score > chosen_score) ? near_choice : chosen;
      const double incumbent_score = (near_choice && near_score > chosen_score) ? near_score : chosen_score;
      if (kv_ok(incumbent) && std::isfinite(incumbent_score)) {
        struct Cand { double eng_score; an<Sentence> sent; bool from_near; };
        vector<Cand> cands;
        std::set<string> seen_txt;
        cands.push_back({incumbent_score, incumbent, incumbent == near_choice});
        seen_txt.insert(incumbent->text());

        vector<Cand> others;
        for (const auto& s : pool) {
          if (plain && s->fuzzy_spelling()) continue;
          if (!kv_ok(s) || !seen_txt.insert(s->text()).second) continue;
          others.push_back({total(*s), s, near_words(*s) > 0});
        }
        if (built) {
          for (size_t i = 0; i < built->size(); ++i) {
            const int fz = (built_fuzzy && i < built_fuzzy->size()) ? (*built_fuzzy)[i] : 0;
            if (fz && plain) continue;
            const auto& s = (*built)[i];
            if (!kv_ok(s) || !seen_txt.insert(s->text()).second) continue;
            const double val = total(*s) + built_rime_weight * (s->weight() - chosen->weight()) - fz * fuzzy_penalty -
                               (built_cost && i < built_cost->size() ? (*built_cost)[i] : 0.0);
            others.push_back({val, s, true});
          }
        }
        // The sentences found with the sentence model's help (t9/search_lines) are always among those it chooses from.
        const auto& searched = T9SearchedSentences().sentences;
        const auto found_together = [&](const Cand& c) {
          return std::find(searched.begin(), searched.end(), c.sent->text()) != searched.end();
        };
        std::stable_sort(others.begin(), others.end(), [](const Cand& a, const Cand& b) {
          return a.eng_score > b.eng_score;
        });
        size_t cap = static_cast<size_t>(std::max(2, std::min(28, kv_opts->max_candidates)));
        if (built && !searched.empty()) {
          const auto rest = std::stable_partition(others.begin(), others.end(), found_together);
          cap = static_cast<size_t>(1 + (rest - others.begin())) + T9SearchedSentences().beside;
        }
        for (size_t i = 0; i < others.size() && cands.size() < cap; ++i) {
          cands.push_back(std::move(others[i]));
        }
        const bool skip_by_confidence =
            kv_opts->skip_margin > 0.0 && (!built || searched.empty()) &&
            cands.size() >= 2 && (cands[0].eng_score - cands[1].eng_score) >= kv_opts->skip_margin;
        // Alone, or so far ahead that the sentence model is not asked: that may be learning's doing too.
        if (cands.size() < 2 || skip_by_confidence) {
          vector<Untaught> unread;
          for (size_t j = 0; j < cands.size() && j < 4; ++j)
            unread.push_back({cands[j].sent, cands[j].eng_score, 0.0});
          keep_second(cands[0].sent, unread, false);
        }
        if (cands.size() >= 2 && !skip_by_confidence) {
          vector<string> texts;
          texts.reserve(cands.size());
          for (const auto& c : cands) texts.push_back(c.sent->text());
          vector<double> neural;
          const string kv_ctx = kv_opts->use_context ? left_context : string();
          if (T9ScoreSentencesSync(kv_opts->model, kv_ctx, texts, &neural) &&
              neural.size() == cands.size() && std::isfinite(neural[0])) {
            // What the user typed after the same characters, for the sentence model too (learned_characters.h).
            vector<double> taught_neural = neural;
            T9AddLearnedCharacters(learned_context, learned_before, texts, &neural);
            for (size_t j = 0; j < neural.size(); ++j) taught_neural[j] = neural[j] - taught_neural[j];
            T9HelpUnreadSentences(kv_opts->model, kv_opts->use_context ? left_context : string(), ngram, texts, [&](size_t j) -> const Sentence& { return *cands[j].sent; }, &neural);
            const auto last_key = T9WeighLastKey(kv_opts->model, kv_ctx, q.input, q.start, q.translator ? q.translator->dict() : nullptr, texts,
                                                 [&](size_t j) -> const Sentence& { return *cands[j].sent; }, kv_opts->last_key_begun, &neural);
#if defined(CYIME_T9_WORK_COUNTERS)
            for (size_t j = 0; j < cands.size(); ++j)
              T9DumpSentence(q.input, j, cands[j].eng_score, 0.0, neural[j], *cands[j].sent);
#endif
            // Read right goes before misread: the sentence model alone liked 暂停 for 展厅 by more than the margin.
            const auto has_misread = [&](const Sentence& s) {
              return misread && std::any_of(s.components().begin(), s.components().end(), *misread);
            };
            const bool lead_misread = has_misread(*cands[0].sent);
            const auto held_back = [&](size_t j) {
              return (static_cast<int>(has_misread(*cands[j].sent)) - static_cast<int>(lead_misread)) * T9MisreadMargin();
            };
            vector<std::pair<an<Sentence>, double>> weighed;
            for (size_t j = 0; j < cands.size(); ++j)
              if (std::isfinite(neural[j]) && !corrected(cands[j].sent))
                weighed.emplace_back(cands[j].sent, cands[j].eng_score + kv_opts->weight * neural[j] - held_back(j));
            T9NoteWeighed(q, left_context, std::move(weighed), misread ? *misread : std::function<bool(const DictEntry&)>(),
                          kT9ReadRightReach * kv_opts->weight, T9MisreadMargin());
            size_t win = 0;
            double best_gain = kv_opts->margin;
            for (size_t j = 1; j < cands.size(); ++j) {
              if (!std::isfinite(neural[j])) continue;
              const double gain = (cands[j].eng_score - cands[0].eng_score) +
                                  kv_opts->weight * (neural[j] - neural[0]) - held_back(j);
              if (gain > best_gain && T9KeepsLearnedNames(*cands[0].sent, *cands[j].sent, ngram)) { best_gain = gain; win = j; }
            }
            {  // The best few once more by the second model (T9ChooseWithSecond), from the same gains.
              vector<double> gains(cands.size(), std::numeric_limits<double>::quiet_NaN());
              vector<char> learned(cands.size(), 0);
              gains[0] = kv_opts->margin;
              const bool legacy_learned_out = !(q.translator && q.translator->learned_evidence());
              for (size_t j = 1; j < cands.size(); ++j)
                if (std::isfinite(neural[j]) && T9KeepsLearnedNames(*cands[0].sent, *cands[j].sent, ngram))
                  gains[j] = (cands[j].eng_score - cands[0].eng_score) + kv_opts->weight * (neural[j] - neural[0]) - held_back(j);
              if (T9SecondWanted(kv_opts->model))
                T9KeepLearnedFromSecond(learned_context, texts, win,
                                        [&](size_t j) -> const vector<DictEntry>& { return cands[j].sent->components(); },
                                        &gains, &learned, T9TextRemovedAt(kv_ctx), legacy_learned_out);
              const size_t second = T9ChooseWithSecond(kv_opts->model, kv_ctx, texts, gains, learned, win, &last_key);
              // A sentence the second model puts first takes the first place as one today's choice puts there does.
              if (second != win) { win = second; best_gain = std::max(gains[win], kv_opts->margin); }
            }
            // The sentence that would lead had nothing been learned, for the second place (KeepUntaught).
            {
              vector<Untaught> read;
              for (size_t j = 0; j < cands.size(); ++j)
                if (std::isfinite(neural[j]))
                  read.push_back({cands[j].sent, cands[j].eng_score, neural[j] - taught_neural[j]});
              keep_second(cands[win].sent, read, true);
            }
            read_lead = incumbent;
            read_winner = cands[win].sent;
            if (!T9BeginsWith(read_winner->text(), T9TextRemovedAt(kv_ctx))) keep_untaught.read = read_winner;  // not one just deleted
            read_chosen = chosen;
            for (size_t j = 0; read_lead && j < cands.size(); ++j)
              if (j != win && std::isfinite(neural[j]) && (!j || T9KeepsLearnedNames(*cands[0].sent, *cands[j].sent, ngram)))
                read_next.emplace_back(cands[j].eng_score - cands[0].eng_score + kv_opts->weight * (neural[j] - neural[0]),
                                       cands[j].sent);
            std::stable_sort(read_next.begin(), read_next.end(), [](const auto& a, const auto& b) { return a.first > b.first; });
            const auto weighed_worth = [&](size_t j) {
              return cands[j].eng_score - cands[0].eng_score + kv_opts->weight * (neural[j] - neural[0]) - held_back(j);
            };
            read_worth = weighed_worth(win);
            for (size_t j = 0; j < cands.size(); ++j)
              if (j != win && std::isfinite(neural[j]) && (!j || T9KeepsLearnedNames(*cands[0].sent, *cands[j].sent, ngram)))
                read_weighed.emplace_back(weighed_worth(j), cands[j].sent);
            std::stable_sort(read_weighed.begin(), read_weighed.end(), [](const auto& a, const auto& b) { return a.first > b.first; });
            if (win > 0) {
              // Promote KV winner into near_choice slot so existing incumbent remains runner-up behind it!
              near_choice = cands[win].sent;
              near_score = chosen_score + best_gain + 1e-3;
              lead_engine = cands[win].eng_score;
              if (incumbent != chosen && incumbent->text() != near_choice->text() && incumbent->text() != chosen->text()) {
                near_led = incumbent;
              }
            }
            if (runners_up) {
              for (auto& rk : ranked) {
                for (size_t j = 0; j < cands.size(); ++j) {
                  if (std::isfinite(neural[j]) && rk.second->text() == cands[j].sent->text()) {
                    rk.first = cands[j].eng_score + kv_opts->weight * (neural[j] - neural[0]) +
                               (j == win && win > 0 ? 50.0 : 0.0);
                    break;
                  }
                }
              }
            }
          }
        }
      }
    }
    // Which word leads after the text before it (learned_context.h, Leads; 2026-12-23). The menu asks this for a
    // word that reads all the letters (PreferInContext) and nine keys ask it for a word inside a sentence
    // (t9_joint_decoder.cc, 2026-12-22); a sentence typed in letters did not: there a place counted only through
    // LearnedBonus in the sentence's weight (priors of 300 and 1000 choices, the rule for a word against the other
    // ways to cut a sentence), and the sentence model, which knows nothing of what the user typed, had the last
    // word. Host replay, a word picked by hand twice after the same two characters, then another sentence with
    // them: where the models were sure of the other word of these letters it still led (26 keys 3 of 10 readings,
    // 14 keys 5 of 11). Now the choices made at the place decide between the sentences that differ from the leading
    // one in one word: each has its share among them by the engine's scores, the choices made after the characters
    // before the word are added, and the one with the most leads. Only the leader moves, the sentence it passes
    // follows it, and where nothing was typed after these characters nothing changes.
    // The same text comes cut in several ways (the n-best holds 权 and 力 where the word 权力 is the second word of
    // its letters; the first dictionary word of a span may be a phrase, 这个世界, where another sentence has 这个 and
    // a word), and a place holds a word as it was cut when it was typed. So two stretches are asked about. The
    // shortest that holds every character that differs and begins and ends between words in both sentences: what
    // either sentence records there when it is typed is a choice at this same place. And, when one sentence has
    // the characters before the word and the word as one phrase (这个世界 against 这个 and 师姐), each sentence's
    // own whole words from where the later one begins: what was typed of the word after the characters before it
    // counts, and what was typed anywhere of the phrase made of those characters and the word (typing 这个世界 is
    // a choice of 世界 after 这个). So a choice made one way can be made back the other way, whichever way the
    // sentence picked is cut.
    if (const cyime::LearnedContext* places = q.translator ? q.translator->learned_context() : nullptr;
        places && !places->empty() && typed_all.size() > 1) {
      const an<Sentence> lead = near_choice && near_score > chosen_score ? near_choice : chosen;
      // Byte offsets of the characters of a sentence's text, the end included, and which of them begin a word.
      struct Cut { vector<size_t> at; vector<bool> word; };
      const auto cut_of = [](const Sentence& sentence) {
        Cut cut;
        const string& text = sentence.text();
        for (size_t i = 0; i < text.size(); ++i)
          if ((static_cast<unsigned char>(text[i]) & 0xC0) != 0x80) cut.at.push_back(i);
        cut.at.push_back(text.size());
        cut.word.assign(cut.at.size(), false);
        size_t bytes = 0;
        for (const auto& word : sentence.components()) {
          const auto begins = std::lower_bound(cut.at.begin(), cut.at.end(), bytes);
          if (begins != cut.at.end() && *begins == bytes) cut.word[begins - cut.at.begin()] = true;
          bytes += word.text.size();
        }
        if (bytes == text.size()) cut.word.back() = true;
        return cut;
      };
      const string& lead_text = lead->text();
      const Cut lead_cut = cut_of(*lead);
      const size_t chars = lead_cut.at.size() - 1;
      // By the characters [from, to) of the word: the sentences with another word there.
      struct Other { double value; an<Sentence> sentence; string word; };
      std::map<std::pair<size_t, size_t>, vector<Other>> others;
      for (const auto& item : typed_all) {
        const string& text = item.second->text();
        if (item.second == lead || text == lead_text) continue;
        const Cut cut = cut_of(*item.second);
        if (cut.at.size() != lead_cut.at.size() || !cut.word.back() || !lead_cut.word.back()) continue;
        const auto same = [&](size_t i) {
          return lead_text.compare(lead_cut.at[i], lead_cut.at[i + 1] - lead_cut.at[i], text, cut.at[i],
                                   cut.at[i + 1] - cut.at[i]) == 0;
        };
        size_t first = 0, last = chars;  // the characters that differ are in [first, last)
        while (first < chars && same(first)) ++first;
        while (last > first && same(last - 1)) --last;
        const auto put = [&](size_t from, size_t to) {
          const string word = text.substr(cut.at[from], cut.at[to] - cut.at[from]);
          auto& group = others[{from, to}];
          const auto seen =
              std::find_if(group.begin(), group.end(), [&](const Other& other) { return other.word == word; });
          if (seen == group.end()) group.push_back({item.first, item.second, word});
          else if (item.first > seen->value) *seen = {item.first, item.second, word};
        };
        // Where both sentences have a word boundary on either side: one of them may have the word in parts (权 and
        // 力 against 权利), and what was typed there was the word, after the characters before it.
        size_t both_from = first, both_to = last;
        while (both_from > 0 && !(lead_cut.word[both_from] && cut.word[both_from])) --both_from;
        while (both_to < chars && !(lead_cut.word[both_to] && cut.word[both_to])) ++both_to;
        if (both_from > 0) put(both_from, both_to);
        // Each sentence's own whole words, from where the later stretch begins, when the other stretch is one
        // phrase that begins earlier (这个世界 against 这个 and 师姐).
        size_t lead_begins = first, begins = first, lead_ends = last, ends = last;
        while (lead_begins > 0 && !lead_cut.word[lead_begins]) --lead_begins;
        while (begins > 0 && !cut.word[begins]) --begins;
        while (lead_ends < chars && !lead_cut.word[lead_ends]) ++lead_ends;
        while (ends < chars && !cut.word[ends]) ++ends;
        const size_t from = std::max(lead_begins, begins), to = ends;
        if (lead_ends != ends || from == 0 || lead_begins == begins) continue;
        const auto one_word = [](const Cut& c, size_t a, size_t b) {
          for (size_t i = a + 1; i < b; ++i)
            if (c.word[i]) return false;
          return true;
        };
        if (!one_word(lead_begins < from ? lead_cut : cut, std::min(lead_begins, begins), to)) continue;
        put(from, to);
      }
      const string learned_before = others.empty() ? string() : q.translator->LearnedBefore(q.start);
      for (const auto& group : others) {
        const size_t from = lead_cut.at[group.first.first], to = lead_cut.at[group.first.second];
        const auto where = places->At(learned_before + lead_text.substr(0, from));
        const string before = learned_before + lead_text.substr(0, from);
        const string lead_word = lead_text.substr(from, to - from);
        vector<string> words{lead_word};
        vector<double> shares{1.0};
        for (const Other& other : group.second) {
          words.push_back(other.word);
          shares.push_back(std::exp(other.value - lead_engine));
        }
        vector<double> one, two;
        for (const string& word : words) {
          one.push_back(cyime::LearnedContext::Amount(where.one, word));
          two.push_back(cyime::LearnedContext::Amount(where.two, word));
        }
        if (std::all_of(one.begin(), one.end(), [](double n) { return n <= 0; }) &&
            std::all_of(two.begin(), two.end(), [](double n) { return n <= 0; }))
          continue;  // nothing was typed here of any of these words
        // A phrase made of the characters before the word and the word (这个世界, 个世界) typed anywhere is the same
        // choice, recorded under the phrase: whichever way the sentence that was picked was cut, it counts.
        {
          size_t one_back = before.size(), two_back = before.size();
          const auto back = [&](size_t at) {
            if (at == 0) return at;
            size_t start = at - 1;
            while (start > 0 && (static_cast<unsigned char>(before[start]) & 0xC0) == 0x80) --start;
            return (static_cast<unsigned char>(before[start]) & 0x80) ? start : at;  // letters and marks do not count
          };
          one_back = back(before.size());
          two_back = one_back < before.size() ? back(one_back) : one_back;
          for (size_t w = 0; w < words.size(); ++w) {
            if (one_back < before.size()) one[w] += places->TypedAnywhere(before.substr(one_back) + words[w]);
            if (two_back < one_back) {
              const double typed = places->TypedAnywhere(before.substr(two_back) + words[w]);
              one[w] += typed;
              two[w] += typed;
            }
          }
        }
        const size_t model = std::max_element(shares.begin(), shares.end()) - shares.begin();
        double sum = 0;
        for (auto& share : shares) sum += share = std::min(share, 1.0);
        for (auto& share : shares) share /= sum;
        const size_t leads = cyime::LearnedContext::Leads(one, two, shares);
        if (!leads && !model) continue;  // the scores alone and the choices made here agree
        if (leads) {
          const Other& winner = group.second[leads - 1];
          if (lead != chosen && lead_text != chosen->text() && lead_text != winner.sentence->text()) near_led = lead;
          near_choice = winner.sentence;
          near_score = std::max(chosen_score, near_score) + 1e-3;
          lead_engine = winner.value;
          if (near_led && (near_led->text() == near_choice->text() || near_led->text() == chosen->text()))
            near_led.reset();
          if (typed_led && typed_led->text() == near_choice->text()) typed_led.reset();
          for (auto& rk : ranked)
            if (rk.second->text() == near_choice->text()) rk.first += 100.0;
        }
        break;
      }
    }
    if (fuzzy_choice && !(fuzzy_score > std::max(chosen_score, near_score))) fuzzy_choice.reset();
    if (runners_up) {
      std::stable_sort(ranked.begin(), ranked.end(), [](const auto& a, const auto& b) { return a.first > b.first; });
      runners_up->clear();
      for (const auto& item : ranked) runners_up->emplace_back(ranked.front().first - item.first, item.second);
    }
    // t9/touch_joint_weight: the letters as typed and every reading of the taps that lies near them are weighed by one
    // score, the engine's (words and dictionary) + the sentence model's - what the touch points say against the
    // reading. The rules below take one correction at a time against the typed sentence, by the engine's score alone,
    // and never see the sentences the word model builds through several slips (`fixes`). Letters that read in full keep
    // the first place unless a correction is better by touch_read_margin, so a sentence typed right stays first; where
    // no reading wins, or the best is too short for the sentence model, the rules below decide as before.
    if (fixes && kv_opts && kv_opts->touch_weight > 0 && !kv_opts->model.empty() && T9UsesKvScorer(kv_opts->model)) {
      const an<Sentence> lead = near_choice && near_score > chosen_score ? near_choice : chosen;
      struct Reading {
        an<Sentence> sentence;
        double score;
      };
      vector<Reading> readings;
      std::set<string> seen{lead->text()};
      // A second key left out, one too many or pair swapped (2026-12-26): what t9/pause_edit_doubt takes hardly counts here,
      // and without more to pay two of them turned a sentence with one, put right already, into another (您 into 你).
      constexpr double kSecondEdit = 6.0;
      auto weigh = [&](const an<Sentence>& sentence, double engine) {
        const auto read = ReadSlips(q.syllables, sentence->code(), sentence->start() - q.start, sentence->end() - q.start);
        return engine - kv_opts->touch_weight * read.cost - kv_opts->touch_slip * read.slips - kSecondEdit * std::max(0, read.edits - 1);
      };
      auto add = [&](const an<Sentence>& sentence) {
        if (sentence->end() != lead->end() || sentence->fuzzy_spelling() || !corrected(sentence)) return;
        const double score = weigh(sentence, total(*sentence));
        if (!std::isfinite(score)) return;
        // Rime's own sentence and the decoder's may be the same text, each with the weight of its own scale: the better counts
        // (2026-12-26). The first come did, Rime's, and the right one lost several units to readings only the decoder had.
        if (seen.insert(sentence->text()).second) { readings.push_back({sentence, score}); return; }
        for (auto& reading : readings)
          if (reading.sentence->text() == sentence->text() && score > reading.score) reading = {sentence, score};
      };
      for (const auto& sentence : *sentences) add(sentence);
      for (const auto& sentence : *fixes) add(sentence);
      std::stable_sort(readings.begin(), readings.end(),
                       [](const Reading& a, const Reading& b) { return a.score > b.score; });
      // Where no sentence reads the letters as typed the one that leads is a correction itself, which nothing above scored:
      // it is weighed like the others here (2026-12-26; before, the readings were not looked at, just where a slip or a swap
      // was plain: hbdusrgv kept 印度算贵, though 还不算贵 had been found).
      const double lead_score = weigh(lead, std::isfinite(lead_engine) || !corrected(lead) ? lead_engine : total(*lead));
      // The sentence model hardly ever makes up for a best reading further behind than this (typed right, most are).
      constexpr double kOutOfReach = 10.0;
      if (!readings.empty() && std::isfinite(lead_score) && readings.front().score > lead_score - kOutOfReach &&
          kv_ok(lead) && kv_ok(readings.front().sentence)) {
        const double margin = corrected(lead) ? 0.0
                              : TypedReadsInFull(q.syllables) ? kv_opts->touch_read_margin
                                                              : kv_opts->touch_margin;
        // Double pinyin with a key over is how every other pause in the middle of a sentence looks: the first key of a
        // syllable. A sentence with a key left out or one too many has to be better by as much as one that reads in full asks
        // for (2026-12-26).
        const bool key_over = keys_per_syllable > 1 && q.syllables.interpreted_length % keys_per_syllable;
        // So does any other slip where the keys before that one read as typed (2026-12-28): with 「双拼邻键纠错」 off, as it is
        // for nearly everybody, slips are looked for since then, and 9 of 435 right halves of a sentence were given up for one.
        const bool half_typed = key_over && !corrected(lead) && TypedReadsInFull(q.syllables, 1);
        const double edit_margin = corrected(lead) ? kv_opts->touch_margin : kv_opts->touch_read_margin;
        vector<string> texts{lead->text()};
        vector<Reading> weighed;
        const size_t cap = static_cast<size_t>(std::max(2, std::min(28, kv_opts->max_candidates)));
        for (const auto& reading : readings) {
          if (texts.size() >= cap) break;
          if (!kv_ok(reading.sentence)) continue;
          texts.push_back(reading.sentence->text());
          weighed.push_back(reading);
        }
        vector<double> neural;
        if (T9ScoreSentencesSync(kv_opts->model, kv_opts->use_context ? left_context : string(), texts, &neural) &&
            neural.size() == texts.size() && std::isfinite(neural[0])) {
          T9AddLearnedCharacters(learned_context, learned_before, texts, &neural);
          T9HelpUnreadSentences(kv_opts->model, kv_opts->use_context ? left_context : string(), ngram, texts,
                                [&](size_t j) -> const Sentence& { return j ? *weighed[j - 1].sentence : *lead; }, &neural);
          an<Sentence> winner, second;
          double best_gain = margin;
          // Better, but not by enough to pass what the letters spell: second, one tap away (2026-12-31). It was nowhere in the menu, and
          // the whole sentence had to be typed again. Nine keys always did so (t9_joint_decoder.cc). Not one that wins by less than
          // the sentence model finding it e times as likely. The numbers are in tools/ime_lab/touch_sim/README.md.
#if defined(CYIME_T9_WORK_COUNTERS)
          // Host comparisons only: CYIME_SLIP_SECOND times the weight, 99: never second, as before.
          static const double share = [] { const char* v = std::getenv("CYIME_SLIP_SECOND"); return v ? std::atof(v) : 1.0; }();
#else
          constexpr double share = 1.0;
#endif
          double second_gain = share * kv_opts->weight;
          vector<double> gains(weighed.size(), -std::numeric_limits<double>::infinity());
          for (size_t j = 0; j < weighed.size(); ++j) {
            if (!std::isfinite(neural[j + 1])) continue;
            double gain = weighed[j].score - lead_score + kv_opts->weight * (neural[j + 1] - neural[0]);
            if (key_over) {
              const auto& sentence = *weighed[j].sentence;
              if (half_typed ||
                  ReadSlips(q.syllables, sentence.code(), sentence.start() - q.start, sentence.end() - q.start).edits)
                gain -= std::max(0.0, edit_margin - margin);
            }
            gains[j] = gain;
            if (gain > std::min(best_gain, second_gain) &&
                T9KeepsLearnedNames(*lead, *weighed[j].sentence, ngram, !corrected(lead))) {
              if (gain > best_gain) { best_gain = gain; winner = weighed[j].sentence; }
              if (gain > second_gain) { second_gain = gain; second = weighed[j].sentence; }
            }
          }
          if (!winner && second && !corrected(lead)) {
            SlipSecond& put = SlipSecondHere();
            put.sentence = second;
            for (const auto& s : {typed_led, near_led, read_lead, chosen})
              if (s) put.led.insert(s->text());
          }
          // One of them leads: the next best goes behind what led (2026-12-31). The keys then hardly read, and what they spell filled the
          // menu, while the reading that was meant, one syllable off the first, was nowhere in it (快递地址改成新加的, 新家的).
#if defined(CYIME_T9_WORK_COUNTERS)
          static const bool offer_next = [] { const char* v = std::getenv("CYIME_SLIP_NEXT"); return !v || std::atoi(v); }();
#else
          constexpr bool offer_next = true;
#endif
          if (winner && offer_next) {
            an<Sentence> next;
            double next_gain = kv_opts->weight;
            const string removed = T9TextRemovedAt(kv_opts->use_context ? left_context : string());  // just deleted: not offered again
            for (size_t j = 0; j < weighed.size(); ++j)
              if (gains[j] > next_gain && weighed[j].sentence != winner && weighed[j].sentence->text() != removed &&
                  T9KeepsLearnedNames(*lead, *weighed[j].sentence, ngram, !corrected(lead))) {
                next_gain = gains[j];
                next = weighed[j].sentence;
              }
            if (next) {
              SlipSecond& put = SlipSecondHere();
              put.sentence = next;
              for (const auto& s : {lead, typed_led, near_led, read_lead, chosen})
                if (s) put.led.insert(s->text());
            }
          }
          if (winner) {
            // The rules below go on: the sentence that led at the key, itself perhaps a correction, follows this one
            // (2026-12-23, as in the shared desktop engine 6c26137: before, the menu kept only this one, the lead and the
            // typed choice, and a correction a rule below had put first while typing vanished under the eyes).
            if (stray_decided) *stray_decided = true;
            joint.winner = winner;
          }
        }
      }
    }
    // 模糊音 (2026-12-25). Somebody who turned it on because zh and z sound alike to them types the wrong one often, and the
    // letters nearly always still read as something, so the rule above (a sentence that reads the letters as typed leads)
    // gave them the wrong sentence every time (xiaofeisuipin: 消费岁品, never 消费水平). Once the typing stops, the best
    // sentences through fuzzy spellings are weighed by both models against the one that leads: each fuzzy syllable costs
    // `fuzzy_slip` and the sum has to be better by a margin, so that letters typed right keep the first place. What led
    // follows it. Public dialogue (tools/ime_lab/public_eval/fuzzy.py): DEVELOPMENT.md「开着模糊音的整句」.
    if (!joint.winner && T9RefiningSentences() && kv_opts && kv_opts->user_fuzzy && !kv_opts->model.empty() &&
        T9UsesKvScorer(kv_opts->model)) {
      const an<Sentence> lead = near_choice && near_score > chosen_score ? near_choice : chosen;
      struct Reading {
        an<Sentence> sentence;
        double engine, cost;
      };
      vector<Reading> readings;
      // What the fuzzy syllables of a sentence cost it.
      const auto pays = [&](const an<Sentence>& s) {
        constexpr double kParticle = 8.0;  // TypedByHeart
        vector<double> cost(s->code().size(), kv_opts->fuzzy_slip);
        const string& text = s->text();
        if (text.size() == 3 * cost.size())
          for (size_t i = 0; i < cost.size(); ++i)
            if (cyime::TypedByHeart(text.substr(3 * i, 3))) cost[i] = std::max(cost[i], kParticle);
        return FuzzyCost(q.syllables, s->code(), cost, s->start() - q.start, s->end() - q.start);
      };
      double lead_score = lead_engine;
      if (kv_reads(lead, false) && std::isfinite(lead_engine)) {
        if (lead->fuzzy_spelling())
          if (const double paid = pays(lead); std::isfinite(paid)) lead_score -= paid;
        std::set<string> seen{lead->text()};
        const auto add = [&](const an<Sentence>& s, double engine) {
          if (s->end() != lead->end() || !kv_reads(s, true) || !std::isfinite(engine) || seen.count(s->text())) return;
          const double paid = pays(s);
          if (!(paid > 0) || !std::isfinite(paid)) return;
          seen.insert(s->text());
          readings.push_back({s, engine, paid});
        };
        for (const auto& s : pool)
          if (s->fuzzy_spelling()) add(s, total(*s));
        if (built && built_fuzzy)
          for (size_t i = 0; i < built->size() && i < built_fuzzy->size(); ++i)
            if ((*built_fuzzy)[i] > 0)
              add((*built)[i], total(*(*built)[i]) + built_rime_weight * ((*built)[i]->weight() - chosen->weight()));
      }
      std::stable_sort(readings.begin(), readings.end(),
                       [](const Reading& a, const Reading& b) { return a.engine - a.cost > b.engine - b.cost; });
      constexpr size_t kRead = 12;
      if (readings.size() > kRead) readings.resize(kRead);
      if (!readings.empty()) {
        vector<string> texts{lead->text()};
        for (const auto& reading : readings) texts.push_back(reading.sentence->text());
        vector<double> neural;
        if (T9ScoreSentencesSync(kv_opts->model, kv_opts->use_context ? left_context : string(), texts, &neural) &&
            neural.size() == texts.size() && std::isfinite(neural[0])) {
          T9AddLearnedCharacters(learned_context, learned_before, texts, &neural);
          T9HelpUnreadSentences(kv_opts->model, kv_opts->use_context ? left_context : string(), ngram, texts,
                                [&](size_t j) -> const Sentence& { return j ? *readings[j - 1].sentence : *lead; }, &neural);
#if defined(CYIME_T9_WORK_COUNTERS)
          T9DumpSentence(q.input, 200, lead_engine, 0.0, neural[0], *lead);
          for (size_t j = 0; j < readings.size(); ++j)
            T9DumpSentence(q.input, 201 + j, readings[j].engine, readings[j].cost, neural[j + 1], *readings[j].sentence);
#endif
          double best_gain = kv_opts->fuzzy_margin * kv_opts->weight, winner_score = 0;
          for (size_t j = 0; j < readings.size(); ++j) {
            if (!std::isfinite(neural[j + 1])) continue;
            const double gain =
                readings[j].engine - readings[j].cost - lead_score + kv_opts->weight * (neural[j + 1] - neural[0]);
            if (gain > best_gain && T9KeepsLearnedNames(*lead, *readings[j].sentence, ngram, false)) {
              best_gain = gain;
              joint.winner = readings[j].sentence;
              winner_score = readings[j].engine - readings[j].cost;
            }
          }
          // The rules below may still put a corrected sentence first, weighed against the typed one alone.
          if (joint.winner)
            for (const auto& s : *sentences) {
              if (!corrected(s)) continue;
              const string marks = s->correction_marks();
              const double slips = static_cast<double>(std::max<std::ptrdiff_t>(1, std::count(marks.begin(), marks.end(), '=')));
              if (total(*s) - slip_margin * slips > winner_score) joint.behind.insert(s->text());
            }
        }
      }
    }
    // With stray initials (Syllabifier::MarkStrayInitials) the typed reading stands only through initials weighed as
    // slips, so the corrected n-best is chosen by the word model too and leads (清晨 over 清真 in 是清晨的一杯).
    if (q.syllables.cyime_stray_initials && q.enable_correction && !slip_only) {
      // t9/extra_corrections_pay_margin: every correction after a sentence's first costs `slip_margin` here too.
      // Without it a sentence that also left out a letter pressed twice led for being a word shorter
      // (nizhdjia...butinghuaa: 不听话 over 不听话啊; burannixanle: 不然闲了 over 不然你惨了).
      const bool pay = slip_margin > 0 && q.translator && q.translator->extra_corrections_pay_margin();
      an<Sentence> fixed;
      double fixed_score = -std::numeric_limits<double>::infinity();
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence)) continue;
        double value = total(*sentence);
        if (pay) {
          const string marks = sentence->correction_marks();
          value -= slip_margin * (std::max<std::ptrdiff_t>(0, std::count(marks.begin(), marks.end(), '=') - 1) +
                                  (needs_fuzzy(sentence) && !needs_fuzzy(chosen) ? 1 : 0));
        }
        if (value > fixed_score) { fixed_score = value; fixed = sentence; }
      }
      // t9/stray_correction_margin (ln units, on the scheme's own translator): the corrected sentence leads only when
      // its score beats the typed choice's by this much. A word typed by its initials inside a sentence of full pinyin
      // also leaves stray initials, and the corrected reading of them led it whatever the word model said. Unset: the
      // corrected sentence always leads, as before.
      const double margin = q.translator ? q.translator->stray_correction_margin()
                                         : -std::numeric_limits<double>::infinity();
      if (stray_decided && std::isfinite(margin)) *stray_decided = true;
      if (fixed && fixed_score > chosen_score + margin) {
        sentences->clear();
        sentences->push_back(fixed);
        sentences->push_back(chosen);
        return;
      }
    }
    // A slip in the last syllable (nihso, jintisn, xiexir, nihap): the typed letters only read as abbreviations
    // (你受, 近体是你, 歇息人), which MarkStrayInitials leaves alone because the last syllable may still be typed.
    // The corrected sentence leads when the typed letters cannot be read in full, its corrections are all in a
    // last word of three letters or more, and it beats the typed choice by `tail_correction_margin`
    // (t9/tail_correction_margin, ln units; 0 keeps the typed reading first as before). The typed choice follows.
    if (tail_correction_margin > 0 && q.enable_correction && std::isfinite(chosen_score) && !corrected(chosen) &&
        !TypedReadsInFull(q.syllables)) {
      an<Sentence> tail;
      double tail_score = -std::numeric_limits<double>::infinity();
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence) || !CorrectedOnlyAtTail(q, *sentence)) continue;
        const double value = total(*sentence);
        if (value > tail_score) { tail_score = value; tail = sentence; }
      }
      if (tail && tail_score > chosen_score + tail_correction_margin) {
        sentences->clear();
        sentences->push_back(tail);
        sentences->push_back(chosen);
        return;
      }
    }
    // A slip anywhere in a sentence (2026-11-13, nichifanoema: 你吃饭哦饿吗 led 你吃饭了吗). Pinyin is dense, so the
    // letters of a slip nearly always still read as something and the typed reading kept the first place whatever it
    // said. A corrected sentence among Rime's n-best now leads when the word model finds it more likely than the
    // typed choice by `slip_margin` for every corrected syllable (t9/slip_correction_margin, ln units; 0: off).
    // The typed choice follows.
    // 2026-11-29: the correction is weighed against the typed sentence nearest to it, not only against the typed
    // choice of the n-best. The n-best is made from each span's first dictionary words, so the sentence the letters
    // spell as typed was often missing, and a correction then beat a typed choice that was nonsense (nageshunimaidaoleba:
    // 那个是你买到了吧 corrects shu to shi; the typed choice was 那个数你买倒了吧, 那个书你买到了吧 never made). Before a
    // correction leads, each of its runs of corrected words is replaced by typed words over the same letters (one
    // word or two); the best such sentence joins the typed choice, and the correction leads only if it still wins by
    // the margin. A correctly typed sentence keeps the first place and a slip is still corrected, without trading one
    // for the other.
    if (slip_margin > 0 && q.enable_correction && std::isfinite(chosen_score) && !corrected(chosen)) {
      const bool typed_reads_in_full = TypedReadsInFull(q.syllables);
      auto slips_of = [&](const an<Sentence>& sentence) {
        const string marks = sentence->correction_marks();
        double slips = static_cast<double>(std::max<std::ptrdiff_t>(1, std::count(marks.begin(), marks.end(), '=')));
        // Touch points change what a corrected syllable counts for (TouchSlipAdjustment).
        bool lined_up = false;
        const double touch = TouchSlipAdjustment(q.syllables, sentence->code(), sentence->start() - q.start,
                                                 sentence->end() - q.start, &lined_up);
        // A tap near the border makes a slip cheaper only where the typed letters do not read in full: letters that
        // read may have been typed right (他 11-29: typed right stays first), so there a correction pays at least the
        // fixed margin, and more for a key hit in its middle.
        if (lined_up) slips = std::max(0.0, slips + (typed_reads_in_full ? std::max(0.0, touch) : touch));
        return slips + (needs_fuzzy(sentence) && !needs_fuzzy(chosen) ? 1 : 0);
      };
      const bool chosen_fuzzy = needs_fuzzy(chosen);
      // What the sentence model put first has the old typed choice's score and what it gained by; the typed choice may rise
      // here, and is to pass that sentence's own score by the engine then.
      if (near_choice && near_score > chosen_score && std::isfinite(lead_engine)) near_score = std::max(near_score, lead_engine);
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence) || total(*sentence) - slip_margin * slips_of(sentence) <= chosen_score) continue;
        for (const auto& typed : TypedCounterparts(q, *sentence, sentence_graph)) {
          if (corrected(typed) || (!chosen_fuzzy && needs_fuzzy(typed))) continue;
          const double value = total(*typed);
          if (value > chosen_score) { chosen_score = value; chosen = typed; }
        }
      }
      // 2026-12-14 (14 keys, tablet gi7): a corrected sentence that does not lead by the margin was dropped from the
      // menu altogether, so a slip onto the key above, below or beside was lost even in the expanded candidates
      // (4,812 one-slip sentences of tune-1127 with the measured keys: the target nowhere in the first 30 for 44%).
      // The best of them now follows the typed choice instead; the typed choice still leads. Same sentences, same
      // scores, nothing more is built: one-slip target in the first 5 55.9% -> 62.7%, typed right unchanged
      // (first 74.5%, first 5 77.8%), cloud per key median 2.35 -> 2.40 ms, p90 13.9 -> 14.0 ms.
      // 14 keys only (slip_only): with 26 keys it put a wrong sentence second behind a correctly typed one
      // (今天晚上有空吗, then 今天晚上有龙马: 184 of 1,410 lexicon regression rows, none of them better for it).
      // The typed sentence to pass is the one that leads (`near_choice`, what the word model built and the sentence model
      // chose), not only the typed choice of Rime's n-best (2026-12-30). With 数字 picked once 正日本数字严重缩水 passed
      // 征日本数字严重所说 by the margin, and 正如本书序言中所说, typed right and far ahead of both, was gone from the menu.
      const an<Sentence> typed_best = near_choice && near_score > chosen_score && !corrected(near_choice) &&
                                              std::isfinite(lead_engine) ? near_choice : nullptr;
      an<Sentence> fixed;
      double fixed_score = typed_best ? std::max(chosen_score, lead_engine) : chosen_score;
      double kept_score = -std::numeric_limits<double>::infinity();
      for (const auto& sentence : *sentences) {
        if (!corrected(sentence)) continue;
        const double value = total(*sentence) - slip_margin * slips_of(sentence);
        if (value > fixed_score) { fixed_score = value; fixed = sentence; }
        if (slip_only && value > kept_score) { kept_score = value; kept_fix = sentence; }
      }
      if (fixed) {
        sentences->clear();
        sentences->push_back(fixed);
        if (typed_best && typed_best->text() != chosen->text()) sentences->push_back(typed_best);
        sentences->push_back(chosen);
        return;
      }
      // 2026-12-22: after a pause the sentence model may still raise a corrected sentence whose every correction is a tap
      // near the border of the key it reads (ReadsThroughBorderTaps), the margin of each correction paid. Slips the
      // finger's position says nothing about stay where the rules above leave them.
      const an<Sentence> lead = near_choice && near_score > chosen_score ? near_choice : chosen;
      if (T9RefiningSentences() && kv_opts && !kv_opts->model.empty() &&
          T9UsesKvScorer(kv_opts->model) && kv_ok(lead)) {
        vector<std::pair<double, an<Sentence>>> slips{{lead == chosen ? chosen_score : lead_engine, lead}};
        for (const auto& sentence : *sentences) {
          if (!corrected(sentence) || !kv_ok(sentence) || needs_fuzzy(sentence) ||
              !ReadsThroughBorderTaps(q.syllables, sentence->code(), sentence->start() - q.start,
                                      sentence->end() - q.start) ||
              std::any_of(slips.begin(), slips.end(), [&](const auto& s) { return s.second->text() == sentence->text(); }))
            continue;
          slips.emplace_back(total(*sentence) - slip_margin * slips_of(sentence), sentence);
        }
        vector<string> texts;
        for (const auto& s : slips) texts.push_back(s.second->text());
        vector<double> neural;
        if (slips.size() > 1 &&
            T9ScoreSentencesSync(kv_opts->model, kv_opts->use_context ? left_context : string(), texts, &neural) &&
            neural.size() == slips.size() && std::isfinite(neural[0])) {
          T9AddLearnedCharacters(learned_context, learned_before, texts, &neural);
          T9HelpUnreadSentences(kv_opts->model, kv_opts->use_context ? left_context : string(), ngram, texts, [&](size_t j) -> const Sentence& { return *slips[j].second; }, &neural);
          size_t win = 0;
          double best_gain = kv_opts->margin;
          for (size_t j = 1; j < slips.size(); ++j) {
            if (!std::isfinite(neural[j])) continue;
            const double gain = slips[j].first - slips[0].first + kv_opts->weight * (neural[j] - neural[0]);
            if (gain > best_gain && T9KeepsLearnedNames(*lead, *slips[j].second, ngram)) { best_gain = gain; win = j; }
          }
          if (win) {
            sentences->clear();
            sentences->push_back(slips[win].second);
            sentences->push_back(lead);
            if (lead != chosen && lead->text() != chosen->text()) sentences->push_back(chosen);
            return;
          }
        }
      }
    }
    if (near_choice && near_score > chosen_score) {
      // Behind it: the sentence that led before the sentence model was asked (what was first a moment ago does not vanish),
      // and one more. That one was the typed choice of Rime's n-best, made of the first words of each stretch, whatever
      // the models thought of it; where both models read the sentences it is now the one they put next, and it stands
      // before the one that led when they prefer it (as nine keys, t9_joint_decoder.cc).
      an<Sentence> next = chosen;
      bool next_first = false;
      if (read_lead && near_choice == read_winner && chosen == read_chosen &&
          read_lead->text() != chosen->text() && kv_ok(chosen)) {
        for (const auto& item : read_next) {
          const string& text = item.second->text();
          if (text == near_choice->text() || (typed_led && text == typed_led->text()) || (near_led && text == near_led->text())) continue;
          next = item.second;
          next_first = item.first > 0;
          break;
        }
      }
      sentences->clear();
      sentences->push_back(near_choice);
      if (typed_led) sentences->push_back(typed_led);
      if (near_led && !next_first) sentences->push_back(near_led);
      // The reranker may put `chosen` itself back first: listed twice it took a place of t9/menu_sentences.
      if (next->text() != near_choice->text()) sentences->push_back(next);
      if (near_led && next_first) sentences->push_back(near_led);
      if (fuzzy_choice && fuzzy_choice->text() != chosen->text() && fuzzy_choice->text() != near_choice->text() &&
          fuzzy_choice->text() != next->text())
        sentences->push_back(fuzzy_choice);
      if (kept_fix && kept_fix->text() != chosen->text() && kept_fix->text() != near_choice->text() &&
          kept_fix->text() != next->text())
        sentences->push_back(kept_fix);
      list_read_next();
      return;
    }
    end_of_menu();
    list_read_next();
    return;
  }
  end_of_menu();
}

namespace {
// ln P(text) under the word model, over its best split into model words (up to 8 characters); the first word
// is not scored as a sentence start (the 14-key schema does not pass the committed text).
double T9TextLogProb(const T9NgramModel* ngram, const string& text) {
  vector<size_t> at{0};
  for (size_t i = 0; i < text.size();) {
    const unsigned char c = static_cast<unsigned char>(text[i]);
    i += c < 0x80 ? 1 : c < 0xE0 ? 2 : c < 0xF0 ? 3 : 4;
    at.push_back(std::min(i, text.size()));
  }
  const size_t n = at.size() - 1;
  struct State { double value; int32_t prev2, prev1; };
  vector<vector<State>> states(n + 1);
  constexpr size_t kStates = 4;
  for (size_t end = 1; end <= n; ++end) {
    auto& here = states[end];
    for (size_t start = end > 8 ? end - 8 : 0; start < end; ++start) {
      if (start && states[start].empty()) continue;
      const int32_t id = ngram->Id(text.substr(at[start], at[end] - at[start]));
      if (id == ::T9NgramModel::kUnseen && end - start > 1) continue;
      vector<State> from = start ? states[start] : vector<State>{{0, ::T9NgramModel::kUnseen, ::T9NgramModel::kUnseen}};
      for (const State& s : from) {
        const double value = s.value + (start ? ngram->LogProb3(s.prev2, s.prev1, id) : ngram->Start(id, false));
        const State next{value, s.prev1, id};
        auto same = std::find_if(here.begin(), here.end(), [&](const State& o) { return o.prev1 == id; });
        if (same != here.end()) { if (value > same->value) *same = next; continue; }
        if (here.size() < kStates) { here.push_back(next); continue; }
        auto worst = std::min_element(here.begin(), here.end(),
                                      [](const State& a, const State& b) { return a.value < b.value; });
        if (value > worst->value) *worst = next;
      }
    }
  }
  double best = -std::numeric_limits<double>::infinity();
  for (const State& s : states[n]) best = std::max(best, s.value);
  return best;
}
}  // namespace

string& T9UntaughtText() {
  thread_local string text;
  return text;
}

void T9PutSlipSecond(deque<an<Sentence>>* sentences) {
  const SlipSecond put = std::move(SlipSecondHere());
  SlipSecondHere() = {};
  if (!put.sentence || sentences->empty() || sentences->front()->text() == put.sentence->text()) return;
  const string& untaught = T9UntaughtText();
  size_t at = 1;
  for (size_t i = 1; i < sentences->size() && i < 3; ++i) {
    const string& text = (*sentences)[i]->text();
    if (text == put.sentence->text()) return;  // there already, near enough
    if (put.led.count(text) || (!untaught.empty() && text == untaught)) at = i + 1;
  }
  sentences->erase(std::remove_if(sentences->begin(), sentences->end(),
                                  [&](const an<Sentence>& s) { return s->text() == put.sentence->text(); }), sentences->end());
  sentences->insert(sentences->begin() + static_cast<std::ptrdiff_t>(at), put.sentence);
}

void T9PreferMergedTailWord(const T9ScriptQuery& q, const T9NgramModel* ngram, double margin,
                            const an<DictEntry>& word, deque<an<Sentence>>* sentences) {
  if (!ngram || margin <= 0 || !word || sentences->empty()) return;
  const auto& sentence = sentences->front();
  if (sentence->text() == word->text) return;
  // 都是 -7.3 against 都啊 -15.5 goes first; 真的是 -8.2 against 真的啊 -9.6 does not (margin ln 20, the gate
  // used for other readings the letters only partly spell), nor 猪上树 against 智商啊.
  if (T9TextLogProb(ngram, word->text) <= T9TextLogProb(ngram, sentence->text()) + margin) return;
  auto first = New<Sentence>(q.translator->language());
  first->Extend(*word, q.end_of_input - q.start, word->weight);
  first->Offset(q.start);
  first->set_syllabifier(q.syllabifier);
  first->set_weight(sentence->weight());
  first->set_quality(sentence->quality());
  sentences->push_front(first);
}

}  // namespace rime
