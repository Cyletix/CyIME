// What the user typed, by the characters before it (2026-12-20, 待办 A126/A127).
//
// learned_evidence.h counts a pick for a word and for its keys. Both are blind to where the word stood, so a
// correction held for the very sentence it was made in and nowhere else: cloud replay of 62 corrections found in
// 14,405 held-out sentences, three sentences taught each, 273 other sentences with the same mistake: 18 right (7%).
// Raising what a pick is worth does not help: where it starts to (prior 3000 -> 100), words that were right break.
//
// Here a word typed is also counted at the place it was typed: after the last two characters before it, and after
// the last one ("^" stands for the start of what is typed). At a place the user's own share of a word backs off to
// the estimate without it, as in learned_evidence.h 1. but per place:
//
//   P1(w | c1)    = (n(c1, w)    + N1 * p ) / (n(c1)    + N1)        p: the scorer's own probability of w here
//   P2(w | c2 c1) = (n(c2 c1, w) + N2 * P1) / (n(c2 c1) + N2)
//
// and ln P2 - ln p is added to the word's score where sentences are made and where they are ranked, when it is above
// 0: a word gains by what the user typed here and never loses by it. (With the loss, a word new after characters the
// user types after all day paid up to 1.3 for standing there, and a sentence cut another way, through characters
// never typed after, paid nothing, so the sentence was cut the other way. A user's own commits replayed in order
// lost more first choices than they won; the words that won were typed there before, the ones lost were not.)
// Nothing typed at a place: 0, the scorer alone. A place holds what the choices made there left, by the rule of
// learned_evidence.h 5.: every choice at the place keeps kEvidenceKept of what was there, the word taken gains the
// choice, so a place remembers the last twenty or so choices and a word learned wrong there gives way to the word
// typed there now.
//
// The text before is what the app reads before the cursor and what stands before the word in the composition. Where
// the app cannot read it (kUnknownBefore), the characters not known are no place at all: nothing is counted or read
// for them. The start of a text and the character after a mark or a letter are a place ("^").
//
// How much a choice counts: a word picked by hand 1; a word of a first candidate taken as it stood kAccepted (0.1).
// Taking what the engine offered says little (it would have been typed with or without the user wanting that very
// word), and counted in full it bends the engine towards itself: 300 sentences accepted, counted 1 each, broke 1 to
// 4 of 120 other sentences; counted 0.1, none.
// A first candidate taken after a part of the sentence was picked is by hand too when the candidate that led for all
// the letters, before anything was picked, had other characters there (ChangedFromOffered, 2026-12-23): the user
// changed the sentence, by picking what comes before and then taking this. Counted as offered, the second
// correction of a word weighed a tenth of the first (the list of the letters left leads with the word once it was
// picked after these characters), and a third sentence still led with the other word.
//
// With this rule, the same 62 corrections typed a phrase at a time (26 keys, three sentences taught each; in
// brackets the engine without places): the 186 places taught, 158 right (84); 273 places in other sentences, 156
// (128), of the 51 after the same two characters 36 (22); 240 places where the other word is right, 17 broken (61).
// Four held-out sources typed in order, 1,000 sentences each (16,557 phrases): first choices won 157, lost 30 (143
// and 51). tools/ime_lab/learning_typed_sets.py.
//
// Header only, no Rime types: unit tested in t9_test (test/learned_context_test.cc).
#ifndef CYIME_LEARNED_CONTEXT_H_
#define CYIME_LEARNED_CONTEXT_H_

#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <mutex>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <utility>
#include <vector>

#include "learned_characters.h"
#include "learned_evidence.h"
#include "recent_pronoun.h"
#include "typed_initials.h"

