// 数网页文本里挨着的两个词：按词组模型自己的词表和词频切词，记下每一对词出现在多少篇里。只留次数，不留原文。
//   g++ -O2 -std=c++17 -I$JNI/librime-t9/src count_pairs.cc $JNI/librime-t9/src/t9_ngram_model.cc -o count_pairs
//   读入（标准输入）一行一篇：网站编号（十六进制）、制表符、正文；  count_pairs MODEL.lm 输出前缀 [log2 表大小] [最少篇数]
// 输出 前缀.pairs（每条 uint32 前词、uint32 后词、uint32 篇数）、前缀.hist（每词两个 uint64：后面接过词的篇数、接在别的词后面的篇数）、前缀.words（编号、字）。
#include <algorithm>
#include <cstdio>
#include <cstdlib>
#include <iostream>
#include <string>
#include <vector>

#include "t9_ngram_model.h"

namespace {
struct Table {  // (前词, 后词) → 篇数；连着两篇同一个网站只算一次
  std::vector<uint64_t> keys;  // 48 位词对 + 16 位最近的网站
  std::vector<uint32_t> counts;
  uint64_t mask, used = 0;
  explicit Table(int bits) : keys(1ull << bits), counts(1ull << bits), mask((1ull << bits) - 1) {}
  static uint64_t Mix(uint64_t x) { x ^= x >> 31; x *= 0x9E3779B97F4A7C15ull; return x ^ (x >> 29); }
  bool Add(uint64_t pair, uint16_t site) {
    for (uint64_t i = Mix(pair) & mask;; i = (i + 1) & mask) {
      if (!counts[i]) { keys[i] = pair << 16 | site; counts[i] = 1; ++used; return true; }
      if (keys[i] >> 16 == pair) {
        if (static_cast<uint16_t>(keys[i]) == site) return false;
        keys[i] = pair << 16 | site; ++counts[i]; return true;
      }
    }
  }
  void Prune(uint32_t least) {  // 装满七成就丢掉次数最少的
    std::vector<std::pair<uint64_t, uint32_t>> kept;
    for (uint64_t i = 0; i <= mask; ++i) if (counts[i] > least) kept.push_back({keys[i], counts[i]});
    std::fill(counts.begin(), counts.end(), 0);
    used = kept.size();
    for (const auto& k : kept) {
      uint64_t i = Mix(k.first >> 16) & mask;
      while (counts[i]) i = (i + 1) & mask;
      keys[i] = k.first; counts[i] = k.second;
    }
  }
};

// 见过的句子（布隆过滤器）：同一句话在几万个网站上照抄（版权声明、中介广告），只算一次。
struct Seen {
  std::vector<uint64_t> bits;
  uint64_t mask;
  explicit Seen(int log2_bits) : bits(1ull << (log2_bits - 6)), mask((1ull << log2_bits) - 1) {}
  bool Before(uint64_t hash) {
    bool all = true;
    for (int k = 0; k < 4; ++k) {
      const uint64_t bit = Table::Mix(hash + 0x9E3779B97F4A7C15ull * k) & mask;
      all = all && (bits[bit / 64] >> (bit % 64) & 1);
      bits[bit / 64] |= 1ull << (bit % 64);
    }
    return all;
  }
};
}  // namespace

