// 他, 她 or 它: who is being written about does not change from one sentence to the next (2026-12-23).
//
// The three sound alike and mostly fit the same places, so the models give the commonest, 他, whoever the talk is of: a
// person writing about a woman corrected 他 in every sentence. A pick does not help the next sentence either; inside a
// sentence it counts as one use among thousands (learned_evidence.h 2.). But a person who used one of them uses the same
// one again: in the dialogues of KdConv and CrossWOZ 83 to 96 of 100 times, where 他 every time is right 33 to 73 times.
//
// So the sentence model's score of a sentence whose first 他/她/它 is another than the last one typed here is lowered by
// kPull (ln units), which fades with the time since. Lowered, not the same one raised: that would favour 他 over 塔 and 踏
// too, about which this says nothing. It only orders sentences the engine made for the same keys; one the models find
// much likelier (它 for a thing by its verb) still leads.
//
// That holds within one conversation. With the last one of another conversation the sentences right fell from 1260 to
// 1130 of 2581 (nine keys), where they rise to 1513 within one; at half the pull 1213 and 1434. So a text field that may
// be another chat halves it (OtherField), and the caller forgets it with the app.
//
// What is kept: one character and when, in memory only. Nothing is counted, stored or sent, and what may not be learned
// (incognito, passwords) is not noted: this is part of TypedText (learned_context.h), whose callers see to that.
//
// Header only, no Rime types: unit tested in t9_test (test/recent_pronoun_test.cc).
#ifndef CYIME_RECENT_PRONOUN_H_
#define CYIME_RECENT_PRONOUN_H_

#include <chrono>
#include <cmath>
#include <cstddef>
#include <mutex>
#include <string>
#include <vector>

namespace cyime {

// tools/ime_lab/public_eval/build_pronoun_set.py, `tune` half: the sentences right rise until 4 or so and stay there,
// while those where the talk turns to another (13% of these) are lost more and more; 3 keeps most of both.
constexpr double kPronounPull = 3.0;
constexpr double kPronounHalfMinutes = 10.0;  // the talk may have moved on: half as much after this long

// Where the first or the last 他/她/它 of `text` begins that stands for somebody or something (not in 其他, 其它, 吉他);
// std::string::npos for none. Each is three bytes.
inline size_t PronounAt(const std::string& text, bool first) {
  size_t found = std::string::npos;
  for (size_t at = 0; at + 3 <= text.size(); ++at) {
    const unsigned char lead = static_cast<unsigned char>(text[at]);
    if (lead != 0xE4 && lead != 0xE5) continue;
    if (text.compare(at, 3, "他") != 0 && text.compare(at, 3, "她") != 0 && text.compare(at, 3, "它") != 0) continue;
    if (at >= 3 && (text.compare(at - 3, 3, "其") == 0 || text.compare(at - 3, 3, "吉") == 0)) continue;
    found = at;
    if (first) break;
  }
  return found;
}

// That one, or "".
inline std::string PronounIn(const std::string& text, bool first) {
  const size_t at = PronounAt(text, first);
  return at == std::string::npos ? std::string() : text.substr(at, 3);
}

// `text` with its first 他/她/它 as in `other`: what is left to compare of the two when that choice was made elsewhere.
inline std::string PronounAsIn(std::string text, const std::string& other) {
  const size_t at = PronounAt(text, true), its = PronounAt(other, true);
  if (at != std::string::npos && its != std::string::npos) text.replace(at, 3, other, its, 3);
  return text;
}

// Lowers the scores of the sentences that turn to another one than `last` ("": not known), typed `minutes` ago. `before`:
// the text before them; one named there is the latest there is. A score that is not finite stays as it is.
inline void WeighPronouns(const std::string& before, std::string last, double minutes, const std::vector<std::string>& texts,
                          std::vector<double>* scores, double share = 1.0) {
  if (!scores || scores->size() != texts.size()) return;
  double pull = kPronounPull * share * (minutes > 0 ? std::exp2(-minutes / kPronounHalfMinutes) : 1.0);
  const std::string named = PronounIn(before, false);
  if (!named.empty()) {
    last = named;
    pull = kPronounPull;
  }
  if (last.empty()) return;
  for (size_t i = 0; i < texts.size(); ++i) {
    const std::string first = PronounIn(texts[i], true);
    if (!first.empty() && first != last) (*scores)[i] -= pull;
  }
}

class RecentPronoun {
 public:
  using Clock = std::chrono::steady_clock;

  // What was typed here. Text without one of them changes nothing.
  void Typed(const std::string& text, Clock::time_point now = Clock::now()) {
    const std::string last = PronounIn(text, false);
    if (last.empty()) return;
    std::lock_guard<std::mutex> lock(mutex_);
    last_ = last;
    at_ = now;
    share_ = 1.0;
  }

  // Another text field, perhaps another chat, perhaps the same one again.
  void OtherField() {
    std::lock_guard<std::mutex> lock(mutex_);
    share_ *= 0.5;
  }

  void Weigh(const std::string& before, const std::vector<std::string>& texts, std::vector<double>* scores,
             Clock::time_point now = Clock::now()) const {
    std::unique_lock<std::mutex> lock(mutex_);
    const std::string last = last_;
    const double minutes = std::chrono::duration<double>(now - at_).count() / 60.0, share = share_;
    lock.unlock();
    WeighPronouns(before, last, minutes, texts, scores, share);
  }

  void Clear() {
    std::lock_guard<std::mutex> lock(mutex_);
    last_.clear();
  }

 private:
  mutable std::mutex mutex_;  // the editor is written on another thread than the engine's
  std::string last_;
  double share_ = 1.0;
  Clock::time_point at_;
};

}  // namespace cyime

#endif  // CYIME_RECENT_PRONOUN_H_
