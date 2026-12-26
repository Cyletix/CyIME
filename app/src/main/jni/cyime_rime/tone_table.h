// The tones a character can take when read as a syllable (translator/cyime_tone_table), for a keyboard whose keys say the
// tone (注音). The dictionary has none, so a sentence was made and chosen without looking at the tones typed.
#ifndef CYIME_TONE_TABLE_H_
#define CYIME_TONE_TABLE_H_

#include <algorithm>
#include <cstdint>
#include <cstdlib>
#include <fstream>
#include <memory>
#include <string>
#include <unordered_map>
#include <unordered_set>
#include <vector>

#include <utf8_safe.h>

namespace cyime {

// One syllable's characters; `any`: the tones some character of it takes.
struct ToneSyllable {
  std::unordered_map<uint32_t, uint8_t> tones;
  uint8_t any = 0;
};

class ToneTable {
 public:
  // Lines of "<syllable>\t<tone 1-5, 6: neutral, but not as the first of a word>\t<characters>"; null when there is no such file or nothing in it.
  // "=\t0\t<words, a space between them>": words read with a tone their characters take nowhere else (溜達 ㄉㄚˉ).
  static std::shared_ptr<const ToneTable> Load(const std::string& path) {
    std::ifstream in(path);
    auto table = std::make_shared<ToneTable>();
    for (std::string line; std::getline(in, line);) {
      if (!line.empty() && line.back() == '\r') line.pop_back();
      if (line.compare(0, 4, "=\t0\t") == 0) {
        for (size_t at = 4; at < line.size();) {
          const size_t end = std::min(line.find(' ', at), line.size());
          if (end > at) table->words_.insert(line.substr(at, end - at));
          size_t characters = 0;
          for (size_t i = at; i < end; ++i) characters += (static_cast<unsigned char>(line[i]) & 0xC0) != 0x80;
          table->longest_ = std::max(table->longest_, characters);
          at = end + 1;
        }
        continue;
      }
      const size_t a = line.find('\t'), b = a == std::string::npos ? a : line.find('\t', a + 1);
      if (b == std::string::npos || a == 0 || b != a + 2 || line[a + 1] < '1' || line[a + 1] > '6') continue;
      const auto tone = static_cast<uint8_t>(1u << (line[a + 1] - '1'));
      auto& row = table->rows_[line.substr(0, a)];
      row.any |= tone;
      for (auto at = line.cbegin() + b + 1; at != line.cend();) row.tones[SafeNext(at, line.cend())] |= tone;
    }
    return table->rows_.empty() ? nullptr : table;
  }

  // Null: a syllable the table does not have.
  const ToneSyllable* Find(const std::string& syllable) const {
    const auto row = rows_.find(syllable);
    return row == rows_.end() ? nullptr : &row->second;
  }

  // Whether the `index`th character of `text`, a word or a sentence, stands in one of those words.
  bool InWord(const std::string& text, size_t index) const {
    std::vector<size_t> at;
    for (auto p = text.cbegin(); p != text.cend(); SafeNext(p, text.cend())) at.push_back(static_cast<size_t>(p - text.cbegin()));
    at.push_back(text.size());
    if (index + 1 >= at.size()) return false;
    for (size_t from = index + 1 > longest_ ? index + 1 - longest_ : 0; from <= index; ++from)
      for (size_t to = index + 1; to < at.size() && to - from <= longest_; ++to)
        if (words_.count(text.substr(at[from], at[to] - at[from]))) return true;
    return false;
  }

  // The tone (1-5) a 大千 key stands for; 0: the key is no tone. Tone keys only ever end a syllable.
  static int ToneOf(char key) {
    switch (key) {
      case ' ': return 1;
      case '6': return 2;
      case '3': return 3;
      case '4': return 4;
      case '7': return 5;
      default: return 0;
    }
  }

  // Whether `character`, read as this syllable, can have the tone. A reading the table does not have, or a tone no character
  // of the syllable takes (the key was hit by mistake, or the table lacks it), rules nothing out.
  // `later`: not the first character of its word.
  static bool Allows(const ToneSyllable* syllable, uint32_t character, int tone, bool later = false) {
    if (!syllable || tone < 1 || tone > 5) return true;
    const auto bit = static_cast<uint8_t>((1u << (tone - 1)) | (tone == 5 && later ? 1u << 5 : 0u));
    if (!(syllable->any & bit)) return true;
    const auto known = syllable->tones.find(character);
    return known == syllable->tones.end() || (known->second & bit);
  }

 private:
  std::unordered_map<std::string, ToneSyllable> rows_;
  std::unordered_set<std::string> words_;
  size_t longest_ = 0;  // characters
};

}  // namespace cyime

#endif  // CYIME_TONE_TABLE_H_
