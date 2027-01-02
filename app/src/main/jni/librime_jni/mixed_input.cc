// 中英混输: see mixed_input.h.
#include "mixed_input.h"
#include "after_capital.h"
#include "exact_letter_mask.h"
#include "recent_pronoun.h"
#include "../cyime_rime/unread_words.h"

#include <algorithm>
#include <array>
#include <cctype>
#include <chrono>
#include <cmath>
#include <fstream>
#include <functional>
#include <future>
#include <limits>
#include <map>
#include <memory>
#include <optional>
#include <regex>
#include <set>
#include <string_view>
#include <system_error>
#include <unordered_map>
#include <unordered_set>
#include <utility>
#include <vector>

#include <rime/candidate.h>
#include <rime/config.h>
#include <rime/context.h>
#include <rime/deployer.h>
#include <rime/dict/dictionary.h>
#include <rime/dict/prism.h>
#include <rime/dict/table.h>
#include <rime/dict/user_dictionary.h>
#include <rime/dict/corrector.h>
#include <rime/engine.h>
#include <rime/filter.h>
#include <rime/gear/script_translator.h>
#include <rime/gear/translator_commons.h>
#include <rime/registry.h>
#include <rime/resource.h>
#include <rime/schema.h>
#include <rime/segmentation.h>
#include <rime/service.h>
#include <rime/translation.h>
#include <rime/translator.h>
#include <t9_ngram_model.h>
#include <t9_sentence_scorer.h>
#include <learned_context.h>
#include <text_before.h>
#include <utf8.h>

// cyime_rime/t9_cylm_sentence.h (that header needs CyLM's own include path).
namespace rime {
void T9CylmSuspend(bool on);
}  // namespace rime

namespace cyime {
namespace {
using namespace rime;

constexpr char kOption[] = "cyime_mixed_input";
constexpr char kType[] = "cyime_mixed";
constexpr size_t kMaxInput = 48;
constexpr size_t kMaxWord = 20;
// The readings of one pinyin piece the word model chooses among, and the sentences it keeps while joining pieces.
constexpr size_t kPieceReadings = 4;
constexpr size_t kBeam = 8;
// Pieces converted that were not converted for an earlier key (typing extends only the last one).
constexpr size_t kMaxNewPieces = 24;
// The last piece's final syllable typed only in part (lo|g for 老公 against the word log): it is still being typed, so
// such a reading pays this much against a cut that reads those letters in full.
constexpr double kPartialTail = 3.0;
// A reading of a piece its letters do not spell in full (corrected, fuzzy, abbreviated): 你想 for nixian against 你先.
constexpr double kInexact = 5.0;
// The main translator's order of a piece's readings (its user dictionary, phrases and context): each place down costs
// this much.
constexpr double kReadingRank = 1.0;
// An English word whose letters also read as whole syllables (you, men, demo): pinyin is what was most likely meant.
// On merged keys (14 keys, merged-key layouts), where the same keys spell many more words: measured on 14 keys,
// mid-typing English flashes 222 -> 118 of 2153 sentences for 77 -> 74 of 168 mixed sentences right. On 26 keys the
// same cost lost 5 of 111 mixed sentences for 30 fewer flashes (74 -> 44), so it is 0 there.
constexpr double kPinyinWordMerged = 3.0;
// Merged keys spell English words in most Chinese input, and converting the pinyin after each is most of what mixed
// input costs per key: none after a start where the sentence is this much less likely than the menu's reading of the
// same letters. 14 keys, 60 Chinese sentences: per-key p90 +3.1 ms -> +0.6 ms over the option off, mixed sentences
// right 74 -> 74 of 168 (4: 72, 12: 73 and +1.4 ms). On 26 keys it lost 3 of 114 for time not needed there.
constexpr double kPieceBehindMerged = 8.0;
// English words the model lacks: its unseen-word probability, and less the lower the word ranks in the English list
// (cyime_english.dict.yaml weight 10000 - rank, 1 for words outside the top 10000).
constexpr double kRankSpan = 2.0;
constexpr double kUnrankedExtra = 3.0;
// Two-letter words: almost all are abbreviations or pinyin syllables; only these and capitals typed on purpose.
// (Those with a v, or that begin with i or u, read as no pinyin, not by their initials either: MV 的导演 came out 美V的导演.
// CD, QQ, HR stay out: cd is 成都 to someone who types common words by their initials.)
const std::set<std::string> kTwoLetter = {"ok", "hi", "go", "no", "up", "ai", "id", "pk", "ps", "tv", "pc"};
const std::set<std::string> kNoPinyin = {"mv", "vr", "vs", "ip", "iq", "it", "ui"};  // not in 双拼: 小鹤 ui is 是, vs 中

const std::set<std::string> kOffTwoLetter = {"ok", "mv", "vr", "vs", "ip", "iq", "tv"};  // with 中英混输 off

bool IsLetter(char c) { return (c >= 'a' && c <= 'z') || (c >= 'A' && c <= 'Z'); }
char Lower(char c) { return c >= 'A' && c <= 'Z' ? static_cast<char>(c - 'A' + 'a') : c; }
std::string LowerOf(const std::string& s) {
  std::string out(s);
  for (auto& c : out) c = Lower(c);
  return out;
}

bool IsCapital(char c) { return c >= 'A' && c <= 'Z'; }
bool HasCapital(std::string_view s) { return std::any_of(s.begin(), s.end(), IsCapital); }

// eBay, iPhone, eBook: names that begin so, however the list writes them.
bool SmallThenCapital(std::string_view s, size_t at) {
  return at + 1 < s.size() && (s[at] == 'e' || s[at] == 'i') && IsCapital(s[at + 1]);
}

// What a word typed exactly so gains over its end with pinyin before it (WrittenSo): 我的iPad against 我得Pad. 4 is enough for
// all of 23 but 这iPad, and at 8 我爱Mac and 我要买PC still are not 我啊iMac and 我要吗IPC.
constexpr double kWrittenSo = 6.0;

// ---- English word list ----

struct Word {
  std::string text;  // as the dictionary writes it (WiFi, PPT, iPhone)
  int weight = 1;    // cyime_english.dict.yaml (10000 - rank), 1 outside the top 10000
  bool caps = false; // all capitals (an acronym)
};

class Lexicon {
 public:
  // The lists in use: all of them (18 thousand words), or with 中英混输 off and no capital typed only the words common in
  // Chinese text (ok, PPT, WiFi), some 1300.
  static Lexicon& Get() {
    if (!Current()) Use(false);
    Lexicon& lexicon = *Current();
    if (lexicon.reading_.valid()) lexicon.reading_.get();
    return lexicon;
  }
  static void Use(bool common) {
    static Lexicon all(false), few(true);
    Current() = common ? &few : &all;
  }
  bool Loaded() const { return loaded_ && shared_ == Shared(); }
  void EnsureLoaded() {
    if (!Loaded()) Load(Shared());
  }
  // Read while the next key is typed: a capital by itself is no word yet, and must not wait for the lists.
  void LoadMeanwhile() {
    try {
      reading_ = std::async(std::launch::async, [this, shared = Shared()] {
        try {
          Load(shared);
        } catch (const std::exception&) {  // out of memory: no words, rather than half of them
          nodes_.assign(1, Node());
          words_.clear();
          next_word_.clear();
        }
      });
    } catch (const std::system_error&) {  // no thread to be had: the next key reads them
    }
  }
  // Word tables of the deployed set in use (RimePaths.active), never the files being edited.
  static std::string Shared() { return Service::instance().deployer().shared_data_dir.string(); }
  void Load(const std::string& shared) {
    shared_ = shared;
    loaded_ = true;
    nodes_.assign(1, Node());
    words_.clear();
    next_word_.clear();
    // 54 thousand lines, 20 ms on a computer.
    std::unordered_map<std::string, bool> counted;
    if (common_) counted = CountedWords();
    // What was not counted stays (UncommonEnglish); of these only names with a capital inside, which the lists hold on
    // purpose (iPhone, KTV, YouTube: 700).
    const auto wanted = [&](std::string_view text, std::string_view code) {
      if (!Usable(text, code)) return false;
      if (!common_) return true;
      if (counted.empty()) return false;
      const auto it = counted.find(std::string(code));
      if (it != counted.end()) return it->second && code != "ing";
      // Three letters: only what holds no syllable (KTV, KFC, GPT), not Ian, Ada.
      return HasCapital(text.substr(1)) && (code.size() > 3 || code.find_first_of("aeiouv") == std::string_view::npos || code == "ktv");
    };
    const auto english = ReadFile("cyime_english.dict.yaml");
    std::vector<int> weights(1, 0);  // of each node
    ReadDict(english, [&](std::string_view text, std::string_view code, int weight) {
      if (!wanted(text, code)) return;
      const int node = Reach(code);
      if (weights.size() < nodes_.size()) weights.resize(nodes_.size(), 0);
      weights[node] = std::max(weights[node], weight);
    });
    auto add = [&](std::string_view text, std::string_view code, int) {
      if (!wanted(text, code)) return;
      const int node = Reach(code);
      int last = -1;
      for (int at = nodes_[node].word; at >= 0; last = at, at = next_word_[at])
        if (words_[at].text == text) return;
      Word word;
      word.text = text;
      word.weight = static_cast<size_t>(node) < weights.size() && weights[node] > 0 ? weights[node] : 1;
      // The names kept with 中英混输 off (KTV): some 700 for everybody, not the 18 thousand rare words weight 1 stands for.
      if (common_ && word.weight == 1 && HasCapital(text.substr(1))) word.weight = 5000;
      word.caps = std::all_of(text.begin(), text.end(), [](char c) { return c >= 'A' && c <= 'Z'; });
      const int index = static_cast<int>(words_.size());
      (last < 0 ? nodes_[node].word : next_word_[last]) = index;
      words_.push_back(std::move(word));
      next_word_.push_back(-1);
    };
    ReadDict(ReadFile("en_dicts/en.dict.yaml"), add);
    ReadDict(ReadFile("en_dicts/en_ext.dict.yaml"), add);
    ReadDict(english, add);
    nodes_.shrink_to_fit();
    words_.shrink_to_fit();
    next_word_.shrink_to_fit();
  }
  // The letters that go on from a node are a list, 16 bytes each: with a table of 26 for each of 64 thousand nodes they took
  // 9 MB, and since 2026-12-27 this is read for everybody who types an English word with Shift.
  struct Node {
    int32_t child = -1, sibling = -1, word = -1;
    char letter = 0;
  };
  int Next(int node, char lower) const {
    for (int at = nodes_[node].child; at >= 0; at = nodes_[at].sibling)
      if (nodes_[at].letter == lower) return at;
    return -1;
  }
  template <class F>
  void Children(int node, F&& f) const {
    for (int at = nodes_[node].child; at >= 0; at = nodes_[at].sibling) f(at);
  }
  // The words that end at a node, in the order of the lists.
  template <class F>
  void Words(int node, F&& f) const {
    for (int at = nodes_[node].word; at >= 0; at = next_word_[at]) f(at);
  }
  bool HasWords(int node) const { return nodes_[node].word >= 0; }
  const Word& word(int i) const { return words_[i]; }
  int Weight(const std::string& lower) const {
    int node = 0;
    for (char c : lower) {
      if (c < 'a' || c > 'z') return 0;
      node = Next(node, c);
      if (node < 0) return 0;
    }
    int best = 0;
    Words(node, [&](int i) { best = std::max(best, words_[i].weight); });
    return best;
  }