namespace cyime {

// What the scorer's estimate is worth at a place where sentences are made, in choices made there: the unit of
// t9/learned_evidence_prior (3000, a pick anywhere), a pick after the same character counting 3 times that and after
// the same two 10 times. Fitted, not chosen: the likelihood of four held-out sources typed in order (7,000 words
// each) under this estimate is highest between 300 and 1000 for both, with 3000 to 10000 for the pick anywhere. At
// 10 and 100, the values first tried, one word typed once after a common character went before the usual word in
// every sentence with that character.
constexpr double kContextPriorTwo = 300.0;   // after two characters
constexpr double kContextPriorOne = 1000.0;  // after one character
// The same in the menu, where the words offered for the same keys are told apart and the estimate is a word's share
// among them (see Leads): in choices of one of these words made here. Fitted on the menu's own question: seven
// held-out sources typed in order word by word (124,000 words with more than one word for their keys), counted as
// the engine counts (kAccepted, kEvidenceKept), the menu without places standing for a word's share. First choices
// won less lost, by the two strengths, is flat (within 3%) from 2 to 3 after one character and from 3 to 10 after
// two; these are in the middle of it and win the most when places start empty beside years of picks (an upgrade).
// At 5 and 2, the values first tried, a tenth less is won. tools/ime_lab/learning_menu_fit.py.
constexpr double kMenuPriorTwo = 5.0;
constexpr double kMenuPriorOne = 2.5;
// What a word of a first candidate taken as it stood counts.
constexpr double kAccepted = 0.1;
// Most words kept at one place, and most places kept (the least recently typed go first).
constexpr size_t kContextWords = 8;
constexpr size_t kContextPlaces = 6000;
// What is left of a word at a place is dropped below this.
constexpr double kContextLeast = 0.02;
// TypedShare: what is not known of the initials, in choices. A word taken as offered (kAccepted) is then half known, one picked
// by hand nine tenths. (At 0.3: 65.0% instead of 67.1% of the sentences counted in cyime_rime/t9_shorthand.h.)
constexpr double kTypedPrior = 0.1;
// Stands in the text before for "not known from here back" (the app could not read the text before the cursor).
constexpr char kUnknownBefore = '\x1a';

// Whether `text`, which stands after `taken` (what was picked of the sentence before it), is other than what
// `offered` (the candidate that led for all the letters) has at these characters. False when `offered` ends before.
inline bool ChangedFromOffered(const std::string& offered, const std::string& taken, const std::string& text) {
  const auto chars = [](const std::string& s) {
    size_t n = 0;
    for (const char c : s) n += (static_cast<unsigned char>(c) & 0xC0) != 0x80;
    return n;
  };
  const auto byte_of = [](const std::string& s, size_t n) {  // where character n begins; npos past the end
    for (size_t i = 0; i < s.size(); ++i)
      if ((static_cast<unsigned char>(s[i]) & 0xC0) != 0x80 && n-- == 0) return i;
    return n == 0 ? s.size() : std::string::npos;
  };
  const size_t from = byte_of(offered, chars(taken)), to = byte_of(offered, chars(taken) + chars(text));
  if (from == std::string::npos || to == std::string::npos) return false;
  return offered.compare(from, to - from, text) != 0;
}

class LearnedContext {
 public:
  struct Place {
    std::vector<std::pair<std::string, double>> words;  // word, what the choices here left for it
    uint64_t used = 0;                                  // the user dictionary's tick when last typed here
    double brought = 1;                                 // Bring: what is kept of each use so far (not stored)
    double total() const {
      double sum = 0;
      for (const auto& word : words) sum += word.second;
      return sum;
    }
  };

  // The place a word stands at: "2" + the last two characters of `before`, or "1" + the last one. Only Chinese
  // characters count: a letter, a digit or a mark is where the text starts anew, like the start of what is typed,
  // and "^" stands for either. Empty: the characters are not known (kUnknownBefore), there is no such place.
  static std::string Key(const std::string& before, int level) {
    size_t at = before.size();
    int got = 0;
    while (at > 0 && got < level) {
      if (before[at - 1] == kUnknownBefore) return std::string();
      size_t start = at - 1;
      while (start > 0 && (static_cast<unsigned char>(before[start]) & 0xC0) == 0x80) --start;
      if (!IsHan(before, start, at)) break;
      at = start;
      ++got;
    }
    std::string key(1, static_cast<char>('0' + level));
    for (int i = got; i < level; ++i) key += '^';
    key.append(before, at, std::string::npos);
    return key;
  }

