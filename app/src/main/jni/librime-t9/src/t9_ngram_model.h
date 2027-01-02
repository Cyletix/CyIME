#ifndef CYIME_T9_NGRAM_MODEL_H_
#define CYIME_T9_NGRAM_MODEL_H_

// Memory-mapped word trigram model for the T9 joint decoder: every word weight and every
// collocation is ln P(word | previous words) from one set of corpus counts (t9_ngram_format.h).
// Reads the original (version 2) and the compact (version 3) file layout.
// Pure C++ with no Rime types, so it also links into the algorithm tests.
#include <atomic>
#include <cmath>
#include <cstddef>
#include <cstdint>
#include <memory>
#include <string>
#include <utility>
#include <vector>

#include "modern_words.h"
#include "person_names.h"
#include "t9_ngram_format.h"

class T9NgramModel {
 public:
  // A dictionary word that never occurred in the corpus, or no history.
  static constexpr int32_t kUnseen = -1;
  // Histories that are no word: a number in figures stands there, or 第 and a number (number_units.h). After them the words of the
  // list have a chance and no others. For LogProb and LogProb3 only, and never the word asked for.
  static constexpr int32_t kAfterAmount = -2, kAfterOrdinal = -3;
  static constexpr double kNotCounted = -60.0;  // ln, for the others

  // One mapping per path for the process lifetime; nullptr when the file is absent
  // or invalid (the decoder then keeps its previous scoring).
  static std::shared_ptr<const T9NgramModel> Open(const std::string& path);
  // Drops this process's page mappings of every opened model (madvise DONTNEED). The mapping and
  // the data stay valid: the next read faults the page back in from the page cache or storage.
  // For the keyboard to call when the current schema does not use a model (26 keys after 9 keys).
  static void ReleaseResidentPages();
  // After the model files changed (installed, switched or deleted in the settings, 2026-11-27): forgets every path,
  // so the next Open maps the file as it is now or remembers it missing. A model a translation still holds stays
  // mapped until that translation goes. Generation() counts the calls, for callers that cache resolved paths too.
  static void ForgetOpened();
  static unsigned Generation();
  // Bytes of the models opened since then; 0: none (the file is absent, invalid, or was not asked for yet).
  static size_t OpenedBytes();
  ~T9NgramModel();