int main(int argc, char** argv) {
  const auto model = T9NgramModel::Open(argv[1]);
  if (!model) { std::fprintf(stderr, "no model\n"); return 1; }
  const std::string prefix = argv[2];
  Table table(argc > 3 ? std::atoi(argv[3]) : 27);
  Seen seen_runs(32);
  uint64_t copied = 0;
  const uint32_t least = argc > 4 ? std::atoi(argv[4]) : 3;
  std::vector<uint64_t> hist(2 * static_cast<size_t>(model->Words()));
  std::vector<std::string> texts(model->Words());
  std::string line;
  uint64_t docs = 0, skipped = 0, chars = 0, prunes = 0;
  std::vector<uint64_t> doc;
  std::vector<double> best;
  std::vector<int> back;
  std::vector<int32_t> ids;
  std::vector<int32_t> words;
  while (std::getline(std::cin, line)) {
    const size_t tab = line.find('\t');
    if (tab == std::string::npos) continue;
    uint16_t site = static_cast<uint16_t>(std::strtoul(line.c_str(), nullptr, 16));
    doc.clear();
    uint64_t han = 0, unknown = 0;
    const char* text = line.data();
    size_t at = tab + 1;
    const size_t end = line.size();
    auto is_han = [&](size_t p) {  // U+4E00..U+9FFF，三字节
      if (p + 2 >= end) return false;
      const unsigned char a = text[p], b = text[p + 1];
      return a >= 0xE4 && a <= 0xE9 && (a > 0xE4 || b >= 0xB8);
    };
    while (at < end) {
      if (!is_han(at)) { ++at; continue; }
      size_t stop = at;
      while (is_han(stop)) stop += 3;
      const size_t n = (stop - at) / 3;
      han += n;
      if (n >= 6 && seen_runs.Before(cyime_t9_ngram::Hash(text + at, stop - at))) { ++copied; at = stop; continue; }
      if (n >= 2 && n <= 60) {
        best.assign(n + 1, -1e18); back.assign(n + 1, 0); ids.assign(n + 1, -1);
        best[0] = 0;
        for (size_t i = 0; i < n; ++i)
          for (size_t j = i + 1; j <= n && j - i <= 8; ++j) {
            const int32_t id = model->Id(text + at + 3 * i, 3 * (j - i));
            if (id < 0 && j > i + 1) continue;
            const double s = best[i] + model->Start(id, false);
            if (s > best[j]) { best[j] = s; back[j] = static_cast<int>(i); ids[j] = id; }
          }
        words.clear();
        for (size_t k = n; k > 0; k = back[k]) {
          words.push_back(ids[k]);
          if (ids[k] < 0) ++unknown;
          else if (texts[ids[k]].empty()) texts[ids[k]].assign(text + at + 3 * back[k], 3 * (k - back[k]));
        }
        for (size_t k = words.size(); k-- > 1;)  // words 是倒着的
          if (words[k] >= 0 && words[k - 1] >= 0) doc.push_back(static_cast<uint64_t>(words[k]) << 24 | static_cast<uint32_t>(words[k - 1]));
      }
      at = stop;
    }
    if (han < 20 || unknown * 50 > han) { ++skipped; continue; }  // 繁体、乱码
    ++docs; chars += han;
    std::sort(doc.begin(), doc.end());
    doc.erase(std::unique(doc.begin(), doc.end()), doc.end());
    for (const uint64_t pair : doc) if (table.Add(pair, site)) { ++hist[2 * (pair >> 24)]; ++hist[2 * (pair & 0xFFFFFF) + 1]; }
    if (table.used * 10 > table.mask * 7) { table.Prune(prunes++ < 3 ? 1 : 2); }
  }
  FILE* out = std::fopen((prefix + ".pairs").c_str(), "wb");
  uint64_t kept = 0;
  for (uint64_t i = 0; i <= table.mask; ++i) if (table.counts[i] >= least) {
    const uint64_t pair = table.keys[i] >> 16;
    const uint32_t row[3] = {static_cast<uint32_t>(pair >> 24), static_cast<uint32_t>(pair & 0xFFFFFF), table.counts[i]};
    std::fwrite(row, sizeof(row), 1, out); ++kept;
  }
  std::fclose(out);
  out = std::fopen((prefix + ".hist").c_str(), "wb"); std::fwrite(hist.data(), 8, hist.size(), out); std::fclose(out);
  out = std::fopen((prefix + ".words").c_str(), "wb");
  for (size_t i = 0; i < texts.size(); ++i) if (!texts[i].empty()) std::fprintf(out, "%zu\t%s\n", i, texts[i].c_str());
  std::fclose(out);
  std::fprintf(stderr, "docs %llu skipped %llu han %llu pairs %llu kept %llu prunes %llu copied runs %llu\n", (unsigned long long)docs,
               (unsigned long long)skipped, (unsigned long long)chars, (unsigned long long)table.used, (unsigned long long)kept, (unsigned long long)prunes, (unsigned long long)copied);
}