 private:
  explicit Lexicon(bool common) : common_(common) {}
  static Lexicon*& Current() {
    static Lexicon* current = nullptr;
    return current;
  }
  // The words the setting promises when 中英混输 is off: as candidate_policy.cc's UncommonEnglish takes them.
  // True for the common ones, false for the others it has counted.
  std::unordered_map<std::string, bool> CountedWords() const {
    const auto file = ReadFile("cyime_english_weights.txt");
    std::unordered_map<std::string, bool> words;
    std::string_view rest(file);
    double common = 0;
    while (!rest.empty()) {
      const auto end = std::min(rest.find('\n'), rest.size());
      const auto line = rest.substr(0, end);
      rest.remove_prefix(std::min(end + 1, rest.size()));
      const auto tab = line.find('\t');
      if (tab == std::string_view::npos) continue;
      const double number = std::atof(std::string(line.substr(tab + 1)).c_str());
      if (line.substr(0, tab) == "#! common") common = number;
      else words.emplace(line.substr(0, tab), common > 0 && number >= common);
    }
    return words;
  }
  std::string ReadFile(const std::string& name) const {
    std::ifstream in(shared_ + "/" + name, std::ios::binary);
    std::string all;
    in.seekg(0, std::ios::end);
    if (in && in.tellg() > 0) {
      all.resize(static_cast<size_t>(in.tellg()));
      in.seekg(0);
      if (!in.read(all.data(), static_cast<std::streamsize>(all.size()))) all.clear();
    }
    return all;
  }
  // Letters only, two and more, spelt by themselves.
  static bool Usable(std::string_view text, std::string_view code) {
    if (text.size() < 2 || text.size() > kMaxWord || text.size() != code.size()) return false;
    for (size_t i = 0; i < text.size(); ++i)
      if (!IsLetter(text[i]) || Lower(text[i]) != code[i]) return false;
    return true;
  }
  template <class F>
  static void ReadDict(std::string_view file, F&& add) {
    bool body = false;
    while (!file.empty()) {
      const auto end = std::min(file.find('\n'), file.size());
      auto line = file.substr(0, end);
      file.remove_prefix(std::min(end + 1, file.size()));
      if (!line.empty() && line.back() == '\r') line.remove_suffix(1);
      if (!body) {
        body = line == "...";
        continue;
      }
      if (line.empty() || line[0] == '#') continue;
      const auto tab = line.find('\t');
      if (tab == std::string_view::npos) continue;
      const auto tab2 = std::min(line.find('\t', tab + 1), line.size());
      int weight = 0;
      for (size_t i = tab2 + 1; i < line.size() && line[i] >= '0' && line[i] <= '9' && weight < 100000000; ++i) weight = weight * 10 + line[i] - '0';
      add(line.substr(0, tab), line.substr(tab + 1, tab2 - tab - 1), std::max(1, weight));
    }
  }
  // The node of `code`, made when there is none.
  int Reach(std::string_view code) {
    int node = 0;
    for (char c : code) {
      int next = Next(node, c);
      if (next < 0) {
        next = static_cast<int>(nodes_.size());
        Node added;
        added.letter = c;
        int before = -1, after = nodes_[node].child;  // from a to z
        while (after >= 0 && nodes_[after].letter < c) before = std::exchange(after, nodes_[after].sibling);
        added.sibling = after;
        nodes_.push_back(added);
        (before < 0 ? nodes_[node].child : nodes_[before].sibling) = next;
      }
      node = next;
    }
    return node;
  }

  const bool common_;
  std::future<void> reading_;  // LoadMeanwhile; Get() waits for it, so nothing else sees the lists half read
  bool loaded_ = false;
  std::string shared_;
  std::vector<Node> nodes_;
  std::vector<Word> words_;
  std::vector<int32_t> next_word_;  // the next one spelt alike
};

// The model's word for an English text: as written, lower case, capitalized, upper case.
int32_t EnglishId(const T9NgramModel* model, const std::string& text) {
  int32_t id = model->Id(text);
  if (id != T9NgramModel::kUnseen) return id;
  std::string lower = LowerOf(text);
  if ((id = model->Id(lower)) != T9NgramModel::kUnseen) return id;
  std::string cap = lower;
  cap[0] = static_cast<char>(std::toupper(static_cast<unsigned char>(cap[0])));
  if ((id = model->Id(cap)) != T9NgramModel::kUnseen) return id;
  std::string upper = lower;
  for (auto& c : upper) c = static_cast<char>(std::toupper(static_cast<unsigned char>(c)));
  return model->Id(upper);
}

// Letters no list has, typed with Shift (Rihanna, Johnnylulu): as they were typed, a word however long.
constexpr size_t kMinName = 3;
// … no longer than this where the capital may be a letter before pinyin: 少年A渡边修哉 in 双拼 came out as one word otherwise.
constexpr size_t kLongestNameOrLetter = 7;
constexpr double kNameBase = 3.0, kNameLetter = 2.0;
double UnknownEnglish(const T9NgramModel* model, const std::string& text) {
  const double unseen = model->LogProb(T9NgramModel::kUnseen, T9NgramModel::kUnseen);
  const int weight = Lexicon::Get().Weight(LowerOf(text));
  if (weight == 0 && text.size() >= kMinName && IsCapital(text[0]) && !IsCapital(text[1])) {
    return unseen - kNameBase - kNameLetter * text.size();
  }
  if (weight > 1) return unseen - kRankSpan * (1.0 - std::min(weight, 10000) / 10000.0);
  return unseen - kRankSpan - kUnrankedExtra;
}

// One scored token: the model word, and the price of an English or OOV dictionary word the model lacks
// (NaN: price from the model).
struct Token {
  int32_t id;
  double price;
};

struct WholeSpan {
  size_t offset = 0;
  size_t length = 0;
  double price = 0.0;
};

constexpr double kDictionaryToModel = -3.75 + 2.1;

size_t HanCount(std::string_view s) {
  size_t n = 0;
  for (unsigned char c : s) {
    if ((c & 0xc0) != 0x80 && c >= 0x80) ++n;
  }
  return n;
}

// Whether a word the model lacks is priced once, by its own weight: a dictionary word that is used at all, or a name the
// user picked (two to four characters, none of which make a word of the model together, as in t9_sentence_rescore.cc).
// Not any other phrase the user picked: the model prices its words, and once whole it cost a tenth of them. After 能帮我找一家
// was picked once, 能帮我找一家有 came out 能帮我找一家you: the mixed sentence had the phrase at the one price, the
// pinyin sentence, made of other words, had not (2026-12-23, 9 of 1000 sentences typed one after another).
bool PricedWhole(const T9NgramModel* model, const DictEntry& word) {
  const size_t chars = HanCount(word.text);
  if (chars < 2) return false;
  if (!(word.commit_count > 0 || word.evidence > 0)) return word.weight >= -13.5;
  if (word.evidence > 0 && word.sentence_weight - word.evidence_bonus >= -13.5) return true;  // the dictionary's share
  if (chars > 4 || !model) return false;
  std::vector<size_t> at;
  for (size_t i = 0; i < word.text.size(); ++i)
    if ((static_cast<unsigned char>(word.text[i]) & 0xc0) != 0x80) at.push_back(i);
  at.push_back(word.text.size());
  for (size_t i = 0; i + 2 < at.size(); ++i)
    for (size_t j = i + 2; j < at.size(); ++j)
      if (model->Id(word.text.substr(at[i], at[j] - at[i])) != T9NgramModel::kUnseen) return false;
  return true;
}

// What a word priced once is worth, NaN for one that is not. A term (long_words.h) that the rule above leaves out: what it is worth in
// the pinyin sentence beside this one.
double WholePrice(const T9NgramModel* model, const DictEntry& word) {
  if (PricedWhole(model, word)) return word.weight + kDictionaryToModel;
  const double term = model ? T9TermToWords(*model, word) : -HUGE_VAL;
  return std::isfinite(term) ? term : std::numeric_limits<double>::quiet_NaN();
}

std::vector<WholeSpan> ExtractWholeSpans(const T9NgramModel* model, const an<Candidate>& cand) {
  std::vector<WholeSpan> out;
  if (!cand) return out;
  auto genuine = Candidate::GetGenuineCandidate(cand);
  if (auto sentence = As<Sentence>(genuine)) {
    const std::string& full = cand->text();
    size_t byte = 0;
    for (const auto& w : sentence->components()) {
      const size_t len = w.text.size();
      if (byte + len > full.size() || full.compare(byte, len, w.text) != 0) {
        out.clear();
        break;
      }
      if (const double price = WholePrice(model, w); !std::isnan(price)) out.push_back({byte, len, price});
      byte += len;
    }
  } else if (auto phrase = As<Phrase>(genuine)) {
    const std::string& full = cand->text();
    if (phrase->entry().text == full) {
      if (const double price = WholePrice(model, phrase->entry()); !std::isnan(price)) out.push_back({0, full.size(), price});
    } else if (HanCount(full) >= 2 && phrase->weight() >= -13.5) {
      out.push_back({0, full.size(), phrase->weight() + kDictionaryToModel});
    }
  }
  return out;
}

bool Learned(const DictEntry& word) { return word.commit_count > 0 || word.evidence > 0; }
// A name or a word of the user's own, which the models do not know and would trade for a common one that sounds alike
// (as T9KeepsLearnedNames). Not every word picked once: after a few days that is most of them.
bool HoldsLearned(const T9NgramModel* model, const an<Candidate>& cand) {
  const auto own = [&](const DictEntry& word) {
    return Learned(word) && HanCount(word.text) >= 2 && model && model->Id(word.text) == T9NgramModel::kUnseen;
  };
  const auto genuine = Candidate::GetGenuineCandidate(cand);
  if (const auto sentence = As<Sentence>(genuine))
    return std::any_of(sentence->components().begin(), sentence->components().end(), own);
  const auto phrase = As<Phrase>(genuine);
  return phrase && own(phrase->entry());
}

void Tokenize(const T9NgramModel* model, const std::string& text, std::vector<Token>* out,
              const std::vector<WholeSpan>* wholes = nullptr) {
  size_t i = 0;
  std::vector<int32_t> parts;
  while (i < text.size()) {
    if (IsLetter(text[i])) {
      size_t j = i;
      while (j < text.size() && IsLetter(text[j])) ++j;
      const std::string word = text.substr(i, j - i);
      const int32_t id = EnglishId(model, word);
      out->push_back({id, id == T9NgramModel::kUnseen ? UnknownEnglish(model, word)
                                                       : std::numeric_limits<double>::quiet_NaN()});
      i = j;
      continue;
    }
    const unsigned char c = static_cast<unsigned char>(text[i]);
    if (c < 0x80) {  // digits, spaces, punctuation: not scored
      ++i;
      continue;
    }
    size_t j = i;
    while (j < text.size() && static_cast<unsigned char>(text[j]) >= 0x80) ++j;
    size_t cursor = i;
    if (wholes && !wholes->empty()) {
      for (const auto& w : *wholes) {
        if (w.offset < cursor || w.offset + w.length > j) continue;
        if (model->Id(text.substr(w.offset, w.length)) != T9NgramModel::kUnseen) continue;
        if (w.offset > cursor) {
          model->Decompose(text.substr(cursor, w.offset - cursor), &parts);
          for (int32_t id : parts) out->push_back({id, std::numeric_limits<double>::quiet_NaN()});
        }
        out->push_back({T9NgramModel::kUnseen, w.price});
        cursor = w.offset + w.length;
      }
    }
    if (cursor < j) {
      model->Decompose(text.substr(cursor, j - cursor), &parts);
      for (int32_t id : parts) out->push_back({id, std::numeric_limits<double>::quiet_NaN()});
    }
    i = j;
  }
}

struct ChainState {
  double score = 0;
  int32_t a = T9NgramModel::kUnseen, b = T9NgramModel::kUnseen;
  bool started = false;
};

void Extend(const T9NgramModel* model, const std::vector<Token>& tokens, ChainState* state) {
  for (const auto& t : tokens) {
    double p;
    if (!std::isnan(t.price)) p = t.price;
    else if (!state->started) p = model->Start(t.id, false);
    else p = model->LogProb3(state->a, state->b, t.id);
    state->score += p;
    state->a = state->started ? state->b : T9NgramModel::kUnseen;
    state->b = t.id;
    state->started = true;
  }
}

// ---- Key layouts ----

// Which letters each typed key stands for: 14 keys type Q for q and w (derive/^(.{N})[qw](.*)$/$1Q$2/), the
// keyboard's merged-key layouts type a for a and s (derive/[s]/a/); other layouts type the letters themselves.
struct KeyMap {
  std::array<std::string, 128> letters;
  bool merged = false;
  KeyMap() {
    for (int c = 0; c < 128; ++c) {
      if (c >= 'a' && c <= 'z') letters[c] = std::string(1, static_cast<char>(c));
      else if (c >= 'A' && c <= 'Z') letters[c] = std::string(1, static_cast<char>(c - 'A' + 'a'));
    }
  }
  void Read(Config* config) {
    auto list = config->GetList("speller/algebra");
    if (!list) return;
    static const std::regex grouped(R"(^derive/\^\(\.\{\d+\}\)\[([a-z]+)\]\(\.\*\)\$/\$1([A-Za-z])\$2/$)");
    static const std::regex merged_letter(R"(^derive/\[([a-z]+)\]/([a-z])/$)");
    std::map<char, std::set<char>> groups;
    for (size_t i = 0; i < list->size(); ++i) {
      auto value = As<ConfigValue>(list->GetAt(i));
      if (!value) continue;
      const std::string rule = value->str();
      std::smatch m;
      if (std::regex_match(rule, m, grouped) || std::regex_match(rule, m, merged_letter)) {
        const char key = m[2].str()[0];
        for (char c : m[1].str()) groups[key].insert(c);
        if (key >= 'a' && key <= 'z') groups[key].insert(key);
      }
    }
    for (const auto& g : groups) {
      letters[static_cast<unsigned char>(g.first)] = std::string(g.second.begin(), g.second.end());
      merged = true;
    }
    std::string pairs;
    if (merged && config->GetString(exact_letter::kAliases, &pairs)) {
      for (size_t i = 0; i + 1 < pairs.size(); i += 2) {
        const auto code = static_cast<unsigned char>(pairs[i + 1]);
        if (code < letters.size() && letters[code].empty() && pairs[i] >= 'a' && pairs[i] <= 'z')
          letters[code] = std::string(1, pairs[i]);
      }
    }
  }
};

// ---- The translator ----

class MixedCandidate : public SimpleCandidate {
 public:
  MixedCandidate(size_t start, size_t end, const std::string& text, double score, int typed_tail, bool scored,
                 bool completion = false, bool explicit_word = false, bool partial_tail = false)
      : SimpleCandidate(kType, start, end, text), score_(score), typed_tail_(typed_tail), scored_(scored),
        completion_(completion), explicit_word_(explicit_word), partial_tail_(partial_tail) {}
  bool completion() const { return completion_; }
  bool explicit_word() const { return explicit_word_; }
  // Whether the typed letters read as whole syllables, the last one perhaps typed in part.
  bool typed_full() const { return typed_tail_ >= 0; }
  // -1 no, 0 whole syllables to the end, 1 last syllable typed in part.
  int typed_tail() const { return typed_tail_; }
  // Whether the mixed candidate itself ends with an incomplete Chinese syllable.
  bool partial_tail() const { return partial_tail_; }
  // Every capital typed may also be a letter by itself with pinyin after it (Upan, Eye…): the menu's reading is weighed.
  bool letter_possible() const { return letter_possible_; }
  void set_letter_possible(bool in_part) { letter_possible_ = true; letter_in_part_ = in_part; }
  bool letter_in_part() const { return letter_in_part_; }  // the last syllable after the last letter is typed in part (St)
  double score() const { return score_; }
  bool scored() const { return scored_; }