  int32_t Id(const char* text, size_t size) const;
  int32_t Id(const std::string& text) const { return Id(text.data(), text.size()); }
  int32_t Bos() const { return bos_; }
  int32_t Eos() const { return eos_; }
  uint32_t Words() const { return words_count_; }
  uint32_t Version() const { return version_; }
  bool IsBuiltin() const { return is_builtin_; }
  // First word of a composition: corpus frequency, or P(word | <s>) if sentence_start.
  double Start(int32_t word, bool sentence_start) const;
  // ln P(word | history). An unseen history backs off to the lower order.
  double LogProb(int32_t history, int32_t word) const;
  // ln P(word | history2, history); without a trigram it backs off to the bigram.
  double LogProb3(int32_t history2, int32_t history, int32_t word) const;
  // What everyday_words.h adds to every one of the above for `word` (it is in them already).
  double Gain(int32_t word) const {
    if (word < 0 || gained_.empty() || !(gained_[static_cast<size_t>(word) >> 6] >> (word & 63) & 1)) return 0.0;
    const auto found = std::lower_bound(gains_.begin(), gains_.end(), word, [](const auto& gain, int32_t id) { return gain.first < id; });
    return found != gains_.end() && found->first == word ? found->second : 0.0;
  }
  // A text that is not one model word (an entry never seen in the corpus, or a learned
  // phrase) is estimated from its parts: split into model words by frequency (characters
  // outside the model stay kUnseen), then scored as a chain after the two histories.
  void Decompose(const std::string& text, std::vector<int32_t>* parts) const;
  // ln P of a whole text at its likeliest split, 0 for none. Decompose's split looks at how common the words are, not at what
  // stands beside them: 我跟他 is a word of the model and 我跟她 is not, so 帮我跟他说声抱歉 was read 帮|我跟他|说声|抱歉 and came
  // out 11 below 帮我|跟她|说声|抱歉. For a 他 against a 她, and a text
  // with letters against one without. The sentences themselves are ordered without it: with it in every comparison of
  // candidate_policy.cc one first candidate of 11 thousand changed (2027-01-02).
  double Worth(const std::string& text, bool sentence_start) const;
  // A word the user picked that is no word of the model and none of whose parts is one either (徐梓菡: three single
  // characters), or picked three times or more: a name, which any model finds unlikely wherever it stands. A phrase
  // put together of known words (去 + 名叫) picked once or twice may be a mistake and is weighed like the others.
  // `in_dictionary`: the dictionary itself has the word (cyime::DictionaryKnows). Such a word is no name where the
  // model, reading its parts, finds it likelier than a word it has never seen: it is ordinary vocabulary the model
  // happens to split, and the model can tell where it fits. A common character said twice is a dictionary word and no
  // model word, its parts two single characters: learned, it stood for a noun of the same nine keys at the end of a
  // sentence and for a verb at the start of another, and the sentence model, which had both sentences right, was not
  // asked. A word the dictionary lacks stays a name whatever its characters (阿楠: two common ones).
  // `in_sentence`: a sentence is weighed. There 企微, 盒马 (modern_words.h) are words with a weight of their own and names only once
  // picked three times: after one pick they stood for 思维, 河马 anywhere. Typed by itself a word picked keeps its place.
  bool LearnedName(const std::string& text, int commits, bool in_dictionary, bool in_sentence = true) const {
    if (commits <= 0 || Id(text) != kUnseen) return false;
    if (in_sentence && commits < 3 && std::isfinite(cyime::ModernWord(text))) return false;
    // 杨志刚: 志刚 is a word of the model, so by its parts alone the name would be a phrase until picked three times.
    if (const auto* names = Names(); names && names->PersonsSurname(text) >= 0) return true;
    std::vector<int32_t> parts;
    Decompose(text, &parts);
    size_t characters = 0;
    for (const char c : text) characters += (static_cast<unsigned char>(c) & 0xC0) != 0x80;
    if (characters <= 1 || (parts.size() != characters && commits < 3)) return false;
    return !in_dictionary ||
           !(Chain(kUnseen, kUnseen, false, false, parts, nullptr, nullptr) > LogProb(kUnseen, kUnseen));
  }
  // t9/person_names (person_names.h): surnames and given names, read once per model from `path`; a second call is a
  // load of a pointer. Without the file, or before the call, there are none.
  void UseNames(const std::string& path) const;
  const cyime::PersonNames* Names() const { return names_.load(std::memory_order_acquire); }
  // The surname of a full name the user has picked, kUnseen for a word or a phrase that only looks like one; `id` is its Id().
  // PersonNames::KnownPerson for the whole. A name the model lacks may also be a phrase put together: 于 + 中国, 向 + 未来 (a
  // given name everybody says, after a character that is not above all a surname). And a given name the table lacks (陈轶牧) is
  // one where the model has nothing but rare single characters: 张 + 家的, 陈 + 年酒, 张华的 are phrases.
  int32_t KnownPerson(const std::string& text, int32_t id) const {
    const auto* names = Names();
    if (!names) return kUnseen;
    const int32_t surname = names->KnownPerson(text, id == kUnseen ? cyime::PersonNames::Never() : LnMl(id));
    if (id != kUnseen) return surname;
    if (surname >= 0) {
      const std::string given = names->PersonIn(text);
      const int32_t word = Id(given);
      return word != kUnseen && names->EverydayGiven(given, LnMl(word)) && !names->HardlyElse(surname) ? kUnseen : surname;
    }
    const int32_t before = names->SurnameBeforeTwo(text);
    if (before < 0) return kUnseen;
    constexpr size_t kHan = 3;
    constexpr double kCommon = -7.35;  // 的 -3.8 .. 很 -7.3; 天, 美, 子 are rarer
    const std::string given = text.substr(text.size() - 2 * kHan);
    if (Id(given) != kUnseen || Id(text.substr(0, text.size() - kHan)) != kUnseen) return kUnseen;
    for (const auto& one : {given.substr(0, kHan), given.substr(kHan)})
      if (const int32_t word = Id(one); word != kUnseen && LnMl(word) > kCommon) return kUnseen;
    return before;
  }
  // Word pairs that are mostly a corpus misspelling (觉 的 for 觉得); a short list, scanned linearly.
  using Pairs = std::vector<std::pair<int32_t, int32_t>>;
  static bool HasPair(const Pairs& pairs, int32_t first, int32_t second) {
    for (const auto& pair : pairs)
      if (pair.first == first && pair.second == second) return true;
    return false;
  }
  // A pair in typo_bigrams is scored from the second word's lower-order probability, as an unseen pair.
  double Chain(int32_t history2, int32_t history, bool first, bool sentence_start,
               const std::vector<int32_t>& parts, int32_t* last2, int32_t* last,
               const Pairs* typo_bigrams = nullptr) const;

