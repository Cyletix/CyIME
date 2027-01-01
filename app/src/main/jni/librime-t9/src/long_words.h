// Terms of the dictionary that the word model never saw (2027-01-02): 硝苯地平, 左氧氟沙星, 幼儿急疹, 聚四氟乙烯.
//
// Both models price such a word character by character, and every character of it is odd to them: 降压药换成了硝苯地平 came out
// 降压药换成了小本地平, 晚上睡不着医生开了艾司唑仑 …开了爱死左轮. That all the syllables of three characters and more should spell a word of the
// dictionary by chance is unlikely, so it is also counted once, whole, by its weight there. Words of two characters are not: the
// dictionary lists many odd ones, and counted so they spoiled more sentences than they helped.
//
// Nor phrases that somebody says (讨厌英语, 不能穿, 今天就): the lists have hundreds of thousands, all at about the same weight, and the models
// know the words they are made of. What tells them from a term: the word model's own words spell them about as often as the dictionary
// says they are written, and a term far less often (ln: 讨厌英语 4 less, 不能穿 0, 银杏叶胶囊 12, 艾司唑仑 20, 硝苯地平 28).
//
// kTermGap 6, 8, 11 on the host engine (67 MB word model, r7-pro, 14 and 26 keys), first choice right: 238, 238, 224 of 300 sentences with
// a term, 199 without any of this; 2113, 2116, 2117 of 2836 that people say, 2112 without.
//
// Header only, no Rime types.
#ifndef CYIME_LONG_WORDS_H_
#define CYIME_LONG_WORDS_H_

#include <cstddef>
#include <limits>
#include <string_view>

namespace cyime {

// A count of 4 in 1e8; rarer ones are not used at all.
constexpr double kTermLeast = -17.05;
// How much less often the word model's words have to spell it, ln.
constexpr double kTermGap = 8;
// From the dictionary's scale to the word model's: three characters are spelt by chance more often than four.
constexpr double kTermToWords = -5, kShortTermToWords = -7;
// And to the sentence model's, which knows even less of them.
constexpr double kTermToReader = -1.65;

// Characters of a word that may be a term, 0 for anything else: three to eight, neither model is asked about longer ones. `weight`:
// the dictionary's, ln(count / 1e8), and the spelling's credibility.
inline size_t TermCharacters(std::string_view text, double weight) {
  if (!(weight >= kTermLeast) || text.size() < 9 || text.size() > 24) return 0;
  size_t characters = 0;
  for (const unsigned char c : text) {
    if ((c & 0xC0) == 0x80) continue;
    if (c < 0xE3) return 0;  // letters, digits
    ++characters;
  }
  return characters >= 3 ? characters : 0;
}

// What it is worth to the word model, in its units; -inf for any other word.
inline double TermToWords(std::string_view text, double weight) {
  const size_t characters = TermCharacters(text, weight);
  return characters ? weight + (characters == 3 ? kShortTermToWords : kTermToWords) : -std::numeric_limits<double>::infinity();
}

// And to the sentence model (unread_words.h).
inline double TermToReader(std::string_view text, double weight) {
  return TermCharacters(text, weight) ? weight + kTermToReader : -std::numeric_limits<double>::infinity();
}

}  // namespace cyime

#endif  // CYIME_LONG_WORDS_H_
