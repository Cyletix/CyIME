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
// The second is a table of given names in three steps of how common they are (tools/dictionaries/given_names).
// No table of whole names: which surname goes with which given name says nothing, and nobody is listed.
#include <algorithm>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <fstream>
#include <limits>
#include <string>
#include <unordered_map>

namespace cyime {

class PersonNames {
 public:
  // Of all the words typed, the share that are surnames with a given name behind them.
  static constexpr double kRate = 0.002;
  // However rare the character is otherwise, a given name follows it no more often than this.
  static constexpr double kMost = 0.5;

  // `id(character)`: the model's word, negative when it has none; `frequency(id)`: ln of its probability anywhere.
  // Rows: S<TAB>surname<TAB>share of the population in percent; G<TAB>given name<TAB>weight. Others are skipped.
  template <class Id, class Frequency>
  bool Load(const std::string& path, const Id& id, const Frequency& frequency) {
    std::ifstream file(path);
    double rate = kRate, total = 0;
#if defined(CYIME_T9_WORK_COUNTERS)
    if (const char* v = std::getenv("CYIME_NAME_RATE")) rate = std::atof(v);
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
        const int32_t word = id(text);
        if (word >= 0) after_[word] = std::log(std::min(kMost, rate * weight / 100 / std::exp(frequency(word))));
      } else if (line[0] == 'G' && given_.emplace(text, weight).second) {
        total += weight;
      }
    }
    for (auto& name : given_) name.second = std::log(name.second / total);
    return !after_.empty() && !given_.empty();
  }

  // ln P(a given name follows this word); -inf for a word that is no surname.
  double After(int32_t word) const {
    const auto found = word < 0 ? after_.end() : after_.find(word);
    return found == after_.end() ? Never() : found->second;
  }
  // ln P(this given name | a given name stands here); -inf for a text that is none of the table.
  double Given(const std::string& text) const {
    const auto found = given_.find(text);
    return found == given_.end() ? Never() : found->second;
  }
  // ln(e^a + e^b), either of them may be Never().
  static double Either(double a, double b) {
    if (!std::isfinite(a)) return b;
    if (!std::isfinite(b)) return a;
    return std::max(a, b) + std::log1p(std::exp(-std::fabs(a - b)));
  }
  static double Never() { return -std::numeric_limits<double>::infinity(); }

 private:
  std::unordered_map<int32_t, double> after_;
  std::unordered_map<std::string, double> given_;
};

}  // namespace cyime

#endif  // CYIME_PERSON_NAMES_H_