 private:
  double score_;
  int typed_tail_;
  bool scored_, completion_, explicit_word_, partial_tail_;
  bool letter_possible_ = false, letter_in_part_ = false;
};

// The main translator's settings and dictionaries. What is picked is learned once, by the main one: this copy never opens,
// commits or reverts the shared user dictionary's transactions, for its commit, delete and backspace handlers return early
// without a user dictionary, and it has one only while a piece is read (Reading). Without it a name the user had picked
// was lost behind an English word: Lisagaosuzhangshan 张山 after 张珊 was picked three times (2026-12-27).
class QuietScriptTranslator : public ScriptTranslator {
 public:
  explicit QuietScriptTranslator(const Ticket& ticket) : ScriptTranslator(ticket) { learned_.swap(user_dict_); }
  bool Memorize(const CommitEntry&) override { return true; }
  bool ProcessSegmentOnCommit(CommitEntry&, const Segment&) override { return true; }
  // As long as a translation of Query is read.
  class Reading {
   public:
    explicit Reading(QuietScriptTranslator* t) : t_(t) { t_->learned_.swap(t_->user_dict_); }
    ~Reading() { t_->learned_.swap(t_->user_dict_); }
    Reading(const Reading&) = delete;

   private:
    QuietScriptTranslator* t_;
  };

 private:
  the<UserDictionary> learned_;
};

an<const T9NgramModel> OpenModel(Engine* engine) {
  std::string model;
  if (!engine->schema()->config()->GetString("t9/ngram_model", &model) || model.empty()) return nullptr;
  const ResourceType type{"t9_ngram", "", ".lm"};
  the<ResourceResolver> resolver(Service::instance().CreateResourceResolver(type));
  auto opened = T9NgramModel::Open(resolver->ResolvePath(model).string());
  if (!opened) opened = T9NgramModel::Open(resolver->ResolvePath(model + "_builtin").string());
  return opened;
}

// The mixed sentence the translator made for the engine's current input. The translator hands it to the order filter
// here instead of to the menu: the candidate rules (cyime_candidate_policy) order the menu as if it were not there,
// and the filter leaves every input without one untouched.
struct Made {
  an<MixedCandidate> sentence;
  an<MixedCandidate> completion;  // of the English word being typed at the end, in second place
};
std::map<const Engine*, Made>& Produced() {
  static auto* produced = new std::map<const Engine*, Made>;  // engines may outlive the statics
  return *produced;
}

std::map<const Engine*, an<Candidate>>& SeenMixed() {
  static auto* seen = new std::map<const Engine*, an<Candidate>>;
  return *seen;
}

// The menu's first candidates for each input typed so far that read all of it in Chinese, with whether the letters
// spell each in full: while the letters before the first English word were typed, the menu showed them read with
// everything the main translator weighs (CyLM, the user dictionary, context). The piece the input starts with takes
// its readings from here instead of converting them again, which is most of what mixed input costs per key.
// Cleared on commit.
struct PieceReading {
  std::string text;
  bool spelt_in_full = false;
  std::string preedit;
  std::vector<WholeSpan> wholes;
  bool learned = false;  // HoldsLearned
};
using Readings = std::vector<PieceReading>;
std::map<const Engine*, std::unordered_map<std::string, Readings>>& MenuFirsts() {
  static auto* firsts = new std::map<const Engine*, std::unordered_map<std::string, Readings>>;
  return *firsts;
}

class MixedTranslator : public Translator {
 public:
  explicit MixedTranslator(const Ticket& ticket) : Translator(ticket) {
    if (!engine_) return;
    keys_.Read(engine_->schema()->config());
    // 识别双拼（含用户自建 custom_shuangpin_*，F4）：优先读 schema/input_scheme 与 t9/rescore_keys_per_syllable，schema_id 仅兜底外部导入。
    std::string input_scheme;
    int keys_per_syllable = 0;
    const std::string& id = engine_->schema()->schema_id();
    double_pinyin_ =
        (engine_->schema()->config()->GetString("schema/input_scheme", &input_scheme) &&
         input_scheme == "double_pinyin") ||
        (engine_->schema()->config()->GetInt("t9/rescore_keys_per_syllable", &keys_per_syllable) &&
         keys_per_syllable == 2) ||
        id.find("double_pinyin") != std::string::npos ||
        id.rfind("custom_shuangpin_", 0) == 0;
    Context* context = engine_->context();
    if (context->get_option(kOption)) MakePinyin();
    // Made when the option is on, so the default (off) costs nothing; never while a key is composed.
    option_ = context->option_update_notifier().connect([this](Context* ctx, const std::string& name) {
      if (name == kOption && ctx->get_option(kOption)) MakePinyin();
    });
    commit_ = context->commit_notifier().connect([this](Context*) {
      pieces_.clear();
      MenuFirsts().erase(engine_);
      SeenMixed().erase(engine_);
    });
    // Cancelling a composition and moving the caret changes the reading of the same keys
    // without a commit; updating indirect/direct auxiliary code properties also changes piece readings.
    double ctx_weight = 0.0;
    bool learned_ctx = false;
    const bool uses_left_context =
        engine_->schema()->config()->IsMap("full_pinyin") ||
        (engine_->schema()->config()->GetDouble("t9/context_weight", &ctx_weight) && ctx_weight > 0.0) ||
        (engine_->schema()->config()->GetBool("t9/learned_context", &learned_ctx) && learned_ctx);
    left_context_ = context->property_update_notifier().connect([this, uses_left_context](Context*, const std::string& name) {
      if (uses_left_context && name == "cyime_left_context") {
        MenuFirsts().erase(engine_);
      } else if (name == "cyime_aux" || name == "cyime_aux_auto") {
        pieces_.clear();
        MenuFirsts().erase(engine_);
      }
    });
  }
  ~MixedTranslator() override {
    Produced().erase(engine_);
    MenuFirsts().erase(engine_);
    SeenMixed().erase(engine_);
    option_.disconnect();
    commit_.disconnect();
    left_context_.disconnect();
  }

  an<Translation> Query(const std::string& input, const Segment& segment) override {
    if (!engine_) return nullptr;
    Produced().erase(engine_);
    Made made;
    made.sentence = Make(input, segment, &made.completion);
    if (made.sentence || made.completion) Produced()[engine_] = made;
    return nullptr;
  }

