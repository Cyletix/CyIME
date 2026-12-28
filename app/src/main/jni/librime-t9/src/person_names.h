#ifndef CYIME_PERSON_NAMES_H_
#define CYIME_PERSON_NAMES_H_

// A person's name in full (张心怡, 刘昊天) as one event: a surname, then a given name (2026-12-25).
// The word model learned from chat and subtitles, where a name of someone nobody else knows stands once: after 张 the
// given name 心怡 was an unseen word, or two characters that never stood together, and any nonsense of the same keys
// was likelier (张心怡 came out 想新意). A person types the names of the people he knows all the time, each of them
// rare, all of them together not. So the model is given the class, not the names:
//   P(given | a surname just before) = P(a name follows this character) x P(given | it is a given name).
// The first factor is how often the character stands as a surname (its share of the population, times how often a full
// name is typed at all) out of how often the model has seen it as a word: nearly always for 刘, hardly ever for 于.
// The second is a table of given names in three steps of how common they are, and of what people are called by their
// surname (总, 老师, 姐) (tools/dictionaries/given_names).
// A name the user picked is somebody he knows: of all the names that could stand there it takes a share of its own
// (Known), or every other name of the same keys, each as good as the next, would come before his friend's.
// No table of whole names: which surname goes with which given name says nothing, and nobody is listed.
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <fstream>
#include <limits>
#include <memory>
#include <mutex>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <utility>

namespace cyime {

class PersonNames {
 public:
  // Of all the words typed, the share that are surnames with a given name behind them.
  static constexpr double kRate = 0.002;
  // A character is above all a surname when a given name follows it at least this often (张, 李 0.5; 和 0.0003, 时 0.004).
  static constexpr double kSurnameAtLeast = 0.05;
  // Of the names typed, the share of one the user has picked before. (0.03 to 0.3 hardly differ: a stranger's name of
  // the same keys has a thousandth or less.)
  static constexpr double kKnown = 0.1;
  // The table gives a form of address its share of the full names; people are called 张姐 and 李总 far more often than
  // by their full name: this many times, on top of the table's weights, which were raised for 哥, 姐, 总 as well
  // (called.tsv). called_names.h has the sentence model's half of it.
  static constexpr double kAddress = 3.0;
  // Of all the words typed, the share that are 小 or 老 with a surname behind them (小李, 老王).
  static constexpr double kPrefixed = 0.0005;
  // ln: a word of the model is still a person when it is said at most this much more often than its surname and given name
  // make it (刘磊, 张伟, 刘涛 1.5; 黄金 8.5, 高兴 9, 卫生 11 are not, whoever has them for a name).
  static constexpr double kWordNoPerson = 3.0;
  // However rare the character is otherwise, a given name follows it no more often than this.
  static constexpr double kMost = 0.5;

  // `id(character)`: the model's word, negative when it has none; `frequency(id)`: ln of its probability anywhere.
  // Rows: S<TAB>surname<TAB>share of the population in percent; G<TAB>given name<TAB>weight; T<TAB>form of address
  // after a surname (总, 老师)<TAB>weight, on the scale of the given names. Others are skipped.
  template <class Id, class Frequency>
  bool Load(const std::string& path, const Id& id, const Frequency& frequency) {
    std::ifstream file(path);
    double rate = kRate, total = 0, address = kAddress, prefixed = kPrefixed;
#if defined(CYIME_T9_WORK_COUNTERS)
    if (const char* v = std::getenv("CYIME_NAME_RATE")) rate = std::atof(v);
    if (const char* v = std::getenv("CYIME_ADDRESS")) address = std::atof(v);
    if (const char* v = std::getenv("CYIME_PREFIXED")) prefixed = std::atof(v);
#endif
    if (!(rate > 0)) return false;
    std::string line;
    while (std::getline(file, line)) {
      if (!line.empty() && line.back() == '\r') line.pop_back();
      const size_t tab = line.find('\t', 2);
      if (line.size() < 5 || line[1] != '\t' || tab == std::string::npos) continue;
      const std::string text = line.substr(2, tab - 2);
      const double weight = std::atof(line.c_str() + tab + 1);
      if (text.empty() || !(weight > 0)) continue;
      if (line[0] == 'S') {
        shares_[text] = weight;
        named_[text] = std::log(rate * weight / 100);
        const int32_t word = id(text);
        if (word >= 0) surnames_[text] = word;
        if (word >= 0) after_[word] = std::log(std::min(kMost, rate * weight / 100 / std::exp(frequency(word))));
      } else if ((line[0] == 'G' || line[0] == 'T') && given_.emplace(text, weight).second) {
        total += weight;
        if (line[0] == 'T') address_.insert(text);
      }
    }
    for (auto& name : given_) name.second = std::log(name.second * (address_.count(name.first) ? address : 1) / total);
    for (const char* prefix : {"小", "老"})
      if (const int32_t word = id(prefix); word >= 0 && prefixed > 0)
        prefixes_[word] = std::log(std::min(kMost, prefixed / std::exp(frequency(word))));
    return !after_.empty() && !given_.empty();
  }

