// The words the sentence model does not know (2026-12-28). It reads character by character and learnt from chat, so 蒙脱石散, 板蓝根 or
// 碘伏 are far less likely to it than the word counts say, and what a pause made of 蒙脱石散一天吃几次 was 能拖十三一天吃几次 although the
// word model found the right sentence e^12 times as likely. That a word is new to it says nothing about the sentence: the word
// is looked at by itself (T9UnreadWords), and what is missing is given back wherever the sentence model compares sentences.
// Host engine, 34 MB model, new install, sentences nothing was tuned on, first choice righted / lost, nine keys, 14 keys, 26 keys:
// 10964 of film dialogue 22 / 3, 17 / 2, 9 / 1; 852 with things people name 34 / 0, 15 / 1, 23 / 0 (DEVELOPMENT.md「重排模型不认识的词」).
#ifndef CYIME_UNREAD_WORDS_H_
#define CYIME_UNREAD_WORDS_H_

#include <algorithm>
#include <cctype>
#include <cmath>
#include <limits>
#include <map>
#include <string>
#include <unordered_set>
#include <utility>
#include <vector>

#include <asks_with_ma.h>
#include <everyday_words.h>
#include <long_words.h>
#include <modern_words.h>
#include <rime/dict/vocabulary.h>
#include <person_names.h>
#include <t9_ngram_model.h>
#include <t9_sentence_scorer.h>
#include <still_short.h>
#include <thing_sent.h>

