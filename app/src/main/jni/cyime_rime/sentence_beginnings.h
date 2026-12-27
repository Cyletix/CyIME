// The first part of a sentence that is right up to and with the word the first candidate has wrong. After a pause the models
// have weighed some thirty sentences over all the keys, and when the first one is not the one meant it is wrong in one
// character more often than not. The menu shows one or two of them and then the words that read the first few keys, so
// the user picked word after word up to the wrong one and past it. Picked here, 我不想去玩还要头疼行李 where 我不想去玩还要头疼盈利的问题
// leads, one tap is left for the rest, read again behind what is right now. 2026-12-27; candidate_policy.cc, ListBeginnings.
#ifndef CYIME_SENTENCE_BEGINNINGS_H_
#define CYIME_SENTENCE_BEGINNINGS_H_

#include <algorithm>
#include <cmath>
#include <limits>
#include <map>
#include <string>
#include <utility>
#include <vector>

namespace cyime {

// Host engine, 1450 clauses of public dialogue (`tune` half), the 367, 334 and 235 whose first candidate is wrong on nine
// keys, 14 keys and 26 keys (FixupProbe -Dstrategy=strip): taps and swipes to put one right 4.94, 5.33 and 5.11 without,
// 4.47, 4.57 and 4.34 with. On nine keys: one at most 4.70, two 4.47; sharpness 0.18 4.55, 0.5 4.68; kLeast 0.08 4.65.
constexpr size_t kBeginnings = 3;
constexpr double kLeast = 0.03;
constexpr double kSharpness = 0.3;
constexpr double kOtherPronoun = 0.25;

struct WeighedLine {
  std::vector<std::string> words;
  double worth = 0;     // ln units, of the models together
  bool listed = false;  // the menu has it
};

struct Beginning {
  size_t line = 0, words = 0;  // the first `words` words of that line
  double share = 0;            // of the lines that begin so, among all
};

// Best first, `most` at most, none with a share under `least` (`sharpness`: the models' worths are added up over a
// sentence and tell more apart than they should). `lead`: the line that leads the menu. Lines that are listed are not
// looked at: what they have otherwise is one tap away.
inline std::vector<Beginning> ChooseBeginnings(const std::vector<WeighedLine>& lines, size_t lead, size_t most,
                                               double least = kLeast, double sharpness = kSharpness) {
  std::vector<Beginning> chosen;
  if (lead >= lines.size()) return chosen;
  std::vector<std::string> texts;
  std::vector<double> shares;
  double best = -std::numeric_limits<double>::infinity(), sum = 0;
  for (const auto& line : lines) {
    texts.emplace_back();
    for (const auto& word : line.words) texts.back() += word;
    if (std::isfinite(line.worth)) best = std::max(best, line.worth);
  }
  for (const auto& line : lines) {
    shares.push_back(std::isfinite(line.worth) ? std::exp(sharpness * (line.worth - best)) : 0.0);
    sum += shares.back();
  }
  // The words of a line up to and with the first that differs from the lead; the last word is left to be picked then.
  const auto part = [&](size_t i, std::string* text) {
    size_t same = 0, at = 0, words = 0;
    while (same < texts[i].size() && same < texts[lead].size() && texts[i][same] == texts[lead][same]) ++same;
    text->clear();
    for (const auto& word : lines[i].words) {
      if (words + 1 == lines[i].words.size()) break;
      *text += word;
      ++words;
      if ((at += word.size()) > same) break;
    }
    return words;
  };
  std::vector<bool> open(lines.size());
  for (size_t i = 0; i < lines.size(); ++i) open[i] = i != lead && !lines[i].listed && texts[i] != texts[lead] && shares[i] > 0;
  while (chosen.size() < most) {
    std::map<std::string, Beginning> parts;
    std::string text;
    for (size_t i = 0; i < lines.size(); ++i) {
      if (!open[i]) continue;
      const size_t words = part(i, &text);
      if (!words) continue;
      auto& one = parts.emplace(text, Beginning{i, words, 0.0}).first->second;
      if (shares[i] > shares[one.line]) one.line = i, one.words = words;
      one.share += shares[i] / sum;
    }
    const auto next = std::max_element(parts.begin(), parts.end(),
                                       [](const auto& a, const auto& b) { return a.second.share < b.second.share; });
    if (next == parts.end() || next->second.share < least) break;
    chosen.push_back(next->second);
    for (size_t i = 0; i < lines.size(); ++i)
      if (texts[i].compare(0, next->first.size(), next->first) == 0) open[i] = false;
  }
  return chosen;
}

}  // namespace cyime

#endif  // CYIME_SENTENCE_BEGINNINGS_H_
