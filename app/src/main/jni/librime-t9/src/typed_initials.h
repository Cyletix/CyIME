#pragma once
// Which word the user means by the initials they type (2026-12-31): 沙发 for sf, 项目 for xm.
//
// A person who types a word by its initials does so for the same words day after day. Alone, sf gave 沙发 first once it had been
// picked; inside a sentence nothing of that was known, and sfbeijingqiang stayed 身份背景墙 after any number of picks: what a pick adds
// to a word there (learned_evidence.h 2.) is counted against 3000 commits, and it does not say how the word was typed.
//
// So the word is also counted at the letters it was typed by, by the rule of learned_context.h (each choice made on these letters keeps
// kEvidenceKept of what was there), in the same store: key kInitialsKey + the letters. A version before this one leaves such
// a row alone (LearnedContext::Unpack takes the keys "1..." and "2..." only).
//
// Header only, no Rime types.
#include <cstddef>
#include <string>
#include <vector>

namespace cyime {

constexpr char kInitialsKey = 'i';

// The parts of a word typed by their initials: two to four characters in a row, each by one letter (or zh, ch, sh), the others in
// full (需求 of 这个需求 typed zhegexq; the user means it by xq in other words and sentences too).
struct InitialsRun { size_t first, count, from, to; };  // characters, and the keys they were typed by

// `how(i, from, to)`: the keys from `from` to `to` spell syllable i 1 in full, 2 as its initial, 0 neither. Empty also when the keys do
// not spell the word so (a slip, a syllable only begun). In full where they can be either.
// `least` 1: single characters too, 也 of 我也不想 typed woybuxiang, 去 of 我q上班.
template <class How>
std::vector<InitialsRun> InitialsRuns(size_t keys, size_t syllables, const How& how, size_t least = 2) {
  constexpr size_t kLongest = 6;  // keys of a syllable (zhuang)
  std::vector<InitialsRun> runs;
  const size_t n = syllables;
  if (n < least || n > 16 || keys < n || keys > n * kLongest) return runs;
  // How many keys syllable i takes from `at` on, for the rest of the keys to spell the rest; 0: they do not. From the end; the most
  // syllables in full first, then zh before z.
  struct Best { size_t length = 0, initials = 0; bool full = false; };
  std::vector<std::vector<Best>> best(n + 1, std::vector<Best>(keys + 1));
  for (size_t i = n; i-- > 0;)
    for (size_t at = 0; at < keys; ++at)
      for (size_t length = 1; length <= kLongest && at + length <= keys; ++length) {
        const bool last = i + 1 == n;
        const Best& rest = best[i + 1][at + length];
        if (last ? at + length != keys : !rest.length) continue;
        const int read = how(i, at, at + length);
        if (!read) continue;
        const size_t initials = (last ? 0 : rest.initials) + (read == 2);
        Best& here = best[i][at];
        if (!here.length || initials <= here.initials) here = {length, initials, read == 1};
      }
  if (!best[0][0].length) return runs;
  InitialsRun run{0, 0, 0, 0};
  const auto close = [&] {
    if (run.count >= least && run.count <= 4) runs.push_back(run);
    run.count = 0;
  };
  size_t at = 0;
  for (size_t i = 0; i < n; ++i) {
    const Best& here = best[i][at];
    if (here.full) {
      close();
    } else {
      if (!run.count) { run.first = i; run.from = at; }
      ++run.count;
      run.to = at + here.length;
    }
    at += here.length;
  }
  close();
  return runs;
}

// The same with letters, or the digits of the nine keys, that spell pinyin. A syllable of one letter (啊 a) is in full.
inline std::vector<InitialsRun> InitialsRuns(const std::string& keys, const std::vector<std::string>& syllables) {
  return InitialsRuns(keys.size(), syllables.size(), [&](size_t i, size_t from, size_t to) {
    static const char* const digits = "22233344455566677778889999";
    const std::string& s = syllables[i];
    const size_t length = to - from;
    if (length > s.size()) return 0;
    for (size_t k = 0; k < length; ++k) {
      const char c = s[k];
      if (keys[from + k] != c && !(c >= 'a' && c <= 'z' && keys[from + k] == digits[c - 'a'])) return 0;
    }
    return length == s.size() ? 1 : length == 1 || (length == 2 && s[1] == 'h') ? 2 : 0;
  });
}

}  // namespace cyime