namespace rime {

// What the dictionary alone gives a word, ln P without what the user's picks added. A word only the user has comes out as an unknown one.
inline double T9DictionaryWeight(const DictEntry& word) {
  return word.evidence > 0 ? word.sentence_weight - word.evidence_bonus : word.weight;
}

// The weight by which a dictionary word counts as a term (long_words.h): a term typed once is none the less a term, and a phrase only
// the user has (能帮我找一家) is none, nor one written over from such (能帮她找一家). -inf where there is no telling. The spelling's credibility is in
// it: typed by initials or read through a fuzzy sound, a word has to be commoner to count.
inline double T9TermWeight(const DictEntry& word) {
  constexpr double kNone = -std::numeric_limits<double>::infinity();
  if (word.evidence > 0) return std::isinf(word.dictionary_weight) ? kNone : word.dictionary_weight;
  return word.commit_count > 0 ? kNone : std::min(word.weight, word.dictionary_weight);
}

// Whether `ngram`'s own words spell `text` about as often as the dictionary says it is written (`weight`): what people say (讨厌英语, 不能穿,
// 今天就), which the models can read, and not a term (硝苯地平).
inline bool T9SpeltByKnownWords(const T9NgramModel& ngram, const std::string& text, double weight) {
  std::vector<int32_t> parts;
  ngram.Decompose(text, &parts);
  return !(ngram.Chain(T9NgramModel::kUnseen, T9NgramModel::kUnseen, true, false, parts, nullptr, nullptr) < weight - cyime::kTermGap);
}

// What `word` is worth to the word model as a term it has not got, -inf for any other word.
inline double T9TermToWords(const T9NgramModel& ngram, const DictEntry& word) {
  const double weight = T9TermWeight(word), worth = cyime::TermToWords(word.text, weight);
  return std::isfinite(worth) && ngram.Id(word.text) == T9NgramModel::kUnseen && !T9SpeltByKnownWords(ngram, word.text, weight)
             ? worth : -std::numeric_limits<double>::infinity();
}

// Whether the sentence model knows every Han character of `word`. One it does not is <unk> to it, and it reads several <unk> on end as
// a repetition, however strange the word: 㖏㖏㖏 before 别别别, 霡霂 before 那后.
inline bool T9KnowsCharacters(const std::string& model, const std::string& word) {
  thread_local std::unordered_set<std::string> known;
  const auto all = [&] {
    for (size_t at = 0; at < word.size();) {
      const auto lead = static_cast<unsigned char>(word[at]);
      const size_t bytes = lead >= 0xF0 ? 4 : lead >= 0xE0 ? 3 : lead >= 0xC0 ? 2 : 1;
      if (bytes >= 3 && !known.count(word.substr(at, bytes))) return false;
      at += bytes;
    }
    return true;
  };
  if (all()) return true;
  if (T9UnknownWordShares(model, {word}, &known).empty()) return true;  // no model to ask
  return all();
}

// A word with a character the sentence model does not know gives back what is not its own (T9UnknownWordShares). Sentences with letters in
// them are seen to by the scorer.
template <class EachWord>
void T9TakeUnknownCharacters(const std::string& model, const std::vector<std::string>& texts, EachWord each_word,
                             std::vector<double>* scores) {
  thread_local std::unordered_set<std::string> known;  // characters: nearly every one there is, asked about once
  std::vector<std::string> words;
  std::vector<size_t> of;
  for (size_t j = 0; j < texts.size(); ++j) {
    if (!std::isfinite((*scores)[j]) ||
        std::any_of(texts[j].begin(), texts[j].end(), [](unsigned char c) { return c < 0x80 && std::isalpha(c); })) continue;
    each_word(j, [&](const std::string& word, double, bool learned = false, double = 0) {
      if (learned) return;  // 婳婳, a name the user has picked: as likely as his picks make it
      for (size_t at = 0; at < word.size();) {
        const auto lead = static_cast<unsigned char>(word[at]);
        const size_t bytes = lead >= 0xF0 ? 4 : lead >= 0xE0 ? 3 : lead >= 0xC0 ? 2 : 1;
        if (bytes >= 3 && !known.count(word.substr(at, bytes))) {
          words.push_back(word);
          of.push_back(j);
          return;
        }
        at += bytes;
      }
    });
  }
  if (words.empty()) return;
  const auto shares = T9UnknownWordShares(model, words, &known);
  for (size_t i = 0; i < shares.size(); ++i) (*scores)[of[i]] -= shares[i];
}

// The sentence model learnt from the same comments as the word model and is as short of what people write to each other every day
// (everyday_words.h): 明天去山西 stood e^6 before 明天去签字. Each such word in a sentence gets EverydayToModel of what the word model lacks
// of it. `each_word` has to give the words from left to right; a sentence they do not spell gets nothing.
template <class EachWord>
void T9HelpEverydayWords(const T9NgramModel& ngram, const std::vector<std::string>& texts, EachWord each_word, std::vector<double>* scores) {
  const auto gain = [&](const char* text, size_t bytes) { return ngram.Gain(ngram.Id(text, bytes)); };
  std::vector<std::string> words;
  for (size_t j = 0; j < texts.size(); ++j) {
    if (!std::isfinite((*scores)[j])) continue;
    words.clear();
    each_word(j, [&](const std::string& word, auto&&...) { words.push_back(word); });
    (*scores)[j] += cyime::EverydayInSentence(texts[j], words, gain);
  }
}

// Adds to the sentence model's `scores` of `texts`, read after `left_context`, what it lacks of the words it does not know. `each_word(j, use)` calls
// use(word, its T9DictionaryWeight, whether the user has picked it, its T9TermWeight) for the words `texts[j]` was made of. A word of one of them is helped in all that spell it: two sentences with
// 蒙脱石散 stay as far apart as they were.
template <class EachWord>
void T9HelpUnreadWords(const std::string& model, const std::string& left_context, const T9NgramModel* ngram,
                       const std::vector<std::string>& texts, EachWord each_word, std::vector<double>* scores) {
  if (scores->size() != texts.size()) return;
  T9TakeUnknownCharacters(model, texts, each_word, scores);
  // 收款码发我, not 收款码打我 (thing_sent.h).
  for (size_t j = 0; j < texts.size(); ++j)
    if (std::isfinite((*scores)[j]) && cyime::SaysThingSent(texts[j])) (*scores)[j] += cyime::ThingSentGain();
  // 还差两个人, not 哈哈哈两个人 (still_short.h).
  for (size_t j = 0; j < texts.size(); ++j)
    if (std::isfinite((*scores)[j]) && cyime::SaysStillShort(texts[j])) (*scores)[j] += cyime::StillShortGain();
  // 这不是挺干净的吗, not …嘛 (asks_with_ma.h).
  for (size_t j = 0; j < texts.size(); ++j)
    if (std::isfinite((*scores)[j]) && cyime::AsksWithTheOtherMa(texts[j])) (*scores)[j] -= cyime::MaAskedLoss();
  if (!ngram) return;
  T9HelpEverydayWords(*ngram, texts, each_word, scores);
  std::map<std::string, double> counted;
  const auto note = [&](const std::string& word, double weight, bool = false, double term = -std::numeric_limits<double>::infinity()) {
    // Two to eight Han characters.
    if (word.size() < 6 || word.size() > 24 || static_cast<unsigned char>(word[0]) < 0xE0 || counted.count(word)) return;
    // 二〇二三年 (2026-12-29): no word new to it but another way to write 二零二三年, which is how people write it.
    if (word.find("〇") != std::string::npos) return;
    const int32_t id = ngram->Id(word);
    const double modern = cyime::ModernWord(word);
    double counts = std::isfinite(modern) ? modern + T9ModernToModel() : modern;
    if (id != T9NgramModel::kUnseen) counts = std::max(counts, ngram->LogProb(T9NgramModel::kUnseen, id) - ngram->Gain(id));
    else if (weight >= T9UncountedWeight()) counts = std::max(counts, weight + T9UncountedToModel());  // (not for NaN)
    else if (const double reader = cyime::TermToReader(word, term); std::isfinite(reader) && !T9SpeltByKnownWords(*ngram, word, term))
      counts = std::max(counts, reader);
    if (std::isfinite(counts) && (id == T9NgramModel::kUnseen || counts < T9UnreadCount() || std::isfinite(modern))) counted.emplace(word, counts);
  };
  // 张欣怡 typed by itself: more people are called so than write of 张歆艺 alone, whom the word model counts and the sentence
  // model does not know. Where the whole text is a name and another one of the same surname has a commoner given name, no help.
  const auto names = cyime::PersonNames::Shared();
  const auto namesake = [&](const std::string& text) {
    constexpr size_t kSurname = 3, kName = 9;  // bytes: one Han character, three of them
    if (!names || text.size() != kName || !(names->Percent(text.substr(0, kSurname)) > 0)) return false;
    const double given = names->Given(text.substr(kSurname));
    return std::any_of(texts.begin(), texts.end(), [&](const std::string& other) {
      return other.size() == kName && !other.compare(0, kSurname, text, 0, kSurname) && names->Given(other.substr(kSurname)) > given;
    });
  };
  for (size_t j = 0; j < texts.size(); ++j)
    if (std::isfinite((*scores)[j]) && !namesake(texts[j])) each_word(j, note);
  if (counted.empty()) return;
  // The first few places of each are enough to see what the model makes of it there.
  constexpr size_t kPlaces = 3;
  std::vector<T9CountedWord> words;
  for (const auto& one : counted) {
    words.push_back({one.first, one.second, {}});
    for (size_t j = 0; j < texts.size() && words.back().at.size() < kPlaces; ++j)
      if (const size_t at = texts[j].find(one.first); at != std::string::npos && std::isfinite((*scores)[j]))
        words.back().at.emplace_back(j, at);
  }
  std::vector<double> help;
  if (!T9UnreadWords(model, left_context, texts, words, &help)) return;
  std::vector<size_t> order;
  for (size_t i = 0; i < words.size(); ++i)
    if (help[i] > 0) order.push_back(i);
  if (order.empty()) return;
  // 枇杷膏 before 枇杷 in it: a character is helped once.
  std::stable_sort(order.begin(), order.end(),
                   [&](size_t a, size_t b) { return words[a].text.size() > words[b].text.size(); });
  for (size_t j = 0; j < texts.size(); ++j) {
    if (!std::isfinite((*scores)[j])) continue;
    std::vector<char> taken(texts[j].size(), 0);
    for (const size_t i : order) {
      const std::string& word = words[i].text;
      for (size_t at = texts[j].find(word); at != std::string::npos; at = texts[j].find(word, at + word.size())) {
        const auto from = taken.begin() + static_cast<std::ptrdiff_t>(at), to = from + static_cast<std::ptrdiff_t>(word.size());
        if (std::find(from, to, 1) != to) continue;
        std::fill(from, to, 1);
        (*scores)[j] += help[i];
      }
    }
  }
}

// The same for sentences: `sentence(j)` is the one of `texts[j]`.
template <class SentenceOf>
void T9HelpUnreadSentences(const std::string& model, const std::string& left_context, const T9NgramModel* ngram,
                           const std::vector<std::string>& texts, SentenceOf sentence, std::vector<double>* scores) {
  T9HelpUnreadWords(model, left_context, ngram, texts, [&](size_t j, const auto& use) {
    for (const auto& word : sentence(j).components()) use(word.text, T9DictionaryWeight(word), word.evidence > 0, T9TermWeight(word));
  }, scores);
}

}  // namespace rime

#endif  // CYIME_UNREAD_WORDS_H_