 private:
  T9NgramModel() = default;
  bool Map(const std::string& path);
  bool MapV2(const char* bytes);
  bool MapV3(const char* bytes);
  void MakeGains();
  void MakeUnits();
  double Unit(int32_t history, int32_t word) const {
    const auto& units = units_[history == kAfterOrdinal];
    const auto found = std::lower_bound(units.begin(), units.end(), word, [](const auto& unit, int32_t id) { return unit.first < id; });
    return word >= 0 && found != units.end() && found->first == word ? found->second : kNotCounted;
  }

  double LnLower(int32_t word) const {
    return compact_ ? cyime_t9_ngram::DequantizeLog(words3_[word * 3]) : words_[word].ln_lower;
  }
  double LnMl(int32_t word) const {
    return compact_ ? cyime_t9_ngram::DequantizeLog(words3_[word * 3 + 1]) : words_[word].ln_ml;
  }
  double LnBackoff(int32_t word) const {
    return compact_ ? cyime_t9_ngram::DequantizeLog(words3_[word * 3 + 2]) : words_[word].ln_backoff;
  }
  double BigramLogp(uint64_t i) const {
    return compact_ ? cyime_t9_ngram::DequantizeLog(logp3_[i]) : logp_[i];
  }
  double BigramBackoff(uint64_t i) const {
    return compact_ ? cyime_t9_ngram::DequantizeLog(bigram_backoff3_[i]) : bigram_backoff_[i];
  }
  double TriLogp(uint64_t i) const {
    return compact_ ? cyime_t9_ngram::DequantizeLog(tri_logp3_[i]) : tri_logp_[i];
  }
  uint64_t TriBegin(uint64_t b) const {
    return compact_ ? static_cast<uint64_t>(tri_base_[b >> tri_block_shift_]) + tri_lo_[b] : tri_begin_[b];
  }
  // Index of `word` in the ascending id range [first, last) of a table, or -1.
  int64_t FindBigram(uint64_t first, uint64_t last, uint32_t word) const;
  int64_t FindTrigram(uint64_t first, uint64_t last, uint32_t word) const;

  mutable std::atomic<const cyime::PersonNames*> names_{nullptr};
  mutable std::shared_ptr<const cyime::PersonNames> names_kept_;
  mutable std::atomic<bool> names_read_{false};
  bool compact_ = false;
  bool is_builtin_ = false;
  uint32_t version_ = 0;
  uint32_t words_count_ = 0;
  int32_t eos_ = kUnseen;
  int32_t bos_ = kUnseen;
  uint64_t bigrams_ = 0;
  uint64_t trigrams_ = 0;
  uint64_t hash_mask_ = 0;
  float unseen_lower_ = 0;
  float unseen_ml_ = 0;
  uint32_t tri_block_shift_ = 0;
  // Version 2 tables.
  const cyime_t9_ngram::HashSlot* slots_ = nullptr;
  const cyime_t9_ngram::WordEntry* words_ = nullptr;
  const uint32_t* next_ = nullptr;
  const float* logp_ = nullptr;
  const float* bigram_backoff_ = nullptr;
  const uint32_t* tri_begin_ = nullptr;
  const uint32_t* tri_next_ = nullptr;
  const float* tri_logp_ = nullptr;
  // Version 3 tables.
  const uint64_t* slots3_ = nullptr;
  const int16_t* words3_ = nullptr;
  const uint8_t* next3_ = nullptr;
  const int16_t* logp3_ = nullptr;
  const int16_t* bigram_backoff3_ = nullptr;
  const uint32_t* tri_base_ = nullptr;
  const uint16_t* tri_lo_ = nullptr;
  const uint8_t* tri_next3_ = nullptr;
  const int16_t* tri_logp3_ = nullptr;
  // Shared.
  const uint32_t* begin_ = nullptr;
  void* data_ = nullptr;
  size_t size_ = 0;
  std::vector<uint64_t> gained_;                 // a bit for each word: whether it is in gains_
  std::vector<std::pair<int32_t, double>> gains_;  // by word
  std::vector<std::pair<int32_t, double>> units_[2];  // by word: after an amount, after an ordinal
};

#endif  // CYIME_T9_NGRAM_MODEL_H_
