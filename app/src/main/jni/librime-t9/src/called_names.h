// Somebody called by the surname inside a sentence: 张姐在吗, 跟李哥说一声, 陈工的电话多少, 小陆来接你 (2026-12-28).
//
// The sentence model reads character by character and knows which surname stands before 哥 or 姐 only from its text, where
// a singer (张杰), a word on the same keys (天哥, 堂叔, 正宗) or a nickname (力哥) was likelier than the one colleague of this
// name. What it does know is what people say to and of somebody called like that, and which surnames are common is known
// from elsewhere. So a sentence with a surname and a form of address is also read with the commonest surname in its place:
//   P(秦姐在吗) = P(read as it stands) + e^CalledGain * P(王姐在吗) * share(秦) / share(王).
// Where nobody can be called (你像老师一样, never 向老师) the sentence with 王 is as unlikely, and nothing changes.
//
// Header only, no Rime types: tested in test/called_names_test.cc.
#ifndef CYIME_CALLED_NAMES_H_
#define CYIME_CALLED_NAMES_H_

#include <cmath>
#include <cstddef>
#include <cstdlib>
#include <string>
#include <vector>

#include "person_names.h"

namespace cyime {

constexpr double kCalledGain = 1.0;
constexpr char kCommonSurname[] = "王";

inline double CalledGain() {
#if defined(CYIME_T9_WORK_COUNTERS)
  // Host comparisons only: CYIME_CALLED=off is the engine without this, a number another gain.
  static const double gain = [] {
    const char* v = std::getenv("CYIME_CALLED");
    return !v ? kCalledGain : std::string(v) == "off" ? -HUGE_VAL : std::atof(v);
  }();
  return gain;
#else
  return kCalledGain;
#endif
}

// Where a surname somebody is called by stands: its first byte and length, and its share of the population.
struct CalledName {
  size_t at = 0, bytes = 0;
  double share = 0;
};

// The surnames of `text` with a form of address behind them (张姐, 欧阳老师) or 小, 老 before them (小李, 老王), from the left.
inline std::vector<CalledName> CalledNames(const std::string& text, const PersonNames& names) {
  constexpr size_t kHan = 3, kLongest = 2;  // Han characters of three bytes; a form of address has two at most
  std::vector<CalledName> out;
  for (size_t at = 0; at + 2 * kHan <= text.size();) {
    if ((static_cast<unsigned char>(text[at]) & 0xF0) != 0xE0) { ++at; continue; }
    CalledName found;
    for (const size_t bytes : {2 * kHan, kHan}) {
      const double share = at + bytes < text.size() ? names.Share(text.substr(at, bytes)) : 0;
      for (size_t n = kLongest; share > 0 && !found.bytes && n; --n)
        if (at + bytes + n * kHan <= text.size() && names.IsAddress(text.substr(at + bytes, n * kHan))) found = {at, bytes, share};
    }
    const std::string first = text.substr(at, kHan);
    if (!found.bytes && (first == "小" || first == "老"))
      if (const double share = names.Share(text.substr(at + kHan, kHan)); share > 0) found = {at + kHan, kHan, share};
    if (found.bytes) out.push_back(found);
    at = found.bytes ? found.at + found.bytes : at + kHan;
  }
  return out;
}

}  // namespace cyime

#endif  // CYIME_CALLED_NAMES_H_