 private:
  an<MixedCandidate> Make(const std::string& raw, const Segment& segment, an<MixedCandidate>* completed) {
    if (!segment.HasTag("abc")) return nullptr;
    // With the option off (the default) only words typed with Shift are English inside Chinese: pinyin has no capitals
    // (zhizuorenshiLinda put in 制作人是LI你打). On merged keys a capital is a key.
    // Without a capital, only words common in Chinese text: the setting says they stay (ok没问题 came out 欧卡没问题).
    const bool off = !engine_->context()->get_option(kOption);
    if (off && keys_.merged) return nullptr;
    shifted_only_ = off && HasCapital(raw);
    common_only_ = off && !shifted_only_;
    Lexicon::Use(common_only_);
    if (!pinyin_) {
      if (!off) return nullptr;
      MakePinyin();
    }
    const size_t n = raw.size();
    if (common_only_ && n < 3 && !Lexicon::Get().Loaded()) {
      Lexicon::Get().LoadMeanwhile();
      return nullptr;
    }
    if (shifted_only_ && IsCapital(raw.back()) && !HasCapital(std::string_view(raw).substr(0, n - 1)) && !Lexicon::Get().Loaded()) {
      Lexicon::Get().LoadMeanwhile();
      return nullptr;
    }
    if (n < 3 || n > kMaxInput) return nullptr;
    for (char c : raw) if (!IsLetter(c) && c != '\'') return nullptr;
    // Keep the spelling used for word search and cached Chinese pieces in
    // step with the main translation. Identical taps and swipes have different readings.
    const auto exact = keys_.merged ? exact_letter::Segment(
        engine_->context()->get_property(exact_letter::kProperty), engine_->context()->input(),
        segment.start, raw) : std::string();
    const auto& input = exact.empty() ? raw : exact;
    const bool separated = input.find('\'') != std::string::npos;
    if (separated && (keys_.merged || input.front() == '\'' || input.back() == '\'' ||
                      input.find("''") != std::string::npos)) return nullptr;
    auto* dict = pinyin_->dict();
    if (!dict || !dict->loaded() || !dict->prism()) return nullptr;
    Lexicon::Get().EnsureLoaded();
    const auto generation = T9NgramModel::Generation();
    if (!model_checked_ || generation != model_generation_) {
      model_ = OpenModel(engine_);
      model_checked_ = true;
      model_generation_ = generation;
    }
    const T9NgramModel* model = model_.get();
    SyncAutoAux();

    if (separated) return ExplicitPieces(input, raw, segment, model);
    if (!keys_.merged && n >= 5) {
      const auto shift = input.find_last_of("ABCDEFGHIJKLMNOPQRSTUVWXYZ");
      if (shift != std::string::npos && shift && n - shift >= 3 &&
          !Lexicon::Get().Weight(LowerOf(input.substr(shift)))) {
        auto separated_input = input;
        separated_input.insert(shift, 1, '\'');
        if (auto c = ExplicitPieces(separated_input, raw, segment, model, n, shift); c && c->completion()) *completed = c;
      }
    }

    // English words: spans[i] = (end, words) for each word spelt by the keys from i.
    std::vector<std::vector<std::pair<size_t, std::vector<int>>>> spans(n + 1);
    bool any = false;
    for (size_t i = 0; i < n; ++i) FindWords(input, i, model, &spans[i], &any);
    Prism& prism = *dict->prism();
    Table* table = dict->primary_table().get();
    if (!keys_.merged) FindNames(prism, table, input, raw, &spans, &any);
    if (!any) return nullptr;

    // Pinyin, from the start, each word's start and each word's end: full[i] = ends e where input[i, e) reads as
    // whole syllables; tail[i]: input[i, n) reads with the last syllable typed in part.
    std::vector<std::set<size_t>> full(n + 1);
    std::vector<int> tail(n + 1, -1);  // -1 no, 0 whole syllables, 1 last syllable in part
    // With the option off what reads as pinyin to the end is looked at only after a pause (house: hou se), and then not for
    // the shortest words, which most Chinese holds (hi, ai, you, men): while typing, Chinese typed right neither changes nor
    // waits.
    if (common_only_) {
      Reach(prism, table, input, raw, 0, &full[0], &tail[0]);
      if (tail[0] >= 0) {
        if (!T9RefiningSentences()) return nullptr;
        any = false;
        for (size_t i = 0; i < n; ++i) {
          auto& at = spans[i];
          at.erase(std::remove_if(at.begin(), at.end(), [&](const auto& span) {
            const size_t length = span.first - i;
            if (length != 3) return length < 3;
            std::set<size_t> to;
            int last = -1;
            Reach(prism, table, input.substr(0, span.first), raw.substr(0, span.first), i, &to, &last);
            return to.count(span.first) > 0;
          }), at.end());
          any = any || !at.empty();
        }
        if (!any) return nullptr;
      }
      full[0].clear();
      tail[0] = -1;
    }
    std::set<size_t> starts{0};
    for (size_t i = 0; i < n; ++i)
      for (const auto& span : spans[i]) starts.insert(span.first);
    std::set<size_t> word_starts;
    for (size_t i = 0; i < n; ++i) if (!spans[i].empty()) word_starts.insert(i);
    starts.insert(word_starts.begin(), word_starts.end());  // for kPinyinWordMerged
    for (size_t s : starts) if (s < n) Reach(prism, table, input, raw, s, &full[s], &tail[s]);
    // Where one capital was typed and pinyin follows it to the next capital or the end (Upan, Azuo), it may be a letter by
    // itself, as the main translator reads it. Everywhere else it can only have begun a word.
    const auto letter_alone = [&](size_t at, bool* in_part) {
      if (at + 1 >= n || !IsCapital(input[at])) return true;
      const size_t next = std::find_if(input.begin() + at + 1, input.end(), IsCapital) - input.begin();
      if (next == at + 1) return false;
      std::set<size_t> to;
      int last = -1;
      Reach(prism, table, input.substr(0, next), raw.substr(0, next), at + 1, &to, &last);
      if (to.count(next)) return true;
      *in_part = next == n && last == 1;
      return *in_part;
    };

    // The sentence: a search from left to right over English words and pinyin pieces (the letters between two words,
    // or before the first, or after the last), at least one of each; a piece never follows a piece. States: position,
    // whether the last part was a piece, whether there was a piece; each keeps the kBeam most likely sentences.
    auto state_of = [](size_t at, bool after_piece, bool has_py) { return at * 4 + (after_piece ? 2 : 0) + (has_py ? 1 : 0); };
    // Which states can still reach the end with a whole sentence (pieces end where a word starts, or at the end).
    std::vector<char> live((n + 1) * 4, 0);
    live[state_of(n, true, true)] = live[state_of(n, false, true)] = 1;
    // What is left after 她告诉 was picked may be the name alone (Rihanna).
    const bool english_alone = shifted_only_ && segment.start > 0;
    if (english_alone) live[state_of(n, false, false)] = 1;
    for (size_t at = n; at-- > 0;) {
      for (int f = 0; f < 4; ++f) {
        const bool after_piece = f & 2, has_py = f & 1;
        bool ok = false;
        for (const auto& span : spans[at]) ok = ok || live[state_of(span.first, false, has_py)];
        if (!ok && !after_piece) {
          for (size_t e : full[at]) {
            if ((e == n && at > 0) || word_starts.count(e)) ok = ok || live[state_of(e, true, true)];
          }
          if (tail[at] == 1 && at > 0) ok = true;
        }
        live[state_of(at, after_piece, has_py)] = ok;
      }
    }
    if (!live[state_of(0, false, false)]) return nullptr;

    const bool pause = model && T9RefiningSentences();
    struct Part { size_t at, length; bool chinese; PieceReading reading; };
    struct Entry {
      std::string text;
      std::string preedit;
      ChainState chain;
      double extra;
      bool partial_tail = false;
      std::vector<Part> parts;  // the keys each part was made from, after a pause
    };
    struct Option {
      std::string text;
      double cost;
      std::string preedit;
      const std::vector<WholeSpan>* wholes = nullptr;
      bool partial_tail = false;
      bool learned = false;
    };
    auto rank = [](const Entry& e) { return e.chain.score - e.extra; };
    std::vector<std::vector<Entry>> beams((n + 1) * 4);
    beams[state_of(0, false, false)].push_back({std::string(), std::string(), ChainState(), 0.0, false, {}});
    size_t converted = 0;
    auto join_preedit = [](const std::string& a, const std::string& b) {
      if (a.empty()) return b;
      if (b.empty()) return a;
      return a + " " + b;
    };
    auto add = [&](const std::vector<Entry>& from, const std::vector<Option>& options, size_t at, size_t length, bool chinese,
                   std::vector<Entry>* to) {
      for (const auto& e : from) {
        for (const auto& option : options) {
          Entry x{e.text + option.text, join_preedit(e.preedit, option.preedit), e.chain, e.extra + option.cost,
                  option.partial_tail, e.parts};
          if (pause)
            x.parts.push_back({at, length, chinese, {option.text, false, option.preedit,
                               option.wholes ? *option.wholes : std::vector<WholeSpan>(), option.learned}});
          if (model) {
            std::vector<Token> tokens;
            Tokenize(model, option.text, &tokens, option.wholes);
            Extend(model, tokens, &x.chain);
          }
          to->push_back(std::move(x));
          if (!model) break;  // no model: the first reading of each part
        }
      }
      std::stable_sort(to->begin(), to->end(), [&](const Entry& x, const Entry& y) { return rank(x) > rank(y); });
      if (to->size() > kBeam) to->resize(kBeam);
    };
    for (size_t at = 0; at < n; ++at) {
      for (int f = 0; f < 4; ++f) {
        const bool after_piece = f & 2, has_py = f & 1;
        const auto& from = beams[state_of(at, after_piece, has_py)];
        if (from.empty()) continue;
        for (const auto& span : spans[at]) {
          const size_t to = state_of(span.first, false, has_py);
          if (!live[to]) continue;
          std::vector<Option> options;
          // Letters that also read as whole syllables (you, men, gen): pinyin is what the keyboard is for.
          const double cost = keys_.merged && full[at].count(span.first) ? kPinyinWordMerged : 0.0;
          const std::string raw_word = raw.substr(at, span.first - at);
          for (int w : span.second) {
            const std::string wt = w < 0 ? raw_word : WordText(input, at, span.first, Lexicon::Get().word(w));
            // 双拼 spells a character in two keys, not three: as many letters more hold more Chinese.
            const double price = w < 0 ? (double_pinyin_ ? kNameLetter / 2 * raw_word.size() : 0.0) :  // w < 0: a name, in no list
                                 !keys_.merged && WrittenSo(input, at, Lexicon::Get().word(w)) ? -kWrittenSo : cost;
            options.push_back({wt, price, keys_.merged ? raw_word : wt});
          }
          add(from, options, at, span.first - at, false, &beams[to]);
        }
        if (after_piece) continue;
        // Converting the pieces is most of the cost: none after a start already far behind the menu's reading of
        // the same letters.
        if (keys_.merged && at > 0 && model && Behind(input.substr(0, at), rank(from.front()), model)) continue;
        std::vector<std::pair<size_t, bool>> ends;  // end, last syllable in part
        for (size_t e : full[at]) {
          if ((e == n && at > 0) || word_starts.count(e)) ends.push_back({e, false});
        }
        if (tail[at] == 1 && at > 0 && !full[at].count(n)) ends.push_back({n, true});
        for (const auto& end : ends) {
          const size_t to = state_of(end.first, true, true);
          if (!live[to]) continue;
          const size_t len = end.first - at;
          const auto* readings = Convert(input.substr(at, len), raw.substr(at, len), at, at == 0, segment, &converted);
          if (!readings) continue;
          std::vector<Option> options;
          for (size_t i = 0; i < readings->size(); ++i) {
            const auto& r = (*readings)[i];
            options.push_back({r.text, kReadingRank * i + (end.second ? kPartialTail : r.spelt_in_full ? 0.0 : kInexact),
                               r.preedit, &r.wholes, end.second, r.learned});
          }
          add(from, options, at, len, true, &beams[to]);
        }
      }
    }
    const Entry* top = nullptr;
    for (int f : {2 + 1, 0 + 1, 0}) {
      if (!f && !english_alone) continue;
      for (const auto& e : beams[state_of(n, f & 2, f & 1)]) {
        if (!top || rank(e) > rank(*top)) top = &e;
      }
    }
    if (!top) return nullptr;
    std::string text = top->text, preedit = top->preedit;
    bool partial_tail = top->partial_tail;
    double score = model ? rank(*top) : 0.0;
    if (pause && Hopeful(input, score, model)) {
      // The sentences there are to choose from: this one, this one with its Chinese read again, and what else was found.
      // A name the user picked is not weighed against others: its piece stays, and no other sentence is looked at.
      struct Read { std::string text; double score; std::string preedit; bool partial_tail; };
      std::vector<Read> read{{text, score, top->preedit, top->partial_tail}};
      const std::string shape = Shape(text);
      const auto wanted = [&](const std::string& t) {
        return read.size() < 8 && Shape(t) == shape &&
               std::none_of(read.begin(), read.end(), [&](const Read& x) { return x.text == t; });
      };
      Read settled{{}, 0, {}, top->partial_tail};
      ChainState chain;
      bool learned = false;
#if defined(__ANDROID__)
      const auto until = std::chrono::steady_clock::now() + std::chrono::milliseconds(200);  // each piece is a search
#endif
      for (const auto& part : top->parts) {
        PieceReading piece = part.reading;
        learned = learned || piece.learned;
        bool again = part.chinese && !piece.learned;
#if defined(__ANDROID__)
        again = again && std::chrono::steady_clock::now() < until;
#endif
        if (again) Settle(input.substr(part.at, part.length), raw.substr(part.at, part.length), part.at, segment, &piece);
        std::vector<Token> tokens;
        Tokenize(model, piece.text, &tokens, &piece.wholes);
        Extend(model, tokens, &chain);
        settled.text += piece.text;
        settled.preedit = join_preedit(settled.preedit, piece.preedit);
      }
      settled.score = chain.score - top->extra;
      if (wanted(settled.text)) read.push_back(settled);
      if (!learned)
        for (int f : {2 + 1, 0 + 1})
          for (const auto& e : beams[state_of(n, f & 2, true)])
            if (wanted(e.text)) read.push_back({e.text, rank(e), e.preedit, e.partial_tail});
      std::vector<std::string> texts;
      std::vector<double> scores;
      for (const auto& r : read) { texts.push_back(r.text); scores.push_back(r.score); }
      const Read& chosen = read[Choose(texts, scores)];
      text = chosen.text;
      preedit = chosen.preedit;
      partial_tail = chosen.partial_tail;
      // MixedOrder goes by the word model alone: a sentence both models prefer does not lose the place the first one had.
      score = std::max(score, chosen.score);
    }
    bool certain = false, in_part = false;
    for (size_t i = 0; !keys_.merged && i < n && !certain; ++i) certain = IsCapital(input[i]) && !letter_alone(i, &in_part);
    auto candidate = New<MixedCandidate>(segment.start, segment.start + n, text, score, tail[0],
                                         model != nullptr, false, false, partial_tail);
    if (!certain) candidate->set_letter_possible(in_part);
    if (!keys_.merged && !preedit.empty()) candidate->set_preedit(preedit);
    return candidate;
  }

  static constexpr double kHopeful = 12.0;  // kOtherKeep, below
  // After a pause: whether the sentence may come first (MixedOrder), going by what the menu read the same keys as while
  // they were typed. Without a reading in Chinese alone it does.
  bool Hopeful(const std::string& input, double score, const T9NgramModel* model) const {
    const auto firsts = MenuFirsts().find(engine_);
    if (firsts == MenuFirsts().end()) return true;
    const auto menu = firsts->second.find(input);
    if (menu == firsts->second.end() || menu->second.empty()) return true;
    const auto& first = menu->second.front();
    return score > MixedTextLogProb(model, first.text) + (first.spelt_in_full ? 0.0 : -kHopeful);
  }

  // After a pause: what a piece of Chinese reads as when both models look for it together, as they do for a sentence
  // without English (T9RefiningSentences). While typing it was read by the word model alone, and kept.
  void Settle(const std::string& piece, const std::string& raw_piece, size_t offset, const Segment& segment,
              PieceReading* kept) {
    // Not while a commit waits for it: each piece is a search of its own.
    if (HanCount(kept->text) < 3 || !T9SearchMayAdd()) return;
    const size_t start = segment.start + offset;
    Segment seg(start, start + piece.size());
    seg.tags = segment.tags;
    struct CylmOff {
      CylmOff() { T9CylmSuspend(true); }
      ~CylmOff() { T9CylmSuspend(false); }
    } cylm_off;
    // What stands after the cursor, or was just deleted before it, says nothing of a piece in the middle.
    const T9PieceOnly piece_only;
    const QuietScriptTranslator::Reading learned(pinyin_.get());
    auto translation = pinyin_->Query(!auto_aux_.empty() && keys_.merged ? raw_piece : piece, seg);
    for (int seen = 0; translation && !translation->exhausted() && seen < 3; ++seen, translation->Next()) {
      auto c = translation->Peek();
      if (!c || c->start() != start || c->end() != start + piece.size()) continue;
      const auto phrase = As<Phrase>(Candidate::GetGenuineCandidate(c));
      const std::string text = c->text();
      if (!phrase || !phrase->spelt_in_full() || HanCount(text) != HanCount(kept->text) ||
          std::any_of(text.begin(), text.end(), [](char ch) { return static_cast<unsigned char>(ch) < 0x80; })) continue;
      if (text != kept->text)
        *kept = {text, true, c->preedit().empty() ? raw_piece : c->preedit(), ExtractWholeSpans(model_.get(), c)};
      return;
    }
  }