  bool empty() const { return places_.empty(); }
  size_t size() const { return places_.size(); }

  // `word` was typed after `before`; `amount`: 1 by hand, kAccepted as offered. Returns the keys of the places
  // changed (for the caller to store).
  std::vector<std::string> Add(const std::string& before, const std::string& word, double amount, uint64_t now) {
    std::vector<std::string> changed;
    if (word.empty() || !(amount > 0)) return changed;
    stale_ = true;
    for (int level = 1; level <= 2; ++level) {
      const std::string key = Key(before, level);
      if (key.empty()) continue;
      Count(key, word, amount, now);
      lasts_.insert(Last(key));
      changed.push_back(key);
    }
    return changed;
  }

  // `word` was typed by its initials, `keys` (typed_initials.h). Returns the key of the place.
  std::string AddTyped(const std::string& keys, const std::string& word, double amount, uint64_t now) {
    if (keys.empty() || word.empty() || !(amount > 0)) return std::string();
    const std::string key = kInitialsKey + keys;
    Count(key, word, amount, now);
    return key;
  }
  // The share `word` has of what the user meant by these initials: 0 never, near 1 always. Little is known from one choice.
  double TypedShare(const std::string& keys, const std::string& word) const {
    const Place* place = places_.empty() ? nullptr : Find(kInitialsKey + keys);
    if (!place) return 0;
    double here = 0;
    for (const auto& entry : place->words)
      if (entry.first == word) here = entry.second;
    return here / (place->total() + kTypedPrior);
  }
  // How many single characters the user typed by their initials inside sentences (我q上班), what the choices left of
  // them. 0: never did.
  double TypedSingles() const {
    double most = 0;
    if (!places_.empty())
      for (const char* key = "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ"; *key; ++key)
        if (const Place* place = Find(std::string(1, kInitialsKey) + *key)) most += place->total();
    return most;
  }

  // `amount` of `word` after `before` from a record that does not say when (context_brought.h). Its rows come most
  // typed first, and counted by Add, where every use takes from what is there, the most typed word of a place came
  // out last (60 and 50 times: 4.6 and 5.0; 200 times before 500 rarer words: 0.2). Here a place holds as much as
  // the same uses would have left by Add, shared among its words as often as each was typed, in whatever order.
  std::vector<std::string> Bring(const std::string& before, const std::string& word, double amount, uint64_t now) {
    std::vector<std::string> changed;
    if (word.empty() || !(amount > 0)) return changed;
    stale_ = true;
    for (int level = 1; level <= 2; ++level) {
      const std::string key = Key(before, level);
      if (key.empty()) continue;
      Place& place = places_[key];
      const double uses = place.total() / place.brought + amount;
      const double keeps = EvidenceOfPicks(uses) / uses;
      bool found = false;
      for (auto& entry : place.words) {
        entry.second *= keeps / place.brought;
        if (entry.first == word) {
          entry.second += amount * keeps;
          found = true;
        }
      }
      if (!found) place.words.emplace_back(word, amount * keeps);
      place.brought = keeps;
      Trim(&place, std::string());
      place.used = now;
      lasts_.insert(Last(key));
      changed.push_back(key);
      EraseIfEmpty(key);
    }
    return changed;
  }

  // The places a word after `before` stands at; neither where nothing was typed after these characters. Looked up
  // once for every word tried after the same text (the sentence maker tries hundreds).
  struct Where {
    const Place* one = nullptr;
    const Place* two = nullptr;
    explicit operator bool() const { return one || two; }
  };
  Where At(const std::string& before) const {
    Where where;
    if (places_.empty()) return where;
    const std::string one = Key(before, 1);
    if (one.empty() || !lasts_.count(Last(one))) return where;  // nothing after this character: nothing after two
    auto it = places_.find(one);
    if (it != places_.end()) where.one = &it->second;
    const std::string two = Key(before, 2);
    if (!two.empty() && (it = places_.find(two)) != places_.end()) where.two = &it->second;
    return where;
  }

