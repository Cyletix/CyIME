// Somebody called by the surname inside a sentence: 张姐在吗, 跟李哥说一声, 陈工的电话多少, 小陆来接你 (2026-12-28).
//
// The sentence model reads character by character and knows which surname stands before 哥 or 姐 only from its text, where
// a singer (张杰), a word on the same keys (天哥, 堂叔, 正宗) or a nickname (力哥) was likelier than the one colleague of this
// name. What it does know is what people say to and of somebody called like that, and which surnames are common is known
// from elsewhere. So a sentence with a surname and a form of address is also read with the commonest surname in its place:
//   P(秦姐在吗) = P(read as it stands) + e^CalledGain * P(王姐在吗) * share(秦) / share(王).
// Where nobody can be called (你像老师一样, never 向老师) the sentence with 王 is as unlikely, and nothing changes.
// Somebody the user has picked before (许老师, 小邱) is one of the few people he writes about, and no longer has the share of
// everybody of that surname but kKnownShare, and comes before a stranger of the same keys in the same sentence (kKnownAhead):
// 谢谢许老师 went back to 徐老师 after 许老师 had been picked twice.
//
// The same for somebody picked before by the full name (刘磊, 高子安), whom no model has read of: the sentence is also read with kPersonAs in the name's place (KnownCalled::PeopleIn).
//
// Header only, no Rime types: tested in test/called_names_test.cc.
#ifndef CYIME_CALLED_NAMES_H_
#define CYIME_CALLED_NAMES_H_

#include <atomic>
#include <cmath>
#include <cstddef>
#include <cstdlib>
#include <map>
#include <mutex>
#include <string>
#include <vector>

#include "person_names.h"