  // The sentence model has no letters: 它 stands for the English, a word that fits most places a name or a thing does.
  // Only sentences with the same English at the same place and as many characters are compared: it cannot tell what a
  // word of English is worth against Chinese. 843 clauses with an English word people wrote (build_mixed_set.py, `tune`),
  // of those this makes a sentence of: 26 keys 459 -> 510 right, 14 keys 287 -> 352; the English left out 502 and 340,
  // 东西 for it 505 and 340. The schema's own share (26 keys 4) is for sentences weighed by more than this chain: 494 and 335.
  size_t Choose(const std::vector<std::string>& sentences, const std::vector<double>& scores) const {
    constexpr double kShare = 1.5, kMargin = 1.0;
    std::string name;
    if (sentences.size() < 2 || T9KeyCame() || HanCount(sentences[0]) < 4 || !engine_->schema()->config()->GetString("t9/sentence_model", &name) ||
        !T9UsesKvScorer(name)) return 0;
    std::vector<std::string> texts;
    for (const auto& s : sentences) {
      std::string han;
      for (size_t i = 0; i < s.size(); ++i) {
        if (static_cast<unsigned char>(s[i]) >= 0x80) han += s[i];
        else if (IsLetter(s[i]) && (!i || !IsLetter(s[i - 1]))) han += "它";
      }
      texts.push_back(han);
    }
    std::vector<double> neural;
    // (One character is enough here, it is asked above: from more on 它 would count as the pronoun of the sentence.)
    const std::string before = cyime::TextRead(engine_->context());
    if (!T9ScoreSentencesSync(name, before, texts, &neural, 1) || neural.size() != texts.size() || !std::isfinite(neural[0]))
      return 0;
    cyime::TypedText::Here().pronoun().Weigh(before, sentences, &neural);
    double best = kMargin;
    size_t chosen = 0;
    for (size_t i = 1; i < texts.size(); ++i) {
      const double gain = scores[i] - scores[0] + kShare * (neural[i] - neural[0]);
      if (std::isfinite(neural[i]) && gain > best) { best = gain; chosen = i; }
    }
    return chosen;
  }

  // Everything but the characters of Chinese, which are all alike here: the English of a sentence and where it stands.
  static std::string Shape(const std::string& text) {
    std::string out;
    for (const char c : text) {
      const auto b = static_cast<unsigned char>(c);
      if (b < 0x80) out += Lower(c);
      else if ((b & 0xC0) != 0x80) out += '#';
    }
    return out;
  }

  // Whether a sentence that has read `prefix` with `score` is kPieceBehindMerged less likely than the menu's first
  // reading of it, when the menu showed one (MenuFirsts).
  bool Behind(const std::string& prefix, double score, const T9NgramModel* model) const {
    const auto firsts = MenuFirsts().find(engine_);
    if (firsts == MenuFirsts().end()) return false;
    const auto menu = firsts->second.find(prefix);
    if (menu == firsts->second.end() || menu->second.empty()) return false;
    return score < MixedTextLogProb(model, menu->second.front().text) - kPieceBehindMerged;
  }

  // A glide already supplies the boundaries. Keep raw offsets (including apostrophes)
  // and translate each Chinese piece once, without expanding every possible split.
  an<MixedCandidate> ExplicitPieces(const std::string& input, const std::string& raw, const Segment& segment,
                                    const T9NgramModel* model, size_t raw_size = 0, size_t inserted_at = std::string::npos) {
    const auto& lex = Lexicon::Get();
    bool chinese = false, english = false, completion = false, explicit_word = false;
    std::string text;
    std::string formatted_preedit;
    size_t converted = 0;
    for (size_t start = 0; start < input.size();) {
      size_t end = input.find('\'', start);
      if (end == std::string::npos) end = input.size();
      const auto piece = input.substr(start, end - start);
      const size_t raw_offset = (raw_size && inserted_at != std::string::npos && start > inserted_at) ? start - 1 : start;
      const auto raw_piece = raw_offset + piece.size() <= raw.size() ? raw.substr(raw_offset, piece.size()) : piece;
      int node = 0;
      for (char c : piece) {
        node = lex.Next(node, Lower(c));
        if (node < 0) break;
      }
      const bool caps = piece != LowerOf(piece);
      std::string word;
      if (node >= 0 && piece.size() >= 3) {
        lex.Words(node, [&](int id) {
          const auto& w = lex.word(id);
          if (word != piece && Admitted(input, start, end, w, model)) word = WordText(input, start, end, w);
        });
      }
      if (raw_size && end == input.size() && !word.empty()) return nullptr;
      if (word.empty() && chinese && end == input.size() && piece.size() >= 3 && (!(shifted_only_ || common_only_) || caps)) {
        const auto lower = LowerOf(piece);
        const auto saved = personal_.find(lower);
        if (saved != personal_.end()) word = saved->second;
        if (word.empty() && node >= 0 && !lex.HasWords(node)) {
          // Bounded breadth-first search, preferring the shortest common completion.
          std::vector<int> queue{node};
          int best = -1;
          size_t best_len = kMaxWord + 1;
          for (size_t i = 0; i < queue.size(); ++i) {
            const int at = queue[i];
            lex.Words(at, [&](int id) {
              const auto& w = lex.word(id);
              if (w.text.size() > best_len || (w.weight <= 1 && !caps)) return;
              if (best < 0 || w.text.size() < best_len || w.weight > lex.word(best).weight) {
                best = id;
                best_len = w.text.size();
              }
            });
            if (best < 0) lex.Children(at, [&](int next) { if (queue.size() < 96) queue.push_back(next); });
          }
          if (best >= 0) word = lex.word(best).text;
        }
        if (!word.empty()) {
          completion = word.size() > piece.size();
          if (caps && word == LowerOf(word)) word.replace(0, piece.size(), piece);
        }
      }
      // A short, ambiguous spelling such as wo/men must still be allowed to read as Chinese.
      if (!caps && !completion && !word.empty()) {
        std::set<size_t> full;
        int tail = -1;
        auto* dict = pinyin_->dict();
        Reach(*dict->prism(), dict->primary_table().get(), piece, raw_piece, 0, &full, &tail);
        if (piece.size() < 4 || (full.count(piece.size()) &&
            !(english && piece.size() >= 6 && lex.Weight(piece) > 1))) word.clear();
      }
      if (!word.empty()) {
        text += word;
        if (!formatted_preedit.empty()) formatted_preedit += ' ';
        formatted_preedit += (completion ? raw_piece : word);
        english = true;
        explicit_word |= !completion && (caps || piece.size() >= 5);
      } else {
        const auto* readings = Convert(piece, raw_piece, raw_offset, start == 0, segment, &converted);
        if (!readings || readings->empty()) return nullptr;
        auto reading = readings->begin();
        if (double_pinyin_ && piece.size() % 2 == 0) {
          // Two typed keys per syllable. A completion of a further syllable cannot
          // take a position that belongs to the next explicitly separated piece.
          auto exact = std::find_if(readings->begin(), readings->end(), [&](const auto& r) {
            return std::count_if(r.text.begin(), r.text.end(),
                [](unsigned char c) { return (c & 0xc0) != 0x80; }) * 2 == piece.size();
          });
          if (exact != readings->end()) reading = exact;
        }
        text += reading->text;
        if (!formatted_preedit.empty()) formatted_preedit += ' ';
        formatted_preedit += reading->preedit.empty() ? raw_piece : reading->preedit;
        chinese = true;
      }
      start = end + 1;
    }
    if (!english || !chinese) return nullptr;
    auto candidate = New<MixedCandidate>(segment.start, segment.start + (raw_size ? raw_size : input.size()),
                                         text, 0.0, 0, false, completion, explicit_word, false);
    if (!keys_.merged && !formatted_preedit.empty()) candidate->set_preedit(formatted_preedit);
    return candidate;
  }

  std::unordered_map<std::string, std::string> personal_;
  void MakePinyin() {
    if (pinyin_) return;
    // Read only when enabling the translator, never from the key loop.
    std::ifstream file(Service::instance().deployer().user_data_dir.string() + "/cyime_en_memory.txt");
    std::string word;
    file.seekg(0, std::ios::end);
    if (file.tellg() > 8192) { file.seekg(-8192, std::ios::end); std::getline(file, word); }
    else file.seekg(0);
    for (size_t count = 0; count < 4000 && std::getline(file, word); ++count) {
      if (!word.empty() && word.back() == '\r') word.pop_back();
      if (word.size() < 3 || word.size() > 40 || !std::all_of(word.begin(), word.end(), IsLetter)) continue;
      const auto lower = LowerOf(word);
      for (size_t n = 3; n <= std::min(word.size(), kMaxWord); ++n) personal_[lower.substr(0, n)] = word;
    }
    pinyin_.reset(new QuietScriptTranslator(Ticket(engine_, "translator", "script_translator")));
  }

  // Dictionary words spelt by the typed keys from `at`, best first per span (the model's most likely spelling, then
  // the English list's order).
  void FindWords(const std::string& input, size_t at, const T9NgramModel* model,
                 std::vector<std::pair<size_t, std::vector<int>>>* out, bool* any) const {
    const auto& lexicon = Lexicon::Get();
    struct Walk { int node; size_t end; };
    std::vector<Walk> walks{{0, at}};
    std::map<size_t, std::vector<int>> found;
    while (!walks.empty()) {
      Walk w = walks.back();
      walks.pop_back();
      const size_t length = w.end - at;
      if (length >= 2) {
        lexicon.Words(w.node, [&](int i) {
          if (Admitted(input, at, w.end, lexicon.word(i), model)) found[w.end].push_back(i);
        });
      }
      if (w.end >= input.size() || length >= kMaxWord) continue;
      const unsigned char key = static_cast<unsigned char>(input[w.end]);
      if (key >= 128) continue;
      for (char c : keys_.letters[key]) {
        const int next = lexicon.Next(w.node, c);
        if (next >= 0) walks.push_back({next, w.end + 1});
      }
    }
    for (auto& f : found) {
      auto& words = f.second;
      if (model) {
        std::stable_sort(words.begin(), words.end(), [&](int x, int y) {
          return Unigram(model, lexicon.word(x).text) > Unigram(model, lexicon.word(y).text);
        });
      }
      if (words.size() > 3) words.resize(3);
      out->push_back({f.first, words});
      *any = true;
    }
  }

  // A word no list has, typed with a capital in front: from it to the next capital, the end, or where the letters after it
  // read as whole syllables (the last one perhaps in part).
  void FindNames(Prism& prism, Table* table, const std::string& input, const std::string& raw,
                 std::vector<std::vector<std::pair<size_t, std::vector<int>>>>* spans, bool* any) const {
    const size_t n = input.size();
    for (size_t at = 0; at + kMinName <= n; ++at) {
      if (!IsCapital(input[at]) || (at && IsCapital(input[at - 1]))) continue;
      const size_t next = std::find_if(input.begin() + at + 1, input.end(), IsCapital) - input.begin();
      std::set<size_t> alone;
      int part = -1;
      Reach(prism, table, input.substr(0, next), raw.substr(0, next), at + 1, &alone, &part);
      const size_t longest = alone.count(next) || (next == n && part == 1) ? kLongestNameOrLetter : kMaxWord;
      for (size_t end = at + kMinName; end <= std::min(next, at + longest); ++end) {
        if (Lexicon::Get().Weight(LowerOf(input.substr(at, end - at)))) continue;
        if (end < next) {
          std::set<size_t> to;
          int last = -1;
          Reach(prism, table, input.substr(0, next), raw.substr(0, next), end, &to, &last);
          if (!to.count(next) && !(next == n && last == 1)) continue;
        }
        (*spans)[at].push_back({end, {-1}});
        *any = true;
      }
    }
  }

  static double Unigram(const T9NgramModel* model, const std::string& text) {
    const int32_t id = EnglishId(model, text);
    return id == T9NgramModel::kUnseen ? UnknownEnglish(model, text) : model->Start(id, false);
  }

