// Terms of the dictionary that the word model never saw (2027-01-02): 对乙酰氨基酚, 骶髂关节炎, 苯甲酸甲酯, 益民社区.
//
// Both models price such a word character by character, and every character of it is odd to them: 他得了骶髂关节炎 came out
// 他得了骶髂关节yan, 吃了对乙酰氨基酚好多了 吃了对一下南极粉好多了. That all the syllables of three characters and more should spell a
// word of the dictionary by chance is unlikely, so it is also counted once, whole, by its weight there.
// Not shorter ones: the dictionary lists many odd words of two characters (段玉, 后悬), and counted so they spoiled more
// sentences than they helped (t9_sentence_rescore.cc). Nor phrases that somebody says (送他上学, 都高了): those are made of
// words the models do know, and came before the same said otherwise (送她上学, 陪她说话).
//
// Header only, no Rime types.
#ifndef CYIME_LONG_WORDS_H_
#define CYIME_LONG_WORDS_H_

#include <cstddef>
#include <cstdlib>
#include <limits>
#include <string_view>

namespace cyime {

// Counted this rare or rarer (a count of 4 in 1e8) it is not used at all.
inline double TermLeast();
// From the dictionary's scale to the word model's: three characters are spelt by chance more often than four.
inline double TermSetting(const char* name, double usual) {
#if defined(CYIME_T9_WORK_COUNTERS)
  const char* v = std::getenv(name);
  return v && *v ? std::atof(v) : usual;
#else
  return usual;
#endif
}
inline double TermLeast() { static const double v = TermSetting("CYIME_TERM_LEAST", -17.05); return v; }
inline double TermToWordsScale() { static const double v = TermSetting("CYIME_TERM_WORDS", -5); return v; }
inline double ShortTermToWordsScale() { static const double v = TermSetting("CYIME_TERM_SHORT", -7); return v; }
// And to the sentence model's, which knows even less of them.
inline double TermToReaderScale() { static const double v = TermSetting("CYIME_TERM_READER", -1.65); return v; }

// Whether `text` has somebody or a particle in it, as what people say has and a term has not. Terms with the same characters
// (奥司他韦, 头孢他啶, 盐酸吗啡, 图们市) stay: of 59000 drugs, diseases and chemicals 300 are taken for something said, half of them
// rightly (硫的氟化物), and 175000 phrases of the general list are (他昏了, 我送药).
inline bool SaidRatherThanNamed(std::string_view text) {
  constexpr std::string_view kWhole[] = {"自我", "迷你", "喇嘛", "图们", "哪吒", "频哪", "目的", "的士", "的确", "了解", "了哥", "呢绒", "呢喃", "末了"};
  constexpr std::string_view kSaid[] = {"我", "你", "她", "它", "您", "们", "了", "的", "呢", "吧", "啊", "呀", "嘛", "这", "哪"};
  // 他 after one of these, or first, is a person; before one of kDrug, or last after one of kOther, it is not.
  constexpr std::string_view kBefore = "送给跟叫让找帮请陪把被对和问教带爱骂打劝约催等看说是了为替向比像凭由从随任就但而当因有在到要想怕";
  constexpr std::string_view kDrug = "汀克莫达扎唑巴卡林拉", kOther = "吉其耳维司";
  const auto one_of = [](std::string_view list, std::string_view character) {
    for (size_t at = list.find(character); at != std::string_view::npos; at = list.find(character, at + 1))
      if (at % 3 == 0) return true;
    return false;
  };
  for (size_t at = 0; at + 3 <= text.size();) {
    const std::string_view here = text.substr(at, 3), next = text.substr(at + 3, 3);
    bool whole = false;
    for (const auto word : kWhole) whole = whole || text.substr(at, 6) == word;
    if (whole) { at += 6; continue; }
    for (const auto word : kSaid)
      if (here == word) return true;
    if (here == "吗" && next.empty()) return true;
    if (here == "他") {
      if (!at ? !one_of(kDrug, next) || next.empty()
              : one_of(kBefore, text.substr(at - 3, 3)) || (next.empty() && !one_of(kOther, text.substr(at - 3, 3)))) return true;
    }
    at += static_cast<unsigned char>(text[at]) >= 0xF0 ? 4 : 3;
  }
  return false;
}

// Characters of a term that may be counted whole, 0 for anything else. `weight`: the dictionary's, ln(count / 1e8).
inline size_t TermCharacters(std::string_view text, double weight) {
  if (!(weight >= TermLeast()) || text.size() < 9) return 0;
  size_t characters = 0;
  for (const unsigned char c : text) {
    if ((c & 0xC0) == 0x80) continue;
    if (c < 0xE3) return 0;  // letters, digits
    ++characters;
  }
  return characters >= 3 && !(TermSetting("CYIME_TERM_SAID", 1) > 0 && SaidRatherThanNamed(text)) ? characters : 0;
}

// What it is worth to the word model, in its units; -inf for any other word.
inline double TermToWords(std::string_view text, double weight) {
  const size_t characters = TermCharacters(text, weight);
  return characters ? weight + (characters == 3 ? ShortTermToWordsScale() : TermToWordsScale()) : -std::numeric_limits<double>::infinity();
}

// And to the sentence model (unread_words.h).
inline double TermToReader(std::string_view text, double weight) {
  return TermCharacters(text, weight) ? weight + TermToReaderScale() : -std::numeric_limits<double>::infinity();
}

}  // namespace cyime

#endif  // CYIME_LONG_WORDS_H_