  // ln(the user's share of `word` at `where`) - ln p, p the scorer's probability of the word there; 0 where the
  // share is not above p (a word never loses by what was typed here).
  static double Bonus(const Where& where, const std::string& word, double p) {
    if (!where) return 0.0;
    p = std::min(1.0, std::max(p, 1e-12));
    double value = p;
    for (int level = 1; level <= 2; ++level) {
      const Place* place = level == 1 ? where.one : where.two;
      if (!place) continue;
      double here = 0, total = 0;
      for (const auto& entry : place->words) {
        total += entry.second;
        if (entry.first == word) here = entry.second;
      }
      const double prior = level == 1 ? kContextPriorOne : kContextPriorTwo;
      value = (here + prior * value) / (total + prior);
    }
    return value > p ? std::log(value) - std::log(p) : 0.0;
  }
  double Bonus(const std::string& before, const std::string& word, double p) const {
    return Bonus(At(before), word, p);
  }

  // What the user typed after the same characters, for the sentence model's score of a whole text (learned_characters.h).
  // The counts are made again when a place has changed since: once after a commit, not every key (3 ms on a computer
  // with 5,700 places). Not for two threads at once, const as it is: the engine's own only.
  double CharacterGain(const std::string& before, const std::string& text) const {
    if (stale_) {
      characters_.Clear();
      for (const auto& place : places_)
        if (place.first[0] != kInitialsKey)
          for (const auto& word : place.second.words) characters_.Add(place.first, word.first, word.second);
      characters_.Finish();
      stale_ = false;
    }
    return characters_.Gain(before, text, kUnknownBefore);
  }

  // Which of the words offered for the same keys leads at `where`. `shares`: each word's share among them by the
  // menu alone (they sum to 1; the first is the one the menu leads with). The user's share of a word here backs off
  // to that share, as in Bonus, but counted among these words only: what else was typed after these characters
  // says nothing about which of them is meant, so a place where everything is typed (after 的) is as good as any.
  //   v(w) = n(c2 c1, w) + M2 * (n(c1, w) + M1 * share(w)) / (sum over these words of n(c1, .) + M1)
  // The word with the most leads; the first stays unless another has more.
  static size_t Leads(const Where& where, const std::vector<std::string>& words, const std::vector<double>& shares) {
    std::vector<double> one, two;
    for (const auto& word : words) {
      one.push_back(Amount(where.one, word));
      two.push_back(Amount(where.two, word));
    }
    return Leads(one, two, shares);
  }

  // What was typed of `word` at a place (0 without the place).
  static double Amount(const Place* place, const std::string& word) {
    if (place)
      for (const auto& entry : place->words)
        if (entry.first == word) return entry.second;
    return 0.0;
  }

  // What was typed of `word` after any one character: a phrase that holds a word and the characters before it
  // (这个世界) is a choice of that word after those characters wherever the phrase was typed
  // (t9_sentence_rescore.cc). Walks every place of one character: for the few sentences that need it.
  double TypedAnywhere(const std::string& word) const {
    double sum = 0;
    for (const auto& place : places_)
      if (!place.first.empty() && place.first[0] == '1') sum += Amount(&place.second, word);
    return sum;
  }

  // Leads with the amounts given: `one[i]` and `two[i]` are what was typed of word i after the character and after
  // the two characters before it.
  static size_t Leads(const std::vector<double>& one, const std::vector<double>& two,
                      const std::vector<double>& shares) {
    double total_one = 0;
    for (const double amount : one) total_one += amount;
    size_t winner = 0;
    double most = 0;
    for (size_t i = 0; i < shares.size(); ++i) {
      const double level = (one[i] + kMenuPriorOne * shares[i]) / (total_one + kMenuPriorOne);
      const double value = two[i] + kMenuPriorTwo * level;
      if (i == 0 || value > most * (1 + 1e-9)) {
        most = value;
        winner = i;
      }
    }
    return winner;
  }