  // Which dictionary words count inside Chinese: two letters only for kTwoLetter or capitals typed as such; three
  // letters and more when explicitly capitalized, the model knows the word, it ranks among the top 10000, or it is an
  // acronym or a name with a capital inside. Without the model every listed word counts from three letters.
  bool Admitted(const std::string& input, size_t start, size_t end, const Word& word,
                const T9NgramModel* model) const {
    const size_t length = end - start;
    if (shifted_only_ && !HasCapital(std::string_view(input).substr(start, length))) return false;
    // Two letters are a key put wrong or two initials far more often (psde 朴素的, pche 跑车) when nobody asked for English.
    if (common_only_ && length == 2) return kOffTwoLetter.count(LowerOf(word.text)) > 0;
    if (!keys_.merged && HasCapital(std::string_view(input).substr(start, length))) {
      // The capital starts the word: Emma after waiwenmingcheng, not Gemma. A word with its capital inside may (iPhone, eBay).
      // Two capitals and more, then small letters: the word ended with the capitals (CMdeshengao, not cmd), unless it is
      // written so (GHz).
      const bool front = IsCapital(input[start]);
      if (!front && IsCapital(word.text[0]) ) return false;
      const bool acronym = front && IsCapital(input[start + 1]);
      // … and no word starts with the last of them (TVBdeqianyue: TVB, not TV and Bd).
      if (front && !acronym && start && IsCapital(input[start - 1])) return false;
      for (size_t i = 1; i < length; ++i) {
        const bool typed = IsCapital(input[start + i]);
        if (typed ? !front && !IsCapital(word.text[i]) && !(i == 1 && SmallThenCapital(input, start)) : acronym && word.text != input.substr(start, length)) return false;
      }
    }
    const bool typed_caps = !keys_.merged && std::all_of(input.begin() + start, input.begin() + end,
                                                         [](char c) { return c >= 'A' && c <= 'Z'; });
    // Merged keys spell several letters per key: two keys spell too many words to count any.
    if (length == 2 && !keys_.merged && HasCapital(word.text) && std::string_view(input).substr(start, 2) == word.text)
      return true;  // mL, kW, dB as they are written
    // My, St, La at the end; before pinyin the capital is a letter far more often (Dmeishuguan, xuanBba).
    if (length == 2 && !keys_.merged && IsCapital(input[start]) && !IsCapital(input[start + 1]) && word.weight > 1 && end == input.size()) return true;
    if (length == 2) return !keys_.merged && (kTwoLetter.count(LowerOf(word.text)) || (typed_caps && word.caps) ||
                                                   (!double_pinyin_ && kNoPinyin.count(LowerOf(word.text))));
    if (typed_caps) return true;
    if (!model) return true;
    // A single Shift also signals an English dictionary word (wodeGit). On merged layouts an uppercase
    // code can be a group of letters, and carries no such intent. Don't split across another capital.
    if (!keys_.merged && input[start] >= 'A' && input[start] <= 'Z' &&
        std::all_of(input.begin() + start + 1, input.begin() + end, [](char c) { return c >= 'a' && c <= 'z'; }))
      return true;
    // A capital inside the word (WeChat, iPhone, GitHub): a name the list holds on purpose.
    const bool inner_caps = std::any_of(word.text.begin() + 1, word.text.end(), [](char c) { return c >= 'A' && c <= 'Z'; });
    return word.weight > 1 || word.caps || inner_caps || EnglishId(model, word.text) != T9NgramModel::kUnseen;
  }

  // Typed as it is written, small letter first and a capital inside: iPad, not dei + Pad.
  static bool WrittenSo(const std::string& input, size_t start, const Word& word) {
    return !IsCapital(input[start]) && HasCapital(std::string_view(input).substr(start, word.text.size())) &&
           (input.compare(start, word.text.size(), word.text) == 0 || SmallThenCapital(input, start));
  }

  // The word as written in the dictionary, or as typed when typed with capitals (DNA typed DNA).
  std::string WordText(const std::string& input, size_t start, size_t end, const Word& word) const {
    if (keys_.merged) return word.text;
    const std::string typed = input.substr(start, end - start);
    const bool has_caps = std::any_of(typed.begin(), typed.end(), [](char c) { return c >= 'A' && c <= 'Z'; });
    if (has_caps && LowerOf(word.text) == LowerOf(typed) && word.text == LowerOf(word.text)) return typed;
    return word.text;
  }

  // Up to kPieceReadings whole readings of a piece, from the main translator's settings, each with whether the
  // letters spell it in full (no correction, fuzzy spelling, abbreviation or completion); cached until a commit. The
  // piece the input starts with (`lead`) reads as the menu read it when it was all that was typed (MenuFirsts).
  const Readings* Convert(const std::string& piece, const std::string& raw_piece, size_t piece_offset,
                          bool lead, const Segment& segment, size_t* converted) {
    if (lead) {
      const auto firsts = MenuFirsts().find(engine_);
      if (firsts != MenuFirsts().end()) {
        const auto menu = firsts->second.find(piece);
        if (menu != firsts->second.end()) return &menu->second;
      }
    }
    const size_t seg_start = segment.start + piece_offset;
    const bool has_offset_aux = !engine_->context()->get_property("cyime_aux").empty();
    const std::string cache_key = has_offset_aux ? (std::to_string(seg_start) + ":" + piece) : piece;
    auto known = pieces_.find(cache_key);
    if (known != pieces_.end()) return known->second.empty() ? nullptr : &known->second;
    // A key waits in a pause: the menu is going (put back or made again), and what the look-ups give now may be cut short
    // (T9LookUpMayStop), not to be kept until a commit.
    if (*converted >= kMaxNewPieces || T9KeyWaitsForRefinement()) return nullptr;
    ++*converted;
    if (pieces_.size() >= 256) pieces_.clear();
    auto& readings = pieces_[cache_key];
    Segment seg(seg_start, seg_start + piece.size());
    seg.tags = segment.tags;
    // CyLM keeps the menu's own input (it has one session, and a piece would replace that input's decode).
    struct CylmOff {
      CylmOff() { T9CylmSuspend(true); }
      ~CylmOff() { T9CylmSuspend(false); }
    } cylm_off;
    // What stands after the cursor, or was just deleted before it, says nothing of a piece in the middle.
    const T9PieceOnly piece_only;
    const std::string& query_piece = (!auto_aux_.empty() && keys_.merged) ? raw_piece : piece;
    const QuietScriptTranslator::Reading learned(pinyin_.get());
    // Most sentences looked at after a pause with the option off are Chinese that holds the letters of a word (dejingdian: jing)
    // and none of their pieces is shown. Read as while typing they cost a tenth of the pause instead of nearly half; the one
    // sentence that may come first is read again by both models (Settle).
    std::optional<T9AsTyped> as_typed;
    if (common_only_) as_typed.emplace();
    auto translation = pinyin_->Query(query_piece, seg);
    for (int seen = 0; translation && !translation->exhausted() && seen < 12 && readings.size() < kPieceReadings;
         ++seen, translation->Next()) {
      auto c = translation->Peek();
      if (!c || c->start() != seg_start || c->end() != seg_start + piece.size()) continue;
      const std::string text = c->text();
      if (text.empty() || std::any_of(text.begin(), text.end(), [](char ch) { return IsLetter(ch); })) continue;
      if (std::any_of(readings.begin(), readings.end(), [&](const auto& r) { return r.text == text; })) continue;
      auto phrase = As<Phrase>(Candidate::GetGenuineCandidate(c));
      readings.push_back({text, phrase && phrase->spelt_in_full(),
                          c->preedit().empty() ? raw_piece : c->preedit(), ExtractWholeSpans(model_.get(), c),
                          HoldsLearned(model_.get(), c)});
    }
    // A key came while it was looked up: the look-up may have stopped half way. Not kept until a commit, as above.
    if (T9KeyWaitsForRefinement()) {
      pieces_.erase(cache_key);
      return nullptr;
    }
    return readings.empty() ? nullptr : &readings;
  }

  void SyncAutoAux() {
    if (!double_pinyin_) return;
    const std::string& spec = engine_->context()->get_property("cyime_aux_auto");
    if (spec.size() == auto_aux_spec_.size() && spec == auto_aux_spec_) return;
    auto_aux_spec_ = spec;
    auto_aux_.clear();
    auto_aux_fourteen_ = spec.compare(0, 4, "#14\n") == 0;
    size_t at = 0;
    while (at < spec.size()) {
      size_t line_end = spec.find('\n', at);
      if (line_end == std::string::npos) line_end = spec.size();
      const size_t tab = spec.find('\t', at);
      if (tab != std::string::npos && tab > at && tab < line_end && tab - at <= 2) {
        auto& chars = auto_aux_[spec.substr(at, tab - at)];
        const char* p = spec.c_str() + tab + 1;
        const char* end = spec.c_str() + line_end;
        while (p < end) {
          const uint32_t c = utf8::unchecked::next(p);
          if (c) chars.insert(c);
        }
      }
      at = line_end + 1;
    }
  }

  static bool TableHasAuxChar(Table* table, const std::vector<SyllableId>& syls,
                              const std::unordered_set<uint32_t>& chars) {
    if (!table) return true;
    for (SyllableId id : syls) {
      for (auto words = table->QueryWords(id); !words.exhausted(); words.Next()) {
        const auto* entry = words.entry();
        if (!entry) continue;
        const std::string text = table->GetEntryText(*entry);
        const char* p = text.c_str();
        const uint32_t cp = utf8::unchecked::next(p);
        if (cp && *p == '\0' && chars.count(cp)) return true;
      }
    }
    return false;
  }

  // Whether the typed keys are not the syllable's own letters: rime-ice's 自动纠错 spellings (qui for qiu, hzi for
  // zhi), neighbouring-key spellings (sy for su), shortened ones (co for cong or cou, zhon for zhong) and old or
  // loose ones (jv for ju), which the schema derives as normal spellings. Keys that stand for the syllable's letters
  // (14-key and merged keys) do not count; nor do double pinyin codes, which never are the letters.
  bool Altered(const std::string& typed, const std::string& syllable) const {
    if (double_pinyin_) return false;
    if (typed.size() != syllable.size()) return true;
    for (size_t k = 0; k < typed.size(); ++k) {
      const unsigned char key = static_cast<unsigned char>(typed[k]);
      if (key >= 128 || keys_.letters[key].find(syllable[k]) == std::string::npos) return true;
    }
    return false;
  }

  // Where input[s..] reads as whole syllables (normal or fuzzy spellings, no corrections or altered letters), and
  // whether it reads to the end with the last syllable typed in part (an abbreviation or the start of a longer
  // spelling). When double-pinyin direct auxiliary code (cyime_aux_auto) is on, a whole 2-key syllable may also be
  // followed by a 1- or 2-key shape code that matches at least one character of that syllable.
  void Reach(Prism& prism, Table* table, const std::string& input, const std::string& raw, size_t s,
             std::set<size_t>* full, int* tail) const {
    const size_t n = input.size();
    std::vector<char> reached(n + 1, 0);
    reached[s] = 1;
    std::vector<Prism::Match> matches;
    const bool direct_aux = double_pinyin_ && !auto_aux_.empty();
    const std::string_view allowed_aux = auto_aux_fourteen_ ? "abcdefghijklmnopqrstuvwxyzQETUOADGJZCB;"
                                                            : "abcdefghijklmnopqrstuvwxyz;";
    for (size_t i = s; i < n; ++i) {
      if (!reached[i]) continue;
      matches.clear();
      prism.CommonPrefixSearch(std::string_view(input).substr(i), &matches);
      bool partial_end = false;
      for (const auto& m : matches) {
        const size_t e = i + m.length;
        bool whole = false, any = false;
        std::vector<SyllableId> whole_syls;
        for (auto a = prism.QuerySpelling(m.value); !a.exhausted(); a.Next()) {
          const auto p = a.properties();
          if (p.is_correction) continue;
          any = true;
          if (p.type > kFuzzySpelling) continue;
          if (table && p.type == kNormalSpelling &&
              Altered(input.substr(i, m.length), table->GetSyllableById(a.syllable_id())))
            continue;
          whole = true;
          if (direct_aux && m.length == 2) whole_syls.push_back(a.syllable_id());
        }
        if (whole) {
          if (!reached[e]) reached[e] = 1;
          if (direct_aux && m.length == 2 && !whole_syls.empty()) {
            for (size_t aux_len : {size_t(1), size_t(2)}) {
              if (e + aux_len > n || e + aux_len > raw.size()) continue;
              bool valid_chars = true;
              std::string code = raw.substr(e, aux_len);
              for (size_t j = 0; j < aux_len; ++j) {
                if (allowed_aux.find(code[j]) == std::string_view::npos) {
                  valid_chars = false;
                  break;
                }
                if (!auto_aux_fourteen_ && raw[e + j] != input[e + j] && code[j] >= 'a' && code[j] <= 'z')
                  code[j] = static_cast<char>(code[j] - 'a' + 'A');
              }
              if (!valid_chars) continue;
              const auto it = auto_aux_.find(code);
              if (it != auto_aux_.end() && !it->second.empty() && TableHasAuxChar(table, whole_syls, it->second))
                reached[e + aux_len] = 1;
            }
          }
        }
        if (!whole && any && e == n) partial_end = true;
      }
      if (!partial_end && i < n) {
        vector<Prism::Match> longer;
        prism.ExpandSearch(std::string_view(input).substr(i), &longer, 1);
        if (!longer.empty()) partial_end = true;
      }
      if (partial_end && *tail < 0) *tail = 1;
    }
    for (size_t e = s + 1; e <= n; ++e) if (reached[e]) full->insert(e);
    if (reached[n]) *tail = 0;
  }