namespace cyime {

constexpr double kCalledGain = 2.0;
constexpr char kCommonSurname[] = "王";
// Percent, on the scale of the surnames' shares.
constexpr double kKnownShare = 30.0;
constexpr double kKnownAhead = 0.5;
constexpr double kKnownReach = 4.0;  // ln: a stranger the text itself wants by more than this stays ahead
// A character a name follows less often than this (和, 时, 全: PersonNames::Surnamelike) is not read as a surname here at all, and
// one below PersonNames::kSurnameAtLeast is not taken for somebody known: 和老师, picked once, is a phrase.
constexpr double kHardlyASurname = 0.01;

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

// Who stands in for somebody known by the full name.
constexpr char kPersonAs[] = "王哥";
constexpr double kPersonGain = 1.0;

inline double PersonGain() {
#if defined(CYIME_T9_WORK_COUNTERS)
  static const double gain = [] { const char* v = std::getenv("CYIME_PERSON"); return !v ? kPersonGain : std::string(v) == "off" ? -HUGE_VAL : std::atof(v); }();
  return gain;
#else
  return kPersonGain;
#endif
}

inline const std::string& PersonAs() {
#if defined(CYIME_T9_WORK_COUNTERS)
  static const std::string as = [] { const char* v = std::getenv("CYIME_PERSON_AS"); return std::string(v ? v : kPersonAs); }();
#else
  static const std::string as = kPersonAs;
#endif
  return as;
}

inline double KnownShare() {
#if defined(CYIME_T9_WORK_COUNTERS)
  static const double share = [] { const char* v = std::getenv("CYIME_KNOWN_SHARE"); return v ? std::atof(v) : kKnownShare; }();
  return share;
#else
  return kKnownShare;
#endif
}

// Where a surname somebody is called by stands: its first byte and length, its share of the population, and where the whole
// (张姐, 小李) begins and how long it is.
struct CalledName {
  size_t at = 0, bytes = 0;
  double share = 0;
  size_t from = 0, length = 0;
};

inline double CalledShare(const PersonNames& names, const std::string& surname) {
  const double share = names.Percent(surname);
  // 和老板谈, 和老师说 are said more than 何老板, 何老师, on the same keys: a stranger of this name gets no gain (e^-kCalledGain).
  constexpr double kLikeAnd = 0.135;
  return share > 0 && names.Surnamelike(surname) >= kHardlyASurname ? share * (surname == "何" ? kLikeAnd : 1) : 0;
}

// The surnames of `text` with a form of address behind them (张姐, 欧阳老师) or 小, 老 before them (小李, 老王), from the left.
inline std::vector<CalledName> CalledNames(const std::string& text, const PersonNames& names) {
  constexpr size_t kHan = 3, kLongest = 2;  // Han characters of three bytes; a form of address has two at most
  std::vector<CalledName> out;
  for (size_t at = 0; at + 2 * kHan <= text.size();) {
    if ((static_cast<unsigned char>(text[at]) & 0xF0) != 0xE0) { ++at; continue; }
    CalledName found;
    for (const size_t bytes : {2 * kHan, kHan}) {
      const double share = at + bytes < text.size() ? CalledShare(names, text.substr(at, bytes)) : 0;
      for (size_t n = kLongest; share > 0 && !found.bytes && n; --n)
        if (at + bytes + n * kHan <= text.size() && names.IsAddress(text.substr(at + bytes, n * kHan))) found = {at, bytes, share, at, bytes + n * kHan};
    }
    const std::string first = text.substr(at, kHan);
    if (!found.bytes && (first == "小" || first == "老") && !names.IsAddress(text.substr(at, 2 * kHan)))  // 老师 is no 师
      if (const double share = CalledShare(names, text.substr(at + kHan, kHan)); share > 0) found = {at + kHan, kHan, share, at, 2 * kHan};
    if (found.bytes) out.push_back(found);
    at = found.bytes ? found.from + found.length : at + kHan;
  }
  return out;
}

// The people the user has picked before, as the look-ups of this process met them (an entry with picks). Asked for on the thread
// that scores, noted on the one that looks up.
class KnownCalled {
 public:
  // `person`: the text is somebody's full name (T9NgramModel::KnownPerson).
  static void Note(const std::string& text, bool person = false) {
    constexpr size_t kLeast = 6, kMost = 12, kPeople = 256;  // 张姐, 欧阳老师
    if (text.size() < kLeast || text.size() > kMost || (person ? IsPerson(text) : Has(text))) return;
    const auto names = PersonNames::Shared();
    if (!names) return;
    const auto called = CalledNames(text, *names);
    if (!person && (called.size() != 1 || called.front().from != 0 || called.front().length != text.size() ||
        names->Surnamelike(text.substr(called.front().at, called.front().bytes)) < PersonNames::kSurnameAtLeast)) return;
    std::lock_guard<std::mutex> hold(State().lock);
    if (const auto found = State().people.find(text); found != State().people.end()) {
      if (found->second != person) found->second = person, ++State().revision;
    } else if (State().people.size() < kPeople) {
      State().people.emplace(text, person);
      ++State().revision;
    }
    State().count.store(State().people.size(), std::memory_order_relaxed);
  }
  // Something learned was taken back or deleted: whoever still has picks is met again by the next look-up.
  static void Forget() {
    std::lock_guard<std::mutex> hold(State().lock);
    if (!State().people.empty()) ++State().revision;
    State().people.clear();
    State().count.store(0, std::memory_order_relaxed);
  }
  // Changes with every change of who is known: scores asked for before are old then.
  static unsigned Revision() { return State().revision.load(std::memory_order_relaxed); }
  static bool Has(const std::string& text) {
    if (!State().count.load(std::memory_order_relaxed)) return false;
    std::lock_guard<std::mutex> hold(State().lock);
    return State().people.count(text) > 0;
  }
  // The full names in `text` of people picked before, from the left; `at` and `bytes` are those of the whole name.
  static std::vector<CalledName> PeopleIn(const std::string& text, const PersonNames& names) {
    constexpr size_t kHan = 3, kLeast = 2, kMost = 4;  // 刘磊, 欧阳欣怡
    std::vector<CalledName> out;
    if (!std::isfinite(PersonGain()) || !State().count.load(std::memory_order_relaxed)) return out;
    for (size_t at = 0; at + kLeast * kHan <= text.size();) {
      if ((static_cast<unsigned char>(text[at]) & 0xF0) != 0xE0) { ++at; continue; }
      size_t length = 0;
      if (names.Percent(text.substr(at, kHan)) > 0 || names.Percent(text.substr(at, 2 * kHan)) > 0)
        for (size_t n = kMost; !length && n >= kLeast; --n)
          if (at + n * kHan <= text.size())
            if (IsPerson(text.substr(at, n * kHan))) length = n * kHan;
      if (length) out.push_back({at, length, 0, at, length});
      at += length ? length : kHan;
    }
    return out;
  }

 private:
  static bool IsPerson(const std::string& text) {
    std::lock_guard<std::mutex> hold(State().lock);
    const auto found = State().people.find(text);
    return found != State().people.end() && found->second;
  }
  struct People {
    std::mutex lock;
    std::map<std::string, bool> people;  // true: a full name
    std::atomic<size_t> count{0};
    std::atomic<unsigned> revision{0};
  };
  static People& State() {
    static People people;
    return people;
  }
};

}  // namespace cyime

#endif  // CYIME_CALLED_NAMES_H_