  // Takes back `amount` of `word` after `before` (a commit undone). Returns the keys of the places changed.
  std::vector<std::string> Remove(const std::string& before, const std::string& word, double amount) {
    std::vector<std::string> changed;
    stale_ = true;
    for (int level = 1; level <= 2; ++level) {
      const std::string key = Key(before, level);
      const auto it = key.empty() ? places_.end() : places_.find(key);
      if (it == places_.end()) continue;
      for (auto& entry : it->second.words)
        if (entry.first == word) entry.second = std::max(0.0, entry.second - amount);
      Trim(&it->second, std::string());
      changed.push_back(key);
      EraseIfEmpty(key);
    }
    return changed;
  }

  // Takes back `amount` of AddTyped. Returns the key of the place; empty when there is none.
  std::string RemoveTyped(const std::string& keys, const std::string& word, double amount) {
    const std::string key = kInitialsKey + keys;
    const auto it = places_.find(key);
    if (it == places_.end()) return std::string();
    for (auto& entry : it->second.words)
      if (entry.first == word) entry.second = std::max(0.0, entry.second - amount);
    Trim(&it->second, std::string());
    EraseIfEmpty(key);
    return key;
  }

  // The word is forgotten (the user's "forget this word"): gone from every place. Returns the keys changed.
  std::vector<std::string> Forget(const std::string& word) {
    std::vector<std::string> changed;
    stale_ = true;
    for (auto& place : places_) {
      auto& words = place.second.words;
      const auto size = words.size();
      words.erase(std::remove_if(words.begin(), words.end(),
                                 [&](const std::pair<std::string, double>& entry) { return entry.first == word; }),
                  words.end());
      if (words.size() != size) changed.push_back(place.first);
    }
    for (const auto& key : changed) EraseIfEmpty(key);
    return changed;
  }

  // What picking `word` a piece at a time counted for its last piece (陌 after 紫, after 刘紫, after 叫刘紫) is taken back when
  // the word is forgotten: it built 刘紫陌 again at once, first as before, and forgetting it once more found nothing. `uses`:
  // how often the word was committed. No piece loses more than that, nor more than kPieceUses: 明天 after 我们 was typed in
  // many other sentences too and stays when 我们明天下午一起 is forgotten. Only pieces that end the word: nothing says which
  // inner ones it added, and 紫 after 刘 of 刘紫薇, or 下 after 天 of other sentences, went with it (2026-12-30 review).
  // Returns the keys changed.
  static constexpr double kPieceUses = 3.0;
  std::vector<std::string> ForgetPieces(const std::string& word, double uses) {
    std::vector<std::string> changed;
    const double amount = std::min(uses, kPieceUses);
    if (word.empty() || !(amount > 0)) return changed;
    const auto ends = [](const std::string& text, const std::string& tail) {
      return text.size() >= tail.size() && text.compare(text.size() - tail.size(), tail.size(), tail) == 0;
    };
    // A key is the number of characters, then the characters ("^": the start of a text).
    const auto before_of = [](const std::string& key, bool* at_start) {
      size_t p = key.empty() ? 0 : 1;
      *at_start = false;
      while (p < key.size() && key[p] == '^') { *at_start = true; ++p; }
      return key.substr(p);
    };
    // Before all of a word of three characters or more (陌 after 刘紫, 紫陌 after 叫刘) the piece came from typing this word:
    // all its uses go there. What it holds there is also what picking this word added after fewer characters (陌 after 紫),
    // where other words count too: that much goes there, kPieceUses at least. With kPieceUses alone, a name picked a piece at
    // a time four times or more was built again first after it was forgotten (2026-12-30 review: 小马酒 on nine keys from 酒
    // after 马, 陈皓宇 and 李璟萱 after ten picks). 天下 has no such place, and 下 after 天 of 明天下午 loses kPieceUses at most.
    const bool long_word = std::count_if(word.begin(), word.end(), [](char c) { return (c & 0xC0) != 0x80; }) >= 3;
    std::unordered_map<std::string, double> own_amount;  // last piece -> most it holds after all of the word before it
    if (long_word) {
      for (const auto& place : places_) {
        bool at_start;
        const std::string before = before_of(place.first, &at_start);
        if (before.empty()) continue;
        for (const auto& entry : place.second.words) {
          const std::string& piece = entry.first;
          if (piece.empty() || piece.size() >= word.size() || !ends(word, piece)) continue;
          if (!ends(before, word.substr(0, word.size() - piece.size()))) continue;
          auto& most = own_amount[piece];
          most = std::max(most, entry.second);
        }
      }
    }
    // 皓宇 by hy, counted when 陈皓宇 was typed chenhy (AddTyped); 需求 by xq of 这个需求 loses that much as well.
    for (auto& place : places_) {
      if (place.first[0] != kInitialsKey) continue;
      bool any = false;
      for (auto& entry : place.second.words)
        if (entry.first.size() < word.size() && ends(word, entry.first)) {
          entry.second = std::max(0.0, entry.second - (long_word ? uses : amount));
          any = true;
        }
      if (!any) continue;
      Trim(&place.second, std::string());
      changed.push_back(place.first);
    }
    for (auto& place : places_) {
      if (place.first[0] == kInitialsKey) continue;
      bool at_start;
      const std::string before = before_of(place.first, &at_start);
      if (before.empty()) continue;
      bool any = false;
      for (auto& entry : place.second.words) {
        const std::string& piece = entry.first;
        if (piece.empty() || piece.size() >= word.size() || !ends(word, piece)) continue;
        // What came before the last piece: inside the word (紫 of 刘紫 before 陌), or reaching back past its start (叫刘).
        const std::string rest = word.substr(0, word.size() - piece.size());
        if (!(ends(rest, before) && (!at_start || before == rest)) && !ends(before, rest)) continue;
        const bool own = long_word && ends(before, rest);
        const auto added = own_amount.find(piece);
        const double taken = own ? uses : std::max(amount, std::min(uses, added == own_amount.end() ? 0.0 : added->second));
        entry.second = std::max(0.0, entry.second - taken);
        any = true;
      }
      if (!any) continue;
      Trim(&place.second, std::string());
      changed.push_back(place.first);
    }
    for (const auto& key : changed) EraseIfEmpty(key);
    if (!changed.empty()) stale_ = true;
    return changed;
  }