  KeyMap keys_;
  bool double_pinyin_ = false;
  bool shifted_only_ = false, common_only_ = false;
  bool auto_aux_fourteen_ = false;
  std::string auto_aux_spec_;
  std::unordered_map<std::string, std::unordered_set<uint32_t>> auto_aux_;
  the<QuietScriptTranslator> pinyin_;
  an<const T9NgramModel> model_;
  bool model_checked_ = false;
  unsigned model_generation_ = 0;
  std::unordered_map<std::string, Readings> pieces_;
  connection option_, commit_, left_context_;
};

// ---- The order ----

// Weighs the mixed sentence against the menu's first candidate (cyime_mixed_order, after cyime_candidate_policy).
// When the typed letters read as whole syllables (the last one perhaps still being typed) and the first candidate is
// no corrected or fuzzy reading of them, it is what was typed if pinyin was meant: the mixed sentence leads only when
// the model finds it kFullLead more likely, follows it when within kFullKeep, and is left out otherwise (danshi:
// 但是, never 大拿hi; women…: 我们, not women). Otherwise the first candidate is a corrected or abbreviated reading
// (meeting read as 么应该, owner as 我女儿), which the model cannot tell from what was typed: the mixed sentence leads
// unless it is kOtherKeep less likely, then follows unless it is kOtherDrop less likely. Without the model it leads
// only in the second case.
constexpr double kFullLead = 3.0;
constexpr double kFullKeep = 3.0;
constexpr double kOtherKeep = 12.0;
// Merged keys: the first candidate is corrected far more often (neighbouring keys), and one more English word fits
// the same keys (17 keys, a sentence typed with a slip: 会sir啊 took the place of the corrected reading).
constexpr double kOtherKeepMerged = 8.0;
constexpr double kOtherDrop = 20.0;
// With 中英混输 off, where nobody asked for English: kOtherKeep made 60 of 18 thousand Chinese sentences with a slip in them
// English (有好点的推荐吗, a letter left out: 友好地and推荐码). 33 thousand such sentences, `tune` half, 26 keys and 小鹤: made
// English at 0, -2, -4, -6: 0, 0, 1, 11; clauses with a common English word right on 26 keys 286, 310, 322, 328 of 843.
constexpr double kCommonLead = -3.0;
constexpr double kOffShortLead = 4.0;  // with one character of Chinese: most are a word typed with a slip
constexpr double kOffSecondKeep = 6.0;
// When the pure-Chinese parse only reaches the end with an abbreviated final syllable (bu'g -> 不过), compare a
// trailing-word mixed candidate using partial_gap = gap + kPartialTail rather than treating it like whole syllables.
constexpr double kPartialTailLead = 0.0;
constexpr double kPartialTailKeep = 6.0;
constexpr double kPartialTailLeadMerged = 3.0;
constexpr double kPartialTailKeepMerged = 3.0;

// A capital with pinyin after it is a letter (A座, D美术馆) or begins a word (Eason, Tom). The word leads when the sentence is
// this much likelier with it. Clauses people wrote, `tune` half: the word's lead is 14 and more in most of 160 with one, at
// most 12.2 in 27 with a letter; with the last syllable typed in part (St, My) 7 to 12.
constexpr double kLetterLead = 13.0;
constexpr double kLetterPartLead = 5.0;
constexpr double kLetterNameLead = 16.0;  // a word no list has

bool HasName(const std::string& text) {
  for (size_t i = 0; i < text.size();) {
    size_t end = i;
    while (end < text.size() && IsLetter(text[end])) ++end;
    if (end >= i + kMinName && !Lexicon::Get().Weight(LowerOf(text.substr(i, end - i)))) return true;
    i = std::max(end, i + 1);
  }
  return false;
}

// An ordinary keyboard's Shift can explicitly spell an English word in the middle of Chinese.
// Only promote a mixed candidate over an engine-built sentence that lost the typed word.
bool LostTypedEnglish(std::string_view raw, std::string_view mixed, std::string_view first) {
  constexpr std::string_view upper = "ABCDEFGHIJKLMNOPQRSTUVWXYZ";
  if (raw.find_first_of(upper) == std::string_view::npos) return false;
  for (size_t i = 0; i < mixed.size();) {
    if (!IsLetter(mixed[i])) {
      ++i;
      continue;
    }
    size_t end = i + 1;
    while (end < mixed.size() && IsLetter(mixed[end])) ++end;
    auto word = mixed.substr(i, end - i);
    // As typed or as the list writes it (Wifi: WiFi, Youtube: YouTube).
    // The letters may stand in the pinyin too, small (kaihuiwenKai): any place with a capital.
    if (word.size() >= 2 && first.find(word) == std::string_view::npos) {
      const auto letters = LowerOf(std::string(raw)), wanted = LowerOf(std::string(word));
      for (size_t at = letters.find(wanted); at != std::string::npos; at = letters.find(wanted, at + 1)) {
        const auto typed = raw.substr(at, word.size());
        if (typed.find_first_of(upper) != std::string_view::npos && first.find(typed) == std::string_view::npos) return true;
      }
    }
    i = end;
  }
  return false;
}

// What the letters typed small were made into when the pinyin sentence could not read them: a letter by itself for a
// word (帮我打开我I放I for wifi; the dictionary has the 26 letters for what Shift types, i and v reach them as an
// abbreviation), or an abbreviation of letters only (夫人OST等人 for frost). U盘 and B站 are words of their own.
enum class Letters { kNone, kWord, kAlone };
Letters LettersAmong(const an<Candidate>& genuine) {
  const auto sentence = As<Sentence>(genuine);
  if (!sentence) return Letters::kNone;
  auto found = Letters::kNone;
  for (const auto& word : sentence->components()) {
    if (word.text.empty() || !std::all_of(word.text.begin(), word.text.end(), IsLetter)) continue;
    if (Learned(word)) return Letters::kNone;
    if (word.text.size() == 1) return Letters::kAlone;
    found = Letters::kWord;
  }
  return found;
}

class MixedOrder : public Filter {
 public:
  explicit MixedOrder(const Ticket& ticket) : Filter(ticket) {
    KeyMap keys;
    if (engine_) keys.Read(engine_->schema()->config());
    keys_merged_ = keys.merged;
  }

  an<Translation> Apply(an<Translation> translation, CandidateList*) override {
    // With the option off a word typed with Shift may still come (MixedTranslator::Make), not on merged keys.
    if (!translation || (keys_merged_ && !engine_->context()->get_option(kOption))) return translation;
    const auto& composition = engine_->context()->composition();
    if (composition.empty()) return translation;
    // The first kPieceReadings candidates, remembered for the inputs typed after this one; the mixed sentence goes
    // among them.
    std::vector<an<Candidate>> head;
    while (head.size() < kPieceReadings && !translation->exhausted()) {
      head.push_back(translation->Peek());
      translation->Next();
    }
    Remember(head, composition.back());
    const auto produced = Produced().find(engine_);
    if (produced == Produced().end()) return Rejoin(AfterCapital(KeepSeen(head)), translation);
    const an<MixedCandidate> completion = produced->second.completion;
    const an<MixedCandidate> mixed = produced->second.sentence ? produced->second.sentence : completion;
    if (composition.back().start != mixed->start() || composition.back().end != mixed->end())
      return Rejoin(AfterCapital(KeepSeen(head)), translation);
    an<Candidate> first = head.empty() ? nullptr : head.front();
    const bool covers = first && first->start() == mixed->start() && first->end() == mixed->end();
    // Whether the first candidate is what was typed, if pinyin was meant: the letters read as whole syllables (the
    // last one perhaps still being typed) and it is no corrected or fuzzy reading (women…s: 我们没带钥匙 stays first).
    auto genuine = first ? Candidate::GetGenuineCandidate(first) : nullptr;
    auto phrase = As<Phrase>(genuine);
    const bool corrected = genuine && (genuine->type() == "cyime_omission" || genuine->type() == "cyime_spelling_edit" ||
                                       (phrase && (phrase->correction_marks().find('=') != std::string::npos ||
                                                   // 模糊音 the user turned on: letters that are syllables in full are what
                                                   // was typed by that accent. Not on merged keys, which read as
                                                   // syllables whatever was meant (周边酒店you went before 周边酒店有).
                                                   (phrase->fuzzy_spelling() && (keys_merged_ || mixed->typed_tail() != 0)))));
    const bool spelt_whole = mixed->typed_tail() == 0 && !corrected;
    const bool spelt_partial = mixed->typed_tail() == 1 && !corrected;
    const bool partial_win = spelt_partial && !mixed->partial_tail();
    // 中英混输 off, no capital typed: words common in Chinese text only (MixedTranslator::Make).
    const bool off = !engine_->context()->get_option(kOption) && mixed->end() <= engine_->context()->input().size() &&
        !HasCapital(std::string_view(engine_->context()->input()).substr(mixed->start(), mixed->end() - mixed->start()));
    double gap = 0;
    int place;  // 0 first, 1 second, -1 left out
    if (!covers) {
      place = 0;
    } else if (first->text() == mixed->text()) {
      place = -1;
    } else if (std::any_of(first->text().begin(), first->text().end(), [](char ch) { return IsLetter(ch); })) {
      // Keep existing English dictionary words and user phrases ahead. A sentence assembled from smaller
      // pieces may contain just D from woDebug; let the candidate that preserves Debug precede it.
      const std::string_view input = engine_->context()->input();
      place = 1;
      if (!keys_merged_ && genuine && genuine->type() == "sentence" && mixed->end() <= input.size()) {
        auto raw = input.substr(mixed->start(), mixed->end() - mixed->start());
        if (LostTypedEnglish(raw, mixed->text(), first->text())) place = 0;
        if (place == 0 && (!Altered(phrase) || HasName(mixed->text())) && mixed->letter_possible() && mixed->scored() && Model()) {
          const auto wholes = ExtractWholeSpans(model_.get(), first);
          std::vector<Token> tokens;
          Tokenize(model_.get(), first->text(), &tokens, &wholes);
          ChainState state;
          Extend(model_.get(), tokens, &state);
          // U盘, K歌: a word of the dictionary with the letter typed in it (not M码 read out of Emma).
          bool one = false;
          if (const auto sentence = As<Sentence>(genuine))
            for (const auto& w : sentence->components())
              one = one || (HasCapital(w.text) && HanCount(w.text) > 0 && std::all_of(w.text.begin(), w.text.end(), [&](char c) {
                      return !IsLetter(c) || raw.find(c) != std::string_view::npos;
                    }));
          const bool name = HasName(mixed->text());
          const double lead = mixed->letter_in_part() ? kLetterPartLead : name ? kLetterNameLead : kLetterLead;
          // Not even second: a word less likely than the letter, and a made-up one that pinyin goes on from (Dmei书馆).
          if (one || mixed->score() - state.score < lead)
            place = mixed->score() > state.score && !(name && !IsLetter(mixed->text().back())) ? 1 : -1;
        }
      }
      if (place && genuine && genuine->type() == "sentence" && mixed->scored() && mixed->end() <= input.size() && Model() &&
          input.substr(mixed->start(), mixed->end() - mixed->start()).find_first_of("ABCDEFGHIJKLMNOPQRSTUVWXYZ") ==
              std::string_view::npos) {
        const auto letters = LettersAmong(genuine);
        if (letters != Letters::kNone) {
          const auto wholes = ExtractWholeSpans(model_.get(), first);
          std::vector<Token> tokens;
          Tokenize(model_.get(), first->text(), &tokens, &wholes);
          ChainState state;
          Extend(model_.get(), tokens, &state);
          gap = mixed->score() - state.score;
          if (gap > (off ? kCommonLead : letters == Letters::kAlone ? -kOtherKeep : 0.0)) place = 0;
        }
      }
    } else {
      if (!Model() || !mixed->scored()) {
        place = (spelt_whole || (spelt_partial && (mixed->partial_tail() || keys_merged_))) ? 1 : 0;
      } else {
        // 她 where the sentence model goes on about her, although the word model finds 他 likelier: that is no reason for a
        // sentence with letters in it to go first.
        gap = mixed->score() - ChineseScore(cyime::PronounAsIn(first->text(), mixed->text()), first);
        if (spelt_whole || (spelt_partial && mixed->partial_tail())) {
          place = gap > kFullLead ? 0 : gap > -kFullKeep ? 1 : -1;
        } else if (partial_win) {
          const double partial_gap = gap + kPartialTail;
          const double lead = keys_merged_ ? kPartialTailLeadMerged : kPartialTailLead;
          const double keep = keys_merged_ ? kPartialTailKeepMerged : kPartialTailKeep;
          place = partial_gap > lead ? 0 : partial_gap > -keep ? 1 : -1;
        } else {
          place = gap > (off ? kCommonLead : -(keys_merged_ ? kOtherKeepMerged : kOtherKeep)) ? 0 : gap > -kOtherDrop ? 1 : -1;
        }
      }
    }
    if (mixed->completion() && first && place == 0) place = 1;
    // With the option off, English for what reads as pinyin is the first choice or none (最高的ping只有 was second).
    // With the option off, English that does not lead is only in the way: a slip or initials, and the word meant one place further
    // back (goz: 工作, go在, 工资). In a longer clause it may be second, unless the letters read as pinyin (最高的ping只有).
    if (off) {
      const auto letters = mixed->end() - mixed->start();
      if (place == 0 && phrase && covers && !As<Sentence>(genuine) && Learned(phrase->entry())) place = 1;  // the user's own word for it
      if (place == 0 && HanCount(mixed->text()) < 2 && gap <= kOffShortLead) place = 1;
      if (place == 1 && (mixed->typed_full() || letters < 8 || gap <= -kOffSecondKeep)) place = -1;
    }
    if (!mixed->completion() && mixed->explicit_word() && genuine && genuine->type() == "sentence" &&
        first->text() != mixed->text()) place = 0;
    if (place == 0 && covers && !corrected) {
      const bool explicit_aux = !engine_->context()->get_property("cyime_aux").empty();
      bool direct_aux_char = false;
      if (!explicit_aux && !engine_->context()->get_property("cyime_aux_auto").empty() &&
          first->end() - first->start() >= 3) {
        const std::string_view all_input = engine_->context()->input();
        const auto seg_raw = mixed->end() <= all_input.size()
                                 ? all_input.substr(mixed->start(), mixed->end() - mixed->start())
                                 : std::string_view();
        if (seg_raw.find_first_of("ABCDEFGHIJKLMNOPQRSTUVWXYZ") == std::string_view::npos) {
          size_t codepoints = 0;
          for (unsigned char b : first->text()) codepoints += (b & 0xC0) != 0x80;
          direct_aux_char = codepoints == 1;
        }
      }
      if (explicit_aux || direct_aux_char) place = 1;
    }
    if (place >= 0) head.insert(head.begin() + std::min<size_t>(place, head.size()), mixed);
    if (completion && completion != mixed && completion->text() != mixed->text())
      head.insert(head.begin() + std::min<size_t>(place == 1 ? 2 : 1, head.size()), completion);
    return Rejoin(AfterCapital(KeepSeen(head)), translation);
  }

