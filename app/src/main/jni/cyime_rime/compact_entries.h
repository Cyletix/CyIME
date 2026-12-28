#pragma once

#include <algorithm>
#include <cstddef>
#include <cstdint>
#include <string>
#include <utility>
#include <vector>

namespace cyime {

// The words of a dictionary being compiled, packed.
// librime kept each word as an object with a list of strings, one per syllable, then as another in a tree of maps:
// compiling the 2.2 million words of rime_ice took about 900 MB, which a phone answers by killing the keyboard, and a
// good part of the time went into allocating and freeing them. Here a word is its text, its syllable numbers and its
// weight, about 35 bytes.
class CompactEntries {
 public:
  void Add(const char* text, size_t length, const int32_t* syllables, size_t count, double weight) {
    texts_.append(text, length);
    text_ends_.push_back(texts_.size());
    syllables_.insert(syllables_.end(), syllables, syllables + count);
    syllable_ends_.push_back(syllables_.size());
    weights_.push_back(weight);
  }
  size_t size() const { return weights_.size(); }
  const char* text(size_t i) const { return texts_.data() + text_start(i); }
  size_t text_length(size_t i) const { return text_ends_[i] - text_start(i); }
  const int32_t* syllables(size_t i) const { return syllables_.data() + syllable_start(i); }
  size_t syllable_count(size_t i) const { return syllable_ends_[i] - syllable_start(i); }
  double weight(size_t i) const { return weights_[i]; }
  void set_weight(size_t i, double weight) { weights_[i] = weight; }
  // Syllable `n` becomes `to[n]`.
  void Renumber(const std::vector<int32_t>& to) {
    for (auto& syllable : syllables_)
      syllable = to[syllable];
  }

 private:
  size_t text_start(size_t i) const { return i ? text_ends_[i - 1] : 0; }
  size_t syllable_start(size_t i) const { return i ? syllable_ends_[i - 1] : 0; }

  std::string texts_;
  std::vector<size_t> text_ends_;
  std::vector<int32_t> syllables_;
  std::vector<size_t> syllable_ends_;
  std::vector<double> weights_;
};

// The same words in the order of the table: by the first three syllables, a word before the longer ones that begin
// with it, words of four syllables or more after those of three; then by weight if asked, then as they came.
// Words without syllables are left out.
class SortedEntries {
 public:
  // The place of a word: its first three syllables counted from 1, 0 where it has none.
  struct Place {
    uint32_t first;
    uint32_t second;
    uint32_t third;  // twice the syllable, plus one if more follow
    uint32_t index;

    // The syllable at a level of the table (0, 1, 2), or 0.
    uint32_t at(int level) const { return level == 0 ? first : level == 1 ? second : third >> 1; }
    // The word ends at this level.
    bool ends_at(int level) const { return level == 0 ? second == 0 : level == 1 ? third == 0 : !(third & 1); }
  };

  SortedEntries(CompactEntries&& entries, bool by_weight) : entries_(std::move(entries)) {
    order_.reserve(entries_.size());
    for (size_t i = 0; i < entries_.size(); ++i) {
      const int32_t* syllables = entries_.syllables(i);
      const size_t count = entries_.syllable_count(i);
      if (count == 0)
        continue;
      order_.push_back({static_cast<uint32_t>(syllables[0]) + 1,
                        count > 1 ? static_cast<uint32_t>(syllables[1]) + 1 : 0,
                        (count > 2 ? static_cast<uint32_t>(syllables[2]) + 1 : 0) * 2 + (count > 3 ? 1 : 0),
                        static_cast<uint32_t>(i)});
    }
    std::sort(order_.begin(), order_.end(), [&](const Place& a, const Place& b) {
      if (a.first != b.first)
        return a.first < b.first;
      if (a.second != b.second)
        return a.second < b.second;
      if (a.third != b.third)
        return a.third < b.third;
      if (by_weight) {
        const double x = entries_.weight(a.index), y = entries_.weight(b.index);
        if (x != y)
          return x > y;
      }
      return a.index < b.index;
    });
  }

  size_t size() const { return order_.size(); }
  const Place& operator[](size_t i) const { return order_[i]; }
  const CompactEntries& entries() const { return entries_; }
  // The end of the words from `begin`, before `end`, that share its syllable at `level`.
  size_t GroupEnd(size_t begin, size_t end, int level) const {
    size_t i = begin + 1;
    while (i < end && order_[i].at(level) == order_[begin].at(level))
      ++i;
    return i;
  }
  // The end of those of them that end at `level`; they come first.
  size_t OwnEnd(size_t begin, size_t end, int level) const {
    size_t i = begin;
    while (i < end && order_[i].ends_at(level))
      ++i;
    return i;
  }
  void Release() {
    entries_ = CompactEntries();
    std::vector<Place>().swap(order_);
  }

 private:
  CompactEntries entries_;
  std::vector<Place> order_;
};

}  // namespace cyime