  // A place as storage has it now (a commit taken back): `value` empty or unreadable, nothing is typed there.
  void Restore(const std::string& key, const std::string& value) {
    stale_ = true;
    if (value.empty() || !Unpack(key, value)) places_.erase(key);
  }

  const Place* Find(const std::string& key) const {
    const auto it = places_.find(key);
    return it == places_.end() ? nullptr : &it->second;
  }

  // One place as stored: "used" then word and amount pairs, fields separated by the unit separator (a tab would
  // end the value in a text snapshot). Empty: the place holds nothing and is to be deleted.
  std::string Pack(const std::string& key) const {
    const Place* place = Find(key);
    if (!place || place->words.empty()) return std::string();
    std::string packed = std::to_string(place->used);
    char number[32];
    for (const auto& entry : place->words) {
      snprintf(number, sizeof number, "%.4g", entry.second);
      packed += '\x1f';
      packed += entry.first;
      packed += '\x1f';
      packed += number;
    }
    return packed;
  }

  // Reads one stored place; a value that does not parse is ignored (false).
  bool Unpack(const std::string& key, const std::string& value) {
    if (key.size() < 2 || (key[0] != '1' && key[0] != '2' && key[0] != kInitialsKey)) return false;
    std::vector<std::string> fields;
    size_t from = 0;
    for (;;) {
      const size_t to = value.find('\x1f', from);
      fields.push_back(value.substr(from, to == std::string::npos ? std::string::npos : to - from));
      if (to == std::string::npos) break;
      from = to + 1;
    }
    if (fields.size() < 3 || fields.size() % 2 == 0) return false;
    Place place;
    char* end = nullptr;
    place.used = strtoull(fields[0].c_str(), &end, 10);
    if (end == fields[0].c_str()) return false;
    for (size_t i = 1; i + 1 < fields.size(); i += 2) {
      const double amount = strtod(fields[i + 1].c_str(), &end);
      if (fields[i].empty() || end == fields[i + 1].c_str() || !(amount > 0)) continue;
      place.words.emplace_back(fields[i], std::min(amount, EvidenceMost()));
    }
    if (place.words.empty()) return false;
    stale_ = true;
    places_[key] = std::move(place);
    lasts_.insert(Last(key));
    return true;
  }

