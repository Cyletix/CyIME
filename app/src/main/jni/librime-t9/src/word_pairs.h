#ifndef CYIME_WORD_PAIRS_H_
#define CYIME_WORD_PAIRS_H_

// Two words that often stand together in what people write on the web and that the word model has never seen together
// or finds far too rare (三天 到货, 广州 发货, 扫码 支付). The model was counted on chat and subtitles; for such a pair it
// falls back to how common the second word is by itself, and 到过 is commoner than 到货 anywhere. The table gives
// ln P(second | first) as counted on the web (tools/ime_lab/web_pairs); the model takes the larger of its own value and
// this one less kShare: a pair the model knows well keeps its own weight, and no pair gets rarer.
// Most pairs are too rare for any table (苏州 发货), so the words are weighed as well: where the model falls back to the
// second word by itself, that is the sum of its own ln_lower and the web's share of the word less kWordShare.
// Not every model has the same words, so the table is kept as text and tied to a model's own numbers when read.
//
// cyime_web_pairs.bin: "CYWP1\n", uint32 bytes of the word list, the words one a line, one byte a word (-ln of its share
// on the web * 10, 255: not known), then for every word that comes first, in the order of the list: varint how many words before this one have none, varint n, n times (varint distance
// to the previous second word in the list, one byte -ln P * 16).
#include <algorithm>
#include <bitset>
#include <cmath>
#include <cstdint>
#include <cstring>
#include <fstream>
#include <iterator>
#include <string>
#include <utility>
#include <vector>

namespace cyime {

class WordPairs {
 public:
  // ln of the share a web pair is given against what the model has seen itself.
  static constexpr double kShare = -1.2;
  static constexpr double kWordShare = -1.2;

  // `id(text)`: the model's word, negative when it has none. `words`: how many the model has. `lower(id)`: its ln_lower.
  template <class Id, class Lower>
  bool Load(const std::string& path, uint32_t words, double share, double word_share, const Id& id, const Lower& lower) {
    std::ifstream file(path, std::ios::binary);
    if (!file) return false;
    const std::string data{std::istreambuf_iterator<char>(file), std::istreambuf_iterator<char>()};
    constexpr size_t kHead = 10;
    uint32_t bytes = 0;
    if (data.size() < kHead || data.compare(0, 6, "CYWP1\n") != 0) return false;
    std::memcpy(&bytes, data.data() + 6, 4);
    if (bytes > data.size() - kHead) return false;
    std::vector<int32_t> ids;
    size_t at = kHead;
    const size_t end = kHead + bytes;
    while (at < end) {
      const size_t stop = std::min(data.find('\n', at), end);
      const int32_t word = id(data.substr(at, stop - at));
      ids.push_back(word >= 0 && static_cast<uint32_t>(word) < words ? word : -1);
      at = stop + 1;
    }
    at = end;
    if (data.size() - at < ids.size()) return false;
    std::vector<uint8_t> lift(words, 0);
    for (size_t i = 0; i < ids.size(); ++i) {
      const auto byte = static_cast<unsigned char>(data[at++]);
      if (ids[i] < 0 || byte == 255) continue;
      const double more = std::log1p(std::exp(word_share - byte / 10.0 - lower(ids[i])));
      lift[ids[i]] = static_cast<uint8_t>(std::min(255.0, more * kLiftScale + 0.5));
    }
    bool good = true;
    const auto number = [&]() {
      uint32_t value = 0;
      for (int shift = 0; shift < 35; shift += 7) {
        if (at >= data.size()) break;
        const auto byte = static_cast<unsigned char>(data[at++]);
        value |= static_cast<uint32_t>(byte & 0x7F) << shift;
        if (!(byte & 0x80)) return value;
      }
      good = false;
      return uint32_t{0};
    };
    struct Row { int32_t first; uint32_t second; float value; };
    std::vector<Row> rows;
    for (uint64_t first = 0; good && at < data.size(); ++first) {
      first += number();
      uint64_t second = 0;
      for (uint32_t n = number(); good && n > 0; --n) {
        second += number();
        if (!good || at >= data.size() || first >= ids.size() || second >= ids.size()) return false;
        const double value = -static_cast<unsigned char>(data[at++]) / 16.0 + share;
        if (ids[first] >= 0 && ids[second] >= 0)
          rows.push_back({ids[first], static_cast<uint32_t>(ids[second]), static_cast<float>(value)});
      }
    }
    if (!good) return false;
    lift_ = std::move(lift);
    std::sort(rows.begin(), rows.end(), [](const Row& a, const Row& b) {
      return a.first != b.first ? a.first < b.first : a.second < b.second;
    });
    has_.assign(words / 64 + 1, 0);
    rank_.assign(words / 64 + 1, 0);
    next_.reserve(rows.size());
    value_.reserve(rows.size());
    for (const Row& row : rows) {
      uint64_t& bits = has_[static_cast<size_t>(row.first) / 64];
      const uint64_t bit = uint64_t{1} << (row.first % 64);
      if (!(bits & bit)) begin_.push_back(static_cast<uint32_t>(next_.size()));
      bits |= bit;
      next_.push_back(row.second);
      value_.push_back(row.value);
    }
    begin_.push_back(static_cast<uint32_t>(next_.size()));
    for (size_t i = 1; i < has_.size(); ++i) rank_[i] = rank_[i - 1] + Bits(has_[i - 1]);
    return true;
  }

  // The larger of the model's own ln P(second | first) and the table's. Both are words of the model.
  double Raise(int32_t first, int32_t second, double own) const {
    const uint64_t bits = has_[static_cast<size_t>(first) / 64], bit = uint64_t{1} << (first % 64);
    if (!(bits & bit)) return own;  // most words come first in no pair of the table
    const size_t place = rank_[static_cast<size_t>(first) / 64] + Bits(bits & (bit - 1));
    const auto from = next_.begin() + begin_[place], to = next_.begin() + begin_[place + 1];
    const auto found = std::lower_bound(from, to, static_cast<uint32_t>(second));
    return found == to || *found != static_cast<uint32_t>(second)
        ? own : std::max<double>(own, value_[static_cast<size_t>(found - next_.begin())]);
  }
  // How much commoner a word is, by itself, than the model's ln_lower says.
  double Lift(int32_t word) const { return lift_[word] / kLiftScale; }
  size_t Size() const { return next_.size(); }

 private:
  static constexpr double kLiftScale = 32;
  static uint32_t Bits(uint64_t value) { return static_cast<uint32_t>(std::bitset<64>(value).count()); }
  std::vector<uint8_t> lift_;             // of every word of the model
  std::vector<uint64_t> has_;             // one bit a word of the model: whether it comes first in a pair
  std::vector<uint32_t> rank_, begin_;    // how many such words before each 64; where the pairs of each start
  std::vector<uint32_t> next_;            // the second words, ascending within each first
  std::vector<float> value_;
};

}  // namespace cyime

#endif  // CYIME_WORD_PAIRS_H_