  // ln P(a given name follows this word); -inf for a word that is no surname.
  double After(int32_t word) const {
    const auto found = word < 0 ? after_.end() : after_.find(word);
    return found == after_.end() ? Never() : found->second;
  }
  // Whether one of these states (`prev1`: the last word) ends in a surname: most do not, and need no look at the names.
  template <class States>
  bool FollowsAny(const States& states) const {
    return std::any_of(states.begin(), states.end(), [&](const auto& state) {
      return after_.count(state.prev1) > 0 || prefixes_.count(state.prev1) > 0;
    });
  }
  // ln P(this given name | a given name stands here); -inf for a text that is none of the table.
  double Given(const std::string& text) const {
    const auto found = given_.find(text);
    return found == given_.end() ? Never() : found->second;
  }
  // What a text can be of somebody's name: ln P(it | a given name or a form of address stands here), ln P(it | a surname does).
  struct Said {
    double given = Never(), surname = Never();
    bool Any() const { return std::isfinite(given) || std::isfinite(surname); }
  };
  Said Of(const std::string& text) const {
    const double share = Percent(text);
    return {Given(text), share > 0 ? std::log(share / 100) : Never()};
  }
  // ln P(the text as a part of a name | this word before it): 姐 after 张, 张 after 小.
  double Next(int32_t before, const Said& said) const {
    if (std::isfinite(said.surname))
      if (const auto found = prefixes_.find(before); before >= 0 && found != prefixes_.end()) return found->second + said.surname;
    return std::isfinite(said.given) ? After(before) + said.given : Never();
  }
  // How often a name follows the character, 0 to kMost: 王 0.5, 白 0.04, 和 0.0003.
  double Surnamelike(const std::string& surname) const {
    const auto found = surnames_.find(surname);
    return found == surnames_.end() ? 0 : std::exp(After(found->second));
  }
  // A surname's share of the population in percent; 0 for a text that is none.
  double Percent(const std::string& surname) const {
    const auto found = shares_.find(surname);
    return found == shares_.end() ? 0 : found->second;
  }
  // Whether people are called by it after their surname (总, 老师).
  bool IsAddress(const std::string& text) const { return address_.count(text) > 0; }
  // The surname's word when the text is a surname and a given name (or 老师, 总) of the table; -1 for any other.
  int32_t SurnameOf(const std::string& text) const {
    const size_t bytes = SurnameBytes(text);
    return bytes ? surnames_.find(text.substr(0, bytes))->second : -1;
  }
  // Given() of what follows the surname in such a text; -inf for any other.
  double GivenAfterSurname(const std::string& text) const {
    const size_t bytes = SurnameBytes(text);
    return bytes ? Given(text.substr(bytes)) : Never();
  }
  // The given name in a text that is a surname and a given name; empty for any other, 王老师 among them.
  std::string PersonIn(const std::string& text) const {
    const size_t bytes = SurnameBytes(text);
    const std::string given = bytes ? text.substr(bytes) : std::string();
    return address_.count(given) ? std::string() : given;
  }
  // The surname's word of a person's name in full, where the character is above all a surname (张, 李; not 和, 向, 时);
  // -1 for any other text. Picked once, 向老师, 和老师 or 和世界 taken for somebody known turned 像老师一样 into 向老师一样.
  int32_t PersonsSurname(const std::string& text) const {
    if (PersonIn(text).empty()) return -1;
    const int32_t surname = SurnameOf(text);
    return After(surname) >= std::log(kSurnameAtLeast) ? surname : -1;
  }
  // PersonsSurname() of somebody the user has picked, where the text is no everyday word besides: 刘磊, 高子安, not 高兴, 夏天,
  // which everybody has picked. `ln_word`: the model's ln P of the word whatever stands before it, Never() when it has none.
  int32_t KnownPerson(const std::string& text, double ln_word) const {
    const int32_t surname = PersonsSurname(text);
    if (surname < 0 || !std::isfinite(ln_word)) return surname;
    const size_t bytes = SurnameBytes(text);
    return ln_word <= named_.at(text.substr(0, bytes)) + Given(text.substr(bytes)) + kWordNoPerson ? surname : -1;
  }
  // Whether a given name of the table is a word people say far more often than they name anybody so: 中国, 未来, 成功; not 志强,
  // 建国, 海洋. `ln_word`: the model's ln P of it.
  bool EverydayGiven(const std::string& given, double ln_word) const {
    constexpr double kFarMore = 5.0;
    return ln_word > std::log(kRate) + Given(given) + kFarMore;
  }
  // Whether the character is hardly anything but a surname (陈, 李, 刘; not 于, 向, 方, 高).
  bool HardlyElse(int32_t surname) const {
    constexpr double kHardlyElse = 0.4;
    return After(surname) >= std::log(kHardlyElse);
  }
  // The surname's word at the beginning of a text of a surname and two characters more, whether or not the table has the two as a
  // given name (陈轶牧, 欧阳思珩); -1 for any other text, 武直-10 among them. The caller has to know that the text is no phrase (陈年酒).
  int32_t SurnameBeforeTwo(const std::string& text) const {
    constexpr size_t kTwo = 6, kHan = 3;
    if ((text.size() != kHan + kTwo && text.size() != 2 * kHan + kTwo) || IsAddress(text.substr(text.size() - kTwo))) return -1;
    for (size_t at = 0; at < text.size(); at += kHan)
      if ((static_cast<unsigned char>(text[at]) & 0xF0) != 0xE0) return -1;
    const auto found = surnames_.find(text.substr(0, text.size() - kTwo));
    return found != surnames_.end() && After(found->second) >= std::log(kSurnameAtLeast) ? found->second : -1;
  }
  // The table read last, for the learning of a commit, which has no model at hand. Every schema names the same one.
  static std::shared_ptr<const PersonNames> Shared() {
    std::lock_guard<std::mutex> hold(SharedLock());
    return SharedTable();
  }
  static void Share(std::shared_ptr<const PersonNames> names) {
    std::lock_guard<std::mutex> hold(SharedLock());
    SharedTable() = std::move(names);
  }
  // ln(e^a + e^b), either of them may be Never().
  static double Either(double a, double b) {
    if (!std::isfinite(a)) return b;
    if (!std::isfinite(b)) return a;
    return std::max(a, b) + std::log1p(std::exp(-std::fabs(a - b)));
  }
  static double Never() { return -std::numeric_limits<double>::infinity(); }

 private:
  size_t SurnameBytes(const std::string& text) const {
    for (const size_t bytes : {size_t{3}, size_t{6}})  // 王, 欧阳: Chinese characters of three bytes
      if (text.size() > bytes && surnames_.count(text.substr(0, bytes)) && given_.count(text.substr(bytes))) return bytes;
    return 0;
  }

  std::unordered_map<std::string, int32_t> surnames_;
  std::unordered_map<std::string, double> shares_, named_;  // named_: ln P(the surname with a given name behind it)
  std::unordered_map<int32_t, double> after_, prefixes_;
  std::unordered_map<std::string, double> given_;
  std::unordered_set<std::string> address_;

  static std::mutex& SharedLock() {
    static std::mutex lock;
    return lock;
  }
  static std::shared_ptr<const PersonNames>& SharedTable() {
    static std::shared_ptr<const PersonNames> table;
    return table;
  }
};

}  // namespace cyime

#endif  // CYIME_PERSON_NAMES_H_