  // Two stored copies of one place (this device's and another's, or a snapshot's) as one: each word keeps the larger
  // amount, the place the later use. Either may be empty or unreadable; empty when both are.
  static std::string MergePacked(const std::string& ours, const std::string& theirs) {
    LearnedContext one, other;
    const std::string key = "1^";
    const bool have = one.Unpack(key, ours), their = other.Unpack(key, theirs);
    if (!have) return their ? other.Pack(key) : std::string();
    if (!their) return one.Pack(key);
    Place& place = one.places_[key];
    const Place& from = other.places_[key];
    for (const auto& word : from.words) {
      bool found = false;
      for (auto& entry : place.words)
        if (entry.first == word.first) {
          entry.second = std::max(entry.second, word.second);
          found = true;
        }
      if (!found) place.words.push_back(word);
    }
    place.used = std::max(place.used, from.used);
    Trim(&place, std::string());
    return one.Pack(key);
  }

  // The places beyond kContextPlaces, least recently typed first: the caller deletes them from storage.
  std::vector<std::string> DropOldest() {
    std::vector<std::string> dropped;
    if (places_.size() <= kContextPlaces) return dropped;
    stale_ = true;
    std::vector<std::pair<uint64_t, std::string>> order;
    order.reserve(places_.size());
    for (const auto& place : places_) order.emplace_back(place.second.used, place.first);
    const size_t extra = places_.size() - kContextPlaces + kContextPlaces / 20;  // a twentieth at once, not one a commit
    std::partial_sort(order.begin(), order.begin() + std::min(extra, order.size()), order.end());
    for (size_t i = 0; i < extra && i < order.size(); ++i) {
      places_.erase(order[i].second);
      dropped.push_back(order[i].second);
    }
    lasts_.clear();
    for (const auto& place : places_) lasts_.insert(Last(place.first));
    return dropped;
  }

  void Clear() {
    places_.clear();
    lasts_.clear();
    characters_.Clear();
    stale_ = false;
  }

  template <class F>
  void ForEach(F&& visit) const {
    for (const auto& place : places_) visit(place.first, place.second);
  }

 private:
  static bool IsHan(const std::string& text, size_t from, size_t to) {
    uint32_t c = 0;
    const unsigned char lead = static_cast<unsigned char>(text[from]);
    if (lead < 0x80) return false;
    const int length = lead >= 0xF0 ? 4 : lead >= 0xE0 ? 3 : 2;
    if (static_cast<int>(to - from) != length) return false;
    c = lead & (0xFF >> (length + 1));
    for (size_t i = from + 1; i < to; ++i) c = (c << 6) | (static_cast<unsigned char>(text[i]) & 0x3F);
    return (c >= 0x4E00 && c <= 0x9FFF) || (c >= 0x3400 && c <= 0x4DBF) || (c >= 0x20000 && c <= 0x323AF);
  }

  void Count(const std::string& key, const std::string& word, double amount, uint64_t now) {
    Place& place = places_[key];
    const double kept = std::pow(kEvidenceKept, amount);
    bool found = false;
    for (auto& entry : place.words) {
      entry.second = std::min(entry.second, EvidenceMost()) * kept;
      if (entry.first == word) {
        entry.second = std::min(entry.second + amount, EvidenceMost());
        found = true;
      }
    }
    if (!found) place.words.emplace_back(word, amount);
    Trim(&place, word);
    place.used = now;
    place.brought = 1;
  }

  void EraseIfEmpty(const std::string& key) {
    const auto it = places_.find(key);
    if (it != places_.end() && it->second.words.empty()) places_.erase(it);
  }

  // The last character of a key (what the quick check in At goes by).
  static std::string Last(const std::string& key) {
    size_t start = key.size() - 1;
    while (start > 1 && (static_cast<unsigned char>(key[start]) & 0xC0) == 0x80) --start;
    return key.substr(start);
  }