 private:
  const T9NgramModel* Model() {
    const auto generation = T9NgramModel::Generation();
    if (!model_checked_ || generation != model_generation_) {
      model_ = OpenModel(engine_);
      model_checked_ = true;
      model_generation_ = generation;
    }
    return model_.get();
  }

  // What the model makes of `text`, the pinyin sentence `cand`, at its best: with the words the model lacks priced whole, or
  // put together of the words it has. A phrase of everyday words the dictionary has and the model lacks (我跟他说) may cost
  // more whole than its words do: 帮我跟他说声抱歉 was -46 with it and -30 without, and bang我跟他说声抱歉, -42, went first.
  double ChineseScore(const std::string& text, const an<Candidate>& cand) {
    const auto priced = [&](const std::vector<WholeSpan>* wholes) {
      std::vector<Token> tokens;
      Tokenize(model_.get(), text, &tokens, wholes);
      ChainState state;
      Extend(model_.get(), tokens, &state);
      return state.score;
    };
    const double plain = BestSplit(1) ? model_->Worth(text, false) : priced(nullptr);
    const auto wholes = ExtractWholeSpans(model_.get(), cand);
    return wholes.empty() ? plain : std::max(plain, priced(&wholes));
  }

  // The mixed sentence that led as the typing stopped, gone from the menu the pause made again (face最多给他一些丧葬不住 gave
  // way to …补助, 我就是想养frank吗 to …嘛, and was on no page): back third, as CandidatePolicy::KeepSeen puts the others.
  // Public dialogue with one English word in it (CPED), 2026-12-27: gone after the pause at 33 of 499 with 中英混输 off and
  // 45 with it on (26 keys), and it was the one wanted at 3 of those.
  std::vector<an<Candidate>>& KeepSeen(std::vector<an<Candidate>>& head) const {
    const auto found = SeenMixed().find(engine_);
    if (found == SeenMixed().end() || !found->second || head.empty()) return head;
    const auto& seen = found->second;
    // Only for the keys it read, all of them and up to the end (not with the caret moved back, nor a segment after).
    const auto* context = engine_->context();
    const auto& segment = context->composition().back();
    if (seen->start() != segment.start || seen->end() != segment.end || seen->end() != context->input().size()) return head;
    if (std::any_of(head.begin(), head.end(), [&](const an<Candidate>& c) { return c->text() == seen->text(); })) return head;
    head.insert(head.begin() + std::min<size_t>(2, head.size()), seen);
    return head;
  }

  // The rest of a word whose capital is in the text already (after_capital.h). All the letters typed must spell it.
  //   K歌, U盘 (the schema's table of mixed words): the characters after the letter, first when the word is in use.
  //   Apple: pple is no pinyin, or only as initials or a slip, so it leads; behind the first candidate where one word is
  //   spelt so in full and the letters are few (Han after H: 按, 安; We after W: 饿), or the word is a common one (他们 for
  //   tamen after S, not Stamen; Shanghai goes before 航海).
  std::vector<an<Candidate>>& AfterCapital(std::vector<an<Candidate>>& head) {
    if (keys_merged_) return head;
    const auto* context = engine_->context();
    const auto& composition = context->composition();
    const std::string& keys = context->input();
    if (composition.size() != 1 || composition.back().start != 0 || composition.back().end != keys.size() ||
        context->caret_pos() != keys.size() || keys.size() > kMaxWord || !after_capital::Letters(keys))
      return head;
    const char capital = after_capital::Before(TextBefore(context));
    if (!capital || !context->get_property("cyime_aux").empty()) return head;
    const auto put = [&](size_t at, const std::string& text) {
      const auto same = std::find_if(head.begin(), head.end(), [&](const an<Candidate>& c) {
        return c->end() == keys.size() && c->text() == text;
      });
      an<Candidate> word;
      if (same != head.end()) {
        if (static_cast<size_t>(same - head.begin()) <= at) return;
        word = *same;  // as it is, so choosing it is learned
        head.erase(same);
      } else {
        word = New<SimpleCandidate>("cyime_after_capital", 0, keys.size(), text, string(), keys);
      }
      head.insert(head.begin() + std::min(at, head.size()), word);
    };
    std::string code(1, capital);
    code += keys;
    bool led = false;
    if (auto* words = Words("cn_en", &mixed_words_)) {
      DictEntryIterator found;
      words->LookupWords(&found, code, false);
      for (int n = 0; n < 8 && !found.exhausted(); ++n, found.Next()) {
        const auto entry = found.Peek();
        if (!entry || entry->text.size() < 4 || entry->text[0] != capital) continue;
        const auto rest = entry->text.substr(1);
        if (std::any_of(rest.begin(), rest.end(), [](char c) { return static_cast<unsigned char>(c) < 0x80; })) continue;
        led = entry->weight >= std::log(kMixedInUse / 1e8);  // DictEntry weights: ln(weight / 1e8)
        put(led ? 0 : 1, rest);
        break;
      }
    }
    auto* words = Words("melt_eng", &english_words_);
    if (!words) return head;
    DictEntryIterator found;
    words->LookupWords(&found, code, false);
    std::string english, acronym;
    for (int n = 0; n < 16 && english.empty() && !found.exhausted(); ++n, found.Next()) {
      const auto entry = found.Peek();
      if (!entry) continue;
      const auto rest = after_capital::Rest(capital, keys, entry->text);
      if (rest.empty()) continue;
      const bool shouted = rest.size() > 1 && rest != keys && std::all_of(rest.begin(), rest.end(), after_capital::Capital);
      (shouted ? acronym : english) = rest;
    }
    if (english.empty()) english = acronym;
    if (english.empty()) return head;
    size_t at = 0;
    if (!head.empty()) {
      const auto genuine = Candidate::GetGenuineCandidate(head.front());
      const auto phrase = As<Phrase>(genuine);
      // One letter is no word yet: 是 for s after A, not As.
      const bool spelt = phrase && !As<Sentence>(genuine) && head.front()->end() == keys.size() && phrase->spelt_in_full() &&
                         !Altered(phrase) && !phrase->fuzzy_spelling();
      if (keys.size() == 1 || led ||
          (spelt && (keys.size() <= kFewLetters || Learned(phrase->entry()) || phrase->weight() >= std::log(kCommonWord / 1e8)))) at = 1;
    }
    put(at, english);
    return head;
  }
  // The word list a translator of the schema looks up; its tables are shared with that translator. Null: none.
  Dictionary* Words(const char* translator, std::unique_ptr<Dictionary>* words) {
    if (!*words) {
      std::string name;
      if (!engine_->schema()->config()->GetString(std::string(translator) + "/dictionary", &name) || name.empty()) return nullptr;
      if (auto* component = Dictionary::Require("dictionary")) words->reset(component->Create(Ticket(engine_, translator)));
      if (*words) (*words)->Load();
    }
    return *words && (*words)->loaded() ? words->get() : nullptr;
  }
  static constexpr size_t kFewLetters = 4;      // hang, hange: Chang and Change after C
  static constexpr double kCommonWord = 100000;  // dictionary weight: 他们 1656958, 热门 334207; 航海 25508, 爱玩 22433
  static constexpr double kMixedInUse = 10000;  // cyime_cn_en.dict.yaml: K歌 71293, U盘 60891; F座 525

  // Read with a key put right (我的B口看 for wodeBook): not what was typed, and likelier for that than it is.
  static bool Altered(const an<Phrase>& phrase) { return phrase && !phrase->correction_marks().empty(); }

  // The menu's first candidates for the input typed so far that read all of it in Chinese (MenuFirsts).
  void Remember(const std::vector<an<Candidate>>& head, const Segment& segment) {
    const std::string& input = engine_->context()->input();
    if (segment.end > input.size() || segment.end <= segment.start) return;
    Readings readings;
    for (const auto& c : head) {
      if (c->start() != segment.start || c->end() != segment.end) continue;
      const std::string& text = c->text();
      if (text.empty() || std::any_of(text.begin(), text.end(), [](char ch) { return static_cast<unsigned char>(ch) < 0x80; }))
        continue;
      auto phrase = As<Phrase>(Candidate::GetGenuineCandidate(c));
      readings.push_back({text, phrase && phrase->spelt_in_full(), c->preedit(), ExtractWholeSpans(Model(), c),
                          HoldsLearned(Model(), c)});
    }
    // Nor a menu made while a key waits in a pause: it is put back, and its sentences may have been cut short (Convert).
    if (readings.empty() || T9KeyWaitsForRefinement()) return;
    auto& firsts = MenuFirsts()[engine_];
    if (firsts.size() >= 256) firsts.clear();
    const auto exact = keys_merged_ ? engine_->context()->get_property(exact_letter::kProperty) : std::string();
    firsts[std::string(exact_letter::Lookup(exact, input).substr(segment.start, segment.end - segment.start))] =
        std::move(readings);
  }

  static an<Translation> Rejoin(const std::vector<an<Candidate>>& head, an<Translation> rest) {
    auto front = New<FifoTranslation>();
    for (const auto& c : head) front->Append(c);
    if (rest->exhausted()) return front;
    return front + rest;
  }

  bool keys_merged_ = false;
  std::unique_ptr<Dictionary> mixed_words_, english_words_;  // AfterCapital
  an<const T9NgramModel> model_;
  bool model_checked_ = false;
  unsigned model_generation_ = 0;
};

}  // namespace


void SetSeenMixed(const rime::Engine* engine, std::shared_ptr<rime::Candidate> seen) {
  if (seen) SeenMixed()[engine] = std::move(seen);
  else SeenMixed().erase(engine);
}

double MixedTextLogProb(const T9NgramModel* model, const std::string& text) {
  std::vector<Token> tokens;
  Tokenize(model, text, &tokens);
  ChainState state;
  Extend(model, tokens, &state);
  return state.score;
}

void RegisterMixedInput() {
  auto& r = Registry::instance();
  r.Register("cyime_mixed_input", new Component<MixedTranslator>());
  r.Register("cyime_mixed_order", new Component<MixedOrder>());
}

}  // namespace cyime