  // Keeps the kContextWords largest (and `keep`), drops what fell below kContextLeast.
  static void Trim(Place* place, const std::string& keep) {
    auto& words = place->words;
    words.erase(std::remove_if(words.begin(), words.end(), [&](const std::pair<std::string, double>& entry) {
                  return entry.first != keep && entry.second < kContextLeast;
                }), words.end());
    if (words.size() <= kContextWords) return;
    std::stable_sort(words.begin(), words.end(), [&](const auto& a, const auto& b) {
      if ((a.first == keep) != (b.first == keep)) return a.first == keep;
      return a.second > b.second;
    });
    words.resize(kContextWords);
  }

  std::unordered_map<std::string, Place> places_;
  mutable LearnedCharacters characters_;  // of places_, unless stale_
  mutable bool stale_ = false;
  std::unordered_set<std::string> lasts_;
};

// The last characters typed here while learning was on, only in memory. What the app reads before the cursor may be
// somebody else's text (a message being edited, a document), pasted, or typed while nothing may be learned
// (incognito): it helps to choose, but its characters are not written into the user's records as the name of a place.
class TypedText {
 public:
  // Of the whole process: switching the layout or the scheme does not forget it.
  static TypedText& Here() {
    static TypedText here;
    return here;
  }

  // What a commit taught, as the dictionary has it.
  void Learned(const std::string& text) { Append(&learned_, text); }
  // What the keyboard put into the editor by any way (a pick, an association, handwriting, voice), as it stands there:
  // 漢語 where traditional output is on and the dictionary has 汉语.
  void Shown(const std::string& text) {
    Append(&shown_, text);
    pronoun_.Typed(text);
  }
  // Which of 他, 她 and 它 was put there last (recent_pronoun.h); a word added to the dictionary is not typed.
  const RecentPronoun& pronoun() const { return pronoun_; }
  // The keyboard went to another text field; in another app, or with learning turned off (incognito, or an order that may
  // not move), what was typed before moves nothing any more.
  void OtherField(bool forget) { forget ? pronoun_.Clear() : pronoun_.OtherField(); }

  // `before`, what the app reads before the cursor, as far back as its characters were typed here or already name a
  // place in `places` (nothing new is written then); further back it is not known.
  std::string Within(const std::string& before, const LearnedContext& places) const {
    const std::string one = LearnedContext::Key(before, 1), two = LearnedContext::Key(before, 2);
    if (one.empty() || one == "1^") return before;  // not known, or the start of a text: no character of it is kept
    const std::string last = one.substr(1);
    if (!Known(one, last, places)) return std::string(1, kUnknownBefore);
    if (two.empty() || two == "2^" + last || Known(two, two.substr(1), places)) return before;
    return std::string(1, kUnknownBefore) + last;
  }

  void Clear() {
    std::lock_guard<std::mutex> lock(mutex_);
    learned_.clear();
    shown_.clear();
    pronoun_.Clear();
  }

 private:
  bool Known(const std::string& key, const std::string& characters, const LearnedContext& places) const {
    if (places.Find(key)) return true;
    std::lock_guard<std::mutex> lock(mutex_);
    return learned_.find(characters) != std::string::npos || shown_.find(characters) != std::string::npos;
  }

  void Append(std::string* typed, const std::string& text) {
    std::lock_guard<std::mutex> lock(mutex_);
    *typed += text;
    if (typed->size() <= kMost * 2) return;
    size_t from = typed->size() - kMost;
    while (from < typed->size() && (static_cast<unsigned char>((*typed)[from]) & 0xC0) == 0x80) ++from;
    typed->erase(0, from);
  }

  static constexpr size_t kMost = 192;  // bytes: 64 characters
  mutable std::mutex mutex_;  // the editor is written on another thread than the engine's
  std::string learned_, shown_;
  RecentPronoun pronoun_;
};

}  // namespace cyime

#endif  // CYIME_LEARNED_CONTEXT_H_
